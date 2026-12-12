package com.smartvolume.pro.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import com.smartvolume.pro.pro.ProDriveFeaturesManager
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

enum class LicensePlan(val priceRub: Int, val maxDevices: Int) {
    FREE(0, 0),
    PRO_SINGLE(200, 1),
    PRO_DUO(300, 2)
}

object ProLicenseManager {
    private const val PREFS_NAME = "smart_drive_license_prefs"
    private const val SIGNING_SALT = "SDS_V2_PRO_PERMANENT_KEY_2026_#91A4"

    @SuppressLint("HardwareIds")
    fun getDeviceId(context: Context): String {
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()

        val rawSeed = "${androidId}|${Build.BOARD}|${Build.BRAND}|${Build.DEVICE}|${Build.HARDWARE}"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(rawSeed.toByteArray(StandardCharsets.UTF_8))
        val hex = digest.take(4).joinToString("") { "%02X".format(it) }
        return "SDS-${hex.substring(0, 4)}-${hex.substring(4, 8)}"
    }

    fun loadLicenseState(context: Context) {
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedKey = sp.getString("license_key", "").orEmpty()
        val testerPro = sp.getBoolean("tester_force_pro", false)

        SettingsStore.testerForceProMode = testerPro
        if (savedKey.isNotBlank() && verifyKeyForDevice(context, savedKey)) {
            SettingsStore.savedLicenseKey = savedKey
            val plan = detectPlanFromKey(savedKey)
            SettingsStore.licensedPlan = plan
            SettingsStore.isProUnlocked = plan != LicensePlan.FREE
        } else {
            SettingsStore.savedLicenseKey = ""
            SettingsStore.licensedPlan = LicensePlan.FREE
            SettingsStore.isProUnlocked = false
        }
    }

    fun setTesterProMode(context: Context, enabled: Boolean) {
        SettingsStore.testerForceProMode = enabled
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("tester_force_pro", enabled)
            .apply()

        if (!SettingsStore.isProActive) {
            ProDriveFeaturesManager.shutdown()
        }
        AppLog.i(
            "PRO",
            if (enabled) "Режим тестировщика: включена PRO версия"
            else "Режим тестировщика: включена FREE версия"
        )
    }

    fun activateKey(context: Context, rawKey: String): Boolean {
        val normalized = rawKey.trim().uppercase(Locale.ROOT)
        if (!verifyKeyForDevice(context, normalized)) {
            return false
        }
        val plan = detectPlanFromKey(normalized)
        SettingsStore.savedLicenseKey = normalized
        SettingsStore.licensedPlan = plan
        SettingsStore.isProUnlocked = plan != LicensePlan.FREE

        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("license_key", normalized)
            .apply()

        AppLog.i("PRO", "Лицензия PRO активирована: ${plan.name}")
        return true
    }

    /**
     * Формат ключа:
     * SDS1-XXXX-XXXX — тариф 200 ₽ (1 устройство: Телефон или Магнитола)
     * SDS2-XXXX-XXXX — тариф 300 ₽ (2 устройства: Телефон + Магнитола)
     */
    fun generateExpectedKey(deviceId: String, plan: LicensePlan): String {
        val prefix = if (plan == LicensePlan.PRO_DUO) "SDS2" else "SDS1"
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(SIGNING_SALT.toByteArray(StandardCharsets.UTF_8), "HmacSHA256"))
        val bytes = mac.doFinal("$prefix:${deviceId.uppercase(Locale.ROOT)}".toByteArray(StandardCharsets.UTF_8))
        val sig = bytes.take(4).joinToString("") { "%02X".format(it) }
        return "$prefix-${sig.substring(0, 4)}-${sig.substring(4, 8)}"
    }

    private fun verifyKeyForDevice(context: Context, key: String): Boolean {
        if (key.isBlank()) return false
        val deviceId = getDeviceId(context)
        val expectedSingle = generateExpectedKey(deviceId, LicensePlan.PRO_SINGLE)
        val expectedDuo = generateExpectedKey(deviceId, LicensePlan.PRO_DUO)
        return key == expectedSingle || key == expectedDuo
    }

    private fun detectPlanFromKey(key: String): LicensePlan {
        return when {
            key.startsWith("SDS2-") -> LicensePlan.PRO_DUO
            key.startsWith("SDS1-") -> LicensePlan.PRO_SINGLE
            else -> LicensePlan.FREE
        }
    }
}
