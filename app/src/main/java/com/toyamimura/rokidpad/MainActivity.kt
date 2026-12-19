package com.toyamimura.rokidpad

import android.app.Activity
import com.toyamimura.rokid.ime.Converter
import com.toyamimura.rokid.ime.KanjiDict
import com.toyamimura.rokid.ime.Romaji
import com.toyamimura.rokid.ime.Seg
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.UnderlineSpan
import android.view.Gravity
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * RokidPad: 外付けBTキーボード（Peaky 8-bit等）で打つミニエディタ。
 * 外付けキーボード: 文字入力 / 矢印 / Menuキーでメニュー / かな入力
 * タッチパッド: 左右スワイプ=スクロール、ダブルタップ2回=終了
 */
class MainActivity : Activity() {
    enum class Mode(val label: String) { EN("英"), HIRA("かな"), KATA("カナ") }

    private val buf = StringBuilder()
    private var cursor = 0
    private var mode = Mode.EN
    private val pre = StringBuilder()   // 未確定のかな（下線表示）
    private var romaji = ""              // 未確定のローマ字
    private var sizeIdx = 1
    private val sizes = floatArrayOf(16f, 20f, 26f)
    private var dirtyCount = 0
    private var flash = ""
    private var lastBack = 0L

    private var menuOpen = false
    private var menuSel = 0
    private data class Item(val label: () -> String, val action: () -> Unit)
    private lateinit var menuItems: List<Item>

    private lateinit var status: TextView
    private lateinit var body: TextView
    private lateinit var scroll: ScrollView
    private lateinit var menuView: TextView
    private lateinit var candView: TextView

    // かな漢字変換
    private val dict by lazy { KanjiDict(this) }
    private val converter by lazy { Converter(dict) }
    private var segs: MutableList<Seg>? = null   // null = 変換中でない
    private var focus = 0
    private var convSource = ""                    // 変換前のひらがな
    private val draft by lazy { File(filesDir, "draft.txt") }
    private val historyDir by lazy { File(filesDir, "history").apply { mkdirs() } }
    private val green = Color.rgb(0, 255, 0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        status = TextView(this).apply {
            setTextColor(green); textSize = 13f; typeface = Typeface.MONOSPACE
            setPadding(16, 8, 16, 8)
        }
        body = TextView(this).apply {
            setTextColor(green); typeface = Typeface.MONOSPACE
            setPadding(16, 8, 16, 120); setLineSpacing(0f, 1.15f)
        }
        scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            defaultFocusHighlightEnabled = false
            addView(body)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            addView(status)
            addView(View(this@MainActivity).apply { setBackgroundColor(Color.rgb(0, 120, 0)) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 2))
            addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        menuView = TextView(this).apply {
            setTextColor(green); setBackgroundColor(Color.BLACK); typeface = Typeface.MONOSPACE
            textSize = 20f; setPadding(28, 20, 28, 20); visibility = View.GONE
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.BLACK); setStroke(3, green); cornerRadius = 12f
            }
        }
        candView = TextView(this).apply {
            setTextColor(green); typeface = Typeface.MONOSPACE; textSize = 18f
            setPadding(20, 12, 20, 12); visibility = View.GONE
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.BLACK); setStroke(2, green); cornerRadius = 8f
            }
        }
        val root = FrameLayout(this).apply {
            addView(column)
            addView(candView, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
                setMargins(8, 0, 8, 8)
            })
            addView(menuView, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        }
        setContentView(root)

        menuItems = listOf(
            Item({ "入力モード: ${mode.label}" }) { cycleMode() },
            Item({ "文字を大きく" }) { if (sizeIdx < sizes.size - 1) sizeIdx++ },
            Item({ "文字を小さく" }) { if (sizeIdx > 0) sizeIdx-- },
            Item({ "保存" }) { save(); flash = "保存しました" },
            Item({ "新しい文書" }) { newDocument() },
            Item({ "文書一覧（履歴）" }) { openDocs() },
            Item({ "Emberに送信" }) {
                commitPre(); save()
                flash = if (buf.isBlank()) "送る文章がありません" else ember.enqueue(buf.toString())
                if (ember.pending() > 0) ensureOnline()
            },
            Item({ "未送信を送る（${ember.pending()}件）" }) {
                if (ember.pending() == 0) flash = "未送信はありません"
                else {
                    flash = "未送信を送ります…"
                    // Wi-Fiがオフならオンにする（つながった時点で自動送信される）
                    if (WifiControl.isEnabled(this)) ember.flush() else ensureOnline()
                }
            },
            Item({ "キーボードをつなぐ" }) {
                commitPre(); save()
                startActivity(android.content.Intent(this, PairActivity::class.java))
            },
            Item({ "閉じる" }) { },
        )

        buf.append(docs.loadCurrent()); cursor = buf.length
        flash = "辞書を読み込み中…"
        dict.loadAsync { runOnUiThread { flash = "辞書OK"; render() } }
        ember.start()
        render()
    }

    private val docs by lazy { DocStore(this) }
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var wifiByUs = false   // 送信のために自分でWi-Fiをオンにしたか

    private val ember by lazy {
        EmberSender(this) { m ->
            runOnUiThread {
                flash = m
                // 送信が終わったら、自分でオンにしたWi-Fiはオフに戻す
                if (wifiByUs) { wifiByUs = false; handler.removeCallbacksAndMessages(null); WifiControl.set(this, false) }
                render()
            }
        }
    }

    /** オフラインなら補助アプリにWi-Fiをオンにしてもらう（つながると自動で送信される） */
    private fun ensureOnline() {
        if (WifiControl.isEnabled(this)) return
        if (!WifiControl.set(this, true)) { flash = "Wi-Fi補助アプリが入っていません"; return }
        wifiByUs = true
        flash = "Wi-Fiをオンにしています…"
        handler.postDelayed({
            if (wifiByUs) {
                wifiByUs = false; WifiControl.set(this, false)
                flash = "Wi-Fiにつながりませんでした（未送信は残っています）"; render()
            }
        }, 45_000)
    }

    override fun onDestroy() { super.onDestroy(); ember.stop() }

    override fun onPause() { super.onPause(); commitPre(); save() }

    private fun save() { docs.save(buf.toString()); dirtyCount = 0 }

    private fun newDocument() {
        commitPre(); save()
        docs.startNew()
        buf.clear(); cursor = 0; flash = "新しい文書（前の文書は一覧に残っています）"
    }

    // ---------- 文書一覧 ----------
    private var docsOpen = false
    private var docsSel = 0
    private var docsFiles: List<File> = emptyList()
    private var deleteArmed: String? = null

    private fun openDocs() {
        commitPre(); save()
        docsFiles = docs.list(); docsSel = 0; deleteArmed = null; docsOpen = true
    }

    private fun docLabel(f: File): String {
        val date = SimpleDateFormat("MM/dd HH:mm", Locale.JAPAN).format(Date(f.lastModified()))
        val first = f.readText().lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: ""
        val mark = if (f.name == docs.current) "●" else " "
        return "$mark$date ${first.take(14)}"
    }

    private fun handleDocs(e: KeyEvent): Boolean {
        val n = docsFiles.size + 1   // 先頭は「＋新しい文書」
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> { docsSel = (docsSel + n - 1) % n; deleteArmed = null }
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_TAB -> { docsSel = (docsSel + 1) % n; deleteArmed = null }
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                docsOpen = false
                if (docsSel == 0) newDocument()
                else {
                    val f = docsFiles[docsSel - 1]
                    buf.clear(); buf.append(docs.open(f.name)); cursor = buf.length
                    flash = "開きました"
                }
            }
            KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_FORWARD_DEL -> {
                if (docsSel == 0) return true
                val f = docsFiles[docsSel - 1]
                if (deleteArmed == f.name) {
                    val wasCurrent = f.name == docs.current
                    docs.delete(f.name)
                    if (wasCurrent) { buf.clear(); cursor = 0 }
                    docsFiles = docs.list(); docsSel = minOf(docsSel, docsFiles.size); deleteArmed = null
                    flash = "削除しました"
                } else { deleteArmed = f.name; flash = "もう一度 Delete で削除" }
            }
            KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BACK -> docsOpen = false
            else -> {}
        }
        return true
    }

    private fun cycleMode() {
        commitPre()
        mode = Mode.values()[(mode.ordinal + 1) % Mode.values().size]
        flash = "入力: ${mode.label}"
    }

    // ---------- キー入力の振り分け ----------
    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val external = e.device?.isExternal == true
        if (external && e.action == KeyEvent.ACTION_MULTIPLE && e.keyCode == KeyEvent.KEYCODE_UNKNOWN) {
            e.characters?.forEach { typeChar(it) }; render(); return true
        }
        if (e.action != KeyEvent.ACTION_DOWN) {
            return if (external || isTouchpadKey(e.keyCode)) true else super.dispatchKeyEvent(e)
        }
        val handled = when {
            !external -> handleTouchpad(e)
            menuOpen -> handleMenu(e)
            docsOpen -> handleDocs(e)
            segs != null -> handleConvert(e)
            else -> handleKeyboard(e)
        }
        if (handled) { render(); return true }
        return super.dispatchKeyEvent(e)
    }

    private fun isTouchpadKey(k: Int) = k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_DPAD_UP ||
        k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_DPAD_LEFT ||
        k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_BACK

    // タッチパッド: タップ=なし、左右スワイプ=スクロール、上下=なし(AI)、ダブルタップ2回=終了
    private fun handleTouchpad(e: KeyEvent): Boolean {
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> scroll.smoothScrollBy(0, -body.lineHeight * 4)
            KeyEvent.KEYCODE_DPAD_RIGHT -> scroll.smoothScrollBy(0, body.lineHeight * 4)
            KeyEvent.KEYCODE_BACK -> {
                if (menuOpen || docsOpen) { menuOpen = false; docsOpen = false; return true }
                val now = System.currentTimeMillis()
                if (now - lastBack < 2000) { commitPre(); save(); finish() }
                else { lastBack = now; flash = "もう一度ダブルタップで終了" }
            }
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {}
            else -> return false
        }
        return true
    }

    // メニュー操作: ↑↓で選択、Enterで決定、Esc/Menuで閉じる
    private fun handleMenu(e: KeyEvent): Boolean {
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> menuSel = (menuSel + menuItems.size - 1) % menuItems.size
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_TAB -> menuSel = (menuSel + 1) % menuItems.size
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_SPACE -> {
                val item = menuItems[menuSel]
                // 入力モードと文字サイズはメニューを開いたまま連続で変えられる
                if (menuSel !in 0..2) menuOpen = false
                item.action()
            }
            KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BACK -> menuOpen = false
            else -> {}
        }
        return true
    }

    private fun isModeKey(e: KeyEvent) = when (e.keyCode) {
        KeyEvent.KEYCODE_KANA, KeyEvent.KEYCODE_EISU, KeyEvent.KEYCODE_HENKAN,
        KeyEvent.KEYCODE_MUHENKAN, KeyEvent.KEYCODE_ZENKAKU_HANKAKU,
        KeyEvent.KEYCODE_KATAKANA_HIRAGANA, KeyEvent.KEYCODE_LANGUAGE_SWITCH -> true
        KeyEvent.KEYCODE_SPACE -> e.isCtrlPressed
        KeyEvent.KEYCODE_GRAVE -> e.isAltPressed
        else -> false
    }

    // 外付けキーボード
    private fun handleKeyboard(e: KeyEvent): Boolean {
        if (e.keyCode == KeyEvent.KEYCODE_MENU) { commitPre(); menuOpen = true; menuSel = 0; return true }
        if (isModeKey(e)) { cycleMode(); return true }
        if (e.isCtrlPressed && e.keyCode == KeyEvent.KEYCODE_S) { commitPre(); save(); flash = "保存しました"; return true }
        if (e.isCtrlPressed && (e.keyCode == KeyEvent.KEYCODE_EQUALS || e.keyCode == KeyEvent.KEYCODE_PLUS || e.keyCode == KeyEvent.KEYCODE_DPAD_UP)) {
            if (sizeIdx < sizes.size - 1) sizeIdx++; return true }
        if (e.isCtrlPressed && (e.keyCode == KeyEvent.KEYCODE_MINUS || e.keyCode == KeyEvent.KEYCODE_DPAD_DOWN)) {
            if (sizeIdx > 0) sizeIdx--; return true }

        val composing = pre.isNotEmpty() || romaji.isNotEmpty()
        when (e.keyCode) {
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
                if (composing) commitPre() else insert("\n")
            KeyEvent.KEYCODE_ESCAPE -> if (composing) { pre.clear(); romaji = "" }
            KeyEvent.KEYCODE_DEL -> when {
                romaji.isNotEmpty() -> romaji = romaji.dropLast(1).let { if (it == "N") "" else it }
                pre.isNotEmpty() -> pre.deleteCharAt(pre.length - 1)
                cursor > 0 -> { buf.deleteCharAt(cursor - 1); cursor--; dirty() }
            }
            KeyEvent.KEYCODE_FORWARD_DEL -> { commitPre(); if (cursor < buf.length) { buf.deleteCharAt(cursor); dirty() } }
            KeyEvent.KEYCODE_DPAD_LEFT -> { commitPre(); if (cursor > 0) cursor-- }
            KeyEvent.KEYCODE_DPAD_RIGHT -> { commitPre(); if (cursor < buf.length) cursor++ }
            KeyEvent.KEYCODE_DPAD_UP -> { commitPre(); moveLine(-1) }
            KeyEvent.KEYCODE_DPAD_DOWN -> { commitPre(); moveLine(1) }
            KeyEvent.KEYCODE_MOVE_HOME -> { commitPre(); cursor = lineStart(cursor) }
            KeyEvent.KEYCODE_MOVE_END -> { commitPre(); cursor = lineEnd(cursor) }
            KeyEvent.KEYCODE_TAB -> { commitPre(); insert("  ") }
            else -> {
                if (e.isCtrlPressed || e.isAltPressed || e.isMetaPressed) {
                    flash = "key:" + KeyEvent.keyCodeToString(e.keyCode).removePrefix("KEYCODE_"); return true
                }
                val c = e.getUnicodeChar(e.metaState)
                if (c == 0 || (c and KeyCharacterMap.COMBINING_ACCENT) != 0) {
                    flash = "key:" + KeyEvent.keyCodeToString(e.keyCode).removePrefix("KEYCODE_"); return true
                }
                typeChar(c.toChar())
            }
        }
        return true
    }

    // 1文字の入力（モードに応じてかな変換）
    private fun typeChar(ch: Char) {
        if (mode == Mode.EN) { insert(ch.toString()); return }
        if (ch == ' ') {
            // 変換中ならスペースで確定（漢字変換は次のステップでここに入る）、そうでなければ全角スペース
            if (pre.isNotEmpty() || romaji.isNotEmpty()) {
                if (mode == Mode.HIRA) startConversion() else commitPre()
            } else insert("　")
            return
        }
        if (!(ch.isLetter() && ch.code < 128) && ch !in "-,.[]/?!~'") {
            commitPre(); insert(ch.toString()); return
        }
        val (kana, rest) = Romaji.feed(romaji, ch)
        romaji = rest
        pre.append(if (mode == Mode.KATA) Romaji.toKatakana(kana) else kana)
    }

    // ---------- かな漢字変換 ----------
    private fun flushRomaji() {
        if (romaji.isNotEmpty()) {
            val k = Romaji.flush(romaji)
            pre.append(if (mode == Mode.KATA) Romaji.toKatakana(k) else k); romaji = ""
        }
    }

    private fun startConversion() {
        flushRomaji()
        if (pre.isEmpty()) return
        if (!dict.ready) { flash = "辞書を読み込み中…"; return }
        convSource = pre.toString()
        segs = converter.segmentAll(convSource)
        focus = 0
    }

    private fun commitConversion() {
        val s = segs ?: return
        for (seg in s) if (seg.idx > 0) dict.learn(seg.reading, seg.text)
        insert(s.joinToString("") { it.text })
        pre.clear(); segs = null
    }

    private fun cancelConversion() { segs = null }   // pre（ひらがな）に戻る

    /** フォーカス中の文節の長さを変えて、それ以降を区切り直す */
    private fun resize(delta: Int) {
        val s = segs ?: return
        val start = s.take(focus).sumOf { it.reading.length }
        val len = s[focus].reading.length + delta
        if (len < 1 || start + len > convSource.length) return
        val r = convSource.substring(start, start + len)
        while (s.size > focus) s.removeAt(s.size - 1)
        s.add(Seg(r, converter.candidates(r)))
        converter.segmentAll(convSource, start + len, s)
    }

    private fun handleConvert(e: KeyEvent): Boolean {
        val s = segs ?: return false
        val seg = s[focus]
        when (e.keyCode) {
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_TAB ->
                seg.idx = (seg.idx + 1) % seg.cands.size
            KeyEvent.KEYCODE_DPAD_UP -> seg.idx = (seg.idx + seg.cands.size - 1) % seg.cands.size
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (e.isShiftPressed) resize(1) else if (focus < s.size - 1) focus++
            KeyEvent.KEYCODE_DPAD_LEFT -> if (e.isShiftPressed) resize(-1) else if (focus > 0) focus--
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> commitConversion()
            KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_DEL -> cancelConversion()
            in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> {
                val page = seg.idx / 9 * 9
                val i = page + (e.keyCode - KeyEvent.KEYCODE_1)
                if (i < seg.cands.size) { seg.idx = i; if (focus < s.size - 1) focus++ }
            }
            KeyEvent.KEYCODE_MENU -> { commitConversion(); menuOpen = true; menuSel = 0 }
            else -> {
                // それ以外のキー → 全部確定してから通常の処理へ
                commitConversion()
                return handleKeyboard(e)
            }
        }
        return true
    }

    private fun commitPre() {
        if (segs != null) commitConversion()
        if (romaji.isNotEmpty()) {
            val k = Romaji.flush(romaji)
            pre.append(if (mode == Mode.KATA) Romaji.toKatakana(k) else k); romaji = ""
        }
        if (pre.isNotEmpty()) { insert(pre.toString()); pre.clear() }
    }

    private fun insert(s: String) { buf.insert(cursor, s); cursor += s.length; dirty() }
    private fun dirty() { if (++dirtyCount >= 40) save() }

    private fun lineStart(i: Int) = buf.lastIndexOf("\n", i - 1) + 1
    private fun lineEnd(i: Int) = buf.indexOf("\n", i).let { if (it < 0) buf.length else it }
    private fun moveLine(dir: Int) {
        val ls = lineStart(cursor); val col = cursor - ls
        if (dir < 0) {
            if (ls == 0) return
            val pls = lineStart(ls - 1); cursor = minOf(pls + col, ls - 1)
        } else {
            val le = lineEnd(cursor); if (le >= buf.length) return
            val nls = le + 1; cursor = minOf(nls + col, lineEnd(nls))
        }
    }

    // ---------- 描画 ----------
    private fun render() {
        body.textSize = sizes[sizeIdx]
        val sb = SpannableStringBuilder()
        sb.append(buf, 0, cursor)
        val compStart = sb.length
        val cs = segs
        if (cs != null) {
            cs.forEachIndexed { i, seg ->
                val st = sb.length; sb.append(seg.text); val en = sb.length
                if (i == focus) {
                    sb.setSpan(BackgroundColorSpan(green), st, en, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(ForegroundColorSpan(Color.BLACK), st, en, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                } else sb.setSpan(UnderlineSpan(), st, en, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        } else {
            sb.append(pre)
            sb.append(romaji.replace('N', 'n'))
            if (sb.length > compStart) sb.setSpan(UnderlineSpan(), compStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val compEnd = sb.length
        sb.append('▌')
        sb.append(buf, cursor, buf.length)
        body.text = sb

        val time = SimpleDateFormat("HH:mm", Locale.JAPAN).format(Date())
        val unsent = ember.pending()
        status.text = "[${mode.label}] ${buf.length}字  $time" +
            (if (unsent > 0) "  未送信$unsent" else "") + if (flash.isNotEmpty()) "  $flash" else ""
        flash = ""

        if (menuOpen) {
            val m = SpannableStringBuilder("MENU\n\n")
            menuItems.forEachIndexed { i, item ->
                val start = m.length
                m.append(if (i == menuSel) "▶ " else "   ").append(item.label()).append('\n')
                if (i == menuSel) {
                    m.setSpan(BackgroundColorSpan(green), start, m.length - 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    m.setSpan(ForegroundColorSpan(Color.BLACK), start, m.length - 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            m.append("\n↑↓ 選択  Enter 決定  Esc 閉じる")
            menuView.text = m; menuView.visibility = View.VISIBLE
        } else if (docsOpen) {
            val m = SpannableStringBuilder("文書一覧  ●=いま開いている文書\n\n")
            val labels = listOf("＋ 新しい文書") + docsFiles.map { docLabel(it) }
            // 選択中の行が見えるように、前後だけ表示する
            val from = maxOf(0, minOf(docsSel - 4, labels.size - 9))
            for (i in from until minOf(labels.size, from + 9)) {
                val start = m.length
                m.append(if (i == docsSel) "▶" else " ").append(labels[i]).append('\n')
                if (i == docsSel) {
                    m.setSpan(BackgroundColorSpan(green), start, m.length - 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    m.setSpan(ForegroundColorSpan(Color.BLACK), start, m.length - 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            m.append("\n${docsSel + 1}/${labels.size}  Enter 開く  Del×2 削除\nEsc 閉じる")
            menuView.text = m; menuView.visibility = View.VISIBLE
        } else menuView.visibility = View.GONE

        // 変換候補の一覧（9個ずつ）
        if (cs != null) {
            val seg = cs[focus]
            val page = seg.idx / 9 * 9
            val c = SpannableStringBuilder()
            for (i in page until minOf(page + 9, seg.cands.size)) {
                val st = c.length
                c.append("${i - page + 1}").append(seg.cands[i])
                if (i == seg.idx) {
                    c.setSpan(BackgroundColorSpan(green), st, c.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    c.setSpan(ForegroundColorSpan(Color.BLACK), st, c.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                c.append("  ")
            }
            c.append("\n[${seg.idx + 1}/${seg.cands.size}]  ${seg.reading}")
            candView.text = c; candView.visibility = View.VISIBLE
        } else candView.visibility = View.GONE

        // カーソル行が見えるようにスクロール
        val caret = compEnd
        body.post {
            val layout = body.layout ?: return@post
            val line = layout.getLineForOffset(minOf(caret, body.text.length))
            val top = layout.getLineTop(line); val bottom = layout.getLineBottom(line)
            val viewTop = scroll.scrollY; val viewH = scroll.height
            if (top < viewTop) scroll.scrollTo(0, top)
            else if (bottom + body.paddingTop > viewTop + viewH) scroll.scrollTo(0, bottom + body.paddingTop - viewH + body.lineHeight)
        }
    }
}
