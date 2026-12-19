package com.toyamimura.rokidember

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager

/** 補助アプリ（com.toyamimura.rokidpad.wifi）にWi-Fiのオン/オフを頼む */
object WifiControl {
    private const val PKG = "com.toyamimura.rokidpad.wifi"

    fun isEnabled(ctx: Context): Boolean =
        (ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).isWifiEnabled

    /** 頼めたら true（補助アプリが入っていなければ false） */
    fun set(activity: Activity, enable: Boolean): Boolean = try {
        activity.startActivity(Intent().setClassName(PKG, "$PKG.ToggleActivity").putExtra("enable", enable))
        true
    } catch (e: Exception) {
        false
    }
}
