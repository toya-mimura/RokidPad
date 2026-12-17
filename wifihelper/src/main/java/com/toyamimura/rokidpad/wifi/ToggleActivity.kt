package com.toyamimura.rokidpad.wifi

import android.app.Activity
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Bundle

/**
 * 画面を持たない切り替え役。extra "enable"（true/false）に合わせてWi-Fiをオン/オフして、すぐ閉じる。
 * targetSdk 28 のアプリなので WifiManager.setWifiEnabled が使える。
 */
class ToggleActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val enable = intent.getBooleanExtra("enable", true)
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val ok = wm.setWifiEnabled(enable)
        setResult(if (ok) RESULT_OK else RESULT_CANCELED)
        finish()
    }
}
