package com.smartvolume.pro.voice

object VoiceSessionBridge {

    @Volatile
    var isBusy: Boolean = false
        private set

    @Volatile
    var isSpeaking: Boolean = false
        private set

    @Volatile
    var isListeningOnline: Boolean = false
        private set

    @Volatile
    private var onPauseVoskHook: ((Boolean) -> Unit)? = null

    fun bindVoskPauseHook(hook: ((Boolean) -> Unit)?) {
        onPauseVoskHook = hook
    }

    fun setBusy(busy: Boolean) {
        isBusy = busy
    }

    fun setSpeaking(speaking: Boolean) {
        isSpeaking = speaking
    }

    fun setListeningOnline(listening: Boolean) {
        isListeningOnline = listening
    }

    fun pauseListening() {
        isBusy = true
        isListeningOnline = true
        onPauseVoskHook?.invoke(true)
    }

    fun resumeListening() {
        isListeningOnline = false
        isBusy = false
        onPauseVoskHook?.invoke(false)
    }

    fun resetAll() {
        isBusy = false
        isSpeaking = false
        isListeningOnline = false
        onPauseVoskHook?.invoke(false)
    }
}
