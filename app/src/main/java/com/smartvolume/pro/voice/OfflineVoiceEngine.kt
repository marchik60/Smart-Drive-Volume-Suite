package com.smartvolume.pro.voice

import android.content.Context

class OfflineVoiceEngine(context: Context) {

    private val arbiter = VoiceAudioArbiter(context = context.applicationContext)

    init {
        VoiceSessionBridge.arbiter = arbiter
    }

    fun start() {
        VoiceSessionBridge.arbiter = arbiter
        arbiter.start()
    }

    fun stop() {
        arbiter.stop()
        if (VoiceSessionBridge.arbiter === arbiter) {
            VoiceSessionBridge.arbiter = null
        }
    }
}
