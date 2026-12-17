package com.toyamimura.rokidpad

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 文書の保存先。すべての文書は files/history/<日時>.txt に1ファイルずつ置く。
 * 今書いている文書の名前は SharedPreferences に覚えておく。
 */
class DocStore(ctx: Context) {
    val dir = File(ctx.filesDir, "history").apply { mkdirs() }
    private val prefs = ctx.getSharedPreferences("pad", Context.MODE_PRIVATE)
    private val legacyDraft = File(ctx.filesDir, "draft.txt")

    var current: String = prefs.getString("current", null) ?: newName()
        private set(v) { field = v; prefs.edit().putString("current", v).apply() }

    /** 起動時に読む本文（以前の draft.txt があれば引き継ぐ） */
    fun loadCurrent(): String {
        if (legacyDraft.exists()) {
            val t = legacyDraft.readText()
            if (t.isNotBlank()) File(dir, current).writeText(t)
            legacyDraft.delete()
        }
        current = current   // prefs に書き込む
        return File(dir, current).takeIf { it.exists() }?.readText() ?: ""
    }

    /** 保存。空の文書はファイルを残さない */
    fun save(text: String) {
        val f = File(dir, current)
        if (text.isBlank()) f.delete() else f.writeText(text)
    }

    fun startNew() { current = newName() }

    fun open(name: String): String { current = name; return File(dir, name).readText() }

    fun delete(name: String) { File(dir, name).delete(); if (name == current) current = newName() }

    /** 新しい順 */
    fun list(): List<File> = dir.listFiles { f -> f.name.endsWith(".txt") }?.sortedByDescending { it.lastModified() } ?: emptyList()

    private fun newName() = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.JAPAN).format(Date()) + ".txt"
}
