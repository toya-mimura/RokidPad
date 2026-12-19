package com.toyamimura.rokid.ime

/** 変換中の1文節 */
class Seg(val reading: String, val cands: List<String>, var idx: Int = 0) {
    val text get() = cands[idx]
}

/**
 * ひらがな列を文節に区切って候補を付ける（最長一致＋送り仮名対応のシンプル版）
 */
class Converter(private val dict: KanjiDict) {

    /** 全体を先頭から区切る */
    fun segmentAll(p: String, from: Int = 0, out: MutableList<Seg> = mutableListOf()): MutableList<Seg> {
        var s = from
        while (s < p.length) { val seg = best(p, s); out.add(seg); s += seg.reading.length }
        return out
    }

    /** 位置sから最長一致で1文節 */
    private fun best(p: String, s: Int): Seg {
        for (len in minOf(p.length - s, 12) downTo 2) {
            val c = candidates(p.substring(s, s + len))
            if (c.size > 2) return Seg(p.substring(s, s + len), c)
        }
        return Seg(p.substring(s, s + 1), candidates(p.substring(s, s + 1)))
    }

    /** 読みに対する候補（辞書＋送り仮名＋ひらがな・カタカナ） */
    fun candidates(r: String): List<String> {
        val hira = r
        val kata = Romaji.toKatakana(r)
        val nasi = dict.lookup(r)
        var ari = emptyList<String>()
        if (r.length >= 2) {
            val okuri = r.last()
            val cons = okuriCons(okuri)
            if (cons != null) ari = dict.lookup(r.dropLast(1) + cons).map { it + okuri }
        }
        val words = (nasi + ari)
        // 1文字の文節（助詞など）はひらがなを先頭に
        return if (r.length == 1) (listOf(hira) + words + kata).distinct()
        else (words + hira + kata).distinct()
    }

    private fun okuriCons(k: Char): Char? = when (k) {
        'あ' -> 'a'; 'い' -> 'i'; 'う' -> 'u'; 'え' -> 'e'; 'お' -> 'o'
        in "かきくけこ" -> 'k'; in "がぎぐげご" -> 'g'; in "さしすせそ" -> 's'; in "ざじずぜぞ" -> 'z'
        in "たちつてと" -> 't'; 'っ' -> 't'; in "だぢづでど" -> 'd'; in "なにぬねの" -> 'n'
        in "はひふへほ" -> 'h'; in "ばびぶべぼ" -> 'b'; in "ぱぴぷぺぽ" -> 'p'; in "まみむめも" -> 'm'
        in "やゆよ" -> 'y'; in "らりるれろ" -> 'r'; 'わ' -> 'w'; 'ん' -> 'n'
        else -> null
    }
}
