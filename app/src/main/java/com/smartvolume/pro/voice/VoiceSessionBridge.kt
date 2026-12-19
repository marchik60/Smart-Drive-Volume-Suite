package com.smartvolume.pro.voice

object VoiceSessionBridge {

    @Volatile
    var isBusy: Boolean = false

    @Volatile
    var isSpeaking: Boolean = false

    @Volatile
    var isListeningOnline: Boolean = false

    fun setBusy(busy: Boolean) {
        isBusy = busy
    }

    fun setSpeaking(speaking: Boolean) {
        isSpeaking = speaking
    }

    fun setListeningOnline(listening: Boolean) {
        isListeningOnline = listening
    }

    fun resetAll() {
        isBusy = false
        isSpeaking = false
        isListeningOnline = false
    }
}
