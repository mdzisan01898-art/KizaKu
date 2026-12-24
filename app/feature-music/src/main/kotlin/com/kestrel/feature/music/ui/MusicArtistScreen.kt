// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.feature.music.model.MusicTrack
import com.kestrel.feature.music.model.upgradeMusicArtworkUrl
import com.kestrel.feature.music.player.MusicPlaybackController

private val Ink = Color(0xFF14161C)

/** "This is <singer>": every song the current source returns for the singer. */
@Composable
fun MusicArtistScreen(
    track: MusicTrack,
    controller: MusicPlaybackController,
    onClose: () -> Unit
) {
    // The page keeps its singer while songs change underneath it.
    val seed = remember { track }
    val singers = remember(seed) {
        seed.artist.split(",", "&").map { it.trim() }.filter { it.isNotBlank() }.ifEmpty { listOf(seed.artist) }
    }
    var singer by remember { mutableStateOf(singers.first()) }
    var result by remember { mutableStateOf<Pair<String, List<MusicTrack>>?>(null) }
    val state by controller.state.collectAsStateWithLifecycle()

    LaunchedEffect(singer) {
        result = null
        result = controller.fetchArtistSongs(singer, seed.artistId.takeIf { singer == singers.first() }, seed.videoId)
    }

    val songs = result?.second.orEmpty()
    fun play(song: MusicTrack) {
        controller.playTrack(
            track = song,
            queue = songs,
            playlistTitle = "This is $singer",
            sourceLabel = "Playing from $singer"
        )
    }

    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFFF8F7FA), Color(0xFFF1E9F4), Color(0xFFD3DEF0))))
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 130.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    IconButton(onClick = onClose, modifier = Modifier.align(Alignment.CenterStart)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Ink)
                    }
                    Text("KizaKu Music", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
            item {
                Column(
                    Modifier.padding(horizontal = 14.dp).fillMaxWidth().shadow(14.dp, RoundedCornerShape(24.dp))
                        .clip(RoundedCornerShape(24.dp)).background(Color.White),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(Modifier.size(16.dp))
                    Text("THIS IS", color = Ink, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                    Text(singer, color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.size(10.dp))
                    AsyncImage(
                        model = rememberKestrelImageRequest(
                            upgradeMusicArtworkUrl(result?.first?.ifBlank { null } ?: seed.thumbnailUrl, 720),
                            width = 600, height = 450
                        ),
                        contentDescription = singer,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f).background(Color(0xFFD8D5DC))
                    )
                }
            }
            if (singers.size > 1) {
                item {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        singers.forEach { name ->
                            Text(
                                name,
                                color = if (name == singer) Color.White else Ink,
                                fontSize = 12.sp,
                                modifier = Modifier.clip(CircleShape)
                                    .background(if (name == singer) Ink else Color.White)
                                    .clickable { singer = name }
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
            if (result == null) {
                item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Ink) } }
            } else if (songs.isEmpty()) {
                item { Text("No songs found for $singer. Check your connection or music source.", color = Ink, fontSize = 13.sp) }
            }
            items(songs, key = { it.videoId }) { song ->
                var menu by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth().clickable { play(song) }, verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(
                        model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(song.thumbnailUrl, 240), width = 140, height = 140),
                        contentDescription = song.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(52.dp).clip(RoundedCornerShape(10.dp))
                    )
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(song.title, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(song.artist, color = Ink.copy(alpha = 0.55f), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More", tint = Ink) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Play next") }, onClick = { controller.playNextInQueue(song); menu = false })
                            DropdownMenuItem(text = { Text("Add to queue") }, onClick = { controller.addToQueue(song); menu = false })
                            DropdownMenuItem(text = { Text("Download") }, onClick = { controller.downloadTrack(song); menu = false })
                        }
                    }
                }
            }
        }

        val now = state.currentTrack
        if (now != null) {
            Row(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 14.dp)
                    .fillMaxWidth().shadow(12.dp, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp))
                    .background(Color.White).clickable(onClick = onClose).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(
                    model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(now.thumbnailUrl, 240), width = 140, height = 140),
                    contentDescription = now.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(now.title, color = Ink, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(now.artist, color = Ink.copy(alpha = 0.55f), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { if (state.durationMs > 0L) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f },
                        modifier = Modifier.fillMaxSize(),
                        color = Color(0xFF5D7FD8),
                        trackColor = Color(0xFFDDE2F0)
                    )
                    IconButton(onClick = { controller.togglePlayPause() }) {
                        Icon(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play or pause", tint = Ink)
                    }
                }
            }
        }
    }
}
