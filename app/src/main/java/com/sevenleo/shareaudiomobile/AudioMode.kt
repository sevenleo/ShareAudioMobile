package com.sevenleo.shareaudiomobile

import android.content.SharedPreferences

enum class AudioMode(
    val publicValue: String,
    val codec: String,
    val bitrate: Int,
    val chunkSize: Int,
    val sal1ModeByte: Int
) {
    BALANCED(
        publicValue = "balanced",
        codec = "pcm",
        bitrate = 1536000,
        chunkSize = 2048,
        sal1ModeByte = 1
    ),
    FAST(
        publicValue = "fast",
        codec = "pcm",
        bitrate = 1536000,
        chunkSize = 1024,
        sal1ModeByte = 2
    ),
    EFFICIENT(
        publicValue = "efficient",
        codec = "opus",
        bitrate = 128000,
        chunkSize = 4096,
        sal1ModeByte = 3
    );

    val isOpus: Boolean
        get() = codec == CODEC_OPUS

    companion object {
        const val PREF_KEY = "AudioMode"
        const val CODEC_PCM = "pcm"
        const val CODEC_OPUS = "opus"

        private const val LEGACY_MODE_KEY = "audio" + "_mode"
        private const val LEGACY_FAST_TOGGLE_KEY = "ultra" + "fast" + "_mode"

        val DEFAULT = EFFICIENT

        fun fromPublicValue(value: String?): AudioMode? {
            return entries.firstOrNull { it.publicValue == value }
        }

        fun readStoredOrDefault(preferences: SharedPreferences): AudioMode {
            val mode = fromPublicValue(preferences.getString(PREF_KEY, null))
            if (mode != null) {
                return mode
            }

            write(preferences, DEFAULT)
            return DEFAULT
        }

        fun write(preferences: SharedPreferences, mode: AudioMode) {
            preferences.edit()
                .putString(PREF_KEY, mode.publicValue)
                .remove(LEGACY_MODE_KEY)
                .remove(LEGACY_FAST_TOGGLE_KEY)
                .apply()
        }
    }
}
