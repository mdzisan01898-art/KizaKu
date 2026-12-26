// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.preferences

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Built-in internal playback engine selection.
 *
 * - [STANDARD_EXO]: Default hardware-accelerated ExoPlayer pipeline (`EXTENSION_RENDERER_MODE_ON`).
 * - [BACKUP_FFMPEG]: Second built-in internal player mode that prefers the bundled Jellyfin FFmpeg
 *   software decoder (`EXTENSION_RENDERER_MODE_PREFER`), disables MediaCodec async queueing, uses
 *   SurfaceView + tolerant HLS/TS extractors, and enables AudioTrack PCM/playback-params output so
 *   multi-audio / regional dubbing tracks (e.g. Tamil, Telugu, Hindi, AC-3, E-AC-3, DTS, Opus) play
 *   reliably inside the app without needing an external player.
 */
enum class InternalPlayerEngine(
    val displayName: String,
    val shortBadge: String,
    val description: String
) {
    STANDARD_EXO(
        displayName = "ExoPlayer HW+",
        shortBadge = "EXO+",
        description = "Hardware-accelerated default internal player"
    ),
    BACKUP_FFMPEG(
        displayName = "FFmpeg+ Multi-Audio",
        shortBadge = "FF+",
        description = "Backup internal engine for Tamil/dubbed audio, AC3/EAC3/DTS & tough streams"
    );

    fun toggled(): InternalPlayerEngine =
        if (this == STANDARD_EXO) BACKUP_FFMPEG else STANDARD_EXO

    companion object {
        fun fromNameOrDefault(raw: String?): InternalPlayerEngine =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: STANDARD_EXO
    }
}

class InternalPlayerEngineStore private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _engine = MutableStateFlow(
        InternalPlayerEngine.fromNameOrDefault(prefs.getString(KEY_ENGINE, null))
    )
    val engine: StateFlow<InternalPlayerEngine> = _engine.asStateFlow()

    fun setEngine(next: InternalPlayerEngine) {
        if (_engine.value == next) return
        _engine.value = next
        prefs.edit().putString(KEY_ENGINE, next.name).apply()
    }

    fun toggleEngine(): InternalPlayerEngine {
        val next = _engine.value.toggled()
        setEngine(next)
        return next
    }

    companion object {
        private const val PREFS_NAME = "kizaku_internal_player_engine"
        private const val KEY_ENGINE = "active_engine"

        @Volatile
        private var instance: InternalPlayerEngineStore? = null

        fun get(context: Context): InternalPlayerEngineStore =
            instance ?: synchronized(this) {
                instance ?: InternalPlayerEngineStore(context).also { instance = it }
            }
    }
}
