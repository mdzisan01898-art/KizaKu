// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.music.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.feature.music.model.LyricsState
import com.kestrel.feature.music.model.MusicAppearanceStore
import com.kestrel.feature.music.model.MusicLyricsStyle
import com.kestrel.feature.music.model.MusicPlayerUiState
import com.kestrel.feature.music.model.MusicTrack
import com.kestrel.feature.music.model.upgradeMusicArtworkUrl
import com.kestrel.feature.music.player.MusicPlaybackController
import java.util.Locale
import kotlin.math.abs

private val LyricColors = listOf(
    Color(0xFF9179E6), Color(0xFF3F8F8B), Color(0xFFC4615A), Color(0xFF4C74C9), Color(0xFFB0618F)
)

/**
 * Full-screen lyrics shared by every player style. Two looks:
 * COLOR: solid colour, sung lines white and upcoming lines black.
 * BLUR: blurred artwork glow, large current line and softly blurred neighbours.
 */
@Composable
fun MusicLyricsScreen(
    track: MusicTrack,
    playerState: MusicPlayerUiState,
    lyricsState: LyricsState,
    controller: MusicPlaybackController,
    onOpenOptions: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val appearance by MusicAppearanceStore.settings.collectAsStateWithLifecycle()
    val blurStyle = appearance.lyricsStyle == MusicLyricsStyle.BLUR
    val switchStyle = {
        MusicAppearanceStore.setLyricsStyle(context, if (blurStyle) MusicLyricsStyle.COLOR else MusicLyricsStyle.BLUR)
    }

    val synced = lyricsState.syncedLines.isNotEmpty()
    val lines = remember(lyricsState) {
        if (synced) lyricsState.syncedLines.map { it.text }
        else lyricsState.plainLyrics.orEmpty().lines().filter { it.isNotBlank() }
    }
    val active = if (synced) {
        lyricsState.syncedLines.indexOfLast { it.timestampMs <= playerState.positionMs + 250L }
    } else -1

    val listState = rememberLazyListState()
    LaunchedEffect(active, blurStyle) {
        if (active >= 0 && !listState.isScrollInProgress) {
            listState.animateScrollToItem((active - if (blurStyle) 1 else 3).coerceAtLeast(0))
        }
    }

    val background = if (blurStyle) Color(0xFF0B0B0F) else LyricColors[abs(track.videoId.hashCode() % LyricColors.size)]

    Box(Modifier.fillMaxSize().background(background).pointerInput(Unit) { detectTapGestures { } }) {
        if (blurStyle) {
            // A tiny decode keeps the glow soft even where Modifier.blur is unsupported.
            AsyncImage(
                model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(track.thumbnailUrl, 120), width = 24, height = 24),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(48.dp)
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
        }

        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 22.dp, vertical = 8.dp)) {
            if (blurStyle) {
                Box(
                    Modifier.align(Alignment.CenterHorizontally).clickable(onClick = onClose).padding(8.dp)
                        .width(40.dp).height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.6f))
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(
                        model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(track.thumbnailUrl, 240), width = 140, height = 140),
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp))
                    )
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(track.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(track.artist, color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    LyricsCircle(if (playerState.isCurrentLiked) Icons.Rounded.Star else Icons.Rounded.StarBorder, "Like", 34.dp) {
                        controller.toggleCurrentTrackLike()
                    }
                    Spacer(Modifier.width(8.dp))
                    LyricsCircle(Icons.Rounded.MoreHoriz, "More", 34.dp, onOpenOptions)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LyricsCircle(Icons.Rounded.KeyboardArrowDown, "Close", 36.dp, onClose)
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(track.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(track.artist, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    LyricsCircle(Icons.Rounded.MoreHoriz, "More", 36.dp, onOpenOptions)
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                when {
                    lyricsState.isLoading -> CircularProgressIndicator(color = Color.White)
                    lines.isEmpty() -> Text(
                        "Lyrics not available for this song.",
                        color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center
                    )
                    else -> LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(if (blurStyle) 22.dp else 16.dp)
                    ) {
                        itemsIndexed(lines) { index, line ->
                            val current = index == active
                            val distance = if (synced) abs(index - active.coerceAtLeast(0)) else 0
                            val color = when {
                                !synced -> Color.White
                                blurStyle -> Color.White.copy(alpha = if (current) 1f else (0.55f - distance * 0.08f).coerceAtLeast(0.2f))
                                index <= active -> Color.White
                                else -> Color.Black
                            }
                            val size = when {
                                !blurStyle -> 22.sp
                                current || !synced -> 29.sp
                                else -> 23.sp
                            }
                            Text(
                                text = line.ifBlank { "♪" },
                                color = color,
                                fontSize = size,
                                lineHeight = size * 1.25f,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.fillMaxWidth()
                                    .then(
                                        if (blurStyle && synced && !current) {
                                            Modifier.blur((distance * 1.4f).coerceAtMost(5f).dp, BlurredEdgeTreatment.Unbounded)
                                        } else Modifier
                                    )
                                    .clickable(enabled = synced) { controller.seekTo(lyricsState.syncedLines[index].timestampMs) }
                            )
                        }
                    }
                }
            }

            val duration = playerState.durationMs.coerceAtLeast(1L)
            Slider(
                value = (playerState.positionMs.toFloat() / duration).coerceIn(0f, 1f),
                onValueChange = { controller.seekTo((it * duration).toLong()) },
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                )
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(lyricTime(playerState.positionMs), color = Color.White, fontSize = 11.sp)
                Text("-" + lyricTime(playerState.durationMs - playerState.positionMs), color = Color.White, fontSize = 11.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                LyricsCircle(Icons.Rounded.Palette, "Change lyrics style", 40.dp, switchStyle)
                Box(
                    Modifier.size(62.dp).clip(CircleShape).background(Color.White).clickable { controller.togglePlayPause() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        "Play or pause", tint = background, modifier = Modifier.size(34.dp)
                    )
                }
                LyricsCircle(Icons.Outlined.Share, "Share", 40.dp) {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "${track.title} - ${track.artist}")
                    runCatching { context.startActivity(Intent.createChooser(send, null)) }
                }
            }
        }
    }
}

@Composable
private fun LyricsCircle(icon: ImageVector, label: String, size: Dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(Color.Black.copy(alpha = 0.25f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(size * 0.56f))
    }
}

private fun lyricTime(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}
