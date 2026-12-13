package com.smartvolume.pro.voice

import android.content.Context

@Deprecated("Используйте isInternetAvailable(context) из VoiceNetworkUtils.kt")
fun checkNetworkConnected(context: Context): Boolean {
    return isInternetAvailable(context)
}
