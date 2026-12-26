// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.AnisuFrostedCard
import com.kestrel.core.designsystem.AtelierPageStageBackdrop
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.preferences.KestrelAtelierStore
import com.kestrel.domain.model.AnisuUiRedesignSettings
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.FrostedBlurSettings
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.playback.PlaybackSession

/**
 * Portrait Player Style ("StreamHub Portrait").
 * Matches KizaKu's native app background (`AtelierPageStageBackdrop` + `KestrelTheme.colors.canvas`)
 * and `AnisuFrostedCard` glass panels across Black / White / Purple / Custom Accent themes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KizakuStreamHubPortraitPlayer(
    session: PlaybackSession,
    isPlaying: Boolean,
    isMuted: Boolean,
    positionMs: Long,
    durationMs: Long,
    activeAudioLabel: String,
    activeSubtitleLabel: String,
    videoSurface: @Composable () -> Unit,
    onBack: () -> Unit,
    onEnterLandscape: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onToggleMute: () -> Unit,
    onSeekToFraction: (Float) -> Unit,
    onOpenAudioOnly: () -> Unit,
    onOpenSubtitlesOnly: () -> Unit,
    onOpenColorShaders: () -> Unit,
    onSelectSource: (StreamSource) -> Unit,
    onSelectEpisode: (Episode) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val atelier by KestrelAtelierStore.state.collectAsStateWithLifecycle()
    val blurSettings = FrostedBlurSettings.PixelOsDefault

    // Video controls stay hidden until the video is tapped, then fade after a few seconds.
    var showControls by remember { mutableStateOf(false) }
    var controlsNonce by remember { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(showControls, controlsNonce, isPlaying) {
        if (showControls && isPlaying) {
            kotlinx.coroutines.delay(3_500L)
            showControls = false
        }
    }
    var audioFilter by remember { mutableStateOf("All") }
    var expandMultiAudio by remember { mutableStateOf(true) }
    var expandMoreSources by remember { mutableStateOf(false) }
    var expandSynopsis by remember { mutableStateOf(false) }

    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val allStreams = remember(session) {
        (listOf(session.selectedSource) + session.links.streams).distinctBy { it.id }
    }
    val multiAudioStreams = remember(allStreams) {
        allStreams.filter { it.audioTags.isNotEmpty() || it.languageTag?.contains("multi", ignoreCase = true) == true }
            .ifEmpty { allStreams.take(3) }
    }
    val unlabelledStreams = remember(allStreams) {
        allStreams.filterNot { it in multiAudioStreams }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
    ) {
        if (atelier.chroma.stageEnabled) {
            AtelierPageStageBackdrop(
                settings = AnisuUiRedesignSettings(amoledBlack = false),
                dynamicTintColor = colors.accent
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // 1. Portrait Player Top Brand Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceLow.copy(alpha = 0.85f))
                        .border(1.dp, colors.borderSubtle, CircleShape)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Minimize", tint = colors.textPrimary, modifier = Modifier.size(20.dp))
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceLow.copy(alpha = 0.85f))
                        .border(1.dp, colors.borderSubtle, CircleShape)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                }
            }

            // 2. 16:9 Top Video Container
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color(0xFF1A1E24))
            ) {
                videoSurface()

                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null
                        ) { showControls = !showControls }
                )

                if (showControls) Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(colors.accent.copy(alpha = 0.88f))
                        .clickable(onClick = onTogglePlayPause),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = "Play/Pause",
                        tint = colors.onAccent,
                        modifier = Modifier.size(30.dp)
                    )
                }

                // Bottom Compact Seekbar & Controls
                if (showControls) Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color(0xFF282D35).copy(alpha = 0.66f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                        contentDescription = "Mute",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp).clickable(onClick = onToggleMute)
                    )
                    Slider(
                        value = progress,
                        onValueChange = { controlsNonce++; onSeekToFraction(it) },
                        colors = SliderDefaults.colors(
                            thumbColor = colors.accent,
                            activeTrackColor = colors.accent,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Outlined.OpenInFull,
                        contentDescription = "Fullscreen",
                        tint = colors.accent,
                        modifier = Modifier.size(18.dp).clickable(onClick = onEnterLandscape)
                    )
                }
            }

            // 3. Scrollable Frosted Below-Video Cards
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Now Playing Frosted Card
                item(key = "portrait_now_playing") {
                    AnisuFrostedCard(
                        blurSettings = blurSettings,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(44.dp)
                                    .clip(CircleShape)
                                    .background(colors.accent)
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("NOW PLAYING", color = colors.accent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                Text(
                                    text = "${session.details.title} • E${session.selectedEpisode?.episodeNumber ?: 1}",
                                    color = colors.textPrimary,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${session.selectedSource.providerName} • ${session.selectedSource.qualityLabel}",
                                    color = colors.textSecondary,
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                    }
                }

                // Dedicated Separate Action Row (Audio | Subtitles | Anime4K)
                item(key = "portrait_separate_tools") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PortraitToolChip(Icons.Outlined.Audiotrack, "Audio ($activeAudioLabel)", blurSettings, onOpenAudioOnly, Modifier.weight(1f))
                        PortraitToolChip(Icons.Outlined.Subtitles, "Subs ($activeSubtitleLabel)", blurSettings, onOpenSubtitlesOnly, Modifier.weight(1f))
                        PortraitToolChip(Icons.Outlined.Tune, "Anime4K", blurSettings, onOpenColorShaders, Modifier.weight(0.9f))
                    }
                }

                // Audio Language Filter Chips
                item(key = "portrait_audio_filter_chips") {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("All", "Multi audio", "Unlabelled").forEach { chip ->
                            val active = audioFilter == chip
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (active) colors.accent else colors.surfaceLow.copy(alpha = 0.85f))
                                    .border(1.dp, if (active) colors.accent else colors.borderSubtle, CircleShape)
                                    .clickable { audioFilter = chip }
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text(chip, color = if (active) colors.onAccent else colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Expandable "Dub · Multi audio" Server Card
                if (audioFilter != "Unlabelled") {
                    item(key = "portrait_multi_audio_accordion") {
                        ServerAccordionCard(
                            title = "Dub · Multi audio",
                            count = multiAudioStreams.size,
                            expanded = expandMultiAudio,
                            sources = multiAudioStreams,
                            activeSourceId = session.selectedSource.id,
                            blurSettings = blurSettings,
                            onToggleExpand = { expandMultiAudio = !expandMultiAudio },
                            onSelectSource = onSelectSource
                        )
                    }
                }

                // Expandable "More sources" Server Card
                if (audioFilter != "Multi audio") {
                    item(key = "portrait_more_sources_accordion") {
                        ServerAccordionCard(
                            title = "More sources",
                            count = unlabelledStreams.size,
                            expanded = expandMoreSources,
                            sources = unlabelledStreams,
                            activeSourceId = session.selectedSource.id,
                            blurSettings = blurSettings,
                            onToggleExpand = { expandMoreSources = !expandMoreSources },
                            onSelectSource = onSelectSource
                        )
                    }
                }

                // Genres & Expandable Synopsis
                item(key = "portrait_synopsis") {
                    AnisuFrostedCard(
                        blurSettings = blurSettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandSynopsis = !expandSynopsis }
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (session.details.tags.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    session.details.tags.take(4).forEach { tag ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(colors.surface.copy(alpha = 0.72f))
                                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Text(tag, color = colors.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                            Text(
                                text = session.details.plot ?: "Streaming in KizaKu Portrait Mode.",
                                color = colors.textSecondary,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                maxLines = if (expandSynopsis) Int.MAX_VALUE else 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Postered Episodes List
                if (session.details.episodes.isNotEmpty()) {
                    item(key = "portrait_eps_header") {
                        Text(
                            text = "Episodes (${session.details.episodes.size})",
                            color = colors.textPrimary,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    items(session.details.episodes, key = { "portrait_ep_${it.id}" }) { ep ->
                        val active = ep.id == session.selectedEpisode?.id
                        AnisuFrostedCard(
                            blurSettings = blurSettings,
                            baseTint = if (active) colors.accentDim else Color.Unspecified,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectEpisode(ep) }
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(
                                    model = rememberKestrelImageRequest(ep.posterUrl ?: session.details.backdropUrl, session.details.posterHeaders),
                                    contentDescription = ep.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .width(116.dp)
                                        .aspectRatio(16f / 9f)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = "E${ep.episodeNumber ?: 1} • ${ep.name}",
                                        color = colors.textPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${ep.runtimeMinutes ?: 24} min",
                                        color = colors.textSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PortraitToolChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    blurSettings: FrostedBlurSettings,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    AnisuFrostedCard(
        blurSettings = blurSettings,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = label, tint = colors.accent, modifier = Modifier.size(15.dp))
            Text(
                text = " $label",
                color = colors.textPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ServerAccordionCard(
    title: String,
    count: Int,
    expanded: Boolean,
    sources: List<StreamSource>,
    activeSourceId: String,
    blurSettings: FrostedBlurSettings,
    onToggleExpand: () -> Unit,
    onSelectSource: (StreamSource) -> Unit
) {
    val colors = KestrelTheme.colors
    AnisuFrostedCard(
        blurSettings = blurSettings,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onToggleExpand),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Dns, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                    Text("$title ($count)", color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                }
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = "Expand",
                    tint = colors.textSecondary
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    sources.forEach { src ->
                        val active = src.id == activeSourceId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) colors.accentDim else colors.surface.copy(alpha = 0.72f))
                                .border(1.dp, if (active) colors.accent else colors.borderSubtle, RoundedCornerShape(12.dp))
                                .clickable { onSelectSource(src) }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${src.providerName} • ${src.extractorName}", color = colors.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                Text("${src.qualityLabel} • ${src.format.name}", color = colors.textSecondary, fontSize = 11.sp)
                            }
                            if (active) {
                                Text("Playing", color = colors.accent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            }
        }
    }
}
