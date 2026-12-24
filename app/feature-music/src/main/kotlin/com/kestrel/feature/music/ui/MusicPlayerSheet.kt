// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.music.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.VolumeDown
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.StreamMetadataParser
import com.kestrel.feature.music.model.AudioQualityOption
import com.kestrel.feature.music.model.EqPreset
import com.kestrel.feature.music.model.LyricsState
import com.kestrel.feature.music.model.MusicAppearanceStore
import com.kestrel.feature.music.model.MusicPlayerStyle
import com.kestrel.feature.music.model.MusicPlayerUiState
import com.kestrel.feature.music.model.MusicRepeatMode
import com.kestrel.feature.music.model.MusicTrack
import com.kestrel.feature.music.model.upgradeMusicArtworkUrl
import com.kestrel.feature.music.player.MusicPlaybackController
import java.util.Locale

private enum class PhonePlayerSubPanel {
    NONE,
    QUEUE,
    EQUALIZER
}

@Composable
fun MusicMiniPlayerBar(
    state: MusicPlayerUiState,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = state.currentTrack ?: return
    val colors = KestrelTheme.colors
    val progress = if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surface.copy(alpha = 0.96f))
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
            .clickable(onClick = onExpand)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = rememberKestrelImageRequest(
                    upgradeMusicArtworkUrl(track.thumbnailUrl, 240),
                    width = 120,
                    height = 120
                ),
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = colors.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    color = colors.textSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onTogglePlayPause) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    contentDescription = if (state.isPlaying) "Pause" else "Play",
                    tint = colors.textPrimary
                )
            }
            IconButton(onClick = onSkipNext) {
                Icon(
                    imageVector = Icons.Outlined.SkipNext,
                    contentDescription = "Skip Next",
                    tint = colors.textPrimary
                )
            }
        }
        LinearProgressIndicator(
            progress = { progress },
            color = colors.accent,
            trackColor = colors.surfaceHigh,
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicPlayerSheet(
    controller: MusicPlaybackController,
    playerState: MusicPlayerUiState,
    lyricsState: LyricsState,
    onDismiss: () -> Unit,
    onOpenStudioEqualizer: (() -> Unit)? = null
) {
    val track = playerState.currentTrack ?: return
    val colors = KestrelTheme.colors
    val context = LocalContext.current

    LaunchedEffect(context) {
        MusicAppearanceStore.ensureInitialized(context)
    }
    val appearance by MusicAppearanceStore.settings.collectAsStateWithLifecycle()

    var activePanel by remember { mutableStateOf(PhonePlayerSubPanel.NONE) }
    var showOptionsSheet by remember { mutableStateOf(false) }
    var showQualitySheet by remember { mutableStateOf(false) }
    var showAudioDetailsSheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var showArtist by remember { mutableStateOf(false) }

    BackHandler(enabled = true) {
        when {
            showQualitySheet -> showQualitySheet = false
            showAudioDetailsSheet -> showAudioDetailsSheet = false
            showSleepTimerSheet -> showSleepTimerSheet = false
            showOptionsSheet -> showOptionsSheet = false
            showArtist -> showArtist = false
            showLyrics -> showLyrics = false
            activePanel != PhonePlayerSubPanel.NONE -> activePanel = PhonePlayerSubPanel.NONE
            else -> onDismiss()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (appearance.playerStyle != MusicPlayerStyle.AURA_DEFAULT) {
            StyledMusicPlayerHost(
                style = appearance.playerStyle,
                controller = controller,
                playerState = playerState,
                lyricsState = lyricsState,
                onDismiss = onDismiss,
                onOpenOptions = { showOptionsSheet = true },
                onOpenSleepTimer = { showSleepTimerSheet = true },
                onOpenStudioEqualizer = onOpenStudioEqualizer,
                onOpenLyrics = { showLyrics = true },
                onOpenArtist = { showArtist = true }
            )
        } else {
            val bgBrush = Brush.verticalGradient(
                listOf(
                    colors.surfaceHigh.copy(alpha = 0.96f),
                    colors.surfaceLow,
                    Color(0xFF050608)
                )
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(bgBrush)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceHigh.copy(alpha = 0.72f))
                            .border(1.dp, colors.borderSubtle, CircleShape)
                    ) {
                        Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Close", tint = colors.textPrimary)
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = playerState.sourceLabel.uppercase(),
                            color = colors.textSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = playerState.audioCodecLabel,
                            color = colors.accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                    IconButton(
                        onClick = { showOptionsSheet = true },
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceHigh.copy(alpha = 0.72f))
                            .border(1.dp, colors.borderSubtle, CircleShape)
                    ) {
                        Icon(Icons.Outlined.MoreHoriz, contentDescription = "Options", tint = colors.textPrimary)
                    }
                }

                // Mode Switch: Audio / Video
                if (playerState.hasVideoStream || playerState.isVideoMode) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .clip(CircleShape)
                            .background(colors.surfaceHigh.copy(alpha = 0.72f))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(false to "Audio", true to "Video").forEach { (isVid, label) ->
                            val selected = playerState.isVideoMode == isVid
                            Text(
                                text = label,
                                color = if (selected) colors.onAccent else colors.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) colors.accent else Color.Transparent)
                                    .clickable { controller.setVideoMode(isVid) }
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // Center Stage (Artwork / Video / Sub-Panel)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = activePanel,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "player_panel"
                    ) { panel ->
                        when (panel) {
                            PhonePlayerSubPanel.NONE -> {
                                if (playerState.isVideoMode) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f)
                                            .clip(RoundedCornerShape(22.dp))
                                            .border(1.dp, colors.borderStrong, RoundedCornerShape(22.dp))
                                            .background(Color.Black),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        MusicVideoSurface(
                                            exoPlayer = controller.ensurePlayerInitialized(),
                                            centerCrop = false,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (playerState.isResolvingVideo || playerState.isResolvingStream || playerState.isBuffering) {
                                            CircularProgressIndicator(color = colors.accent)
                                        }
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(0.92f)
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(24.dp))
                                            .background(colors.surface)
                                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(24.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        AsyncImage(
                                            model = rememberKestrelImageRequest(
                                                upgradeMusicArtworkUrl(track.thumbnailUrl, 1200),
                                                width = 960,
                                                height = 960
                                            ),
                                            contentDescription = track.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (playerState.isResolvingStream || playerState.isBuffering) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(Color.Black.copy(alpha = 0.35f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                CircularProgressIndicator(color = colors.accent)
                                            }
                                        }
                                    }
                                }
                            }
                            PhonePlayerSubPanel.QUEUE -> PhoneQueuePanel(
                                queue = playerState.queue,
                                currentIndex = playerState.queueIndex,
                                onSelect = { controller.playFromQueueIndex(it) },
                                onMoveUp = { idx -> if (idx > 0) controller.moveQueueItem(idx, idx - 1) },
                                onRemove = { controller.removeFromQueue(it) }
                            )
                            PhonePlayerSubPanel.EQUALIZER -> PhoneEqualizerPanel(
                                playerState = playerState,
                                controller = controller,
                                onOpenStudioEqualizer = onOpenStudioEqualizer
                            )
                        }
                    }
                }

                // Track Info & Actions
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                color = colors.textPrimary,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = track.artist,
                                modifier = Modifier.clickable { showArtist = true },
                                color = colors.textSecondary,
                                fontSize = 14.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { showQualitySheet = true },
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceHigh.copy(alpha = 0.82f))
                        ) {
                            Icon(
                                Icons.Outlined.Download,
                                contentDescription = "Download",
                                tint = if (track.isDownloaded) colors.statusSuccess else colors.textPrimary
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        IconButton(
                            onClick = { controller.toggleCurrentTrackLike() },
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(if (playerState.isCurrentLiked) colors.accentDim else colors.surfaceHigh.copy(alpha = 0.82f))
                        ) {
                            Icon(
                                if (playerState.isCurrentLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = "Favorite",
                                tint = if (playerState.isCurrentLiked) colors.accent else colors.textPrimary
                            )
                        }
                    }

                    // Seekbar
                    val dur = playerState.durationMs.coerceAtLeast(1L)
                    Column {
                        Slider(
                            value = (playerState.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f),
                            onValueChange = { controller.seekTo((it * dur).toLong()) },
                            colors = SliderDefaults.colors(
                                thumbColor = colors.accent,
                                activeTrackColor = colors.accent,
                                inactiveTrackColor = colors.surfaceHigh
                            )
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(fmtPlayerMs(playerState.positionMs), color = colors.textSecondary, fontSize = 12.sp)
                            Text(fmtPlayerMs(playerState.durationMs), color = colors.textSecondary, fontSize = 12.sp)
                        }
                    }

                    // Transport Controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { controller.toggleShuffle() }) {
                            Icon(
                                Icons.Outlined.Shuffle,
                                contentDescription = "Shuffle",
                                tint = if (playerState.shuffleEnabled) colors.accent else colors.textSecondary
                            )
                        }
                        IconButton(onClick = { controller.skipPrevious() }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Outlined.SkipPrevious, contentDescription = "Previous", tint = colors.textPrimary, modifier = Modifier.size(34.dp))
                        }
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(colors.accent)
                                .clickable { controller.togglePlayPause() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (playerState.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                contentDescription = if (playerState.isPlaying) "Pause" else "Play",
                                tint = colors.onAccent,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                        IconButton(onClick = { controller.skipNext() }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Outlined.SkipNext, contentDescription = "Next", tint = colors.textPrimary, modifier = Modifier.size(34.dp))
                        }
                        IconButton(onClick = { controller.cycleRepeatMode() }) {
                            Icon(
                                if (playerState.repeatMode == MusicRepeatMode.ONE) Icons.Outlined.RepeatOne else Icons.Outlined.Repeat,
                                contentDescription = "Repeat",
                                tint = if (playerState.repeatMode != MusicRepeatMode.OFF) colors.accent else colors.textSecondary
                            )
                        }
                    }

                    // Volume Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.surfaceHigh.copy(alpha = 0.72f))
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                            .padding(horizontal = 12.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.VolumeDown, null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                        Slider(
                            value = playerState.volumeLevel,
                            onValueChange = { controller.setVolumeLevel(it) },
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = colors.accent,
                                activeTrackColor = colors.accent,
                                inactiveTrackColor = colors.surface
                            )
                        )
                        Icon(Icons.Outlined.VolumeUp, null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                    }

                    // Bottom Panel Tabs (Lyrics / Queue / EQ)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.surfaceHigh.copy(alpha = 0.72f))
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        PlayerSubPanelChip(Icons.Outlined.Lyrics, "Lyrics", showLyrics) { showLyrics = true }
                        PlayerSubPanelChip(Icons.AutoMirrored.Outlined.QueueMusic, "Queue", activePanel == PhonePlayerSubPanel.QUEUE) {
                            activePanel = if (activePanel == PhonePlayerSubPanel.QUEUE) PhonePlayerSubPanel.NONE else PhonePlayerSubPanel.QUEUE
                        }
                        PlayerSubPanelChip(Icons.Outlined.GraphicEq, "EQ", activePanel == PhonePlayerSubPanel.EQUALIZER) {
                            activePanel = if (activePanel == PhonePlayerSubPanel.EQUALIZER) PhonePlayerSubPanel.NONE else PhonePlayerSubPanel.EQUALIZER
                        }
                        PlayerSubPanelChip(Icons.Outlined.Person, "Singer", showArtist) { showArtist = true }
                    }

                    val notice = playerState.errorMessage ?: playerState.statusNotice
                    if (!notice.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape)
                                .background(if (playerState.errorMessage != null) colors.statusError else colors.surfaceHigh)
                                .border(1.dp, colors.borderStrong, CircleShape)
                                .clickable { controller.clearStatusNotice() }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = notice,
                                color = if (playerState.errorMessage != null) Color.White else colors.textPrimary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (showLyrics) {
            MusicLyricsScreen(
                track = track,
                playerState = playerState,
                lyricsState = lyricsState,
                controller = controller,
                onOpenOptions = { showOptionsSheet = true },
                onClose = { showLyrics = false }
            )
        }
        if (showArtist) {
            MusicArtistScreen(track = track, controller = controller, onClose = { showArtist = false })
        }

        // Shared Modal Bottom Sheets (work identically for Default Aura AND all 11 Styled Players)
        if (showOptionsSheet) {
            ModalBottomSheet(
                onDismissRequest = { showOptionsSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = colors.surfaceLow,
                contentColor = colors.textPrimary
            ) {
                PlayerOptionsSheetContent(
                    track = track,
                    sleepTimerRemainingMs = playerState.sleepTimerRemainingMs,
                    onDownload = {
                        showOptionsSheet = false
                        showQualitySheet = true
                    },
                    onAudioDetails = {
                        showOptionsSheet = false
                        showAudioDetailsSheet = true
                    },
                    onSleepTimer = {
                        showOptionsSheet = false
                        showSleepTimerSheet = true
                    },
                    onOpenEqualizer = onOpenStudioEqualizer?.let { eq ->
                        {
                            showOptionsSheet = false
                            eq()
                        }
                    },
                    onCopyLink = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("Track", "https://music.youtube.com/watch?v=${track.videoId}"))
                        showOptionsSheet = false
                    }
                )
            }
        }

        if (showQualitySheet) {
            ModalBottomSheet(
                onDismissRequest = { showQualitySheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = colors.surfaceLow,
                contentColor = colors.textPrimary
            ) {
                AudioQualityDownloadContent(
                    options = playerState.audioQualityOptions,
                    onSelectOption = { opt ->
                        controller.downloadCurrentTrack(opt)
                        showQualitySheet = false
                    }
                )
            }
        }

        if (showAudioDetailsSheet) {
            ModalBottomSheet(
                onDismissRequest = { showAudioDetailsSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = colors.surfaceLow,
                contentColor = colors.textPrimary
            ) {
                AudioDetailsContent(track = track, playerState = playerState)
            }
        }

        if (showSleepTimerSheet) {
            ModalBottomSheet(
                onDismissRequest = { showSleepTimerSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = colors.surfaceLow,
                contentColor = colors.textPrimary
            ) {
                SleepTimerContent(
                    remainingMs = playerState.sleepTimerRemainingMs,
                    onSelectMinutes = { mins ->
                        controller.setSleepTimerMinutes(mins)
                        showSleepTimerSheet = false
                    }
                )
            }
        }
    }
}

@Composable
private fun PlayerSubPanelChip(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) colors.accentDim else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) colors.accent else colors.textSecondary,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            color = if (selected) colors.accent else colors.textSecondary,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun PhoneQueuePanel(
    queue: List<MusicTrack>,
    currentIndex: Int,
    onSelect: (Int) -> Unit,
    onMoveUp: (Int) -> Unit,
    onRemove: (String) -> Unit
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surface.copy(alpha = 0.88f))
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(22.dp))
            .padding(14.dp)
    ) {
        Text(
            text = "Up Next (${queue.size})",
            color = colors.textPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
        )
        if (queue.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Queue is empty.", color = colors.textSecondary, fontSize = 13.5.sp)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(queue, key = { idx, t -> "q_${idx}_${t.videoId}" }) { idx, track ->
                    val current = idx == currentIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (current) colors.accentDim else Color.Transparent)
                            .clickable { onSelect(idx) }
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = rememberKestrelImageRequest(
                                upgradeMusicArtworkUrl(track.thumbnailUrl, 200),
                                width = 110,
                                height = 110
                            ),
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surfaceHigh)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                color = if (current) colors.accent else colors.textPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = if (current) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = track.artist,
                                color = colors.textSecondary,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (idx > 0) {
                            IconButton(onClick = { onMoveUp(idx) }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = "Move Up", tint = colors.textSecondary)
                            }
                        }
                        IconButton(onClick = { onRemove(track.videoId) }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Outlined.Close, contentDescription = "Remove", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneEqualizerPanel(
    playerState: MusicPlayerUiState,
    controller: MusicPlaybackController,
    onOpenStudioEqualizer: (() -> Unit)?
) {
    val colors = KestrelTheme.colors
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surface.copy(alpha = 0.88f))
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(22.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (onOpenStudioEqualizer != null) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.accent.copy(alpha = 0.16f))
                        .border(1.dp, colors.accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .clickable(onClick = onOpenStudioEqualizer)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Open 10-Band Studio EQ", color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("Full DSP rack, reverb & presets", color = colors.textSecondary, fontSize = 11.5.sp)
                    }
                    Icon(Icons.Outlined.GraphicEq, null, tint = colors.accent)
                }
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(EqPreset.entries, key = { it.name }) { preset ->
                    val selected = playerState.eqPreset == preset
                    Text(
                        text = preset.label,
                        color = if (selected) colors.onAccent else colors.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (selected) colors.accent else colors.surfaceHigh)
                            .clickable { controller.selectEqPreset(preset) }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }
        items(playerState.eqBands, key = { "eq_${it.index}" }) { band ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(band.freqLabel, color = colors.textSecondary, fontSize = 11.5.sp, modifier = Modifier.width(48.dp))
                Slider(
                    value = band.levelDb,
                    onValueChange = { controller.setEqBandLevel(band.index, it) },
                    valueRange = band.minDb..band.maxDb,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = colors.accent,
                        activeTrackColor = colors.accent,
                        inactiveTrackColor = colors.surfaceHigh
                    )
                )
                Text(
                    text = String.format(Locale.US, "%+.0fdB", band.levelDb),
                    color = colors.textPrimary,
                    fontSize = 11.5.sp,
                    modifier = Modifier.width(44.dp),
                    textAlign = TextAlign.End
                )
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Bass Boost", color = colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("${(playerState.bassBoostStrength * 100).toInt()}%", color = colors.accent, fontSize = 12.sp)
                }
                Slider(
                    value = playerState.bassBoostStrength,
                    onValueChange = { controller.setBassBoost(it) },
                    colors = SliderDefaults.colors(
                        thumbColor = colors.accent,
                        activeTrackColor = colors.accent,
                        inactiveTrackColor = colors.surfaceHigh
                    )
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Loudness Enhancer", color = colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("+${playerState.loudnessGainDb.toInt()} dB", color = colors.accent, fontSize = 12.sp)
                }
                Slider(
                    value = playerState.loudnessGainDb,
                    onValueChange = { controller.setLoudnessGain(it) },
                    valueRange = 0f..12f,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.accent,
                        activeTrackColor = colors.accent,
                        inactiveTrackColor = colors.surfaceHigh
                    )
                )
            }
        }
    }
}

@Composable
private fun PlayerOptionsSheetContent(
    track: MusicTrack,
    sleepTimerRemainingMs: Long?,
    onDownload: () -> Unit,
    onAudioDetails: () -> Unit,
    onSleepTimer: () -> Unit,
    onOpenEqualizer: (() -> Unit)?,
    onCopyLink: () -> Unit
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(track.title, color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(track.artist, color = colors.textSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
        ) {
            OptionRow(Icons.Outlined.Download, if (track.isDownloaded) "Downloaded Offline" else "Download Audio Quality", if (track.isDownloaded) colors.statusSuccess else colors.accent, onDownload)
            HorizontalDivider(color = colors.borderSubtle)
            OptionRow(Icons.Outlined.Info, "Audio Details & Codec", colors.textPrimary, onAudioDetails)
            HorizontalDivider(color = colors.borderSubtle)
            OptionRow(
                Icons.Outlined.Timer,
                if (sleepTimerRemainingMs != null) "Sleep Timer (${fmtPlayerMs(sleepTimerRemainingMs)})" else "Sleep Timer",
                if (sleepTimerRemainingMs != null) colors.accent else colors.textPrimary,
                onSleepTimer
            )
            if (onOpenEqualizer != null) {
                HorizontalDivider(color = colors.borderSubtle)
                OptionRow(Icons.Outlined.GraphicEq, "Studio Equalizer", colors.accent, onOpenEqualizer)
            }
            HorizontalDivider(color = colors.borderSubtle)
            OptionRow(Icons.Outlined.ContentCopy, "Copy Track Link", colors.textPrimary, onCopyLink)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun OptionRow(icon: ImageVector, label: String, iconTint: Color, onClick: () -> Unit) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = iconTint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, color = colors.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun AudioQualityDownloadContent(
    options: List<AudioQualityOption>,
    onSelectOption: (AudioQualityOption?) -> Unit
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.HighQuality, null, tint = colors.accent)
            Text("Download Audio Quality", color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        Text("Select the best bitrate available for offline storage.", color = colors.textSecondary, fontSize = 12.5.sp)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .border(1.dp, colors.accent, RoundedCornerShape(16.dp))
                .clickable { onSelectOption(null) }
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Best Available (Recommended)", color = colors.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                Text("Automatically picks highest Hi-Res stream", color = colors.textSecondary, fontSize = 12.sp)
            }
            Icon(Icons.Outlined.Download, null, tint = colors.accent)
        }

        options.forEachIndexed { idx, opt ->
            val isBest = idx == 0
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isBest) colors.accentDim.copy(alpha = 0.55f) else colors.surface)
                    .border(1.dp, if (isBest) colors.accent else colors.borderSubtle, RoundedCornerShape(16.dp))
                    .clickable { onSelectOption(opt) }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(opt.label, color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text(
                            opt.qualityBadge,
                            color = colors.onAccent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.accent)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    val meta = buildString {
                        append("${opt.codecLabel} • ${opt.bitrateKbps} kbps")
                        if (opt.contentLengthBytes > 0L) {
                            append(" • ${StreamMetadataParser.formatBytes(opt.contentLengthBytes)}")
                        }
                    }
                    Text(meta, color = colors.textSecondary, fontSize = 12.sp)
                }
                Icon(Icons.Outlined.CheckCircle, null, tint = if (isBest) colors.accent else colors.textSecondary)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun AudioDetailsContent(track: MusicTrack, playerState: MusicPlayerUiState) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Audio Stream Details", color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AudioDetailRow("Track", track.title)
            AudioDetailRow("Artist", track.artist)
            AudioDetailRow("Codec", playerState.audioCodecLabel)
            AudioDetailRow("Bitrate", if (playerState.audioBitrateKbps > 0) "${playerState.audioBitrateKbps} kbps" else "Adaptive")
            AudioDetailRow("Sample Rate", "${playerState.audioSampleRateHz / 1000} kHz")
            AudioDetailRow("Channels", if (playerState.audioChannels >= 2) "Stereo (${playerState.audioChannels}ch)" else "Mono")
            if (playerState.audioContentLengthBytes > 0L) {
                AudioDetailRow("Stream Size", StreamMetadataParser.formatBytes(playerState.audioContentLengthBytes))
            }
            if (!playerState.videoQualityLabel.isNullOrBlank()) {
                AudioDetailRow("Video Quality", playerState.videoQualityLabel)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun AudioDetailRow(label: String, value: String) {
    val colors = KestrelTheme.colors
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text = label, color = colors.textSecondary, fontSize = 13.sp)
        Text(text = value, color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SleepTimerContent(remainingMs: Long?, onSelectMinutes: (Int) -> Unit) {
    val colors = KestrelTheme.colors
    val presets = listOf(0 to "Off", 15 to "15 minutes", 30 to "30 minutes", 45 to "45 minutes", 60 to "1 hour")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Sleep Timer", color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            if (remainingMs != null) {
                Text(fmtPlayerMs(remainingMs), color = colors.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
        presets.forEach { (mins, label) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                    .clickable { onSelectMinutes(mins) }
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = label, color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Icon(Icons.Outlined.Timer, null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

private fun fmtPlayerMs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val mins = totalSec / 60
    val secs = totalSec % 60
    return String.format(Locale.US, "%d:%02d", mins, secs)
}
