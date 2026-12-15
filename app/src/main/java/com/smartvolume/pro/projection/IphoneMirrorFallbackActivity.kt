package com.smartvolume.pro.projection

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity

/**
 * Точка входа для CarPlay / AirPlay: перенаправляет во встроенный PRO-ресивер проекции
 * без необходимости установки сторонних приложений.
 */
class IphoneMirrorFallbackActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val env = CarProjectionManager.inspectEnvironment(this)
        val forward = Intent(this, AndroidAutoFallbackActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(CarProjectionManager.EXTRA_INITIAL_TAB, CarProjectionManager.TAB_CARPLAY)
            putExtra("USB_CONNECTED", env.usbPhoneConnected)
            putExtra("BT_CONNECTED", env.btPhoneConnected)
            putExtra("BT_NAME", env.connectedBtName)
            putExtra("WIFI_READY", env.isWifiOrHotspotReady)
        }
        startActivity(forward)
        finish()
    }
}
