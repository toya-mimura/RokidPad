package com.toyamimura.rokid.ime

/** ローマ字 → ひらがな変換（シンプルな逐次変換） */
object Romaji {
    private val table = HashMap<String, String>()

    init {
        val base = """
a あ i い u う e え o お
ka か ki き ku く ke け ko こ  ga が gi ぎ gu ぐ ge げ go ご
sa さ si し shi し su す se せ so そ  za ざ zi じ ji じ zu ず ze ぜ zo ぞ
ta た ti ち chi ち tu つ tsu つ te て to と  da だ di ぢ du づ de で do ど
na な ni に nu ぬ ne ね no の  ha は hi ひ hu ふ fu ふ he へ ho ほ
ba ば bi び bu ぶ be べ bo ぼ  pa ぱ pi ぴ pu ぷ pe ぺ po ぽ
ma ま mi み mu む me め mo も  ya や yu ゆ yo よ
ra ら ri り ru る re れ ro ろ  wa わ wo を n' ん
kya きゃ kyu きゅ kyo きょ  gya ぎゃ gyu ぎゅ gyo ぎょ
sya しゃ syu しゅ syo しょ sha しゃ shu しゅ sho しょ she しぇ
ja じゃ ju じゅ jo じょ je じぇ zya じゃ zyu じゅ zyo じょ jya じゃ jyu じゅ jyo じょ
tya ちゃ tyu ちゅ tyo ちょ cha ちゃ chu ちゅ cho ちょ che ちぇ
dya ぢゃ dyu ぢゅ dyo ぢょ  nya にゃ nyu にゅ nyo にょ
hya ひゃ hyu ひゅ hyo ひょ  bya びゃ byu びゅ byo びょ  pya ぴゃ pyu ぴゅ pyo ぴょ
mya みゃ myu みゅ myo みょ  rya りゃ ryu りゅ ryo りょ
fa ふぁ fi ふぃ fe ふぇ fo ふぉ  va ゔぁ vi ゔぃ vu ゔ ve ゔぇ vo ゔぉ
thi てぃ dhi でぃ thu てゅ dhu でゅ twu とぅ dwu どぅ wi うぃ we うぇ
xa ぁ xi ぃ xu ぅ xe ぇ xo ぉ la ぁ li ぃ lu ぅ le ぇ lo ぉ
xya ゃ xyu ゅ xyo ょ lya ゃ lyu ゅ lyo ょ xtu っ ltu っ xtsu っ xwa ゎ
- ー , 、 . 。 [ 「 ] 」 / ・ ? ？ ! ！ ~ 〜
"""
        val tok = base.trim().split(Regex("\\s+"))
        var i = 0
        while (i + 1 < tok.size) { table[tok[i]] = tok[i + 1]; i += 2 }
    }

    private val prefixes: Set<String> by lazy {
        val s = HashSet<String>()
        for (k in table.keys) for (j in 1..k.length) s.add(k.substring(0, j))
        s
    }

    /**
     * pending（未確定ローマ字）に1文字足して、確定したかなと残りのローマ字を返す。
     */
    fun feed(pending: String, c: Char): Pair<String, String> {
        var r = pending + c.lowercaseChar()
        val out = StringBuilder()
        while (r.isNotEmpty()) {
            // "N" = "nn" ですでに ん を出した後の n（次が母音なら な行として使う）
            if (r[0] == 'N') {
                if (r.length == 1) break
                r = if (r[1] in "aiueoy") "n" + r.substring(1) else r.substring(1); continue
            }
            if (r.length >= 2 && r[0] == 'n' && r[1] == 'n') {
                out.append('\u3093'); r = "N" + r.substring(2); continue
            }
            val hit = table[r]
            if (hit != null && !(r == "n" )) {
                // "n" 単体は次の文字を待つ（な行・にゃ等の可能性）
                out.append(hit); r = ""; break
            }
            if (r.length >= 2 && r[0] == r[1] && r[0] !in "aiueon-,.") {
                out.append('っ'); r = r.substring(1); continue
            }
            if (r.length >= 2 && r[0] == 'n' && r[1] !in "aiueoyn'") {
                out.append('ん'); r = r.substring(1); continue
            }
            if (r in prefixes) break
            // どの候補にもならない → 先頭1文字をそのまま出す
            out.append(r[0]); r = r.substring(1)
        }
        return out.toString() to r
    }

    /** 未確定ローマ字を締める（末尾の n → ん など） */
    fun flush(pending: String): String = when {
        pending.isEmpty() || pending == "N" -> ""
        pending == "n" -> "ん"
        else -> table[pending] ?: pending
    }

    fun toKatakana(s: String): String = buildString {
        for (ch in s) append(if (ch in 'ぁ'..'ゖ') (ch + 0x60) else ch)
    }
}
