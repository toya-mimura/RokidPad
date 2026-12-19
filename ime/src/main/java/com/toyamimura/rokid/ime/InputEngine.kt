package com.toyamimura.rokid.ime

import android.graphics.Color
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.UnderlineSpan
import android.view.KeyCharacterMap
import android.view.KeyEvent

/**
 * 外付けキーボード用の入力欄エンジン（ローマ字かな入力＋かな漢字変換）。
 * チャットの入力欄など、短い文章を打って送る場所で使う。
 *  Enter        … 未確定があれば確定、なければ SUBMIT（送信）
 *  Shift+Enter  … 改行
 *  Esc          … 未確定があれば取り消し、なければ CANCEL
 *  ↑↓ / Menu など扱わないキー … IGNORED（呼び出し側で使う）
 */
class InputEngine(private val dict: KanjiDict, private val green: Int = Color.rgb(0, 255, 0)) {
    enum class Mode(val label: String) { EN("英"), HIRA("かな"), KATA("カナ") }
    enum class Result { IGNORED, HANDLED, SUBMIT, CANCEL }

    var mode = Mode.HIRA
    val text = StringBuilder()
    var cursor = 0
        private set
    private val pre = StringBuilder()
    private var romaji = ""
    private val converter = Converter(dict)
    private var segs: MutableList<Seg>? = null
    private var focus = 0
    private var convSource = ""
    var message = ""   // 呼び出し側に表示してほしい一言

    val isComposing get() = pre.isNotEmpty() || romaji.isNotEmpty() || segs != null
    val isEmpty get() = text.isEmpty() && !isComposing

    fun clear() { text.clear(); cursor = 0; pre.clear(); romaji = ""; segs = null }

    /** 本文を差し替える（送れなかった文章を戻すときなど） */
    fun setText(s: String) { clear(); text.append(s); cursor = text.length }

    /** 未確定を確定して、本文を取り出して空にする */
    fun take(): String { commitAll(); val s = text.toString(); clear(); return s }

    fun cycleMode() {
        commitAll()
        mode = Mode.values()[(mode.ordinal + 1) % Mode.values().size]
        message = "入力: ${mode.label}"
    }

    private fun isModeKey(e: KeyEvent) = when (e.keyCode) {
        KeyEvent.KEYCODE_KANA, KeyEvent.KEYCODE_EISU, KeyEvent.KEYCODE_HENKAN,
        KeyEvent.KEYCODE_MUHENKAN, KeyEvent.KEYCODE_ZENKAKU_HANKAKU,
        KeyEvent.KEYCODE_KATAKANA_HIRAGANA, KeyEvent.KEYCODE_LANGUAGE_SWITCH -> true
        KeyEvent.KEYCODE_SPACE -> e.isCtrlPressed
        KeyEvent.KEYCODE_GRAVE -> e.isAltPressed
        else -> false
    }

    /** ACTION_DOWN のキーを渡す */
    fun onKey(e: KeyEvent): Result {
        if (isModeKey(e)) { cycleMode(); return Result.HANDLED }
        if (segs != null) return onConvertKey(e)
        val composing = pre.isNotEmpty() || romaji.isNotEmpty()
        when (e.keyCode) {
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> return when {
                composing -> { commitPre(); Result.HANDLED }
                e.isShiftPressed -> { insert("\n"); Result.HANDLED }
                else -> Result.SUBMIT
            }
            KeyEvent.KEYCODE_ESCAPE -> return if (composing) { pre.clear(); romaji = ""; Result.HANDLED } else Result.CANCEL
            KeyEvent.KEYCODE_DEL -> {
                when {
                    romaji.isNotEmpty() -> romaji = romaji.dropLast(1).let { if (it == "N") "" else it }
                    pre.isNotEmpty() -> pre.deleteCharAt(pre.length - 1)
                    cursor > 0 -> { text.deleteCharAt(cursor - 1); cursor-- }
                    else -> return Result.IGNORED
                }
                return Result.HANDLED
            }
            KeyEvent.KEYCODE_FORWARD_DEL -> { commitPre(); if (cursor < text.length) text.deleteCharAt(cursor); return Result.HANDLED }
            KeyEvent.KEYCODE_DPAD_LEFT -> { if (isEmpty) return Result.IGNORED; commitPre(); if (cursor > 0) cursor--; return Result.HANDLED }
            KeyEvent.KEYCODE_DPAD_RIGHT -> { if (isEmpty) return Result.IGNORED; commitPre(); if (cursor < text.length) cursor++; return Result.HANDLED }
            KeyEvent.KEYCODE_MOVE_HOME -> { if (isEmpty) return Result.IGNORED; commitPre(); cursor = 0; return Result.HANDLED }
            KeyEvent.KEYCODE_MOVE_END -> { if (isEmpty) return Result.IGNORED; commitPre(); cursor = text.length; return Result.HANDLED }
            KeyEvent.KEYCODE_TAB -> { commitPre(); insert("  "); return Result.HANDLED }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MENU,
            KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN -> return Result.IGNORED
        }
        if (e.isCtrlPressed || e.isAltPressed || e.isMetaPressed) return Result.IGNORED
        val c = e.getUnicodeChar(e.metaState)
        if (c == 0 || (c and KeyCharacterMap.COMBINING_ACCENT) != 0) return Result.IGNORED
        typeChar(c.toChar())
        return Result.HANDLED
    }

    fun typeChar(ch: Char) {
        if (mode == Mode.EN) { insert(ch.toString()); return }
        if (ch == ' ') {
            if (pre.isNotEmpty() || romaji.isNotEmpty()) { if (mode == Mode.HIRA) startConversion() else commitPre() }
            else insert("\u3000")
            return
        }
        if (!(ch.isLetter() && ch.code < 128) && ch !in "-,.[]/?!~'") { commitPre(); insert(ch.toString()); return }
        val (kana, rest) = Romaji.feed(romaji, ch)
        romaji = rest
        pre.append(if (mode == Mode.KATA) Romaji.toKatakana(kana) else kana)
    }

    // ---------- 変換 ----------
    private fun flushRomaji() {
        if (romaji.isNotEmpty()) {
            val k = Romaji.flush(romaji)
            pre.append(if (mode == Mode.KATA) Romaji.toKatakana(k) else k); romaji = ""
        }
    }

    private fun startConversion() {
        flushRomaji()
        if (pre.isEmpty()) return
        if (!dict.ready) { message = "辞書を読み込み中…"; return }
        convSource = pre.toString(); segs = converter.segmentAll(convSource); focus = 0
    }

    private fun commitConversion() {
        val s = segs ?: return
        for (seg in s) if (seg.idx > 0) dict.learn(seg.reading, seg.text)
        insert(s.joinToString("") { it.text }); pre.clear(); segs = null
    }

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

    private fun onConvertKey(e: KeyEvent): Result {
        val s = segs ?: return Result.IGNORED
        val seg = s[focus]
        when (e.keyCode) {
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_TAB -> seg.idx = (seg.idx + 1) % seg.cands.size
            KeyEvent.KEYCODE_DPAD_UP -> seg.idx = (seg.idx + seg.cands.size - 1) % seg.cands.size
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (e.isShiftPressed) resize(1) else if (focus < s.size - 1) focus++
            KeyEvent.KEYCODE_DPAD_LEFT -> if (e.isShiftPressed) resize(-1) else if (focus > 0) focus--
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> commitConversion()
            KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_DEL -> segs = null
            in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> {
                val i = seg.idx / 9 * 9 + (e.keyCode - KeyEvent.KEYCODE_1)
                if (i < seg.cands.size) { seg.idx = i; if (focus < s.size - 1) focus++ }
            }
            else -> { commitConversion(); return onKey(e) }
        }
        return Result.HANDLED
    }

    private fun commitPre() {
        if (segs != null) commitConversion()
        flushRomaji()
        if (pre.isNotEmpty()) { insert(pre.toString()); pre.clear() }
    }

    private fun commitAll() = commitPre()

    private fun insert(s: String) { text.insert(cursor, s); cursor += s.length }

    // ---------- 描画 ----------
    /** 入力欄の表示（カーソル・下線・変換中の反転つき） */
    fun render(): SpannableStringBuilder {
        val sb = SpannableStringBuilder()
        sb.append(text, 0, cursor)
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
            sb.append(pre).append(romaji.replace('N', 'n'))
            if (sb.length > compStart) sb.setSpan(UnderlineSpan(), compStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        sb.append('▌')
        sb.append(text, cursor, text.length)
        return sb
    }

    /** 変換候補の一覧（変換中でなければ null） */
    fun candidates(): SpannableStringBuilder? {
        val cs = segs ?: return null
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
        return c
    }
}
