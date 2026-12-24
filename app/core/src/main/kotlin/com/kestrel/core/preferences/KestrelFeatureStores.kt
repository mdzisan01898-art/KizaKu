// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.preferences

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Shared holder for the user's Personal TMDB API key & v4 Read Access Token configured in
 * Settings -> Integrations -> TMDB. Synchronized on boot and whenever Integrations updates TMDB.
 */
@Serializable
data class TmdbUserCredentials(
    val apiKey: String = "",
    val accessToken: String = "",
    val connectedLabel: String = ""
) {
    val hasPersonalKey: Boolean
        get() = apiKey.isNotBlank() || accessToken.isNotBlank()
}

object TmdbUserKeyStore {
    private const val PREFS_NAME = "kestrel_tmdb_user_key_prefs"
    private const val KEY_API_KEY = "personal_tmdb_api_key"
    private const val KEY_ACCESS_TOKEN = "personal_tmdb_access_token"
    private const val KEY_CONNECTED_LABEL = "personal_tmdb_label"

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _credentials = MutableStateFlow(TmdbUserCredentials())
    val credentials: StateFlow<TmdbUserCredentials> = _credentials.asStateFlow()

    val current: TmdbUserCredentials
        get() = _credentials.value

    fun initialize(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            val apiKey = sp.getString(KEY_API_KEY, "").orEmpty().trim()
            val token = sp.getString(KEY_ACCESS_TOKEN, "").orEmpty().trim()
            val label = sp.getString(KEY_CONNECTED_LABEL, "").orEmpty().trim()
            if (apiKey.isNotEmpty() || token.isNotEmpty() || label.isNotEmpty()) {
                _credentials.value = TmdbUserCredentials(apiKey, token, label)
            }
        }
    }

    fun syncFromAccount(apiKey: String, accessToken: String, label: String = "") {
        val next = TmdbUserCredentials(
            apiKey = apiKey.trim(),
            accessToken = accessToken.trim(),
            connectedLabel = label.trim()
        )
        _credentials.value = next
        prefs?.edit()
            ?.putString(KEY_API_KEY, next.apiKey)
            ?.putString(KEY_ACCESS_TOKEN, next.accessToken)
            ?.putString(KEY_CONNECTED_LABEL, next.connectedLabel)
            ?.apply()
    }

    fun clear() {
        _credentials.value = TmdbUserCredentials()
        prefs?.edit()
            ?.remove(KEY_API_KEY)
            ?.remove(KEY_ACCESS_TOKEN)
            ?.remove(KEY_CONNECTED_LABEL)
            ?.apply()
    }
}

@Serializable
data class StudioEqualizerPrefs(
    val enabled: Boolean = true,
    val mode: String = "simple",
    val mids: Int = 2,
    val treble: Int = 8,
    val bass: Int = 2,
    val bandsDb: List<Float> = listOf(11.4f, 10.4f, 10.7f, 11.3f, 11.5f, 11.5f, 9.2f, 8.8f, 9.6f, 10.1f),
    val activePreset: String = "Signature",
    val autoEqProfile: String? = null,
    val progenitorReverbEnabled: Boolean = false,
    val reverbMix: Float = 0.25f,
    val spatial8dEnabled: Boolean = false,
    val spatial8dSpeed: Float = 0.45f,
    val spatial8dDepth: Float = 0.72f,
    val stereoWidenerEnabled: Boolean = false,
    val stereoWidenerAmount: Float = 0.4f
)

object MusicEqualizerPrefsStore {
    private const val PREFS_NAME = "kestrel_music_eq_prefs"
    private const val KEY_JSON = "studio_eq_json_v1"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _state = MutableStateFlow(StudioEqualizerPrefs())
    val state: StateFlow<StudioEqualizerPrefs> = _state.asStateFlow()

    val current: StudioEqualizerPrefs
        get() = _state.value

    fun initialize(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            sp.getString(KEY_JSON, null)?.takeIf { it.isNotBlank() }?.let { raw ->
                runCatching { json.decodeFromString<StudioEqualizerPrefs>(raw) }
                    .getOrNull()
                    ?.let { _state.value = it }
            }
        }
    }

    fun update(next: StudioEqualizerPrefs) {
        _state.value = next
        runCatching { json.encodeToString(next) }.getOrNull()?.let { encoded ->
            prefs?.edit()?.putString(KEY_JSON, encoded)?.apply()
        }
    }
}

@Serializable
data class MetadataSourcePref(
    val id: String,
    val title: String,
    val subtitle: String,
    val enabled: Boolean = true
)

@Serializable
data class ContentCatalogPrefs(
    val languageCode: String = "en",
    val languageDisplay: String = "English",
    val metadataSources: List<MetadataSourcePref> = listOf(
        MetadataSourcePref("anizip", "ani.zip", "Mappings + episode titles & thumbnails (Fast, reliable)"),
        MetadataSourcePref("kitsu", "Kitsu", "Anime & episode metadata via kitsu.io"),
        MetadataSourcePref("simkl", "Simkl", "Anime & TV episode data via simkl.com"),
        MetadataSourcePref("anilist", "AniList", "Streaming episode & airing schedule fallback"),
        MetadataSourcePref("tenrai", "Tenrai", "High-resolution banner & anime fallback")
    ),
    val unifiedLibrary: Boolean = false,
    val hideAdultContent: Boolean = false,
    val showCommunityRecommendations: Boolean = true,
    val hideNsfwRecommendations: Boolean = true,
    val filterByLibraryStatus: Boolean = true,
    val anilistHomeCards: Set<String> = setOf("Recommended Animes", "Recommended Mangas"),
    val malHomeCards: Set<String> = setOf("Continue Reading", "Recommended Animes", "Recommended Mangas"),
    val simklHomeCards: Set<String> = setOf("Continue Watching (Movies)", "Continue Watching (Shows)")
)

object ContentCatalogPrefsStore {
    private const val PREFS_NAME = "kestrel_content_catalog_prefs"
    private const val KEY_JSON = "content_catalog_json_v1"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _state = MutableStateFlow(ContentCatalogPrefs())
    val state: StateFlow<ContentCatalogPrefs> = _state.asStateFlow()

    val current: ContentCatalogPrefs
        get() = _state.value

    fun initialize(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            sp.getString(KEY_JSON, null)?.takeIf { it.isNotBlank() }?.let { raw ->
                runCatching { json.decodeFromString<ContentCatalogPrefs>(raw) }
                    .getOrNull()
                    ?.let { _state.value = it }
            }
        }
    }

    fun update(next: ContentCatalogPrefs) {
        _state.value = next
        runCatching { json.encodeToString(next) }.getOrNull()?.let { encoded ->
            prefs?.edit()?.putString(KEY_JSON, encoded)?.apply()
        }
        KestrelAtelierStore.updateCircleCommunity { circle ->
            circle.copy(
                showCirclePicks = next.showCommunityRecommendations,
                hideNsfwPicks = next.hideNsfwRecommendations || next.hideAdultContent,
                filterByLibraryStatus = next.filterByLibraryStatus
            )
        }
    }
}

@Serializable
enum class SubtitleVisualEffect(val displayName: String, val badgeLabel: String) {
    OUTLINE("Crisp Outline", "Edge"),
    DROP_SHADOW("Cinema Drop Shadow", "Shadow"),
    NEON_GLOW("Accent Neon Glow", "Glow"),
    FROSTED_BOX("Frosted Glass Box", "Frosted"),
    CINEMA_PILL("Dark Cinema Pill", "Pill"),
    NONE("Raw Plain Text", "Clean")
}

data class SubtitleColorSwatchItem(
    val hex: Long,
    val name: String
)

/**
 * 24 curated high-legibility subtitle text colors + background options.
 */
object KizakuSubtitleSwatches {
    val textSwatches24: List<SubtitleColorSwatchItem> = listOf(
        SubtitleColorSwatchItem(0xFFFFFFFFL, "Pure White"),
        SubtitleColorSwatchItem(0xFFFEF08AL, "Anime Warm Yellow"),
        SubtitleColorSwatchItem(0xFFFACC15L, "Studio Gold"),
        SubtitleColorSwatchItem(0xFF38BDF8L, "Sky Cyan"),
        SubtitleColorSwatchItem(0xFF22D3EEL, "Electric Teal"),
        SubtitleColorSwatchItem(0xFF34D399L, "Mint Emerald"),
        SubtitleColorSwatchItem(0xFF4ADE80L, "Sakura Leaf"),
        SubtitleColorSwatchItem(0xFFA7F3D0L, "Soft Jade"),
        SubtitleColorSwatchItem(0xFFF472B6L, "Blossom Pink"),
        SubtitleColorSwatchItem(0xFFFB7185L, "Coral Rose"),
        SubtitleColorSwatchItem(0xFFEF4444L, "Crimson Alert"),
        SubtitleColorSwatchItem(0xFFFB923CL, "Sunset Tangerine"),
        SubtitleColorSwatchItem(0xFFFBBF24L, "Amber Cinema"),
        SubtitleColorSwatchItem(0xFFC084FCL, "Lavender Orchid"),
        SubtitleColorSwatchItem(0xFFA855F7L, "Royal Violet"),
        SubtitleColorSwatchItem(0xFF818CF8L, "Periwinkle"),
        SubtitleColorSwatchItem(0xFF60A5FAL, "Cobalt Blue"),
        SubtitleColorSwatchItem(0xFFE2E8F0L, "Silver Frost"),
        SubtitleColorSwatchItem(0xFFCBD5E1L, "Cool Slate"),
        SubtitleColorSwatchItem(0xFFFDE68AL, "Champagne"),
        SubtitleColorSwatchItem(0xFFBEF264L, "Cyber Lime"),
        SubtitleColorSwatchItem(0xFF5EEAD4L, "Aqua Prism"),
        SubtitleColorSwatchItem(0xFFFDA4AFL, "Peach Quartz"),
        SubtitleColorSwatchItem(0xFFD9F99DL, "Pastel Citrus")
    )

    val backgroundSwatches: List<SubtitleColorSwatchItem> = listOf(
        SubtitleColorSwatchItem(0xFF000000L, "Obsidian"),
        SubtitleColorSwatchItem(0xFF0F172AL, "Midnight Navy"),
        SubtitleColorSwatchItem(0xFF18181BL, "Graphite"),
        SubtitleColorSwatchItem(0xFF2E1065L, "Deep Plum"),
        SubtitleColorSwatchItem(0xFF450A0AL, "Dark Crimson"),
        SubtitleColorSwatchItem(0xFFFFFFFFL, "Light Frost")
    )
}

@Serializable
data class SubtitleStudioPrefs(
    val fontSizeSp: Int = 20,
    val backgroundOpacity: Float = 0.55f,
    val textColorHex: Long = 0xFFFFFFFFL,
    val backgroundColorHex: Long = 0xFF000000L,
    val targetTranslationLang: String = "bn",
    val effect: SubtitleVisualEffect = SubtitleVisualEffect.OUTLINE,
    val outlineWidthDp: Float = 2.0f,
    val shadowBlurDp: Float = 6.0f,
    val verticalOffsetDp: Int = 28
)

object SubtitlePrefsStore {
    private const val PREFS_NAME = "kestrel_subtitle_studio_prefs"
    private const val KEY_JSON = "subtitle_studio_json_v1"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _state = MutableStateFlow(SubtitleStudioPrefs())
    val state: StateFlow<SubtitleStudioPrefs> = _state.asStateFlow()

    val current: SubtitleStudioPrefs
        get() = _state.value

    fun initialize(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            sp.getString(KEY_JSON, null)?.takeIf { it.isNotBlank() }?.let { raw ->
                runCatching { json.decodeFromString<SubtitleStudioPrefs>(raw) }
                    .getOrNull()
                    ?.let { _state.value = it }
            }
        }
    }

    fun update(next: SubtitleStudioPrefs) {
        _state.value = next
        runCatching { json.encodeToString(next) }.getOrNull()?.let { encoded ->
            prefs?.edit()?.putString(KEY_JSON, encoded)?.apply()
        }
    }
}

/**
 * Detail Page Styles available inside Settings -> Appearance -> App UI Style.
 */
@Serializable
enum class KizakuDetailPageStyle(val displayName: String, val subtitle: String) {
    CRYSTAL_GLASS_CARDS(
        displayName = "Crystal Glass Cards",
        subtitle = "Frosted TMDB info stack, wavy progress, score ring, countdown & bottom pill dock"
    ),
    CINEMA_3D_LOGO(
        displayName = "3D Logo Cinema",
        subtitle = "3D TMDB title logo hero with scroll-docking top bar, trailers, networks & cast"
    ),
    MODERN_HUB(
        displayName = "Modern Hub (Classic)",
        subtitle = "Existing KizaKu streaming details layout"
    )
}

/**
 * Landscape Video Player Styles available inside Settings -> Appearance -> App UI Style.
 */
@Serializable
enum class KizakuLandscapePlayerStyle(val displayName: String, val subtitle: String) {
    CAPSULE_DOCK_PRO(
        displayName = "Capsule Dock Pro",
        subtitle = "Chapter seekbar, +85 skip pill & separate Audio/Subtitles/Episodes/Sources/Anime4K drawers"
    ),
    THEATER_CLEAN_BAR(
        displayName = "Theater Clean Bar",
        subtitle = "Minimal top bar, bottom-left title/year, edge-to-edge seekbar & dedicated icon sheets"
    ),
    KIZAKU_CINEMA(
        displayName = "KizaKu Cinema (Default)",
        subtitle = "Standard KizaKu split dock cinema HUD"
    )
}

/**
 * Portrait Video Player Styles available inside Settings -> Appearance -> App UI Style.
 */
@Serializable
enum class KizakuPortraitPlayerStyle(val displayName: String, val subtitle: String) {
    STREAMHUB_PORTRAIT(
        displayName = "StreamHub Portrait",
        subtitle = "16:9 top video, Now Playing card, Audio chips, expandable sources & postered episodes"
    ),
    CLASSIC_PORTRAIT(
        displayName = "Classic KizaKu Portrait",
        subtitle = "Compact inline portrait player layout"
    )
}

/**
 * Download Flow UI Style selectable inside Settings -> Appearance -> App UI Style.
 */
@Serializable
enum class KizakuDownloadSheetStyle(val displayName: String, val subtitle: String) {
    TURBO_TWO_STEP(
        displayName = "Two-Step Quality & Server",
        subtitle = "Episode scope step + retention, resolution, server & subtitle picker"
    ),
    HIGH_SPEED_SINGLE(
        displayName = "Compact Single Sheet",
        subtitle = "Classic single-step KizaKu server sheet"
    )
}

@Serializable
data class AppUiStylePrefs(
    val detailPageStyle: KizakuDetailPageStyle = KizakuDetailPageStyle.CRYSTAL_GLASS_CARDS,
    val verticalEpisodeList: Boolean = true,
    val landscapePlayerStyle: KizakuLandscapePlayerStyle = KizakuLandscapePlayerStyle.CAPSULE_DOCK_PRO,
    val portraitPlayerStyle: KizakuPortraitPlayerStyle = KizakuPortraitPlayerStyle.STREAMHUB_PORTRAIT,
    val downloadSheetStyle: KizakuDownloadSheetStyle = KizakuDownloadSheetStyle.TURBO_TWO_STEP,
    val separateAudioAndSubtitleMenus: Boolean = true,
    val anime4kDefaultEnabled: Boolean = true,
    val customSliderThemeOverride: Boolean = false
)

/**
 * Persistent store powering Settings -> Appearance -> App UI Style and read directly by
 * Details, Portrait Player, Landscape Player, and Download Flow composables.
 */
object AppUiStylePrefsStore {
    private const val PREFS_NAME = "kestrel_app_ui_style_prefs"
    private const val KEY_JSON = "app_ui_style_json_v1"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _state = MutableStateFlow(AppUiStylePrefs())
    val state: StateFlow<AppUiStylePrefs> = _state.asStateFlow()

    val current: AppUiStylePrefs
        get() = _state.value

    fun initialize(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            sp.getString(KEY_JSON, null)?.takeIf { it.isNotBlank() }?.let { raw ->
                runCatching { json.decodeFromString<AppUiStylePrefs>(raw) }
                    .getOrNull()
                    ?.let { _state.value = it }
            }
        }
        SubtitlePrefsStore.initialize(context)
    }

    fun update(next: AppUiStylePrefs) {
        _state.value = next
        runCatching { json.encodeToString(next) }.getOrNull()?.let { encoded ->
            prefs?.edit()?.putString(KEY_JSON, encoded)?.apply()
        }
    }

    fun transform(block: (AppUiStylePrefs) -> AppUiStylePrefs) {
        update(block(_state.value))
    }
}
