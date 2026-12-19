package com.toyamimura.rokidember

import android.content.Context
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

data class Room(val name: String, val id: String)
data class Msg(val id: String, val author: String, val at: Instant, val text: String)

/**
 * Emberのbot API。設定はグラスの /sdcard/Android/data/com.toyamimura.rokidember/files/ にある:
 *   ember.txt … botの投稿URL（https://…/rooms/<room>/<botkey>/messages）。サーバーとキーだけ使う
 *   rooms.txt … 「表示名<TAB>ルームID」を1行ずつ
 */
class EmberApi(ctx: Context) {
    private val dir = ctx.getExternalFilesDir(null)
    private var base = ""
    private var key = ""
    var rooms: List<Room> = emptyList()
        private set
    var error: String? = null
        private set

    fun load() {
        error = null
        val url = File(dir, "ember.txt").takeIf { it.exists() }?.readLines()?.firstOrNull { it.isNotBlank() }?.trim()
        val m = url?.let { Regex("^(https://[^/]+)/rooms/[^/]+/([^/]+)/").find(it) }
        if (m == null) { error = "ember.txt がありません"; return }
        base = m.groupValues[1]; key = m.groupValues[2]
        rooms = File(dir, "rooms.txt").takeIf { it.exists() }?.readLines()
            ?.mapNotNull { l -> l.split('\t').takeIf { it.size >= 2 && it[1].isNotBlank() }?.let { Room(it[0].trim(), it[1].trim()) } }
            ?: emptyList()
        if (rooms.isEmpty()) error = "rooms.txt がありません"
    }

    private fun endpoint(room: Room) = "$base/rooms/${room.id}/$key/messages"

    /** 新しい順の最大40件を古い順で返す。after を渡すとそれより新しいものだけ */
    fun fetch(room: Room, after: String? = null): List<Msg> {
        val u = endpoint(room) + if (after != null) "?after=$after" else ""
        val conn = (URL(u).openConnection() as HttpURLConnection).apply { connectTimeout = 10_000; readTimeout = 15_000 }
        try {
            if (conn.responseCode !in 200..299) throw RuntimeException("HTTP ${conn.responseCode}")
            val arr = JSONArray(conn.inputStream.bufferedReader().readText())
            return (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Msg(
                    id = o.getString("id"),
                    author = o.optJSONObject("creator")?.optString("name") ?: "?",
                    at = Instant.parse(o.getString("created_at")),
                    text = o.optJSONObject("body")?.optString("plain_text")?.ifBlank { null }
                        ?: o.optJSONObject("attachment")?.optString("filename")?.let { "📎 $it" } ?: "",
                )
            }
        } finally { conn.disconnect() }
    }

    /** 投稿（Markdown。1つの改行もそのまま改行に） */
    fun post(room: Room, text: String) {
        val conn = (URL(endpoint(room)).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 10_000; readTimeout = 15_000
            setRequestProperty("Content-Type", "text/markdown; charset=utf-8")
        }
        try {
            conn.outputStream.use { it.write(text.replace("\r\n", "\n").replace("\n", "  \n").toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) throw RuntimeException("HTTP ${conn.responseCode}")
        } finally { conn.disconnect() }
    }
}
