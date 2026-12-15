package com.toyamimura.rokidpad

import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.TextView

/**
 * キーボード等をペアリングするための自前画面。
 * ↑↓で選択、Enterでペアリング、Rで再検索、Esc（またはダブルタップ2回）で戻る。
 */
@SuppressLint("MissingPermission")
class PairActivity : Activity() {
    private val green = Color.rgb(0, 255, 0)
    private lateinit var view: TextView
    private val adapter: BluetoothAdapter? by lazy {
        (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    }
    private val found = LinkedHashMap<String, BluetoothDevice>()
    private var sel = 0
    private var msg = ""
    private var scanning = false
    private var lastBack = 0L

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val d: BluetoothDevice? = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    if (d != null && !d.name.isNullOrBlank()) found[d.address] = d
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> { scanning = false; msg = "検索終了（Rで再検索）" }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val d: BluetoothDevice? = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    msg = when (i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1)) {
                        BluetoothDevice.BOND_BONDING -> "ペアリング中… ${d?.name}（数字が出たら新しいキーボードで入力→Enter）"
                        BluetoothDevice.BOND_BONDED -> "✓ ペアリング完了: ${d?.name}"
                        else -> "ペアリングできませんでした: ${d?.name}"
                    }
                }
            }
            render()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        view = TextView(this).apply {
            setTextColor(green); setBackgroundColor(Color.BLACK); typeface = Typeface.MONOSPACE
            textSize = 17f; setPadding(20, 16, 20, 16)
        }
        setContentView(view)
        registerReceiver(receiver, IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        })
        scan()
    }

    override fun onDestroy() {
        super.onDestroy()
        try { adapter?.cancelDiscovery() } catch (_: Exception) {}
        unregisterReceiver(receiver)
    }

    private fun scan() {
        val a = adapter ?: run { msg = "Bluetoothが使えません"; render(); return }
        try {
            a.cancelDiscovery()
            found.clear()
            a.bondedDevices?.forEach { found[it.address] = it }
            scanning = a.startDiscovery()
            msg = if (scanning) "検索中…（キーボードをペアリングモードに）" else "検索を開始できませんでした"
        } catch (e: SecurityException) {
            msg = "Bluetoothの権限がありません"
        }
        render()
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.action != KeyEvent.ACTION_DOWN) return true
        val list = found.values.toList()
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> if (sel > 0) sel--
            KeyEvent.KEYCODE_DPAD_DOWN -> if (sel < list.size - 1) sel++
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (e.device?.isExternal != true) return true   // タッチパッドのタップは無視
                val d = list.getOrNull(sel) ?: return true
                if (d.bondState == BluetoothDevice.BOND_BONDED) msg = "${d.name} はペアリング済みです"
                else { adapter?.cancelDiscovery(); scanning = false; d.createBond(); msg = "ペアリング開始: ${d.name}" }
            }
            KeyEvent.KEYCODE_R, KeyEvent.KEYCODE_F5 -> scan()
            KeyEvent.KEYCODE_ESCAPE -> { finish(); return true }
            KeyEvent.KEYCODE_BACK -> {
                val now = System.currentTimeMillis()
                if (e.device?.isExternal == true || now - lastBack < 2000) { finish(); return true }
                lastBack = now; msg = "もう一度ダブルタップで戻る"
            }
            else -> {}
        }
        render(); return true
    }

    private fun render() {
        val list = found.values.toList()
        if (sel >= list.size) sel = maxOf(0, list.size - 1)
        val sb = SpannableStringBuilder("キーボードをつなぐ\n")
        sb.append(if (scanning) "（検索中…）\n\n" else "\n")
        if (list.isEmpty()) sb.append("  見つかったデバイスはまだありません\n")
        list.forEachIndexed { i, d ->
            val st = sb.length
            val mark = if (d.bondState == BluetoothDevice.BOND_BONDED) "✓" else " "
            sb.append(if (i == sel) "▶" else " ").append(mark).append(' ').append(d.name ?: d.address).append('\n')
            if (i == sel) {
                sb.setSpan(BackgroundColorSpan(green), st, sb.length - 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(ForegroundColorSpan(Color.BLACK), st, sb.length - 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        sb.append("\n").append(msg)
        sb.append("\n\n↑↓ 選択  Enter ペアリング\nR 再検索  Esc 戻る  ✓=ペア済み")
        view.text = sb
    }
}
