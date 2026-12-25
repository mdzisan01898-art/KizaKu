// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.music.model

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class MusicPlayerStyle(
    val displayName: String,
    val subtitle: String,
    val previewBgHex: Long,
    val previewSurfaceHex: Long,
    val previewAccentHex: Long,
    val isLight: Boolean = false
) {
    AURA_DEFAULT("Aura Glass", "KizaKu default frosted player", 0xFF0E1117, 0xFF1A1F2B, 0xFF1ED760),
    NEON_CARD("Neon Velvet", "Full rounded hero card + dark deck", 0xFF070709, 0xFF17171B, 0xFFFF5E1A),
    STUDIO_CHAPTERS("Obsidian Chapters", "Now Playing / Chapters + yellow bar", 0xFF09090B, 0xFF1A1A1E, 0xFFF5D547),
    VINYL_CATALOG("Cream Vinyl", "Ivory card + peeking vinyl disc", 0xFFF2EFE9, 0xFF1E1E1E, 0xFF1E1E1E, isLight = true),
    FROSTED_SKY("Frosted Sky", "Light neumorphic frosted glass", 0xFFE3EAF4, 0xFFF4F7FC, 0xFF5D92F8, isLight = true),
    CHARCOAL_WHEEL("Charcoal Click-Wheel", "Matte hardware wheel + recessed art", 0xFF1C1C1E, 0xFF28282B, 0xFFE5E5EA),
    ORBITAL_DARK("Orbital Eclipse", "Concentric orbital art rings", 0xFF0A0A0D, 0xFF1B1B20, 0xFFFFFFFF),
    SOLSTICE_ARC("Solstice Arc", "Warm gradient + circular arc scrubber", 0xFF6B4229, 0xFF3E2618, 0xFFF2C28F),
    ARCH_MINIMAL("U-Arch Minimal", "Inverted arch art + curved scrubber", 0xFFF5F5F7, 0xFFFFFFFF, 0xFF111113, isLight = true),
    PURE_WAVEFORM("Pure Waveform", "Crisp white + vertical bar waveform", 0xFFFFFFFF, 0xFFF2F3F5, 0xFF14161A, isLight = true),
    ACID_LIME_LYRICS("Obsidian Lime", "Live synced lyrics + acid-lime accent", 0xFF0D0D10, 0xFF19191E, 0xFFD4EE57),
    AMBER_PULSE("Amber Pulse", "Plum glow + glowing squircle border", 0xFF1B1626, 0xFF2B2238, 0xFFF59326),
    SILVER_VINYL_ROSE("Silver Vinyl Rose", "Metallic turntable deck + rose ambient glow", 0xFFFDF0F3, 0xFFC5C9CC, 0xFFEA4C6E, isLight = true),
    PEEK_VINYL_WAVE("Peek Vinyl Wave", "Side-rail notch + peeking vinyl + wavy scrubber", 0xFFFFFFFF, 0xFF2F333B, 0xFF8C2538, isLight = true),
    LAVENDER_TURNTABLE("Lavender Turntable", "Silver brushed deck + violet ambient glow", 0xFFF2ECFC, 0xFFC5C8CE, 0xFF8E63D9, isLight = true),
    OBSIDIAN_VINYL("Obsidian Vinyl", "Matte carbon turntable + luminous play ring", 0xFF151517, 0xFF252528, 0xFFFFFFFF);

    companion object {
        fun fromName(raw: String?): MusicPlayerStyle =
            entries.firstOrNull { it.name == raw } ?: AURA_DEFAULT
    }
}

enum class MusicHomeStyle(
    val displayName: String,
    val subtitle: String,
    val previewBgHex: Long,
    val previewSurfaceHex: Long,
    val previewAccentHex: Long,
    val isLight: Boolean = false
) {
    AURA_DEFAULT("Listen Now", "KizaKu default music home", 0xFF0E1117, 0xFF1A1F2B, 0xFF1ED760);

    companion object {
        fun fromName(raw: String?): MusicHomeStyle =
            entries.firstOrNull { it.name == raw } ?: AURA_DEFAULT
    }
}

enum class MusicLyricsStyle { COLOR, BLUR }

@Immutable
data class MusicAppearanceSettings(
    val playerStyle: MusicPlayerStyle = MusicPlayerStyle.AURA_DEFAULT,
    val homeStyle: MusicHomeStyle = MusicHomeStyle.AURA_DEFAULT,
    val selectedEchoProviderId: String? = null,
    val lyricsStyle: MusicLyricsStyle = MusicLyricsStyle.COLOR
)

object MusicAppearanceStore {
    private const val PREFS_NAME = "kizaku_music_appearance_prefs"
    private const val KEY_PLAYER_STYLE = "player_style"
    private const val KEY_HOME_STYLE = "home_style"
    private const val KEY_ECHO_PROVIDER_ID = "selected_echo_provider_id"

    @Volatile
    private var initialized = false

    private val _settings = MutableStateFlow(MusicAppearanceSettings())
    val settings: StateFlow<MusicAppearanceSettings> = _settings.asStateFlow()

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            _settings.value = MusicAppearanceSettings(
                playerStyle = MusicPlayerStyle.fromName(prefs.getString(KEY_PLAYER_STYLE, null)),
                homeStyle = MusicHomeStyle.fromName(prefs.getString(KEY_HOME_STYLE, null)),
                selectedEchoProviderId = prefs.getString(KEY_ECHO_PROVIDER_ID, null)?.takeIf { it.isNotBlank() },
                lyricsStyle = if (prefs.getString("lyrics_style", null) == MusicLyricsStyle.BLUR.name) {
                    MusicLyricsStyle.BLUR
                } else MusicLyricsStyle.COLOR
            )
            initialized = true
        }
    }

    fun setPlayerStyle(context: Context, style: MusicPlayerStyle) {
        ensureInitialized(context)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_PLAYER_STYLE, style.name).apply()
        _settings.update { it.copy(playerStyle = style) }
    }

    fun setHomeStyle(context: Context, style: MusicHomeStyle) {
        ensureInitialized(context)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_HOME_STYLE, style.name).apply()
        _settings.update { it.copy(homeStyle = style) }
    }

    fun setLyricsStyle(context: Context, style: MusicLyricsStyle) {
        ensureInitialized(context)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString("lyrics_style", style.name).apply()
        _settings.update { it.copy(lyricsStyle = style) }
    }

    fun setSelectedEchoProviderId(context: Context, providerId: String?) {
        ensureInitialized(context)
        val clean = providerId?.trim()?.takeIf { it.isNotEmpty() }
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().apply {
                if (clean == null) remove(KEY_ECHO_PROVIDER_ID) else putString(KEY_ECHO_PROVIDER_ID, clean)
            }.apply()
        _settings.update { it.copy(selectedEchoProviderId = clean) }
    }
}
