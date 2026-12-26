// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StayCurrentPortrait
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.preferences.KizakuLandscapePlayerStyle
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.playback.PlaybackSession
import java.util.Locale

enum class KizakuPlayerDrawerKind {
    NONE,
    AUDIO_ONLY,
    SUBTITLES_ONLY,
    EPISODES_POSTER,
    SOURCES_SERVERS
}

/**
 * Clean Landscape Player HUD for both Capsule Dock Pro & Theater Clean Bar styles:
 *  - Overlapping "+85 Skip OP" pill removed for clutter-free playback
 *  - Vertical Brightness & Volume bars are hidden by default (only appear during edge drag)
 *  - Strictly separate menus: Audio opens ONLY Audio; Subtitles opens ONLY Subtitles;
 *    Episodes opens postered episodes w/ metadata; Sources opens server cards; Anime4K opens horizontal bar.
 */
@Composable
fun KizakuUnifiedPlayerHud(
    visible: Boolean,
    isLocked: Boolean,
    hudStyle: KizakuLandscapePlayerStyle,
    session: PlaybackSession,
    isPlaying: Boolean,
    isBuffering: Boolean = false,
    positionMs: Long,
    durationMs: Long,
    playbackSpeed: Float,
    aspectLabel: String,
    activeAudioLabel: String,
    activeSubtitleLabel: String,
    hasPreviousEpisode: Boolean,
    hasNextEpisode: Boolean,
    activeSkipSegment: SkipSegment?,
    onBack: () -> Unit,
    onSwitchToPortrait: () -> Unit,
    onToggleLock: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekByMs: (Long) -> Unit,
    onSeekToFraction: (Float) -> Unit,
    onSkipSegment: (SkipSegment) -> Unit,
    onPreviousEpisode: () -> Unit,
    onNextEpisode: () -> Unit,
    onSelectEpisode: (Episode) -> Unit,
    onSelectSource: (StreamSource) -> Unit,
    onOpenColorShadersDrawer: () -> Unit,
    onOpenAudioOnly: () -> Unit,
    onOpenSubtitlesOnly: () -> Unit,
    onOpenEpisodesOnly: () -> Unit,
    onOpenSourcesOnly: () -> Unit,
    onOpenSpeedSheet: () -> Unit,
    onCycleAspectRatio: () -> Unit,
    onEnterPip: () -> Unit
) {
    val colors = KestrelTheme.colors
    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF282D35).copy(alpha = 0.56f),
                            Color(0xFF1F2329).copy(alpha = 0.14f),
                            Color(0xFF262B33).copy(alpha = 0.64f)
                        )
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            if (isLocked) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clip(CircleShape)
                        .background(colors.accent)
                        .clickable(onClick = onToggleLock)
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Outlined.LockOpen, contentDescription = "Unlock", tint = colors.onAccent, modifier = Modifier.size(16.dp))
                        Text("Unlock", color = colors.onAccent, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                return@Box
            }

            // TOP BAR
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    HudCircleButton(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onBack)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = session.selectedEpisode?.name?.ifBlank { session.details.title } ?: session.details.title,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (hudStyle == KizakuLandscapePlayerStyle.CAPSULE_DOCK_PRO) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "${session.details.title} • Ep ${session.selectedEpisode?.episodeNumber ?: 1}",
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                HudBadge(session.selectedSource.qualityLabel, colors.accent, colors.onAccent)
                                HudBadge("HW+", Color.White.copy(alpha = 0.16f), Color.White)
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    HudCircleButton(Icons.Outlined.Tune, "Anime4K & Color", onOpenColorShadersDrawer, highlight = true)
                    HudCircleButton(Icons.Outlined.Lock, "Lock", onToggleLock)
                    HudCircleButton(Icons.Outlined.StayCurrentPortrait, "Portrait", onSwitchToPortrait)
                    HudCircleButton(Icons.Outlined.PictureInPictureAlt, "PiP", onEnterPip)
                }
            }

            // CENTER TRANSPORT CONTROLS
            Row(
                modifier = Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(if (hudStyle == KizakuLandscapePlayerStyle.CAPSULE_DOCK_PRO) 20.dp else 28.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hudStyle == KizakuLandscapePlayerStyle.CAPSULE_DOCK_PRO && hasPreviousEpisode) {
                    HudCircleButton(Icons.Outlined.SkipPrevious, "Previous", onPreviousEpisode, sizeDp = 44)
                }
                HudCircleButton(Icons.Outlined.Replay10, "Back 15s", { onSeekByMs(-15_000L) }, sizeDp = 46)
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(colors.accent)
                        .clickable(onClick = onTogglePlayPause),
                    contentAlignment = Alignment.Center
                ) {
                    if (isBuffering) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(30.dp),
                            strokeWidth = 3.dp,
                            color = colors.onAccent
                        )
                    } else {
                        Icon(
                            imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = colors.onAccent,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
                HudCircleButton(Icons.Outlined.Forward10, "Forward 15s", { onSeekByMs(15_000L) }, sizeDp = 46)
                if (hudStyle == KizakuLandscapePlayerStyle.CAPSULE_DOCK_PRO && hasNextEpisode) {
                    HudCircleButton(Icons.Outlined.SkipNext, "Next", onNextEpisode, sizeDp = 44)
                }
            }

            // BOTTOM DOCK
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Only show active timed segment skip pill when stream specifies an OP/ED marker (never hardcoded "+85 Skip OP")
                if (hudStyle == KizakuLandscapePlayerStyle.THEATER_CLEAN_BAR || activeSkipSegment != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hudStyle == KizakuLandscapePlayerStyle.THEATER_CLEAN_BAR) {
                            Column {
                                Text(session.details.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                                Text(
                                    text = listOfNotNull(session.details.year?.toString(), "E${session.selectedEpisode?.episodeNumber ?: 1}").joinToString(" • "),
                                    color = Color.White.copy(alpha = 0.72f),
                                    fontSize = 11.5.sp
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.width(1.dp))
                        }

                        if (activeSkipSegment != null) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.accent)
                                    .clickable { onSkipSegment(activeSkipSegment) }
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text(activeSkipSegment.label, color = colors.onAccent, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }

                // Chapter-Marked Seekbar (Capsule Dock) / Full-Width Bar (Theater Clean)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(formatDurationHms(positionMs), color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Slider(
                            value = progress,
                            onValueChange = onSeekToFraction,
                            colors = SliderDefaults.colors(
                                thumbColor = colors.accent,
                                activeTrackColor = colors.accent,
                                inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                            )
                        )
                        if (hudStyle == KizakuLandscapePlayerStyle.CAPSULE_DOCK_PRO) {
                            Canvas(modifier = Modifier.fillMaxWidth().height(8.dp)) {
                                listOf(0.08f, 0.19f, 0.84f, 0.94f).forEach { marker ->
                                    val x = size.width * marker
                                    drawCircle(color = Color.White, radius = 3.dp.toPx(), center = Offset(x, size.height / 2f))
                                }
                            }
                        }
                    }
                    Text(formatDurationHms(durationMs), color = Color.White.copy(alpha = 0.85f), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }

                // SEPARATE MENU DOCK
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HudDockMenuPill(Icons.Outlined.VideoLibrary, "Episodes", onOpenEpisodesOnly)
                    HudDockMenuPill(Icons.Outlined.Audiotrack, "Audio ($activeAudioLabel)", onOpenAudioOnly)
                    HudDockMenuPill(Icons.Outlined.Subtitles, "Subtitles ($activeSubtitleLabel)", onOpenSubtitlesOnly)
                    HudDockMenuPill(Icons.Outlined.Dns, "Sources", onOpenSourcesOnly)
                    HudDockMenuPill(Icons.Outlined.Tune, "Anime4K", onOpenColorShadersDrawer)
                    HudDockMenuPill(Icons.Outlined.Speed, "${playbackSpeed}x", onOpenSpeedSheet)
                    HudDockMenuPill(Icons.Outlined.AspectRatio, aspectLabel, onCycleAspectRatio)
                }
            }
        }
    }
}

/**
 * Separate Audio-Only Sheet (Audio button opens ONLY Audio tracks).
 */
@Composable
fun KizakuSeparateAudioSheet(
    audioTracks: List<String>,
    selectedAudio: String,
    onSelectAudio: (String) -> Unit,
    onClose: () -> Unit,
    internalEngineLabel: String? = null,
    isBackupEngineActive: Boolean = false,
    onToggleInternalEngine: (() -> Unit)? = null
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(360.dp)
            .clip(RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp))
            .background(Color(0xFF252930).copy(alpha = 0.94f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp))
            .navigationBarsPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Audio Tracks", color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            HudCircleButton(Icons.Outlined.Close, "Close", onClose, sizeDp = 34)
        }
        if (onToggleInternalEngine != null && !internalEngineLabel.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isBackupEngineActive) colors.accentDim else colors.surfaceLow)
                    .border(
                        1.dp,
                        if (isBackupEngineActive) colors.accent else colors.borderSubtle,
                        RoundedCornerShape(14.dp)
                    )
                    .clickable(onClick = onToggleInternalEngine)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Engine: $internalEngineLabel",
                        color = colors.textPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isBackupEngineActive) {
                            "Backup FFmpeg+ active · Tap to switch back"
                        } else {
                            "Tamil / dub silent? Tap to switch to FFmpeg+"
                        },
                        color = colors.textSecondary,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "Switch",
                    color = colors.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(audioTracks, key = { idx, track -> "$idx:$track" }) { _, track ->
                val active = track == selectedAudio
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) colors.accentDim else colors.surfaceLow)
                        .border(1.dp, if (active) colors.accent else colors.borderSubtle, RoundedCornerShape(14.dp))
                        .clickable { onSelectAudio(track) }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(track, color = colors.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    RadioButton(selected = active, onClick = { onSelectAudio(track) }, colors = RadioButtonDefaults.colors(selectedColor = colors.accent))
                }
            }
        }
    }
}

/**
 * Separate Subtitles-Only Sheet with "Source" | "Embedded" | "Online" tabs.
 */
@Composable
fun KizakuSeparateSubtitlesSheet(
    sourceSubtitles: List<String>,
    selectedSubtitle: String,
    onSelectSubtitle: (String) -> Unit,
    onClose: () -> Unit,
    onlineContent: @Composable () -> Unit
) {
    val colors = KestrelTheme.colors
    var subTab by remember { mutableStateOf("Source") }

    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(400.dp)
            .clip(RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp))
            .background(Color(0xFF252930).copy(alpha = 0.94f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp))
            .navigationBarsPadding()
            .imePadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Subtitle Settings", color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            HudCircleButton(Icons.Outlined.Close, "Close", onClose, sizeDp = 34)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(colors.surfaceLow)
                .border(1.dp, colors.borderSubtle, CircleShape)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf("Source", "Embedded", "Online").forEach { tab ->
                val active = subTab == tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(if (active) colors.accent else Color.Transparent)
                        .clickable { subTab = tab }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tab,
                        color = if (active) colors.onAccent else colors.textSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (subTab == "Online") {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "online_subtitle_drawer") { onlineContent() }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(listOf("Off / None") + sourceSubtitles, key = { idx, track -> "$idx:$track" }) { _, track ->
                    val active = track == selectedSubtitle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) colors.accentDim else colors.surfaceLow)
                            .border(1.dp, if (active) colors.accent else colors.borderSubtle, RoundedCornerShape(14.dp))
                            .clickable { onSelectSubtitle(track) }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(track, color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text(if (subTab == "Source") "Current Stream" else "Embedded MKV Track", color = colors.textSecondary, fontSize = 11.sp)
                        }
                        if (active) Icon(Icons.Outlined.Check, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

/**
 * In-Player Postered Episodes Sheet with S/E, runtime, IMDb rating & plot.
 */
@Composable
fun KizakuPosteredEpisodesSheet(
    session: PlaybackSession,
    onSelectEpisode: (Episode) -> Unit,
    onClose: () -> Unit
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(420.dp)
            .clip(RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp))
            .background(Color(0xFF252930).copy(alpha = 0.94f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp))
            .navigationBarsPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Episodes (${session.details.episodes.size})", color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            HudCircleButton(Icons.Outlined.Close, "Close", onClose, sizeDp = 34)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(session.details.episodes, key = { idx, ep -> "$idx:${ep.id}:${ep.dataUrl.hashCode()}" }) { _, ep ->
                val active = ep.id == session.selectedEpisode?.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (active) colors.accentDim else colors.surfaceLow)
                        .border(1.dp, if (active) colors.accent else colors.borderSubtle, RoundedCornerShape(16.dp))
                        .clickable { onSelectEpisode(ep) }
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AsyncImage(
                        model = rememberKestrelImageRequest(ep.posterUrl ?: session.details.backdropUrl, session.details.posterHeaders),
                        contentDescription = ep.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(120.dp)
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
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${ep.runtimeMinutes ?: 24}m", color = colors.textSecondary, fontSize = 11.sp)
                            ep.rating?.let { r ->
                                Icon(Icons.Outlined.Star, contentDescription = null, tint = colors.accent, modifier = Modifier.size(12.dp))
                                Text(String.format(Locale.US, "%.1f", r), color = colors.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (!ep.description.isNullOrBlank()) {
                            Text(ep.description.orEmpty(), color = colors.textSecondary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/**
 * In-Player Sources & Servers Sheet with provider filter chips & Playing badge.
 */
@Composable
fun KizakuSourcesFilterSheet(
    sources: List<StreamSource>,
    activeSourceId: String,
    onSelectSource: (StreamSource) -> Unit,
    onClose: () -> Unit
) {
    val colors = KestrelTheme.colors
    val providers = remember(sources) { listOf("All") + sources.map { it.providerName }.distinct() }
    var filterProvider by remember { mutableStateOf("All") }
    val filtered = remember(sources, filterProvider) {
        if (filterProvider == "All") sources else sources.filter { it.providerName == filterProvider }
    }

    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(400.dp)
            .clip(RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp))
            .background(Color(0xFF252930).copy(alpha = 0.94f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp))
            .navigationBarsPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Stream Sources (${filtered.size})", color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            HudCircleButton(Icons.Outlined.Close, "Close", onClose, sizeDp = 34)
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(providers, key = { idx, prov -> "$idx:$prov" }) { _, prov ->
                val active = filterProvider == prov
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (active) colors.accent else colors.surfaceLow)
                        .border(1.dp, if (active) colors.accent else colors.borderSubtle, CircleShape)
                        .clickable { filterProvider = prov }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(prov, color = if (active) colors.onAccent else colors.textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(
                items = filtered,
                key = { idx, src -> "$idx:${src.providerId}:${src.id}:${src.url.hashCode()}" },
                contentType = { _, _ -> "source_row" }
            ) { _, src ->
                val active = src.id == activeSourceId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) colors.accentDim else colors.surfaceLow)
                        .border(1.dp, if (active) colors.accent else colors.borderSubtle, RoundedCornerShape(14.dp))
                        .clickable { onSelectSource(src) }
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${src.providerName} • ${src.extractorName}", color = colors.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                        Text("${src.qualityLabel} • ${src.format.name} • ${src.languageTag ?: "Original"}", color = colors.textSecondary, fontSize = 11.5.sp)
                    }
                    if (active) HudBadge("Playing", colors.accent, colors.onAccent)
                }
            }
        }
    }
}

@Composable
private fun HudCircleButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    sizeDp: Int = 38,
    highlight: Boolean = false
) {
    val colors = KestrelTheme.colors
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(if (highlight) colors.accentDim else Color(0xFF3A3F47).copy(alpha = 0.64f))
            .border(1.dp, if (highlight) colors.accentBorder else Color.White.copy(alpha = 0.24f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = if (highlight) colors.accent else Color.White, modifier = Modifier.size((sizeDp * 0.48f).dp))
    }
}

@Composable
private fun HudBadge(text: String, bg: Color, fg: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(text, color = fg, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun HudDockMenuPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color(0xFF31363E).copy(alpha = 0.80f))
            .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(icon, contentDescription = label, tint = colors.accent, modifier = Modifier.size(15.dp))
        Text(label, color = colors.textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun formatDurationHms(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}
