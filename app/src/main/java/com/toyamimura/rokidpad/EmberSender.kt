package com.toyamimura.rokidpad

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Emberのbot API（POST /rooms/<room>/<botkey>/messages, text/markdown）にメモを送る。
 * 送るものはいったん outbox に入れ、ネットにつながったら順に送る（オフラインでも予約できる）。
 * 送信先URLは /sdcard/Android/data/com.toyamimura.rokidpad/files/ember.txt の1行目。
 */
class EmberSender(private val ctx: Context, private val onChange: (String) -> Unit) {
    private val outbox = File(ctx.filesDir, "outbox").apply { mkdirs() }
    private val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    @Volatile private var sending = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { flush() }
    }

    fun start() { cm.registerDefaultNetworkCallback(callback) }
    fun stop() { try { cm.unregisterNetworkCallback(callback) } catch (_: Exception) {} }

    fun url(): String? = File(ctx.getExternalFilesDir(null), "ember.txt").takeIf { it.exists() }
        ?.readLines()?.firstOrNull { it.isNotBlank() }?.trim()

    fun pending(): Int = outbox.listFiles { x -> x.name.endsWith(".md") }?.size ?: 0

    private fun online(): Boolean {
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** 送信予約。戻り値はステータス表示用のメッセージ */
    fun enqueue(text: String): String {
        if (url() == null) return "送信先URLが未設定です（ember.txt）"
        val name = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.JAPAN).format(Date())
        File(outbox, "$name.md").writeText(text)
        if (online()) { flush(); return "送信中…" }
        return "未送信に追加（Wi-Fiにつながったら自動送信）"
    }

    /** 未送信を古い順に送る */
    fun flush() {
        if (sending) return
        val target = url() ?: return
        val files = outbox.listFiles { x -> x.name.endsWith(".md") }?.sortedBy { it.name } ?: return
        if (files.isEmpty()) return
        sending = true
        Thread {
            var ok = 0; var err: String? = null
            for (f in files) {
                try {
                    // Markdownの1つの改行も、そのまま改行として表示されるように
                    val body = f.readText().replace("\r\n", "\n").replace("\n", "  \n")
                    val conn = (URL(target).openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"; doOutput = true
                        connectTimeout = 10_000; readTimeout = 15_000
                        setRequestProperty("Content-Type", "text/markdown; charset=utf-8")
                    }
                    conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                    val code = conn.responseCode
                    conn.disconnect()
                    if (code in 200..299) { f.delete(); ok++ }
                    else { err = "送信エラー $code"; if (code in 400..499 && code != 408 && code != 429) f.renameTo(File(f.path + ".failed")) ; break }
                } catch (e: Exception) {
                    err = "送信できませんでした（${e.javaClass.simpleName}）"; break
                }
            }
            sending = false
            onChange(err ?: "Emberに送信しました（${ok}件）")
        }.start()
    }
}
