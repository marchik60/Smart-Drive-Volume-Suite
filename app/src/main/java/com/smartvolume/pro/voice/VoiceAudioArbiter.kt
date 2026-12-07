object VoiceSessionBridge {
    @Volatile
    var arbiter: VoiceAudioArbiter? = null

    @Volatile
    private var speakingFlag: Boolean = false

    @Volatile
    private var busyFlag: Boolean = false

    val isSpeaking: Boolean
        get() = speakingFlag

    val isAssistantSpeaking: Boolean
        get() = speakingFlag

    val isBusy: Boolean
        get() = busyFlag

    fun setAssistantSpeaking(speaking: Boolean) {
        setSpeaking(speaking)
    }

    fun setSpeaking(speaking: Boolean) {
        speakingFlag = speaking
        arbiter?.setPaused(speaking || busyFlag)
    }

    fun setBusy(busy: Boolean) {
        busyFlag = busy
        arbiter?.setPaused(busyFlag || speakingFlag)
    }

    fun pauseListening() {
        arbiter?.setPaused(true)
    }

    fun resumeListening() {
        if (!speakingFlag && !busyFlag) {
            arbiter?.setPaused(false)
        }
    }
}
