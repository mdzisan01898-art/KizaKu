// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kestrel.core.designsystem.AnisuFrostedCard
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.kestrelThemeSliderColors
import com.kestrel.core.designsystem.rememberAuraResolvedStyle
import com.kestrel.core.preferences.KizakuSubtitleSwatches
import com.kestrel.core.preferences.SubtitlePrefsStore
import com.kestrel.core.preferences.SubtitleVisualEffect
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.playback.PlaybackSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale

data class SubtitleStylingConfig(
    val fontSizeSp: Int = 20,
    val textColorHex: Long = 0xFFFFFFFF,
    val backgroundOpacity: Float = 0.55f,
    val bottomOffsetDp: Int = 36
)

data class SubtitleApiKeysConfig(
    val defaultLanguage: String = "en",
    val openSubtitlesApiKey: String = "",
    val subDlApiKey: String = "",
    val subSourceApiKey: String = "",
    val autoFetchOnPlay: Boolean = true
)

data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

data class OnlineSubtitleTrack(
    val id: String,
    val label: String,
    val language: String,
    val url: String,
    val source: String,
    val headers: Map<String, String> = emptyMap()
)

private val SRT_VTT_TIMECODE_REGEX = Regex(
    """(?:(\d+):)?(\d{1,2}):(\d{2})[.,](\d{1,3})\s*-->\s*(?:(\d+):)?(\d{1,2}):(\d{2})[.,](\d{1,3})"""
)
private val HTML_TAG_REGEX = Regex("<[^>]+>")
private val IMDB_ID_REGEX = Regex("""tt\d{5,10}""")

fun parseSubtitleCues(rawText: String): List<SubtitleCue> {
    if (rawText.isBlank()) return emptyList()
    val cleaned = rawText
        .removePrefix("\uFEFF")
        .replace("\r\n", "\n")
        .replace('\r', '\n')
    val blocks = cleaned.split(Regex("\n\\s*\n"))
    val parsed = mutableListOf<SubtitleCue>()
    for (block in blocks) {
        val lines = block.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
        if (lines.isEmpty()) continue
        var timeIdx = -1
        var matchResult: MatchResult? = null
        for (i in lines.indices) {
            val match = SRT_VTT_TIMECODE_REGEX.find(lines[i])
            if (match != null) {
                timeIdx = i
                matchResult = match
                break
            }
        }
        if (timeIdx == -1 || matchResult == null) continue
        val startMs = parseTimeMatchToMs(
            hours = matchResult.groupValues[1],
            minutes = matchResult.groupValues[2],
            seconds = matchResult.groupValues[3],
            millis = matchResult.groupValues[4]
        )
        val endMs = parseTimeMatchToMs(
            hours = matchResult.groupValues[5],
            minutes = matchResult.groupValues[6],
            seconds = matchResult.groupValues[7],
            millis = matchResult.groupValues[8]
        )
        if (endMs <= startMs) continue
        val cueText = lines.drop(timeIdx + 1)
            .joinToString("\n") { line ->
                line.replace(HTML_TAG_REGEX, "").trim()
            }
            .trim()
        if (cueText.isNotBlank()) {
            parsed += SubtitleCue(startMs = startMs, endMs = endMs, text = cueText)
        }
    }
    return parsed.sortedBy { it.startMs }
}

private fun parseTimeMatchToMs(
    hours: String,
    minutes: String,
    seconds: String,
    millis: String
): Long {
    val h = hours.toLongOrNull() ?: 0L
    val m = minutes.toLongOrNull() ?: 0L
    val s = seconds.toLongOrNull() ?: 0L
    val msPadded = millis.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
    return (h * 3600L + m * 60L + s) * 1000L + msPadded
}

class KestrelOnlineSubtitleRepository(
    private val okHttpClient: OkHttpClient
) {
    suspend fun searchOnlineSubtitles(
        session: PlaybackSession,
        customQuery: String = ""
    ): List<OnlineSubtitleTrack> = withContext(Dispatchers.IO) {
        val results = mutableListOf<OnlineSubtitleTrack>()
        val seenUrls = mutableSetOf<String>()

        fun addTrack(track: OnlineSubtitleTrack) {
            if (track.url.startsWith("http", ignoreCase = true) && seenUrls.add(track.url)) {
                results += track
            }
        }

        (session.links.subtitles + session.selectedSource.subtitles).forEachIndexed { idx, sub ->
            addTrack(
                OnlineSubtitleTrack(
                    id = "addon_${idx}_${sub.language}",
                    label = sub.label?.takeIf { it.isNotBlank() } ?: sub.language.uppercase(Locale.US),
                    language = sub.language,
                    url = sub.url,
                    source = "Addon",
                    headers = sub.headers
                )
            )
        }

        runCatching {
            val stremioType = when (session.details.type) {
                MediaType.TV_SERIES, MediaType.ANIME, MediaType.OVA -> if (session.selectedEpisode != null) "series" else "movie"
                else -> "movie"
            }
            val imdbId = resolveImdbId(session, stremioType, customQuery)
            if (!imdbId.isNullOrBlank()) {
                val ep = session.selectedEpisode
                val videoId = if (stremioType == "series" && ep != null) {
                    val s = ep.season ?: 1
                    val e = ep.episodeNumber ?: 1
                    "$imdbId:$s:$e"
                } else {
                    imdbId
                }
                val endpoint = "https://opensubtitles-v3.strem.io/subtitles/$stremioType/$videoId.json"
                val body = okHttpClient.newCall(
                    Request.Builder()
                        .url(endpoint)
                        .header("User-Agent", "Mozilla/5.0 (Android) Kestrel/1.0")
                        .get()
                        .build()
                ).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
                }
                if (body.isNotBlank()) {
                    val subsArr = JSONObject(body).optJSONArray("subtitles")
                    if (subsArr != null) {
                        for (i in 0 until subsArr.length().coerceAtMost(35)) {
                            val obj = subsArr.optJSONObject(i) ?: continue
                            val subUrl = obj.optString("url").trim()
                            val lang = obj.optString("lang", "eng").trim().ifBlank { "eng" }
                            val subId = obj.optString("id", "os_$i").trim()
                            val displayLang = Locale.forLanguageTag(lang.take(2)).displayLanguage
                                .takeIf { it.isNotBlank() } ?: lang.uppercase(Locale.US)
                            addTrack(
                                OnlineSubtitleTrack(
                                    id = "os_$subId",
                                    label = "$displayLang ($lang)",
                                    language = lang,
                                    url = subUrl,
                                    source = "OpenSubtitles"
                                )
                            )
                        }
                    }
                }
            }
        }

        results
    }

    suspend fun downloadAndParseSubtitle(
        url: String,
        headers: Map<String, String> = emptyMap()
    ): List<SubtitleCue> = withContext(Dispatchers.IO) {
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Android) Kestrel/1.0")
        headers.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) {
                reqBuilder.header(k, v)
            }
        }
        val raw = okHttpClient.newCall(reqBuilder.get().build()).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        parseSubtitleCues(raw)
    }

    private fun resolveImdbId(
        session: PlaybackSession,
        stremioType: String,
        customQuery: String = ""
    ): String? {
        val cleanQuery = customQuery.trim()
        if (cleanQuery.isNotBlank()) {
            IMDB_ID_REGEX.find(cleanQuery)?.value?.let { return it }
        } else {
            IMDB_ID_REGEX.find(session.details.url)?.value?.let { return it }
            IMDB_ID_REGEX.find(session.details.id)?.value?.let { return it }
        }
        val queryTitle = cleanQuery.ifBlank { session.details.title.trim() }
        val encodedTitle = URLEncoder.encode(queryTitle, "UTF-8")
        val searchUrl = "https://v3-cinemeta.strem.io/catalog/$stremioType/top/search=$encodedTitle.json"
        val body = runCatching {
            okHttpClient.newCall(Request.Builder().url(searchUrl).get().build()).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
            }
        }.getOrNull().orEmpty()
        if (body.isBlank()) return null
        val metas = JSONObject(body).optJSONArray("metas") ?: return null
        val targetYear = session.details.year
        var bestMatch: String? = null
        for (i in 0 until metas.length().coerceAtMost(8)) {
            val meta = metas.optJSONObject(i) ?: continue
            val candidateId = meta.optString("imdb_id").ifBlank { meta.optString("id") }
            if (!candidateId.startsWith("tt")) continue
            if (bestMatch == null) bestMatch = candidateId
            val releaseYear = meta.optString("releaseInfo").take(4).toIntOrNull()
            if (targetYear != null && releaseYear == targetYear) {
                return candidateId
            }
        }
        return bestMatch
    }
}

class KestrelSubtitleTranslatorEngine(
    private val okHttpClient: OkHttpClient
) {
    suspend fun translateSrtOrVttWithin12s(
        cues: List<SubtitleCue>,
        targetLanguageCode: String
    ): List<SubtitleCue> = withContext(Dispatchers.IO) {
        withTimeout(11_500L) {
            val batchSize = 16
            val separator = " ||K_SEP|| "
            val batches = cues.chunked(batchSize)
            val translatedBatches = coroutineScope {
                batches.map { batch ->
                    async {
                        val joined = batch.joinToString("\n$separator\n") {
                            it.text.replace('\n', ' ').trim()
                        }
                        val encoded = URLEncoder.encode(joined, "UTF-8")
                        val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$targetLanguageCode&dt=t&q=$encoded"
                        val req = Request.Builder()
                            .url(url)
                            .header("User-Agent", "Mozilla/5.0 (Android) Kestrel/1.0")
                            .get()
                            .build()
                        val body = okHttpClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) "" else resp.body?.string().orEmpty()
                        }
                        if (body.isBlank()) return@async batch
                        val outer = JSONArray(body)
                        val sentenceArray = outer.getJSONArray(0)
                        val fullTranslated = buildString {
                            for (i in 0 until sentenceArray.length()) {
                                append(sentenceArray.getJSONArray(i).optString(0))
                            }
                        }
                        val parts = fullTranslated.split(Regex("""\|\|\s*K_SEP\s*\|\|"""))
                            .map { it.trim() }
                        batch.mapIndexed { idx, cue ->
                            cue.copy(text = parts.getOrNull(idx)?.takeIf { it.isNotBlank() } ?: cue.text)
                        }
                    }
                }.awaitAll()
            }
            translatedBatches.flatten()
        }
    }
}

private val TRANSLATION_LANGUAGE_OPTIONS = listOf(
    "bn" to "Bengali",
    "hi" to "Hindi",
    "es" to "Spanish",
    "ar" to "Arabic",
    "en" to "English",
    "ja" to "Japanese",
    "fr" to "French",
    "id" to "Indonesian"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InPlayerSubtitleAndTranslatorDrawer(
    okHttpClient: OkHttpClient,
    session: PlaybackSession,
    activeCues: List<SubtitleCue>,
    activeCustomLabel: String?,
    onOnlineCuesLoaded: (String, List<SubtitleCue>) -> Unit,
    onTranslatedCuesReady: (String, List<SubtitleCue>) -> Unit,
    onClearCustomCues: () -> Unit
) {
    val style = rememberAuraResolvedStyle()
    val colors = KestrelTheme.colors
    val accent = style.accent
    val onAccent = style.onAccent
    val scope = rememberCoroutineScope()
    val subPrefs by SubtitlePrefsStore.state.collectAsStateWithLifecycle()

    var targetLang by remember(subPrefs.targetTranslationLang) {
        mutableStateOf(subPrefs.targetTranslationLang)
    }
    var manualSearchQuery by remember(session.details.title) {
        mutableStateOf(session.details.title)
    }
    var onlineTracks by remember { mutableStateOf<List<OnlineSubtitleTrack>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var isTranslating by remember { mutableStateOf(false) }
    var searchStatus by remember { mutableStateOf<String?>(null) }
    var translatorStatus by remember { mutableStateOf<String?>(null) }

    val cardInnerBg = colors.surfaceLow
    val cardInnerBorder = colors.borderSubtle

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Online Subtitle Search Card
        AnisuFrostedCard(blurSettings = style.blurSettings, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Online Subtitle Search", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = style.textPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = manualSearchQuery,
                        onValueChange = { manualSearchQuery = it },
                        placeholder = { Text("Title or IMDb ID (tt...)", fontSize = 12.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = style.textPrimary,
                            unfocusedTextColor = style.textPrimary,
                            focusedBorderColor = accent,
                            unfocusedBorderColor = cardInnerBorder
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(accent)
                            .clickable(enabled = !isSearching) {
                                isSearching = true
                                scope.launch {
                                    val found = runCatching {
                                        KestrelOnlineSubtitleRepository(okHttpClient)
                                            .searchOnlineSubtitles(session, manualSearchQuery)
                                    }.getOrElse { emptyList() }
                                    onlineTracks = found
                                    isSearching = false
                                    searchStatus = if (found.isEmpty()) "No subtitles found." else "${found.size} tracks ready — scroll down to translate"
                                }
                            }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSearching) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = onAccent)
                        } else {
                            Icon(Icons.Rounded.Search, contentDescription = "Search", tint = onAccent)
                        }
                    }
                }
                searchStatus?.let { Text(it, fontSize = 11.5.sp, color = accent, fontWeight = FontWeight.Medium) }
                onlineTracks.take(8).forEach { track ->
                    val isActiveTrack = activeCustomLabel == track.label
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isActiveTrack) accent.copy(alpha = 0.2f) else cardInnerBg)
                            .border(1.dp, if (isActiveTrack) accent else cardInnerBorder, RoundedCornerShape(10.dp))
                            .clickable {
                                scope.launch {
                                    val cues = runCatching {
                                        KestrelOnlineSubtitleRepository(okHttpClient)
                                            .downloadAndParseSubtitle(track.url, track.headers)
                                    }.getOrElse { emptyList() }
                                    if (cues.isNotEmpty()) {
                                        onOnlineCuesLoaded(track.label, cues)
                                    }
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = track.label,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = style.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(track.source, fontSize = 10.5.sp, color = accent, fontWeight = FontWeight.Bold)
                    }
                }
                if (activeCustomLabel != null) {
                    Text(
                        text = "Clear active custom subtitle ($activeCustomLabel)",
                        fontSize = 11.5.sp,
                        color = colors.statusError,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable(onClick = onClearCustomCues)
                    )
                }
            }
        }

        // 2. Subtitle Translator Engine
        AnisuFrostedCard(blurSettings = style.blurSettings, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Instant Subtitle Translator", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = style.textPrimary)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TRANSLATION_LANGUAGE_OPTIONS.forEach { (code, name) ->
                        val selected = targetLang == code
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) accent else cardInnerBg)
                                .border(1.dp, if (selected) accent else cardInnerBorder, RoundedCornerShape(10.dp))
                                .clickable {
                                    targetLang = code
                                    SubtitlePrefsStore.update(subPrefs.copy(targetTranslationLang = code))
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(name, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = if (selected) onAccent else style.textPrimary)
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent)
                        .clickable(enabled = !isTranslating) {
                            isTranslating = true
                            val startMs = System.currentTimeMillis()
                            scope.launch {
                                val res = runCatching {
                                    val repo = KestrelOnlineSubtitleRepository(okHttpClient)
                                    val sourceCues = if (activeCues.isNotEmpty()) {
                                        activeCues
                                    } else {
                                        val candidateTrack = onlineTracks.firstOrNull()
                                            ?: repo.searchOnlineSubtitles(session, manualSearchQuery).also { onlineTracks = it }.firstOrNull()
                                            ?: error("Load an addon/online subtitle track first.")
                                        repo.downloadAndParseSubtitle(candidateTrack.url, candidateTrack.headers)
                                            .takeIf { it.isNotEmpty() }
                                            ?: error("Downloaded subtitle file had no cues.")
                                    }
                                    KestrelSubtitleTranslatorEngine(okHttpClient)
                                        .translateSrtOrVttWithin12s(sourceCues, targetLang)
                                }
                                val elapsedSec = ((System.currentTimeMillis() - startMs) / 100f).toInt() / 10f
                                isTranslating = false
                                res.onSuccess { translated ->
                                    onTranslatedCuesReady(targetLang, translated)
                                    translatorStatus = "Translated ${translated.size} lines ($targetLang) in ${elapsedSec}s"
                                }.onFailure { err ->
                                    translatorStatus = err.message ?: "Translation failed"
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (isTranslating) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = onAccent)
                    } else {
                        Text(
                            text = if (activeCues.isNotEmpty()) "Translate & Load Subtitles" else "Auto-Fetch & Translate Subtitles",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = onAccent
                        )
                    }
                }
                translatorStatus?.let { Text(it, fontSize = 11.5.sp, color = accent, fontWeight = FontWeight.Medium) }
            }
        }

        // 3. Persistent 24+ Subtitle Colors & Effects Studio
        AnisuFrostedCard(blurSettings = style.blurSettings, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Subtitle Appearance (24+ Colors & Effects)", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = style.textPrimary)

                // Live Preview Box
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0B0E14))
                        .padding(vertical = 14.dp, horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val containerMod = when (subPrefs.effect) {
                        SubtitleVisualEffect.FROSTED_BOX -> Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(subPrefs.backgroundColorHex).copy(alpha = subPrefs.backgroundOpacity.coerceIn(0.15f, 0.9f)))
                            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                        SubtitleVisualEffect.CINEMA_PILL -> Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = subPrefs.backgroundOpacity.coerceIn(0.4f, 0.95f)))
                            .padding(horizontal = 14.dp, vertical = 5.dp)
                        else -> Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(subPrefs.backgroundColorHex).copy(alpha = subPrefs.backgroundOpacity.coerceIn(0f, 1f)))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    }
                    val previewShadow = when (subPrefs.effect) {
                        SubtitleVisualEffect.OUTLINE -> Shadow(Color.Black, blurRadius = subPrefs.outlineWidthDp * 2f)
                        SubtitleVisualEffect.DROP_SHADOW -> Shadow(Color.Black.copy(alpha = 0.95f), blurRadius = subPrefs.shadowBlurDp * 1.5f)
                        SubtitleVisualEffect.NEON_GLOW -> Shadow(accent, blurRadius = 14f)
                        else -> null
                    }
                    Box(modifier = containerMod) {
                        Text(
                            text = "Preview subtitle style",
                            style = TextStyle(
                                fontSize = subPrefs.fontSizeSp.coerceIn(13, 24).sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(subPrefs.textColorHex),
                                shadow = previewShadow
                            )
                        )
                    }
                }

                // Visual Effects Chips
                Text("Visual Effect", fontSize = 12.sp, color = style.textSecondary)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SubtitleVisualEffect.entries.forEach { fx ->
                        val active = subPrefs.effect == fx
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) accent else cardInnerBg)
                                .border(1.dp, if (active) accent else cardInnerBorder, RoundedCornerShape(10.dp))
                                .clickable { SubtitlePrefsStore.update(subPrefs.copy(effect = fx)) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = fx.displayName,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (active) onAccent else style.textPrimary
                            )
                        }
                    }
                }

                Text("Font Size (${subPrefs.fontSizeSp}sp)", fontSize = 12.sp, color = style.textSecondary)
                Slider(
                    value = subPrefs.fontSizeSp.toFloat(),
                    valueRange = 14f..34f,
                    onValueChange = { SubtitlePrefsStore.update(subPrefs.copy(fontSizeSp = it.toInt())) },
                    colors = kestrelThemeSliderColors()
                )

                Text("Background Opacity (${(subPrefs.backgroundOpacity * 100).toInt()}%)", fontSize = 12.sp, color = style.textSecondary)
                Slider(
                    value = subPrefs.backgroundOpacity,
                    valueRange = 0f..1f,
                    onValueChange = { SubtitlePrefsStore.update(subPrefs.copy(backgroundOpacity = it)) },
                    colors = kestrelThemeSliderColors()
                )

                Text("Text Color (24 Swatches)", fontSize = 12.sp, color = style.textSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    KizakuSubtitleSwatches.textSwatches24.forEach { swatch ->
                        val isSelected = subPrefs.textColorHex == swatch.hex
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(swatch.hex))
                                .border(
                                    width = if (isSelected) 2.5.dp else 1.dp,
                                    color = if (isSelected) accent else cardInnerBorder,
                                    shape = CircleShape
                                )
                                .clickable { SubtitlePrefsStore.update(subPrefs.copy(textColorHex = swatch.hex)) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(Icons.Outlined.Check, contentDescription = swatch.name, tint = Color.Black, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }

                Text("Background Color", fontSize = 12.sp, color = style.textSecondary)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    KizakuSubtitleSwatches.backgroundSwatches.forEach { swatch ->
                        val isSelected = subPrefs.backgroundColorHex == swatch.hex
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(swatch.hex))
                                .border(
                                    width = if (isSelected) 2.5.dp else 1.dp,
                                    color = if (isSelected) accent else cardInnerBorder,
                                    shape = CircleShape
                                )
                                .clickable { SubtitlePrefsStore.update(subPrefs.copy(backgroundColorHex = swatch.hex)) }
                        )
                    }
                }
            }
        }
    }
}
