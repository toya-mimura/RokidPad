package com.toyamimura.rokidember

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.Network
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.toyamimura.rokid.ime.InputEngine
import com.toyamimura.rokid.ime.KanjiDict
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

/**
 * RokidEmber: Emberのルームをグラスで読み書きする。
 * ルーム一覧 → Enterで開く → メッセージを読む・下の入力欄から投稿（かな漢字変換つき）
 */
class MainActivity : Activity() {
    private val green = Color.rgb(0, 255, 0)
    private val dim = Color.rgb(0, 150, 0)
    private val api by lazy { EmberApi(this) }
    private val dict by lazy { KanjiDict(this) }
    private val input by lazy { InputEngine(dict, green) }
    private val io = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("ember", MODE_PRIVATE) }

    private lateinit var status: TextView
    private lateinit var body: TextView
    private lateinit var scroll: ScrollView
    private lateinit var inputView: TextView
    private lateinit var inputBar: View
    private lateinit var candView: TextView

    private var room: Room? = null              // null = ルーム一覧
    private var sel = 0
    private val newest = HashMap<String, String>() // ルームID → 最新メッセージID（一覧の●用）
    private val msgs = ArrayList<Msg>()
    private var flash = ""
    private var online = false
    private var wifiByUs = false
    private var lastBack = 0L
    private var sending = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        status = text(13f)
        body = text(17f).apply { setPadding(16, 8, 16, 24); setLineSpacing(0f, 1.1f) }
        scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; defaultFocusHighlightEnabled = false; addView(body) }
        inputView = text(17f).apply { setPadding(16, 8, 16, 10) }
        candView = text(17f).apply {
            setPadding(16, 10, 16, 10); visibility = View.GONE
            background = android.graphics.drawable.GradientDrawable().apply { setColor(Color.BLACK); setStroke(2, green); cornerRadius = 8f }
        }
        val line = { View(this).apply { setBackgroundColor(Color.rgb(0, 120, 0)) } }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK)
            addView(status)
            addView(line(), LinearLayout.LayoutParams(-1, 2))
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        inputBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(line(), LinearLayout.LayoutParams(-1, 2))
            addView(inputView)
        }
        col.addView(inputBar)
        setContentView(FrameLayout(this).apply {
            addView(col)
            addView(candView, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(6, 0, 6, 6) })
        })

        api.load()
        dict.loadAsync { ui.post { render() } }
        (getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager).registerDefaultNetworkCallback(netCallback)
        render()
    }

    private fun text(size: Float) = TextView(this).apply { setTextColor(green); typeface = Typeface.MONOSPACE; textSize = size }

    private val netCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { ui.post { online = true; flash = "オンライン"; refresh() } }
        override fun onLost(network: Network) { ui.post { online = false; flash = "オフライン"; render() } }
    }

    override fun onResume() {
        super.onResume()
        // 開いている間はWi-Fiが要る。オフなら補助アプリにオンにしてもらう
        if (!WifiControl.isEnabled(this)) {
            wifiByUs = WifiControl.set(this, true)
            flash = if (wifiByUs) "Wi-Fiをオンにしています…" else "Wi-Fi補助アプリが入っていません"
        }
        ui.post(poller)
        render()
    }

    override fun onPause() {
        super.onPause()
        ui.removeCallbacks(poller)
        if (wifiByUs) { wifiByUs = false; WifiControl.set(this, false) }
    }

    override fun onDestroy() {
        super.onDestroy()
        try { (getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager).unregisterNetworkCallback(netCallback) } catch (_: Exception) {}
        io.shutdownNow()
    }

    /** 15秒ごとに新着確認（ルームを開いているときだけ） */
    private val poller = object : Runnable {
        override fun run() {
            if (room != null && online) pollRoom()
            ui.postDelayed(this, 15_000)
        }
    }

    // ---------- 通信 ----------
    private fun refresh() { if (room == null) refreshList() else loadRoom() }

    /** 一覧：各ルームの最新IDを取って、未読（●）を判定する */
    private fun refreshList() {
        if (api.error != null) { render(); return }
        val rooms = api.rooms
        io.execute {
            for (r in rooms) {
                try { api.fetch(r).lastOrNull()?.let { m -> ui.post { newest[r.id] = m.id; render() } } }
                catch (e: Exception) { ui.post { flash = "読み込めません（${e.message}）"; render() } }
            }
        }
    }

    private fun loadRoom() {
        val r = room ?: return
        flash = "読み込み中…"; render()
        io.execute {
            try {
                val list = api.fetch(r)
                ui.post { if (room == r) { msgs.clear(); msgs.addAll(list); markSeen(r); flash = ""; render(); scrollToBottom() } }
            } catch (e: Exception) { ui.post { flash = "読み込めません（${e.message}）"; render() } }
        }
    }

    private fun pollRoom() {
        val r = room ?: return
        val after = msgs.lastOrNull()?.id ?: return loadRoom()
        io.execute {
            try {
                val list = api.fetch(r, after)
                if (list.isNotEmpty()) ui.post {
                    if (room == r) {
                        val atBottom = isNearBottom()
                        msgs.addAll(list.filter { n -> msgs.none { it.id == n.id } }); markSeen(r)
                        flash = "新着 ${list.size}件"; render(); if (atBottom) scrollToBottom()
                    }
                }
            } catch (_: Exception) {}
        }
    }

    private fun send() {
        val r = room ?: return
        if (sending) return
        val text = input.take().trim()
        if (text.isEmpty()) return
        sending = true; flash = "送信中…"; render()
        io.execute {
            try {
                api.post(r, text)
                ui.post { sending = false; flash = "送信しました"; pollRoom(); render() }
            } catch (e: Exception) {
                ui.post {
                    sending = false
                    // 送れなかった文章は入力欄に戻す
                    if (input.isEmpty) input.setText(text)
                    flash = "送れませんでした（${e.message}）"; render()
                }
            }
        }
    }

    private fun markSeen(r: Room) {
        msgs.lastOrNull()?.let { newest[r.id] = it.id; prefs.edit().putString("seen_${r.id}", it.id).apply() }
    }

    private fun unread(r: Room): Boolean {
        val n = newest[r.id] ?: return false
        val seen = prefs.getString("seen_${r.id}", null) ?: return true
        return n > seen
    }

    // ---------- キー入力 ----------
    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val external = e.device?.isExternal == true
        if (e.action != KeyEvent.ACTION_DOWN) return if (external || isPadKey(e.keyCode)) true else super.dispatchKeyEvent(e)
        val handled = if (!external) onTouchpad(e) else if (room == null) onListKey(e) else onRoomKey(e)
        if (handled) { render(); return true }
        return super.dispatchKeyEvent(e)
    }

    private fun isPadKey(k: Int) = k in listOf(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BACK)

    /** タッチパッド：左右スワイプ＝スクロール（一覧では選択）、ダブルタップ＝戻る（一覧では2回で終了） */
    private fun onTouchpad(e: KeyEvent): Boolean {
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (room == null) move(-1) else scrollBy(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (room == null) move(1) else scrollBy(1)
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> if (room == null) openRoom()
            KeyEvent.KEYCODE_BACK -> {
                if (room != null) { closeRoom(); return true }
                val now = System.currentTimeMillis()
                if (now - lastBack < 2000) finish() else { lastBack = now; flash = "もう一度ダブルタップで終了" }
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {}
            else -> return false
        }
        return true
    }

    private fun onListKey(e: KeyEvent): Boolean {
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> move(-1)
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_TAB -> move(1)
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_DPAD_RIGHT -> openRoom()
            KeyEvent.KEYCODE_R, KeyEvent.KEYCODE_F5 -> { api.load(); flash = "更新"; refreshList() }
            else -> return false
        }
        return true
    }

    private fun onRoomKey(e: KeyEvent): Boolean {
        when (input.onKey(e)) {
            InputEngine.Result.SUBMIT -> send()
            InputEngine.Result.CANCEL -> closeRoom()
            InputEngine.Result.HANDLED -> {}
            InputEngine.Result.IGNORED -> when (e.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_PAGE_UP -> scrollBy(-1)
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> scrollBy(1)
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MENU -> closeRoom()
                KeyEvent.KEYCODE_F5 -> loadRoom()
                else -> return false
            }
        }
        if (input.message.isNotEmpty()) { flash = input.message; input.message = "" }
        return true
    }

    private fun move(d: Int) { val n = api.rooms.size; if (n > 0) sel = (sel + d + n) % n }

    private fun openRoom() {
        val r = api.rooms.getOrNull(sel) ?: return
        room = r; msgs.clear(); input.clear(); loadRoom()
    }

    private fun closeRoom() { room = null; msgs.clear(); input.clear(); refreshList() }

    private fun scrollBy(d: Int) = scroll.smoothScrollBy(0, d * scroll.height * 2 / 3)
    private fun isNearBottom() = scroll.scrollY + scroll.height >= body.height - body.lineHeight * 3
    private fun scrollToBottom() = scroll.post { scroll.scrollTo(0, body.height) }

    // ---------- 描画 ----------
    private val zone = ZoneId.systemDefault()
    private val hm = DateTimeFormatter.ofPattern("HH:mm")
    private val mdhm = DateTimeFormatter.ofPattern("MM/dd HH:mm")

    private fun render() {
        val now = java.time.LocalTime.now().format(hm)
        val net = if (online) "" else "  [オフライン]"
        val r = room
        if (r == null) {
            status.text = "Ember  $now$net" + if (flash.isNotEmpty()) "  $flash" else ""
            inputBar.visibility = View.GONE; candView.visibility = View.GONE
            val sb = SpannableStringBuilder()
            if (api.error != null) sb.append(api.error).append("\n")
            api.rooms.forEachIndexed { i, rm ->
                val st = sb.length
                sb.append(if (i == sel) "▶" else " ").append(if (unread(rm)) "●" else " ").append(" #").append(rm.name).append('\n')
                if (i == sel) {
                    sb.setSpan(BackgroundColorSpan(green), st, sb.length - 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(ForegroundColorSpan(Color.BLACK), st, sb.length - 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            sb.append("\n↑↓ 選択  Enter 開く  R 更新\n● = 新着あり")
            body.text = sb
        } else {
            status.text = "#${r.name}  [${input.mode.label}]  $now$net" + if (flash.isNotEmpty()) "  $flash" else ""
            inputBar.visibility = View.VISIBLE
            val sb = SpannableStringBuilder()
            if (msgs.isEmpty()) sb.append("（メッセージはまだありません）\n")
            val today = LocalDate.now(zone)
            for (m in msgs) {
                val t = m.at.atZone(zone)
                val st = sb.length
                sb.append(m.author).append("  ").append(if (t.toLocalDate() == today) t.format(hm) else t.format(mdhm)).append('\n')
                sb.setSpan(ForegroundColorSpan(dim), st, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(RelativeSizeSpan(0.8f), st, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.append(m.text.trim()).append("\n\n")
            }
            body.text = sb
            inputView.text = SpannableStringBuilder("> ").append(input.render())
            val c = input.candidates()
            if (c != null) { candView.text = c; candView.visibility = View.VISIBLE } else candView.visibility = View.GONE
        }
        flash = ""
    }
}
