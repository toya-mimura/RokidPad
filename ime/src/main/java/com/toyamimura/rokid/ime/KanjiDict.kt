package com.toyamimura.rokid.ime

import android.content.Context
import java.io.File

/**
 * SKK辞書（assets/skk.txt: 読み \t 候補1 \t 候補2 ...）を使ったかな漢字変換。
 * ユーザーが選んだ候補は userdict.txt に記録し、次回から先頭に出す。
 */
class KanjiDict(private val ctx: Context) {
    @Volatile var ready = false
        private set
    private val map = HashMap<String, String>(200_000)        // 読み → タブ区切り候補（遅延分割）
    private val user = HashMap<String, MutableList<String>>()  // 学習した候補
    private val userFile = File(ctx.filesDir, "userdict.txt")

    fun loadAsync(onDone: () -> Unit) {
        Thread {
            ctx.assets.open("skk.txt").bufferedReader().useLines { lines ->
                lines.forEach { l ->
                    val t = l.indexOf('\t')
                    if (t > 0) map[l.substring(0, t)] = l.substring(t + 1)
                }
            }
            if (userFile.exists()) userFile.readLines().forEach { l ->
                val p = l.split('\t')
                if (p.size == 2) user.getOrPut(p[0]) { mutableListOf() }.add(p[1])
            }
            ready = true
            onDone()
        }.start()
    }

    fun lookup(key: String): List<String> {
        val u = user[key] ?: emptyList()
        val d = map[key]?.split('\t') ?: emptyList()
        return if (u.isEmpty()) d else (u + d).distinct()
    }

    fun learn(reading: String, cand: String) {
        val list = user.getOrPut(reading) { mutableListOf() }
        list.remove(cand); list.add(0, cand)
        while (list.size > 8) list.removeAt(list.size - 1)
        userFile.writeText(user.entries.joinToString("") { (k, v) -> v.joinToString("") { "$k\t$it\n" } })
    }
}
