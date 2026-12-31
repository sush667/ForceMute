package de.kalle.silentcore

data class AudioStream(val id: Int, val key: String, val title: String, val description: String) {
    companion object {
        val all = listOf(
            AudioStream(0, "voice_call", "Voice calls", "In-call volume"),
            AudioStream(1, "system", "System", "Keyboard and UI sounds"),
            AudioStream(2, "ring", "Ringtone", "Incoming calls"),
            AudioStream(3, "music", "Media & games", "Music, videos and games"),
            AudioStream(4, "alarm", "Alarm", "Alarms and timers"),
            AudioStream(5, "notification", "Notifications", "App notifications"),
            AudioStream(8, "dtmf", "DTMF tones", "Dial-pad tones; device dependent"),
            AudioStream(10, "accessibility", "Accessibility", "Spoken feedback; device dependent")
        )
    }
}
