// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.music.ui

import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.feature.music.model.LyricsState
import com.kestrel.feature.music.model.MusicPlayerStyle
import com.kestrel.feature.music.model.MusicPlayerUiState
import com.kestrel.feature.music.model.MusicRepeatMode
import com.kestrel.feature.music.model.MusicTrack
import com.kestrel.feature.music.model.upgradeMusicArtworkUrl
import com.kestrel.feature.music.player.MusicPlaybackController
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class StyledOverlayDrawer { NONE, QUEUE }

@Composable
fun StyledMusicPlayerHost(
    style: MusicPlayerStyle,
    controller: MusicPlaybackController,
    playerState: MusicPlayerUiState,
    lyricsState: LyricsState,
    onDismiss: () -> Unit,
    onOpenOptions: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenStudioEqualizer: (() -> Unit)? = null,
    onOpenLyrics: () -> Unit = {},
    onOpenArtist: () -> Unit = {}
) {
    val track = playerState.currentTrack ?: return
    var drawer by remember { mutableStateOf(StyledOverlayDrawer.NONE) }

    val progress = remember(playerState.positionMs, playerState.durationMs) {
        if (playerState.durationMs > 0L) {
            (playerState.positionMs.toFloat() / playerState.durationMs.toFloat()).coerceIn(0f, 1f)
        } else 0f
    }

    val seekToFraction: (Float) -> Unit = { frac ->
        if (playerState.durationMs > 0L) {
            controller.seekTo((frac.coerceIn(0f, 1f) * playerState.durationMs).toLong())
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().consumeWindowInsets(WindowInsets.navigationBars)) {
        when (style) {
            MusicPlayerStyle.NEON_CARD -> NeonCardPlayerView(
                track = track, playerState = playerState, progress = progress,
                controller = controller, onDismiss = onDismiss, onOpenOptions = onOpenOptions,
                onSeek = seekToFraction, onOpenLyrics = onOpenLyrics
            )
            MusicPlayerStyle.STUDIO_CHAPTERS -> StudioChaptersPlayerView(
                track = track, playerState = playerState, progress = progress,
                controller = controller, onDismiss = onDismiss, onOpenOptions = onOpenOptions,
                onSeek = seekToFraction,
                onOpenQueue = { drawer = StyledOverlayDrawer.QUEUE }
            )
            MusicPlayerStyle.VINYL_CATALOG -> VinylCatalogPlayerView(
                track = track, playerState = playerState, progress = progress,
                controller = controller, onDismiss = onDismiss, onOpenOptions = onOpenOptions,
                onSeek = seekToFraction,
                onOpenQueue = { drawer = StyledOverlayDrawer.QUEUE },
                onOpenLyrics = onOpenLyrics
            )
            MusicPlayerStyle.FROSTED_SKY -> FrostedSkyPlayerView(
                track = track, playerState = playerState, progress = progress,
                controller = controller, onDismiss = onDismiss, onOpenOptions = onOpenOptions,
                onSeek = seekToFraction, onOpenLyrics = onOpenLyrics
            )
            MusicPlayerStyle.CHARCOAL_WHEEL -> CharcoalWheelPlayerView(
                track = track, playerState = playerState, progress = progress,
                controller = controller, onDismiss = onDismiss, onOpenOptions = onOpenOptions,
                onSeek = seekToFraction, onOpenQueue = { drawer = StyledOverlayDrawer.QUEUE }
            )
            MusicPlayerStyle.ORBITAL_DARK -> OrbitalDarkPlayerView(
                track = track, playerState = playerState, progress = progress,
                controller = controller, onDismiss = onDismiss, onOpenOptions = onOpenOptions,
                onSeek = seekToFraction, onOpenQueue = { drawer = StyledOverlayDrawer.QUEUE }
            )
            MusicPlayerStyle.SOLSTICE_ARC -> SolsticeArcPlayerView(
                track = track, playerState = playerState, progress = progress,
                controller = controller, onDismiss = onDismiss, onOpenOptions = onOpenOptions,
                onSeek = seekToFraction, onOpenQueue = { drawer = StyledOverlayDrawer.QUEUE }
            )
            MusicPlayerStyle.ARCH_MINIMAL -> ArchMinimalPlayerView(
                track = track, playerState = playerState, progress = progress,
                controller = controller, onDismiss = onDismiss, onOpenOptions = onOpenOptions,
                onSeek = seekToFraction, onOpenQueue = { drawer = StyledOverlayDrawer.QUEUE }
            )
            MusicPlayerStyle.PURE_WAVEFORM -> PureWaveformPlayerView(
                track = track, playerState = playerState, progress = progress,
                controller = controller, onDismiss = onDismiss, onOpenOptions = onOpenOptions,
                onSeek = seekToFraction,
                onOpenQueue = { drawer = StyledOverlayDrawer.QUEUE },
                onOpenLyrics = onOpenLyrics
            )
            MusicPlayerStyle.ACID_LIME_LYRICS -> AcidLimeLyricsPlayerView(
                track = track, playerState = playerState, lyricsState = lyricsState,
                progress = progress, controller = controller, onDismiss = onDismiss,
                onSeek = seekToFraction, onOpenQueue = { drawer = StyledOverlayDrawer.QUEUE }
            )
            MusicPlayerStyle.AMBER_PULSE -> AmberPulsePlayerView(
                track = track, playerState = playerState, progress = progress,
                controller = controller, onDismiss = onDismiss, onOpenOptions = onOpenOptions,
                onSeek = seekToFraction,
                onOpenLyrics = onOpenLyrics,
                onOpenQueue = { drawer = StyledOverlayDrawer.QUEUE },
                onOpenSleepTimer = onOpenSleepTimer
            )
            MusicPlayerStyle.AURA_DEFAULT -> Unit
        }
        }
        // Lyrics and singer page, available in every style without covering its controls.
        val stripColor = Color(if (style == MusicPlayerStyle.SOLSTICE_ARC) style.previewSurfaceHex else style.previewBgHex)
        val stripInk = if (style.isLight) Color(0xFF14161A) else Color.White
        Row(
            modifier = Modifier.fillMaxWidth().background(stripColor).navigationBarsPadding().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
        ) {
            listOf("Lyrics" to onOpenLyrics, "All songs by singer" to onOpenArtist).forEach { (label, open) ->
                Text(
                    text = label, color = stripInk, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(CircleShape).background(stripInk.copy(alpha = 0.1f))
                        .clickable(onClick = open).padding(horizontal = 16.dp, vertical = 7.dp)
                )
            }
        }
        }

        if (drawer != StyledOverlayDrawer.NONE) {
            StyledOverlayPanelModal(
                drawer = drawer,
                lyricsState = lyricsState,
                playerState = playerState,
                controller = controller,
                onOpenStudioEqualizer = onOpenStudioEqualizer,
                onClose = { drawer = StyledOverlayDrawer.NONE }
            )
        }
    }
}

// ==================== 1. Neon Velvet (Rounded Hero + Detached Dark Card) ====================
@Composable
private fun NeonCardPlayerView(
    track: MusicTrack,
    playerState: MusicPlayerUiState,
    progress: Float,
    controller: MusicPlaybackController,
    onDismiss: () -> Unit,
    onOpenOptions: () -> Unit,
    onSeek: (Float) -> Unit,
    onOpenLyrics: () -> Unit
) {
    val orange = Color(0xFFFF5E1A)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF040406))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1.35f)
                .clip(RoundedCornerShape(34.dp))
                .background(Color(0xFF1F0C08))
        ) {
            AsyncImage(
                model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(track.thumbnailUrl, 1200), width = 900, height = 1000),
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                CircularIconChip(Icons.Outlined.KeyboardArrowDown, Color.Black.copy(alpha = 0.28f), Color.White, 42.dp, onDismiss)
                CircularIconChip(Icons.Outlined.MoreHoriz, Color.Black.copy(alpha = 0.28f), Color.White, 42.dp, onOpenOptions)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(30.dp))
                .background(Color(0xFF141417))
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(Modifier.size(34.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(track.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.displaySubtitle, color = Color.White.copy(alpha = 0.62f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { controller.toggleCurrentTrackLike() }, modifier = Modifier.size(34.dp)) {
                    Icon(
                        if (playerState.isCurrentLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "Like",
                        tint = if (playerState.isCurrentLiked) orange else Color.White.copy(alpha = 0.72f)
                    )
                }
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(fmtStyleTime(playerState.positionMs), color = Color.White.copy(alpha = 0.8f), fontSize = 11.5.sp)
                    Text(fmtStyleTime(playerState.durationMs), color = Color.White.copy(alpha = 0.8f), fontSize = 11.5.sp)
                }
                Slider(
                    value = progress,
                    onValueChange = onSeek,
                    colors = SliderDefaults.colors(
                        thumbColor = orange,
                        activeTrackColor = orange,
                        inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                    )
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { controller.toggleShuffle() }) {
                    Icon(Icons.Outlined.Shuffle, "Shuffle", tint = if (playerState.shuffleEnabled) orange else Color.White.copy(alpha = 0.8f))
                }
                CircularIconChip(Icons.Rounded.SkipPrevious, Color(0xFF27272C), Color.White, 52.dp) { controller.skipPrevious() }
                Box(
                    modifier = Modifier
                        .width(86.dp)
                        .height(54.dp)
                        .clip(RoundedCornerShape(27.dp))
                        .background(Color(0xFF2A2A30))
                        .clickable { controller.togglePlayPause() },
                    contentAlignment = Alignment.Center
                ) {
                    if (playerState.isBuffering || playerState.isResolvingStream) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                    } else {
                        Icon(if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                }
                CircularIconChip(Icons.Rounded.SkipNext, Color(0xFF27272C), Color.White, 52.dp) { controller.skipNext() }
                IconButton(onClick = { controller.cycleRepeatMode() }) {
                    Icon(
                        if (playerState.repeatMode == MusicRepeatMode.ONE) Icons.Outlined.RepeatOne else Icons.Outlined.Repeat,
                        "Repeat",
                        tint = if (playerState.repeatMode != MusicRepeatMode.OFF) orange else Color.White.copy(alpha = 0.8f)
                    )
                }
            }
        }

        // Peeking Lyrics bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF141417))
                .clickable(onClick = onOpenLyrics)
                .padding(horizontal = 22.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Lyrics", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Icon(Icons.Outlined.KeyboardArrowUp, "Expand Lyrics", tint = Color.White.copy(alpha = 0.72f))
        }
    }
}

// ==================== 2. Obsidian Chapters (Yellow Bar + Giant White Play + -30s/+15s) ====================
@Composable
private fun StudioChaptersPlayerView(
    track: MusicTrack,
    playerState: MusicPlayerUiState,
    progress: Float,
    controller: MusicPlaybackController,
    onDismiss: () -> Unit,
    onOpenOptions: () -> Unit,
    onSeek: (Float) -> Unit,
    onOpenQueue: () -> Unit
) {
    val gold = Color(0xFFF5D547)
    val pct = (progress * 100f).roundToInt()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF000000))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularIconChip(Icons.Outlined.KeyboardArrowDown, Color(0xFF1B1B1E), Color.White, 38.dp, onDismiss)
            Spacer(Modifier.width(12.dp))
            Text("Now Playing", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.width(14.dp))
            Text(
                "Chapters",
                color = Color.White.copy(alpha = 0.38f),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(onClick = onOpenQueue)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(Color(0xFF161619))
        ) {
            AsyncImage(
                model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(track.thumbnailUrl, 1000), width = 760, height = 760),
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.06f)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(track.title, color = Color.White, fontSize = 16.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("$pct% complete", color = Color.White.copy(alpha = 0.52f), fontSize = 12.sp)

                Slider(
                    value = progress,
                    onValueChange = onSeek,
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = gold,
                        inactiveTrackColor = Color.White.copy(alpha = 0.14f)
                    )
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(fmtStyleTime(playerState.positionMs), color = Color.White.copy(alpha = 0.65f), fontSize = 11.5.sp)
                    Text("-${fmtStyleTime((playerState.durationMs - playerState.positionMs).coerceAtLeast(0L))}", color = Color.White.copy(alpha = 0.65f), fontSize = 11.5.sp)
                }

                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(68.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color(0xFF0E0E10))
                                .clickable { controller.seekBy(-30_000L) },
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text("-30s", color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 26.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(68.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color(0xFF0E0E10))
                                .clickable { controller.seekBy(15_000L) },
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Text("+15s", color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(end = 26.dp))
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(86.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable { controller.togglePlayPause() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            "Play/Pause",
                            tint = Color.Black,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.LightMode, null, tint = gold, modifier = Modifier.size(22.dp))
            IconButton(onClick = onOpenQueue) { Icon(Icons.AutoMirrored.Outlined.QueueMusic, "Queue", tint = Color.White.copy(alpha = 0.72f)) }
            Icon(Icons.Rounded.Cast, null, tint = Color.White.copy(alpha = 0.72f), modifier = Modifier.size(21.dp))
            IconButton(onClick = { controller.toggleCurrentTrackLike() }) {
                Icon(if (playerState.isCurrentLiked) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder, "Bookmark", tint = if (playerState.isCurrentLiked) gold else Color.White.copy(alpha = 0.72f))
            }
            IconButton(onClick = onOpenOptions) { Icon(Icons.Outlined.MoreHoriz, "More", tint = Color.White.copy(alpha = 0.72f)) }
        }
    }
}

// ==================== 3. Cream Vinyl (Ivory Paper + Peeking Vinyl Disc) ====================
@Composable
private fun VinylCatalogPlayerView(
    track: MusicTrack,
    playerState: MusicPlayerUiState,
    progress: Float,
    controller: MusicPlaybackController,
    onDismiss: () -> Unit,
    onOpenOptions: () -> Unit,
    onSeek: (Float) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLyrics: () -> Unit
) {
    val cream = Color(0xFFF2EFE9)
    val ink = Color(0xFF1F1F1E)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(cream)
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ink)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onDismiss) { Icon(Icons.Outlined.KeyboardArrowDown, "Close", tint = cream) }
            Text("NOW SPINNING", color = cream, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
            IconButton(onClick = onOpenOptions) { Icon(Icons.Outlined.MoreHoriz, "More", tint = cream) }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly
        ) {
            PeekingVinylArtwork(
                artworkUrl = upgradeMusicArtworkUrl(track.thumbnailUrl, 900),
                coverSize = 210.dp
            )

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = track.title.uppercase(),
                    color = ink,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.6.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = track.artist.uppercase(),
                    color = ink.copy(alpha = 0.56f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.2.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                Slider(
                    value = progress,
                    onValueChange = onSeek,
                    colors = SliderDefaults.colors(
                        thumbColor = ink,
                        activeTrackColor = ink,
                        inactiveTrackColor = ink.copy(alpha = 0.16f)
                    )
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(fmtStyleTime(playerState.positionMs), color = ink.copy(alpha = 0.65f), fontSize = 11.5.sp)
                    Text(fmtStyleTime(playerState.durationMs), color = ink.copy(alpha = 0.65f), fontSize = 11.5.sp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { controller.toggleShuffle() }) {
                    Icon(Icons.Outlined.Shuffle, "Shuffle", tint = if (playerState.shuffleEnabled) ink else ink.copy(alpha = 0.42f))
                }
                IconButton(onClick = { controller.skipPrevious() }) {
                    Icon(Icons.Rounded.SkipPrevious, "Previous", tint = ink, modifier = Modifier.size(34.dp))
                }
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(ink)
                        .clickable { controller.togglePlayPause() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", tint = cream, modifier = Modifier.size(34.dp))
                }
                IconButton(onClick = { controller.skipNext() }) {
                    Icon(Icons.Rounded.SkipNext, "Next", tint = ink, modifier = Modifier.size(34.dp))
                }
                IconButton(onClick = { controller.cycleRepeatMode() }) {
                    Icon(if (playerState.repeatMode == MusicRepeatMode.ONE) Icons.Outlined.RepeatOne else Icons.Outlined.Repeat, "Repeat", tint = if (playerState.repeatMode != MusicRepeatMode.OFF) ink else ink.copy(alpha = 0.42f))
                }
            }
        }

        // Cream bottom notched bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(74.dp)
                .background(Color.White)
                .padding(horizontal = 32.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { controller.toggleCurrentTrackLike() }) {
                    Icon(if (playerState.isCurrentLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder, "Like", tint = ink)
                }
                IconButton(onClick = onOpenLyrics) { Icon(Icons.Outlined.Lyrics, "Lyrics", tint = ink) }
                IconButton(onClick = onOpenQueue) { Icon(Icons.AutoMirrored.Outlined.QueueMusic, "Queue", tint = ink) }
            }
        }
    }
}

// ==================== 4. Frosted Sky (Light Neumorphic Glass) ====================
@Composable
private fun FrostedSkyPlayerView(
    track: MusicTrack,
    playerState: MusicPlayerUiState,
    progress: Float,
    controller: MusicPlaybackController,
    onDismiss: () -> Unit,
    onOpenOptions: () -> Unit,
    onSeek: (Float) -> Unit,
    onOpenLyrics: () -> Unit
) {
    val bgBrush = Brush.verticalGradient(listOf(Color(0xFFDDE8F8), Color(0xFFEDF1F8), Color(0xFFE4E6F5)))
    val sky = Color(0xFF5D92F8)
    val ink = Color(0xFF1A2233)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onDismiss) { Icon(Icons.Outlined.KeyboardArrowDown, "Close", tint = ink) }
            Text("Now playing", color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            IconButton(onClick = onOpenOptions) { Icon(Icons.Outlined.MoreHoriz, "More", tint = ink) }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .aspectRatio(1f)
                .shadow(22.dp, RoundedCornerShape(30.dp), ambientColor = sky.copy(alpha = 0.25f), spotColor = sky.copy(alpha = 0.28f))
                .clip(RoundedCornerShape(30.dp))
                .border(2.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(30.dp))
        ) {
            AsyncImage(
                model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(track.thumbnailUrl, 1000), width = 760, height = 760),
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(track.title, color = ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(track.artist, color = ink.copy(alpha = 0.62f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            Slider(
                value = progress,
                onValueChange = onSeek,
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = sky,
                    inactiveTrackColor = ink.copy(alpha = 0.12f)
                )
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(fmtStyleTime(playerState.positionMs), color = ink.copy(alpha = 0.65f), fontSize = 12.sp)
                Text(fmtStyleTime(playerState.durationMs), color = ink.copy(alpha = 0.65f), fontSize = 12.sp)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularIconChip(Icons.Rounded.SkipPrevious, Color.White.copy(alpha = 0.75f), ink, 52.dp) { controller.skipPrevious() }
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .shadow(16.dp, CircleShape, ambientColor = sky.copy(alpha = 0.28f), spotColor = sky.copy(alpha = 0.3f))
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.9f))
                    .clickable { controller.togglePlayPause() },
                contentAlignment = Alignment.Center
            ) {
                Icon(if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", tint = ink, modifier = Modifier.size(34.dp))
            }
            CircularIconChip(Icons.Rounded.SkipNext, Color.White.copy(alpha = 0.75f), ink, 52.dp) { controller.skipNext() }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            IconButton(onClick = { controller.toggleCurrentTrackLike() }) {
                Icon(if (playerState.isCurrentLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder, "Like", tint = if (playerState.isCurrentLiked) sky else ink.copy(alpha = 0.65f))
            }
            IconButton(onClick = { controller.toggleShuffle() }) {
                Icon(Icons.Outlined.Shuffle, "Shuffle", tint = if (playerState.shuffleEnabled) sky else ink.copy(alpha = 0.65f))
            }
            IconButton(onClick = onOpenLyrics) {
                Icon(Icons.Outlined.Lyrics, "Lyrics", tint = ink.copy(alpha = 0.65f))
            }
        }
    }
}

// ==================== 5. Charcoal Click-Wheel (Hardware Matte Dark iPod Wheel) ====================
@Composable
private fun CharcoalWheelPlayerView(
    track: MusicTrack,
    playerState: MusicPlayerUiState,
    progress: Float,
    controller: MusicPlaybackController,
    onDismiss: () -> Unit,
    onOpenOptions: () -> Unit,
    onSeek: (Float) -> Unit,
    onOpenQueue: () -> Unit
) {
    val bg = Brush.verticalGradient(listOf(Color(0xFF28282B), Color(0xFF1A1A1C)))
    val wheelBg = Brush.radialGradient(listOf(Color(0xFF1E1E21), Color(0xFF141416)))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onDismiss) { Icon(Icons.Outlined.KeyboardArrowDown, "Close", tint = Color.White.copy(alpha = 0.8f)) }
            Text(
                (track.albumTitle ?: "KIZAKU").uppercase(),
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.6.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            IconButton(onClick = onOpenOptions) { Icon(Icons.Outlined.MoreHoriz, "More", tint = Color.White.copy(alpha = 0.8f)) }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .aspectRatio(1.06f)
                .shadow(20.dp, RoundedCornerShape(22.dp))
                .clip(RoundedCornerShape(22.dp))
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(22.dp))
        ) {
            AsyncImage(
                model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(track.thumbnailUrl, 900), width = 700, height = 700),
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(track.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(track.artist, color = Color.White.copy(alpha = 0.55f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            Slider(
                value = progress,
                onValueChange = onSeek,
                colors = SliderDefaults.colors(
                    thumbColor = Color(0xFFB5B5BC),
                    activeTrackColor = Color(0xFFE0E0E6),
                    inactiveTrackColor = Color.Black.copy(alpha = 0.45f)
                )
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(fmtStyleTime(playerState.positionMs), color = Color.White.copy(alpha = 0.52f), fontSize = 11.sp)
                Text("-${fmtStyleTime((playerState.durationMs - playerState.positionMs).coerceAtLeast(0L))}", color = Color.White.copy(alpha = 0.52f), fontSize = 11.sp)
            }
        }

        // Tactile Click-Wheel
        Box(
            modifier = Modifier
                .size(214.dp)
                .shadow(18.dp, CircleShape)
                .clip(CircleShape)
                .background(wheelBg)
                .border(1.dp, Color.White.copy(alpha = 0.06f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            IconButton(
                onClick = { controller.toggleShuffle() },
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp)
            ) {
                Icon(Icons.Outlined.Shuffle, "Shuffle", tint = if (playerState.shuffleEnabled) Color.White else Color.White.copy(alpha = 0.6f))
            }
            IconButton(
                onClick = { controller.skipPrevious() },
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 12.dp)
            ) {
                Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(28.dp))
            }
            IconButton(
                onClick = { controller.skipNext() },
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)
            ) {
                Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(28.dp))
            }
            IconButton(
                onClick = { controller.togglePlayPause() },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)
            ) {
                Icon(if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", tint = Color.White, modifier = Modifier.size(30.dp))
            }

            // Center tactile button opens Queue
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF202024))
                    .border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape)
                    .clickable(onClick = onOpenQueue),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Outlined.QueueMusic, "Queue", tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

// ==================== 6. Orbital Eclipse (Concentric Rings + Floating Thumbnails) ====================
@Composable
private fun OrbitalDarkPlayerView(
    track: MusicTrack,
    playerState: MusicPlayerUiState,
    progress: Float,
    controller: MusicPlaybackController,
    onDismiss: () -> Unit,
    onOpenOptions: () -> Unit,
    onSeek: (Float) -> Unit,
    onOpenQueue: () -> Unit
) {
    val orbitTracks = remember(playerState.queue, track.videoId) {
        playerState.queue.filter { it.videoId != track.videoId && it.thumbnailUrl.isNotBlank() }.take(8)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A0D))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            CircularIconChip(Icons.Outlined.KeyboardArrowDown, Color.White.copy(alpha = 0.1f), Color.White, 40.dp, onDismiss)
            CircularIconChip(Icons.Outlined.MoreHoriz, Color.White.copy(alpha = 0.1f), Color.White, 40.dp, onOpenOptions)
        }

        Box(
            modifier = Modifier
                .size(290.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2f, size.height / 2f)
                listOf(138f, 102f, 68f).forEachIndexed { i, r ->
                    drawCircle(
                        color = Color.White.copy(alpha = 0.04f + i * 0.03f),
                        radius = r * density,
                        center = c,
                        style = Stroke(width = 1.dp.toPx())
                    )
                }
            }
            orbitTracks.forEachIndexed { idx, ot ->
                val angle = (idx * (2.0 * PI / orbitTracks.size.coerceAtLeast(1))) - (PI / 2.0)
                val radiusDp = if (idx % 2 == 0) 118.dp else 94.dp
                val ox = (cos(angle) * radiusDp.value).dp
                val oy = (sin(angle) * radiusDp.value).dp
                AsyncImage(
                    model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(ot.thumbnailUrl, 200), width = 120, height = 120),
                    contentDescription = ot.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .offset(x = ox, y = oy)
                        .size(if (idx % 2 == 0) 40.dp else 32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                        .clickable {
                            val qi = playerState.queue.indexOfFirst { it.videoId == ot.videoId }
                            if (qi >= 0) controller.playFromQueueIndex(qi)
                        }
                )
            }
            AsyncImage(
                model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(track.thumbnailUrl, 700), width = 420, height = 420),
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(96.dp)
                    .shadow(16.dp, RoundedCornerShape(24.dp))
                    .clip(RoundedCornerShape(24.dp))
                    .border(2.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(24.dp))
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(track.title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Text(track.artist, color = Color.White.copy(alpha = 0.56f), fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            Slider(
                value = progress,
                onValueChange = onSeek,
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                )
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(fmtStyleTime(playerState.positionMs), color = Color.White.copy(alpha = 0.6f), fontSize = 11.5.sp)
                Text(fmtStyleTime(playerState.durationMs), color = Color.White.copy(alpha = 0.6f), fontSize = 11.5.sp)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { controller.skipPrevious() }) { Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(30.dp)) }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
                    .height(58.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable { controller.togglePlayPause() },
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(26.dp))
                    Text(if (playerState.isPlaying) "Pause" else "Play", color = Color.Black, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
            IconButton(onClick = { controller.skipNext() }) { Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(30.dp)) }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            IconButton(onClick = { controller.toggleShuffle() }) { Icon(Icons.Outlined.Shuffle, "Shuffle", tint = if (playerState.shuffleEnabled) Color.White else Color.White.copy(alpha = 0.45f)) }
            IconButton(onClick = { controller.toggleCurrentTrackLike() }) { Icon(if (playerState.isCurrentLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder, "Like", tint = if (playerState.isCurrentLiked) Color.White else Color.White.copy(alpha = 0.45f)) }
            IconButton(onClick = onOpenQueue) { Icon(Icons.AutoMirrored.Outlined.QueueMusic, "Queue", tint = Color.White.copy(alpha = 0.72f)) }
            IconButton(onClick = { controller.cycleRepeatMode() }) { Icon(Icons.Outlined.Repeat, "Repeat", tint = if (playerState.repeatMode != MusicRepeatMode.OFF) Color.White else Color.White.copy(alpha = 0.45f)) }
        }
    }
}

// ==================== 7. Solstice Arc (Warm Gradient + Circular Progress Arc) ====================
@Composable
private fun SolsticeArcPlayerView(
    track: MusicTrack,
    playerState: MusicPlayerUiState,
    progress: Float,
    controller: MusicPlaybackController,
    onDismiss: () -> Unit,
    onOpenOptions: () -> Unit,
    onSeek: (Float) -> Unit,
    onOpenQueue: () -> Unit
) {
    val warmGrad = Brush.verticalGradient(listOf(Color(0xFF9F5B35), Color(0xFF4B2E1E), Color(0xFF281911)))
    val cream = Color(0xFFF3C696)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(warmGrad)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onDismiss) { Icon(Icons.Outlined.KeyboardArrowDown, "Close", tint = Color.White) }
            Text(
                playerState.playlistTitle.ifBlank { "Now Playing" },
                color = Color.White.copy(alpha = 0.88f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            IconButton(onClick = onOpenOptions) { Icon(Icons.Outlined.MoreHoriz, "More", tint = Color.White) }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(track.title, color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(track.artist, color = Color.White.copy(alpha = 0.68f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(14.dp))
            Text(
                "${fmtStyleTime(playerState.positionMs)}  |  ${fmtStyleTime(playerState.durationMs)}",
                color = Color.White.copy(alpha = 0.68f),
                fontSize = 12.sp
            )
        }

        CircularArcProgressArtwork(
            artworkUrl = upgradeMusicArtworkUrl(track.thumbnailUrl, 900),
            progress = progress,
            accentColor = cream,
            ringSize = 264.dp,
            onSeek = onSeek
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { controller.skipNext() }) {
                Icon(Icons.Rounded.RemoveCircleOutline, "Skip", tint = Color.White.copy(alpha = 0.7f))
            }
            IconButton(onClick = { controller.skipPrevious() }) {
                Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(34.dp))
            }
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable { controller.togglePlayPause() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    "Play/Pause",
                    tint = Color(0xFF4B2E1E),
                    modifier = Modifier.size(34.dp)
                )
            }
            IconButton(onClick = { controller.skipNext() }) {
                Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(34.dp))
            }
            IconButton(onClick = { controller.toggleCurrentTrackLike() }) {
                Icon(
                    if (playerState.isCurrentLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                    "Like",
                    tint = if (playerState.isCurrentLiked) cream else Color.White.copy(alpha = 0.78f)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = { controller.toggleShuffle() }) { Icon(Icons.Outlined.Shuffle, "Shuffle", tint = if (playerState.shuffleEnabled) cream else Color.White.copy(alpha = 0.6f)) }
            IconButton(onClick = onOpenQueue) { Icon(Icons.AutoMirrored.Outlined.QueueMusic, "Queue", tint = Color.White.copy(alpha = 0.75f)) }
            IconButton(onClick = { controller.setVolumeLevel(if (playerState.volumeLevel > 0.1f) 0f else 0.85f) }) { Icon(Icons.Outlined.VolumeUp, "Volume", tint = Color.White.copy(alpha = 0.75f)) }
            IconButton(onClick = { controller.cycleRepeatMode() }) { Icon(if (playerState.repeatMode == MusicRepeatMode.ONE) Icons.Outlined.RepeatOne else Icons.Outlined.Repeat, "Repeat", tint = if (playerState.repeatMode != MusicRepeatMode.OFF) cream else Color.White.copy(alpha = 0.6f)) }
        }
    }
}

// ==================== 8. U-Arch Minimal (Off-white Inverted Arch Art + Curved Arc Scrubber) ====================
@Composable
private fun ArchMinimalPlayerView(
    track: MusicTrack,
    playerState: MusicPlayerUiState,
    progress: Float,
    controller: MusicPlaybackController,
    onDismiss: () -> Unit,
    onOpenOptions: () -> Unit,
    onSeek: (Float) -> Unit,
    onOpenQueue: () -> Unit
) {
    val bg = Color(0xFFF5F5F7)
    val ink = Color(0xFF111113)
    val archShape = remember {
        GenericShape { size, _ ->
            val r = size.width / 2f
            val straightH = (size.height - r).coerceAtLeast(0f)
            moveTo(0f, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width, straightH)
            arcTo(
                rect = Rect(0f, straightH - r, size.width, straightH + r),
                startAngleDegrees = 0f,
                sweepAngleDegrees = 180f,
                forceMoveTo = false
            )
            close()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1.3f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Close", tint = ink) }
                IconButton(onClick = onOpenOptions) { Icon(Icons.AutoMirrored.Outlined.QueueMusic, "Options", tint = ink) }
            }

            // Inverted U-Arch Artwork centered from top
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(0.70f)
                    .fillMaxSize()
                    .padding(bottom = 26.dp)
                    .shadow(22.dp, archShape)
                    .clip(archShape)
                    .background(ink)
            ) {
                AsyncImage(
                    model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(track.thumbnailUrl, 1000), width = 760, height = 1000),
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))))
                        .padding(start = 18.dp, end = 18.dp, bottom = 36.dp, top = 56.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(track.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(track.artist, color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            // Curved U-shaped bottom scrubber wrapping the arch
            Canvas(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(0.84f)
                    .height(180.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            onSeek((offset.x / size.width).coerceIn(0f, 1f))
                        }
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { change, _ ->
                            onSeek((change.position.x / size.width).coerceIn(0f, 1f))
                        }
                    }
            ) {
                val stroke = 4.dp.toPx()
                val arcRect = Rect(
                    left = stroke * 2f,
                    top = -size.height * 0.55f,
                    right = size.width - stroke * 2f,
                    bottom = size.height - stroke * 2f
                )
                drawArc(
                    color = ink.copy(alpha = 0.14f),
                    startAngle = 155f,
                    sweepAngle = -130f,
                    useCenter = false,
                    topLeft = arcRect.topLeft,
                    size = arcRect.size,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                val sweep = -130f * progress.coerceIn(0f, 1f)
                drawArc(
                    color = ink,
                    startAngle = 155f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = arcRect.topLeft,
                    size = arcRect.size,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                val thumbRad = Math.toRadians((155f + sweep).toDouble())
                val cx = arcRect.center.x + (arcRect.width / 2f) * cos(thumbRad).toFloat()
                val cy = arcRect.center.y + (arcRect.height / 2f) * sin(thumbRad).toFloat()
                drawCircle(color = ink, radius = 8.dp.toPx(), center = Offset(cx, cy))
                drawCircle(color = bg, radius = 4.dp.toPx(), center = Offset(cx, cy))
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(fmtStyleTime(playerState.positionMs), color = ink.copy(alpha = 0.7f), fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(22.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { controller.toggleShuffle() }) {
                Icon(Icons.Outlined.Shuffle, "Shuffle", tint = if (playerState.shuffleEnabled) ink else ink.copy(alpha = 0.5f))
            }
            Box(contentAlignment = Alignment.Center) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White)
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(58.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { controller.skipPrevious() }) { Icon(Icons.Rounded.SkipPrevious, "Previous", tint = ink) }
                    IconButton(onClick = { controller.skipNext() }) { Icon(Icons.Rounded.SkipNext, "Next", tint = ink) }
                }
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .shadow(12.dp, CircleShape)
                        .clip(CircleShape)
                        .background(ink)
                        .clickable { controller.togglePlayPause() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", tint = Color.White, modifier = Modifier.size(34.dp))
                }
            }
            IconButton(onClick = onOpenQueue) { Icon(Icons.AutoMirrored.Outlined.QueueMusic, "Queue", tint = ink.copy(alpha = 0.75f)) }
        }
        Spacer(Modifier.height(10.dp))
    }
}

// ==================== 9. Pure Waveform (Pure White + Vertical Bar Waveform) ====================
@Composable
private fun PureWaveformPlayerView(
    track: MusicTrack,
    playerState: MusicPlayerUiState,
    progress: Float,
    controller: MusicPlaybackController,
    onDismiss: () -> Unit,
    onOpenOptions: () -> Unit,
    onSeek: (Float) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLyrics: () -> Unit
) {
    val ink = Color(0xFF14161A)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onDismiss) { Icon(Icons.Outlined.KeyboardArrowDown, "Close", tint = ink) }
            Text("Now Playing", color = ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            IconButton(onClick = onOpenQueue) { Icon(Icons.AutoMirrored.Outlined.QueueMusic, "Queue", tint = ink) }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .aspectRatio(1f)
                .shadow(18.dp, RoundedCornerShape(26.dp), ambientColor = Color.Black.copy(alpha = 0.16f))
                .clip(RoundedCornerShape(26.dp))
        ) {
            AsyncImage(
                model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(track.thumbnailUrl, 1000), width = 760, height = 760),
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { controller.toggleCurrentTrackLike() }) {
                Icon(if (playerState.isCurrentLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder, "Like", tint = if (playerState.isCurrentLiked) Color(0xFFE53935) else ink.copy(alpha = 0.45f))
            }
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(track.title, color = ink, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = ink.copy(alpha = 0.48f), fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onOpenOptions) { Icon(Icons.Outlined.MoreHoriz, "More", tint = ink.copy(alpha = 0.5f)) }
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            InteractiveWaveformScrubber(
                seed = track.videoId,
                progress = progress,
                activeColor = ink,
                inactiveColor = Color(0xFFD9DCE2),
                barCount = 48,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                onSeek = onSeek
            )
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(fmtStyleTime(playerState.positionMs), color = ink.copy(alpha = 0.55f), fontSize = 11.5.sp)
                Text(fmtStyleTime(playerState.durationMs), color = ink.copy(alpha = 0.55f), fontSize = 11.5.sp)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { controller.toggleShuffle() }) { Icon(Icons.Outlined.Shuffle, "Shuffle", tint = if (playerState.shuffleEnabled) ink else ink.copy(alpha = 0.35f)) }
            IconButton(onClick = { controller.skipPrevious() }) { Icon(Icons.Rounded.SkipPrevious, "Previous", tint = ink, modifier = Modifier.size(32.dp)) }
            Box(
                modifier = Modifier
                    .size(74.dp)
                    .clip(CircleShape)
                    .background(ink)
                    .clickable { controller.togglePlayPause() },
                contentAlignment = Alignment.Center
            ) {
                Icon(if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", tint = Color.White, modifier = Modifier.size(34.dp))
            }
            IconButton(onClick = { controller.skipNext() }) { Icon(Icons.Rounded.SkipNext, "Next", tint = ink, modifier = Modifier.size(32.dp)) }
            IconButton(onClick = { controller.cycleRepeatMode() }) { Icon(if (playerState.repeatMode == MusicRepeatMode.ONE) Icons.Outlined.RepeatOne else Icons.Outlined.Repeat, "Repeat", tint = if (playerState.repeatMode != MusicRepeatMode.OFF) ink else ink.copy(alpha = 0.35f)) }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Text("Lyrics", color = ink.copy(alpha = 0.65f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable(onClick = onOpenLyrics))
            Text("Queue", color = ink.copy(alpha = 0.65f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable(onClick = onOpenQueue))
        }
    }
}

// ==================== 10. Obsidian Lime (Live Synced Lyrics + Acid Lime Accent) ====================
@Composable
private fun AcidLimeLyricsPlayerView(
    track: MusicTrack,
    playerState: MusicPlayerUiState,
    lyricsState: LyricsState,
    progress: Float,
    controller: MusicPlaybackController,
    onDismiss: () -> Unit,
    onSeek: (Float) -> Unit,
    onOpenQueue: () -> Unit
) {
    val lime = Color(0xFFD4EE57)
    val activeIdx = remember(lyricsState.syncedLines, playerState.positionMs) {
        if (lyricsState.syncedLines.isEmpty()) -1
        else lyricsState.syncedLines.indexOfLast { it.timestampMs <= playerState.positionMs + 200L }.coerceAtLeast(0)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A0D))
    ) {
        // Blurred ambient top artwork glow
        AsyncImage(
            model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(track.thumbnailUrl, 600), width = 320, height = 320),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp)
                .blur(55.dp)
                .alpha(0.5f)
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.15f), Color(0xFF0A0A0D).copy(alpha = 0.92f), Color(0xFF0A0A0D))))
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularIconChip(Icons.AutoMirrored.Rounded.ArrowBack, Color.White.copy(alpha = 0.14f), Color.White, 42.dp, onDismiss)
                Text("Now Playing", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                CircularIconChip(
                    if (playerState.isCurrentLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                    Color.White.copy(alpha = 0.14f),
                    if (playerState.isCurrentLiked) lime else Color.White,
                    42.dp
                ) { controller.toggleCurrentTrackLike() }
            }

            AsyncImage(
                model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(track.thumbnailUrl, 900), width = 640, height = 640),
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(220.dp)
                    .shadow(22.dp, CircleShape)
                    .clip(CircleShape)
            )

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(track.title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(track.artist, color = Color.White.copy(alpha = 0.62f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            // Inline live synced lyrics preview
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                when {
                    lyricsState.syncedLines.isNotEmpty() -> {
                        val prev = lyricsState.syncedLines.getOrNull(activeIdx - 1)?.text
                        val cur = lyricsState.syncedLines.getOrNull(activeIdx)?.text.orEmpty()
                        val next = lyricsState.syncedLines.getOrNull(activeIdx + 1)?.text
                        if (!prev.isNullOrBlank()) {
                            Text(prev, color = Color.White.copy(alpha = 0.28f), fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        }
                        Text(cur, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 4.dp))
                        if (!next.isNullOrBlank()) {
                            Text(next, color = Color.White.copy(alpha = 0.28f), fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        }
                    }
                    !lyricsState.plainLyrics.isNullOrBlank() -> {
                        val previewLine = lyricsState.plainLyrics.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
                        Text(previewLine, color = Color.White.copy(alpha = 0.72f), fontSize = 14.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                    else -> {
                        Text(if (lyricsState.isLoading) "Loading synced lyrics…" else "No lyrics available", color = Color.White.copy(alpha = 0.38f), fontSize = 13.sp)
                    }
                }
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                Slider(
                    value = progress,
                    onValueChange = onSeek,
                    colors = SliderDefaults.colors(
                        thumbColor = lime,
                        activeTrackColor = lime,
                        inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                    )
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(fmtStyleTime(playerState.positionMs), color = Color.White.copy(alpha = 0.55f), fontSize = 11.5.sp)
                    Text("-${fmtStyleTime((playerState.durationMs - playerState.positionMs).coerceAtLeast(0L))}", color = Color.White.copy(alpha = 0.55f), fontSize = 11.5.sp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { controller.toggleShuffle() }) { Icon(Icons.Outlined.Shuffle, "Shuffle", tint = if (playerState.shuffleEnabled) lime else Color.White.copy(alpha = 0.72f)) }
                IconButton(onClick = { controller.skipPrevious() }) { Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(34.dp)) }
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(lime)
                        .clickable { controller.togglePlayPause() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", tint = Color.Black, modifier = Modifier.size(34.dp))
                }
                IconButton(onClick = { controller.skipNext() }) { Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(34.dp)) }
                IconButton(onClick = onOpenQueue) { Icon(Icons.AutoMirrored.Outlined.QueueMusic, "Queue", tint = Color.White.copy(alpha = 0.72f)) }
            }
        }
    }
}

// ==================== 11. Amber Pulse (Twilight Plum + Glowing Squircle Border + Amber Waveform) ====================
@Composable
private fun AmberPulsePlayerView(
    track: MusicTrack,
    playerState: MusicPlayerUiState,
    progress: Float,
    controller: MusicPlaybackController,
    onDismiss: () -> Unit,
    onOpenOptions: () -> Unit,
    onSeek: (Float) -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenSleepTimer: () -> Unit
) {
    val amber = Color(0xFFF59326)
    val bgBrush = Brush.verticalGradient(listOf(Color(0xFF282038), Color(0xFF14111D), Color(0xFF0E0C14)))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularIconChip(Icons.Outlined.KeyboardArrowDown, Color.White.copy(alpha = 0.1f), Color.White, 40.dp, onDismiss)
            Text("Now Playing…", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            CircularIconChip(Icons.Outlined.MoreHoriz, Color.White.copy(alpha = 0.1f), Color.White, 40.dp, onOpenOptions)
        }

        SquircleBorderProgressArtwork(
            artworkUrl = upgradeMusicArtworkUrl(track.thumbnailUrl, 900),
            progress = progress,
            accentColor = amber,
            boxSize = 266.dp,
            onSeek = onSeek
        )

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "${fmtStyleTime(playerState.positionMs)}  |  ${fmtStyleTime(playerState.durationMs)}",
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 12.5.sp
            )
            Spacer(Modifier.height(10.dp))
            Text(track.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(track.artist, color = Color.White.copy(alpha = 0.62f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        InteractiveWaveformScrubber(
            seed = track.videoId,
            progress = progress,
            activeColor = amber,
            inactiveColor = Color.White.copy(alpha = 0.18f),
            barCount = 42,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            onSeek = onSeek
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { controller.cycleRepeatMode() }) {
                Icon(if (playerState.repeatMode == MusicRepeatMode.ONE) Icons.Outlined.RepeatOne else Icons.Outlined.Repeat, "Repeat", tint = if (playerState.repeatMode != MusicRepeatMode.OFF) amber else Color.White.copy(alpha = 0.8f))
            }
            IconButton(onClick = { controller.skipPrevious() }) { Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(34.dp)) }
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .shadow(16.dp, CircleShape, ambientColor = amber.copy(alpha = 0.5f), spotColor = amber.copy(alpha = 0.5f))
                    .clip(CircleShape)
                    .background(amber)
                    .clickable { controller.togglePlayPause() },
                contentAlignment = Alignment.Center
            ) {
                Icon(if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", tint = Color.White, modifier = Modifier.size(36.dp))
            }
            IconButton(onClick = { controller.skipNext() }) { Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(34.dp)) }
            IconButton(onClick = { controller.toggleCurrentTrackLike() }) {
                Icon(if (playerState.isCurrentLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder, "Like", tint = if (playerState.isCurrentLiked) amber else Color.White.copy(alpha = 0.8f))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .clickable(onClick = onOpenLyrics)
                    .padding(horizontal = 24.dp, vertical = 10.dp)
            ) {
                Text("Lyrics", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
            IconButton(onClick = onOpenSleepTimer) {
                Icon(Icons.Outlined.Timer, "Sleep timer", tint = if (playerState.sleepTimerRemainingMs != null) amber else Color.White.copy(alpha = 0.72f))
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenQueue)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Queue", color = Color.White.copy(alpha = 0.85f), fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                Icon(Icons.AutoMirrored.Outlined.QueueMusic, "Queue", tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
    }
}

// ==================== Shared Interactive Canvas Primitives ====================

@Composable
fun InteractiveWaveformScrubber(
    seed: String,
    progress: Float,
    activeColor: Color,
    inactiveColor: Color,
    barCount: Int = 44,
    modifier: Modifier = Modifier,
    onSeek: (Float) -> Unit
) {
    val heights = remember(seed, barCount) {
        val hash = abs(seed.hashCode())
        List(barCount) { i ->
            val wave = sin((i * 0.45) + (hash % 7)) * 0.35 + sin((i * 1.13) + (hash % 13)) * 0.25
            val env = sin((i.toFloat() / (barCount - 1).coerceAtLeast(1)) * PI).toFloat()
            (0.22f + abs(wave.toFloat()) * 0.78f) * (0.45f + 0.55f * env)
        }
    }

    Canvas(
        modifier = modifier
            .pointerInput(onSeek) {
                detectTapGestures { offset -> onSeek((offset.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(onSeek) {
                detectHorizontalDragGestures { change, _ ->
                    onSeek((change.position.x / size.width).coerceIn(0f, 1f))
                }
            }
    ) {
        val step = size.width / barCount.toFloat()
        val barWidth = (step * 0.54f).coerceAtLeast(2.dp.toPx())
        val activeIndex = (progress * barCount).toInt()
        heights.forEachIndexed { idx, h ->
            val barHeight = (h * size.height).coerceAtLeast(4.dp.toPx())
            val x = idx * step + (step - barWidth) / 2f
            val y = (size.height - barHeight) / 2f
            drawRoundRect(
                color = if (idx <= activeIndex) activeColor else inactiveColor,
                topLeft = Offset(x, y),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
private fun CircularArcProgressArtwork(
    artworkUrl: String,
    progress: Float,
    accentColor: Color,
    ringSize: Dp,
    onSeek: (Float) -> Unit
) {
    Box(
        modifier = Modifier
            .size(ringSize)
            .pointerInput(onSeek) {
                detectTapGestures { offset ->
                    val dx = offset.x - size.width / 2f
                    val dy = offset.y - size.height / 2f
                    val angle = (Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())) + 90.0 + 360.0) % 360.0
                    onSeek((angle / 360.0).toFloat().coerceIn(0f, 1f))
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 3.dp.toPx()
            val inset = 12.dp.toPx()
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            drawArc(
                color = Color.White.copy(alpha = 0.2f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            val sweep = 360f * progress.coerceIn(0f, 1f)
            drawArc(
                color = accentColor,
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            val rad = Math.toRadians((-90f + sweep).toDouble())
            val r = arcSize.width / 2f
            val cx = size.width / 2f + r * cos(rad).toFloat()
            val cy = size.height / 2f + r * sin(rad).toFloat()
            drawCircle(color = accentColor, radius = 6.dp.toPx(), center = Offset(cx, cy))
        }
        AsyncImage(
            model = rememberKestrelImageRequest(artworkUrl, width = 640, height = 640),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(ringSize - 38.dp)
                .shadow(16.dp, CircleShape)
                .clip(CircleShape)
        )
    }
}

@Composable
private fun SquircleBorderProgressArtwork(
    artworkUrl: String,
    progress: Float,
    accentColor: Color,
    boxSize: Dp,
    onSeek: (Float) -> Unit
) {
    Box(
        modifier = Modifier
            .size(boxSize)
            .pointerInput(onSeek) {
                detectTapGestures { offset -> onSeek((offset.x / size.width).coerceIn(0f, 1f)) }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pad = 10.dp.toPx()
            val rectW = size.width - pad * 2f
            val rectH = size.height - pad * 2f
            val cr = CornerRadius(38.dp.toPx(), 38.dp.toPx())
            drawRoundRect(
                color = Color.White.copy(alpha = 0.14f),
                topLeft = Offset(pad, pad),
                size = Size(rectW, rectH),
                cornerRadius = cr,
                style = Stroke(width = 3.dp.toPx())
            )
            val fullPath = Path().apply {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        rect = Rect(pad, pad, pad + rectW, pad + rectH),
                        cornerRadius = cr
                    )
                )
            }
            val pm = PathMeasure().apply { setPath(fullPath, false) }
            val seg = Path()
            val targetDist = pm.length * progress.coerceIn(0.01f, 1f)
            pm.getSegment(0f, targetDist, seg, true)
            drawPath(path = seg, color = accentColor, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round))
            val pos = pm.getPosition(targetDist)
            drawCircle(color = accentColor.copy(alpha = 0.35f), radius = 10.dp.toPx(), center = pos)
            drawCircle(color = accentColor, radius = 5.5.dp.toPx(), center = pos)
        }
        AsyncImage(
            model = rememberKestrelImageRequest(artworkUrl, width = 720, height = 720),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(boxSize - 38.dp)
                .clip(RoundedCornerShape(30.dp))
        )
    }
}

@Composable
fun PeekingVinylArtwork(
    artworkUrl: String,
    coverSize: Dp,
    modifier: Modifier = Modifier
) {
    val discSize = coverSize * 0.88f
    Box(
        modifier = modifier.width(coverSize + discSize * 0.36f),
        contentAlignment = Alignment.CenterStart
    ) {
        // Black vinyl disc peeking to the right
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(discSize)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(Color(0xFF2B2B2B), Color(0xFF0E0E0E), Color(0xFF1A1A1A)))),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(discSize * 0.28f)
                    .clip(CircleShape)
                    .background(Color(0xFFECE8E0))
            )
            Box(
                modifier = Modifier
                    .size(discSize * 0.08f)
                    .clip(CircleShape)
                    .background(Color(0xFF1E1E1E))
            )
        }
        AsyncImage(
            model = rememberKestrelImageRequest(artworkUrl, width = 480, height = 480),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(coverSize)
                .shadow(10.dp, RoundedCornerShape(8.dp))
                .clip(RoundedCornerShape(8.dp))
        )
    }
}

@Composable
private fun CircularIconChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    bgColor: Color,
    iconTint: Color,
    chipSize: Dp,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(chipSize)
            .clip(CircleShape)
            .background(bgColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = iconTint, modifier = Modifier.size(chipSize * 0.5f))
    }
}

@Composable
private fun StyledOverlayPanelModal(
    drawer: StyledOverlayDrawer,
    lyricsState: LyricsState,
    playerState: MusicPlayerUiState,
    controller: MusicPlaybackController,
    onOpenStudioEqualizer: (() -> Unit)?,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.88f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Up Next Queue",
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onOpenStudioEqualizer != null) {
                        IconButton(onClick = onOpenStudioEqualizer) {
                            Icon(Icons.Outlined.GraphicEq, "Equalizer", tint = Color.White)
                        }
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Outlined.KeyboardArrowDown, "Close", tint = Color.White)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(playerState.queue) { idx, item ->
                        val active = idx == playerState.queueIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.04f))
                                .clickable { controller.playFromQueueIndex(idx) }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AsyncImage(
                                model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(item.thumbnailUrl, 200), width = 120, height = 120),
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(46.dp).clip(RoundedCornerShape(10.dp))
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, color = Color.White, fontSize = 14.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(item.artist, color = Color.White.copy(alpha = 0.58f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (active) {
                                Text("Playing", color = Color(0xFF1ED760), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
        }
    }
}

private fun fmtStyleTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", mins, secs)
}
