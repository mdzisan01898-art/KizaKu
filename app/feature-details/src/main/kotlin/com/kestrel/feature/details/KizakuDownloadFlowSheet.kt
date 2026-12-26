// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.details

import android.content.Context
import android.os.StatFs
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.StreamMetadataParser
import com.kestrel.domain.model.StreamSource
import java.util.Locale

enum class KizakuDownloadScope(val title: String) {
    THIS_EPISODE("This episode only"),
    ALL_EPISODES("All episodes"),
    EPISODE_RANGE("Episode range"),
    NEXT_FIVE("Next 5 episodes")
}

/**
 * Single-screen Download sheet styled natively with KestrelTheme.colors:
 * - Download header + title + metadata pills ([Best (up to)], [Movie/Episode], [Source: ...])
 * - Live free storage readout via StatFs
 * - Segmented [Offline copy | Permanent] toggle
 * - Auto-delete timer pills (Never, 1 day, 3 days, 7 days, 14 days)
 * - Quality chips (Best, Up to 1080p, Up to 720p, Up to 480p, Up to 360p)
 * - Subtitles chips (None, English, Save all the source has)
 * - Expandable server picker (all resolved live mirrors) + Refresh
 * - Expandable "Where it goes and tips"
 * - "Don't ask again" switch (persisted in SharedPreferences)
 * - Full-width accent Download button + Download settings / Cancel actions
 */
@Composable
fun KizakuDownloadFlowSheet(
    title: String,
    targetEpisode: Episode?,
    allEpisodes: List<Episode>,
    streams: List<StreamSource>,
    isResolving: Boolean,
    errorMessage: String?,
    onRefreshSources: () -> Unit,
    onDismiss: () -> Unit,
    onStartDownloads: (
        episodesToQueue: List<Episode>,
        source: StreamSource?,
        qualityLabel: String,
        subtitleLang: String,
        permanentStorage: Boolean,
        autoDeleteDays: String,
        audioLabel: String
    ) -> Unit,
    isMovie: Boolean = false,
    sourceNameHint: String? = null,
    onOpenDownloadSettings: (() -> Unit)? = null
) {
    val colors = KestrelTheme.colors
    val context = LocalContext.current
    val prefs = remember(context) {
        context.applicationContext.getSharedPreferences("kizaku_download_sheet_prefs", Context.MODE_PRIVATE)
    }

    var permanentStorage by remember { mutableStateOf(prefs.getBoolean("permanent", false)) }
    var autoDeleteTimer by remember { mutableStateOf(prefs.getString("auto_delete", "Never") ?: "Never") }
    var selectedQuality by remember { mutableStateOf(prefs.getString("quality", "Best") ?: "Best") }
    var selectedAudioLang by remember { mutableStateOf(prefs.getString("audio_lang", "Auto") ?: "Auto") }
    var selectedSubLang by remember { mutableStateOf(prefs.getString("subtitles", "None") ?: "None") }
    var dontAskAgain by remember { mutableStateOf(prefs.getBoolean("dont_ask_again", false)) }
    var showTips by remember { mutableStateOf(false) }
    var showServers by remember { mutableStateOf(false) }
    var selectedSourceId by remember(streams, selectedAudioLang, selectedQuality) {
        mutableStateOf(pickBestStreamForSelection(streams, selectedQuality, selectedAudioLang)?.id ?: "")
    }

    val freeSpaceLabel = remember(context) {
        runCatching {
            val st = StatFs(context.filesDir.absolutePath)
            val gb = st.availableBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
            String.format(Locale.US, "%.1f GB free", gb)
        }.getOrNull() ?: "Checking storage…"
    }

    val audioOptions = remember(streams) {
        val detected = streams.mapNotNull { src ->
            val tag = detectDownloadAudioCategory(src)
            if (tag == "Original") null else tag
        }.distinct()
        (listOf("Auto", "English (Dub)", "Subbed") + detected).distinct()
    }
    val orderedStreams = remember(streams, selectedQuality, selectedAudioLang) {
        sortStreamsForDownloadSelection(streams, selectedQuality, selectedAudioLang)
    }
    val matchingAudioCount = remember(streams, selectedAudioLang) {
        if (selectedAudioLang == "Auto") streams.size
        else streams.count { matchesDownloadAudioCategory(it, selectedAudioLang) }
    }
    val chosenSource = orderedStreams.firstOrNull { it.id == selectedSourceId }
        ?: pickBestStreamForSelection(streams, selectedQuality, selectedAudioLang)
        ?: orderedStreams.firstOrNull()

    val effectiveEpisode = targetEpisode ?: allEpisodes.firstOrNull()
    val mediaLabel = when {
        isMovie -> "Movie"
        effectiveEpisode?.season != null && effectiveEpisode.episodeNumber != null ->
            "S${effectiveEpisode.season}E${effectiveEpisode.episodeNumber}"
        effectiveEpisode?.episodeNumber != null -> "Episode ${effectiveEpisode.episodeNumber}"
        else -> "Episode"
    }
    val displaySource = chosenSource?.providerName?.takeIf { it.isNotBlank() }
        ?: sourceNameHint?.takeIf { it.isNotBlank() }
        ?: if (isResolving) "Scanning…" else "Auto"
    val qualityChipText = if (selectedQuality == "Best") "Best (up to)" else selectedQuality

    val accentTint = colors.accent
    val pillBg = colors.surfaceHigh.copy(alpha = 0.85f)
    val selectedPillBg = accentTint.copy(alpha = 0.24f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 6.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        // Header row: circular download icon + title + subtitle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(accentTint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Download,
                    contentDescription = null,
                    tint = accentTint,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (isMovie) "Download this movie" else "Download this episode",
                    color = colors.textPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = title,
                    color = colors.textSecondary,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Metadata pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DownloadMetaPill(text = qualityChipText, bg = pillBg, ink = colors.textPrimary)
            DownloadMetaPill(text = mediaLabel, bg = pillBg, ink = colors.textPrimary)
            DownloadMetaPill(text = "Source: $displaySource", bg = pillBg, ink = colors.textPrimary)
        }

        // Free space readout
        Text(
            text = "Size: shown in Downloads when it starts • $freeSpaceLabel",
            color = colors.textSecondary,
            fontSize = 12.5.sp
        )

        // Segmented Offline copy / Permanent toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(24.dp))
                .padding(3.dp)
        ) {
            listOf(false to "Offline copy", true to "Permanent").forEach { (isPerm, label) ->
                val active = permanentStorage == isPerm
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(21.dp))
                        .background(if (active) selectedPillBg else Color.Transparent)
                        .clickable {
                            permanentStorage = isPerm
                            prefs.edit().putBoolean("permanent", isPerm).apply()
                        }
                        .padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isPerm) Icons.Outlined.PushPin else Icons.Outlined.Schedule,
                        contentDescription = null,
                        tint = if (active) colors.textPrimary else colors.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = label,
                        color = if (active) colors.textPrimary else colors.textSecondary,
                        fontSize = 13.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold
                    )
                }
            }
        }

        // Auto-delete timer row
        AnimatedVisibility(visible = !permanentStorage) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Stays until you delete it. Pick a timer to clean it up by itself.",
                    color = colors.textSecondary,
                    fontSize = 12.5.sp
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Never", "1 day", "3 days", "7 days", "14 days").forEach { timer ->
                        val active = autoDeleteTimer == timer
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) selectedPillBg else Color.Transparent)
                                .border(
                                    width = if (active) 1.dp else 0.dp,
                                    color = if (active) accentTint.copy(alpha = 0.4f) else Color.Transparent,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    autoDeleteTimer = timer
                                    prefs.edit().putString("auto_delete", timer).apply()
                                }
                                .padding(horizontal = 13.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = timer,
                                color = if (active) colors.textPrimary else colors.textSecondary,
                                fontSize = 13.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        // Quality for this download
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Quality for this download",
                color = colors.textPrimary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold
            )
            val qualities = listOf("Best", "Up to 1080p", "Up to 720p", "Up to 480p", "Up to 360p")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                qualities.take(3).forEach { q ->
                    DownloadSelectChip(
                        label = q,
                        selected = selectedQuality == q,
                        accent = accentTint,
                        selectedBg = selectedPillBg,
                        textPrimary = colors.textPrimary,
                        textSecondary = colors.textSecondary,
                        onClick = {
                            selectedQuality = q
                            selectedSourceId = pickBestStreamForSelection(streams, q, selectedAudioLang)?.id ?: selectedSourceId
                            prefs.edit().putString("quality", q).apply()
                        }
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                qualities.drop(3).forEach { q ->
                    DownloadSelectChip(
                        label = q,
                        selected = selectedQuality == q,
                        accent = accentTint,
                        selectedBg = selectedPillBg,
                        textPrimary = colors.textPrimary,
                        textSecondary = colors.textSecondary,
                        onClick = {
                            selectedQuality = q
                            selectedSourceId = pickBestStreamForSelection(streams, q, selectedAudioLang)?.id ?: selectedSourceId
                            prefs.edit().putString("quality", q).apply()
                        }
                    )
                }
            }
        }

        // Audio Language (Dub / English / Subbed / etc.)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Audio language",
                color = colors.textPrimary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                audioOptions.forEach { lang ->
                    DownloadSelectChip(
                        label = lang,
                        selected = selectedAudioLang == lang,
                        accent = accentTint,
                        selectedBg = selectedPillBg,
                        textPrimary = colors.textPrimary,
                        textSecondary = colors.textSecondary,
                        onClick = {
                            selectedAudioLang = lang
                            selectedSourceId = pickBestStreamForSelection(streams, selectedQuality, lang)?.id ?: selectedSourceId
                            prefs.edit().putString("audio_lang", lang).apply()
                        }
                    )
                }
            }
            if (selectedAudioLang != "Auto" && streams.isNotEmpty() && matchingAudioCount == 0 && !isResolving) {
                Text(
                    text = "No $selectedAudioLang server found yet among ${streams.size} source(s). Expand Server below or tap Refresh.",
                    color = colors.statusWarning,
                    fontSize = 11.5.sp
                )
            }
        }

        // Subtitles
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Subtitles",
                color = colors.textPrimary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("None", "English", "Save all the source has").forEach { sub ->
                    DownloadSelectChip(
                        label = sub,
                        selected = selectedSubLang == sub,
                        accent = accentTint,
                        selectedBg = selectedPillBg,
                        textPrimary = colors.textPrimary,
                        textSecondary = colors.textSecondary,
                        onClick = {
                            selectedSubLang = sub
                            prefs.edit().putString("subtitles", sub).apply()
                        }
                    )
                }
            }
        }

        // Server picker expander (shows real resolved servers + refresh)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { showServers = !showServers }
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Dns, contentDescription = null, tint = accentTint, modifier = Modifier.size(16.dp))
                Text(
                    text = if (isResolving && streams.isEmpty()) "Finding servers…" else "Server (${streams.size}): ${chosenSource?.extractorName ?: "Auto"}",
                    color = colors.textPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isResolving) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), color = accentTint, strokeWidth = 2.dp)
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Refresh servers",
                        tint = accentTint,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable(onClick = onRefreshSources)
                    )
                }
                Icon(
                    imageVector = if (showServers) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        AnimatedVisibility(visible = showServers) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!errorMessage.isNullOrBlank() && streams.isEmpty()) {
                    Text(errorMessage, color = colors.statusError, fontSize = 12.sp)
                }
                orderedStreams.take(16).forEach { src ->
                    val active = chosenSource?.id == src.id
                    val audioTag = detectDownloadAudioCategory(src)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) selectedPillBg else colors.surface)
                            .border(1.dp, if (active) accentTint.copy(alpha = 0.5f) else colors.borderSubtle, RoundedCornerShape(12.dp))
                            .clickable { selectedSourceId = src.id }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${src.providerName} • ${src.extractorName}",
                                color = colors.textPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = listOfNotNull(
                                    src.qualityLabel,
                                    src.format.name,
                                    audioTag,
                                    src.languageTag?.takeIf { !it.equals(audioTag, ignoreCase = true) }
                                ).joinToString(" • "),
                                color = colors.textSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (active) {
                            Icon(Icons.Outlined.Check, contentDescription = null, tint = accentTint, modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }
        }

        // Expandable "Where it goes and tips"
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { showTips = !showTips }
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Where it goes and tips",
                color = colors.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Icon(
                imageVector = if (showTips) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
        AnimatedVisibility(visible = showTips) {
            Text(
                text = if (permanentStorage) {
                    "Saved permanently in Library → Downloads. It will not be auto-removed until you delete it."
                } else {
                    "Saved in app offline storage for quick playback without internet. Auto-delete clears expired copies automatically."
                },
                color = colors.textSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
        }

        // Don't ask again toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    dontAskAgain = !dontAskAgain
                    prefs.edit().putBoolean("dont_ask_again", dontAskAgain).apply()
                },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Don't ask again",
                color = colors.textSecondary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium
            )
            Switch(
                checked = dontAskAgain,
                onCheckedChange = {
                    dontAskAgain = it
                    prefs.edit().putBoolean("dont_ask_again", it).apply()
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = colors.onAccent,
                    checkedTrackColor = accentTint,
                    uncheckedThumbColor = colors.textSecondary,
                    uncheckedTrackColor = colors.surface
                )
            )
        }

        // Primary full-width Download CTA button
        val canStart = chosenSource != null
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (canStart) accentTint else accentTint.copy(alpha = 0.45f))
                .clickable(enabled = canStart || !isResolving) {
                    if (canStart) {
                        val effectiveAudioLabel = if (selectedAudioLang != "Auto" && chosenSource != null && matchesDownloadAudioCategory(chosenSource, selectedAudioLang)) {
                            selectedAudioLang
                        } else {
                            chosenSource?.let { detectDownloadAudioCategory(it) } ?: selectedAudioLang
                        }
                        onStartDownloads(
                            listOfNotNull(effectiveEpisode),
                            chosenSource,
                            selectedQuality.removePrefix("Up to "),
                            selectedSubLang,
                            permanentStorage,
                            autoDeleteTimer,
                            effectiveAudioLabel
                        )
                    } else {
                        onRefreshSources()
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                if (isResolving && !canStart) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = colors.onAccent, strokeWidth = 2.2.dp)
                    Text("Finding servers…", color = colors.onAccent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Outlined.Download, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(20.dp))
                    Text(
                        text = if (canStart) "Download" else "Retry server search",
                        color = colors.onAccent,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Footer row: Download settings | Cancel
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Download settings",
                color = accentTint,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { showServers = !showServers; onOpenDownloadSettings?.invoke() }
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            )
            Text(
                text = "Cancel",
                color = colors.textSecondary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun DownloadMetaPill(text: String, bg: Color, ink: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = text,
            color = ink,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun DownloadSelectChip(
    label: String,
    selected: Boolean,
    accent: Color,
    selectedBg: Color,
    textPrimary: Color,
    textSecondary: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) selectedBg else Color.Transparent)
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = if (selected) accent.copy(alpha = 0.45f) else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Text(
            text = label,
            color = if (selected) textPrimary else textSecondary,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

private fun detectDownloadAudioCategory(source: StreamSource): String {
    val raw = buildString {
        append(source.extractorName)
        append(' ')
        append(source.qualityLabel)
        append(' ')
        append(source.languageTag.orEmpty())
        append(' ')
        append(source.audioTags.joinToString(" "))
        append(' ')
        append(source.providerName)
        append(' ')
        append(source.url)
    }.lowercase(Locale.US)
    return when {
        raw.contains("dual audio") || raw.contains("dual-audio") || raw.contains("multi audio") || raw.contains("multi-audio") -> "Dual Audio"
        Regex("\\b(dub|dubbed|eng[\\s_-]?dub|english[\\s_-]?audio|en[\\s_-]?dub)\\b").containsMatchIn(raw) -> "English (Dub)"
        Regex("\\b(hindi|hin)\\b").containsMatchIn(raw) -> "Hindi"
        Regex("\\b(bengali|bangla)\\b").containsMatchIn(raw) -> "Bengali"
        Regex("\\b(tamil|telugu|spanish|latino|french|vf)\\b").containsMatchIn(raw) ->
            StreamMetadataParser.parseLanguage(source)
        Regex("\\b(sub|subbed|esub|jpn|japanese|vostfr|raw)\\b").containsMatchIn(raw) -> "Subbed"
        Regex("\\b(english|eng)\\b").containsMatchIn(raw) && !raw.contains("sub") -> "English (Dub)"
        else -> "Original"
    }
}

private fun matchesDownloadAudioCategory(source: StreamSource, requestedAudio: String): Boolean {
    if (requestedAudio == "Auto") return true
    val cat = detectDownloadAudioCategory(source)
    val raw = "${source.extractorName} ${source.qualityLabel} ${source.languageTag.orEmpty()} ${source.audioTags.joinToString(" ")} ${source.providerName} ${source.url}".lowercase(Locale.US)
    return when {
        requestedAudio.equals("English (Dub)", ignoreCase = true) ->
            cat == "English (Dub)" ||
                cat == "Dual Audio" ||
                Regex("\\b(dub|dubbed|eng[\\s_-]?dub|english[\\s_-]?dub|english[\\s_-]?audio)\\b").containsMatchIn(raw)
        requestedAudio.equals("Subbed", ignoreCase = true) ->
            cat == "Subbed" || cat == "Dual Audio" || Regex("\\b(sub|subbed|jpn|japanese|raw)\\b").containsMatchIn(raw)
        else -> cat.equals(requestedAudio, ignoreCase = true) || raw.contains(requestedAudio.lowercase(Locale.US))
    }
}

private fun sortStreamsForDownloadSelection(
    streams: List<StreamSource>,
    selectedQuality: String,
    selectedAudioLang: String
): List<StreamSource> {
    if (streams.size <= 1) return streams
    val target = when {
        selectedQuality.contains("1080") -> 1080
        selectedQuality.contains("720") -> 720
        selectedQuality.contains("480") -> 480
        selectedQuality.contains("360") -> 360
        else -> Int.MAX_VALUE
    }
    return streams.sortedWith(
        compareByDescending<StreamSource> { matchesDownloadAudioCategory(it, selectedAudioLang) }
            .thenByDescending { src ->
                val h = parseQualityHeight(src.qualityLabel)
                when {
                    target == Int.MAX_VALUE -> h
                    h in 1..target -> 10_000 + h
                    else -> -kotlin.math.abs(h - target)
                }
            }
            .thenByDescending { it.qualityScore }
    )
}

private fun pickBestStreamForSelection(
    streams: List<StreamSource>,
    selectedQuality: String,
    selectedAudioLang: String
): StreamSource? = sortStreamsForDownloadSelection(streams, selectedQuality, selectedAudioLang).firstOrNull()

private fun parseQualityHeight(label: String?): Int {
    if (label.isNullOrBlank()) return 0
    return Regex("(\\d{3,4})p", RegexOption.IGNORE_CASE)
        .find(label)?.groupValues?.get(1)?.toIntOrNull()
        ?: if (label.contains("4k", true)) 2160 else 0
}
