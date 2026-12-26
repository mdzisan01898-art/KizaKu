// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.details

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.CrystalGlassAmbientBackdrop
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.rememberDynamicBackdropColor
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.MediaCommentItem
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.TmdbExtendedMediaDetails
import com.kestrel.domain.model.TrailerInfo
import com.kestrel.domain.model.WatchlistBucket
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private enum class BoxedDetailTab(val label: String, val icon: ImageVector) {
    INFO("Info", Icons.Outlined.Info),
    EPISODES("Episodes", Icons.Rounded.PlayArrow),
    COMMENTS("Comments", Icons.Outlined.ChatBubbleOutline)
}

/** Detail Page Style 1: boxed glass layout with the poster + logo hero. */
@Composable
fun KizakuCrystalGlassDetailsScreen(
    details: MediaDetails,
    extended: TmdbExtendedMediaDetails,
    isFavorite: Boolean,
    savedBucket: WatchlistBucket?,
    isNotified: Boolean,
    comments: List<MediaCommentItem>,
    verticalEpisodeList: Boolean,
    onBack: () -> Unit,
    onPlayEpisode: (Episode?) -> Unit,
    onDownload: (Episode?) -> Unit,
    onToggleFavorite: () -> Unit,
    onSelectListBucket: (WatchlistBucket) -> Unit,
    onToggleNotify: () -> Unit,
    onShare: () -> Unit,
    onOpenTrailer: (TrailerInfo) -> Unit,
    onPostComment: (String) -> Unit,
    onOpenRecommendation: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
    lastEpisodeId: String? = null,
    onOpenCastPerson: (String) -> Unit = {}
) {
    KizakuBoxedDetails(
        cinemaHero = false,
        details = details,
        extended = extended,
        isFavorite = isFavorite,
        savedBucket = savedBucket,
        isNotified = isNotified,
        comments = comments,
        verticalEpisodeList = verticalEpisodeList,
        lastEpisodeId = lastEpisodeId,
        onBack = onBack,
        onPlayEpisode = onPlayEpisode,
        onDownload = onDownload,
        onToggleFavorite = onToggleFavorite,
        onSelectListBucket = onSelectListBucket,
        onToggleNotify = onToggleNotify,
        onShare = onShare,
        onOpenTrailer = onOpenTrailer,
        onPostComment = onPostComment,
        onOpenRecommendation = onOpenRecommendation,
        onOpenCastPerson = onOpenCastPerson,
        modifier = modifier
    )
}

/** Shared boxed layout used by both the Crystal Glass and the 3D Cinema detail pages. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KizakuBoxedDetails(
    cinemaHero: Boolean,
    details: MediaDetails,
    extended: TmdbExtendedMediaDetails,
    isFavorite: Boolean,
    savedBucket: WatchlistBucket?,
    isNotified: Boolean,
    comments: List<MediaCommentItem>,
    verticalEpisodeList: Boolean,
    lastEpisodeId: String?,
    onBack: () -> Unit,
    onPlayEpisode: (Episode?) -> Unit,
    onDownload: (Episode?) -> Unit,
    onToggleFavorite: () -> Unit,
    onSelectListBucket: (WatchlistBucket) -> Unit,
    onToggleNotify: () -> Unit,
    onShare: () -> Unit,
    onOpenTrailer: (TrailerInfo) -> Unit,
    onPostComment: (String) -> Unit,
    onOpenRecommendation: (MediaSummary) -> Unit,
    onOpenCastPerson: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    var tab by rememberSaveable(details.id) { mutableStateOf(BoxedDetailTab.INFO) }
    var synopsisOpen by rememberSaveable(details.id) { mutableStateOf(false) }
    var tagsOpen by rememberSaveable(details.id) { mutableStateOf(false) }
    var bucketMenu by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }

    val seasons = remember(details.episodes) { details.episodes.map { it.season ?: 1 }.distinct().sorted() }
    val lastIndex = remember(details.episodes, lastEpisodeId) { details.episodes.indexOfFirst { it.id == lastEpisodeId } }
    val lastEpisode = details.episodes.getOrNull(lastIndex)
    var season by rememberSaveable(details.id, seasons) {
        mutableIntStateOf(lastEpisode?.season ?: seasons.firstOrNull() ?: 1)
    }
    val seasonEpisodes = remember(details.episodes, season) {
        details.episodes.filter { (it.season ?: 1) == season }
    }
    val playTarget = lastEpisode ?: seasonEpisodes.firstOrNull() ?: details.episodes.firstOrNull()

    val tint by rememberDynamicBackdropColor(
        imageUrl = details.backdropUrl ?: details.posterUrl,
        headers = details.posterHeaders,
        enabled = true
    )

    androidx.compose.runtime.CompositionLocalProvider(LocalFrostTint provides tint) {
    Box(modifier = modifier.fillMaxSize().background(tint)) {
        AsyncImage(
            model = rememberKestrelImageRequest(details.posterUrl ?: details.backdropUrl, details.posterHeaders),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alpha = 0.45f,
            modifier = Modifier.fillMaxSize().blur(32.dp)
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.35f), tint.copy(alpha = 0.85f)))))
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "hero") {
                BoxedHero(cinemaHero, details, extended, isNotified, onBack, onToggleNotify, onShare)
            }
            item(key = "actions") {
                Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            modifier = Modifier.weight(1f).height(44.dp).clip(CircleShape).background(colors.accent)
                                .clickable { onPlayEpisode(playTarget) },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, tint = colors.onAccent, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = playTarget?.let { "Watch E${it.episodeNumber ?: 1}" } ?: "Watch Now",
                                color = colors.onAccent, fontSize = 13.5.sp, fontWeight = FontWeight.Bold
                            )
                        }
                        RoundAction(if (isFavorite) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder, "Save to list") {
                            if (!isFavorite) bucketMenu = !bucketMenu
                            onToggleFavorite()
                        }
                        RoundAction(Icons.Outlined.Download, "Download") { onDownload(playTarget) }
                    }
                    if (bucketMenu) {
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            WatchlistBucket.entries.forEach { bucket ->
                                Pill(bucket.displayName, savedBucket == bucket) {
                                    onSelectListBucket(bucket)
                                    bucketMenu = false
                                }
                            }
                        }
                    }
                }
            }

            // Info / Episodes / Comments, right below the Watch button
            item(key = "tabs") {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(60.dp)
                        .clip(CircleShape).frosted(30.dp).padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BoxedDetailTab.entries.forEach { item ->
                        val selected = item == tab
                        Row(
                            modifier = Modifier.weight(if (selected) 2f else 1f).fillMaxHeight().clip(CircleShape)
                                .background(if (selected) colors.accent else Color.Transparent)
                                .clickable { tab = item },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(item.icon, item.label, tint = if (selected) colors.onAccent else colors.textSecondary, modifier = Modifier.size(20.dp))
                            if (selected) {
                                Spacer(Modifier.width(8.dp))
                                Text(item.label, color = colors.onAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }
                }
            }

            when (tab) {
                BoxedDetailTab.INFO -> {
                    if (details.episodes.isNotEmpty()) {
                        item(key = "progress") {
                            InfoBox {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Watching progress", color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text("${lastIndex + 1} / ${details.episodes.size}", color = colors.accent, fontSize = 12.sp)
                                }
                                WavyProgressBar(
                                    progress = (lastIndex + 1).toFloat() / details.episodes.size,
                                    activeColor = colors.accent,
                                    trackColor = Color.White.copy(alpha = 0.14f),
                                    modifier = Modifier.fillMaxWidth().height(12.dp)
                                )
                                Text(
                                    text = lastEpisode?.let { "Continue: episode ${it.episodeNumber ?: (lastIndex + 1)}" }
                                        ?: "Start watching: episode 1",
                                    color = colors.textSecondary, fontSize = 12.sp
                                )
                            }
                        }
                    }
                    item(key = "score") {
                        InfoBox {
                            val rating = details.rating
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                ScallopSeal(rating?.let { String.format(Locale.US, "%.1f", it) } ?: "—", 60.dp, colors.accent, 16.sp)
                                Column {
                                    Text("Score", color = colors.textSecondary, fontSize = 11.sp)
                                    Text(
                                        text = when {
                                            rating == null -> "Not rated"
                                            rating >= 8.0 -> "Excellent"
                                            rating >= 7.0 -> "Great"
                                            rating >= 5.5 -> "Good"
                                            else -> "Average"
                                        },
                                        color = colors.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold
                                    )
                                    if (extended.totalRatingsCount > 0) {
                                        Text("${extended.totalRatingsCount} ratings", color = colors.textSecondary, fontSize = 12.sp)
                                    }
                                }
                            }
                            extended.popularityRanks.chunked(2).forEach { pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    pair.forEach { rank ->
                                        Row(
                                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                                                .background(Color.White.copy(alpha = 0.05f)).padding(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            ScallopSeal("#${rank.rank}", 40.dp, if (rank.isRatingRank) colors.accent else Color(0xFFF4A9C7), 10.sp)
                                            Column {
                                                Text(if (rank.isRatingRank) "Highest rated" else "Most popular", color = colors.textSecondary, fontSize = 10.sp, maxLines = 1)
                                                Text(rank.label.substringAfterLast(' '), color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                            val meta = listOf(
                                "Duration" to (details.durationMinutes?.let { "${it}m" } ?: "—"),
                                "Year" to (details.year?.toString() ?: "—"),
                                "Language" to (extended.originalLanguage?.uppercase(Locale.US) ?: "—"),
                                "Format" to details.type.name.replace('_', ' '),
                                "Source" to details.providerName,
                                "Episodes" to (details.episodes.size.takeIf { it > 0 }?.toString() ?: "—")
                            )
                            meta.chunked(2).forEach { pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    pair.forEach { (label, value) ->
                                        Column(
                                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                                                .background(Color.White.copy(alpha = 0.05f)).padding(horizontal = 12.dp, vertical = 8.dp)
                                        ) {
                                            Text(label, color = colors.textSecondary, fontSize = 10.sp)
                                            Text(value, color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                            details.showStatus?.let { status ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().clip(CircleShape).background(Color.White.copy(alpha = 0.05f))
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Status", color = colors.textSecondary, fontSize = 11.sp)
                                    Text("● $status", color = colors.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    if (!details.plot.isNullOrBlank()) {
                        item(key = "synopsis") {
                            InfoBox("Synopsis") {
                                Text(
                                    text = details.plot.orEmpty(), color = colors.textSecondary,
                                    fontSize = 12.5.sp, lineHeight = 19.sp,
                                    maxLines = if (synopsisOpen) Int.MAX_VALUE else 5,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Pill(if (synopsisOpen) "Show less" else "Read more", false, colors.accent) { synopsisOpen = !synopsisOpen }
                            }
                        }
                    }
                    if (details.tags.isNotEmpty() || extended.weightedTags.isNotEmpty()) {
                        item(key = "genres") {
                            InfoBox("Genres") {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    details.tags.forEach { Pill(it, false, colors.accent) {} }
                                }
                                val tags = extended.weightedTags.filterNot { it.isSpoiler }
                                if (tags.isNotEmpty()) {
                                    Text("Tags", color = colors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        (if (tagsOpen) tags else tags.take(8)).forEach { tag ->
                                            Text(
                                                text = "${tag.name}  ${tag.rankPercent}%", color = colors.textPrimary,
                                                fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.07f))
                                                    .drawBehind {
                                                        drawRect(
                                                            color = colors.accent.copy(alpha = 0.24f),
                                                            size = size.copy(width = size.width * tag.rankPercent / 100f)
                                                        )
                                                    }
                                                    .padding(horizontal = 11.dp, vertical = 7.dp)
                                            )
                                        }
                                        if (tags.size > 8) {
                                            Pill(if (tagsOpen) "Less" else "More (${tags.size - 8})", false, colors.accent) { tagsOpen = !tagsOpen }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (extended.studios.isNotEmpty()) {
                        item(key = "studios") {
                            PlainSection("Studios") {
                                LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    items(extended.studios) { studio ->
                                        Column(Modifier.width(96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                            Box(
                                                Modifier.size(96.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.08f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (studio.logoUrl.isNullOrBlank()) {
                                                    Text(studio.name.take(2).uppercase(Locale.US), color = colors.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                                } else {
                                                    AsyncImage(
                                                        model = studio.logoUrl,
                                                        contentDescription = studio.name,
                                                        contentScale = ContentScale.Fit,
                                                        modifier = Modifier.fillMaxSize().padding(14.dp)
                                                    )
                                                }
                                            }
                                            Text(studio.name, color = colors.textPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item(key = "more_info") {
                        InfoBox("Details") {
                            listOf(
                                "Title" to details.title,
                                "Director" to (extended.director ?: details.director),
                                "Writer" to extended.writer,
                                "Rating" to (extended.contentRating ?: details.contentRating)
                            ).forEach { (label, value) ->
                                if (!value.isNullOrBlank()) {
                                    Row {
                                        Text(label, color = colors.textSecondary, fontSize = 12.sp, modifier = Modifier.width(84.dp))
                                        Text(value, color = colors.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                    if (details.actors.isNotEmpty()) {
                        item(key = "cast") {
                            PlainSection("Characters & Cast") {
                                LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    items(details.actors) { actor ->
                                        PersonTile(
                                            title = actor.role?.replace("(voice)", "")?.trim()?.takeIf { it.isNotBlank() } ?: actor.name,
                                            subtitle = actor.name,
                                            imageUrl = actor.imageUrl,
                                            headers = details.posterHeaders,
                                            shape = CircleShape,
                                            imageSize = 82.dp
                                        ) { onOpenCastPerson(actor.name) }
                                    }
                                }
                            }
                        }
                    }
                    val staff = (extended.staff + extended.productionCrew).distinctBy { "${it.name}_${it.role}" }
                    if (staff.isNotEmpty()) {
                        item(key = "staff") {
                            PlainSection("Staff & Production") {
                                LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    items(staff) { member ->
                                        PersonTile(member.name, member.role, member.imageUrl, details.posterHeaders, RoundedCornerShape(16.dp)) {
                                            onOpenCastPerson(member.name)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (details.trailers.isNotEmpty()) {
                        item(key = "trailers") {
                            PlainSection("Trailers") {
                                LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    items(details.trailers) { trailer ->
                                        Column(Modifier.width(248.dp).clickable { onOpenTrailer(trailer) }) {
                                            Box(contentAlignment = Alignment.Center) {
                                            AsyncImage(
                                                model = rememberKestrelImageRequest(trailer.thumbnailUrl ?: details.backdropUrl, details.posterHeaders),
                                                contentDescription = trailer.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp))
                                            )
                                            Box(Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                                                Icon(Icons.Rounded.PlayArrow, null, tint = Color.White)
                                            }
                                            }
                                            Text(trailer.title, color = colors.textPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (details.recommendations.isNotEmpty()) {
                        item(key = "recs") {
                            PlainSection("More like this") {
                                LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    items(details.recommendations) { rec ->
                                        Column(Modifier.width(120.dp).clickable { onOpenRecommendation(rec) }) {
                                            AsyncImage(
                                                model = rememberKestrelImageRequest(rec.posterUrl, rec.posterHeaders, 400, 600, hdQuality = true),
                                                contentDescription = rec.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(14.dp))
                                            )
                                            Text(rec.title, color = colors.textPrimary, fontSize = 13.sp, lineHeight = 18.sp, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                BoxedDetailTab.EPISODES -> {
                    item(key = "episodes_header") {
                        InfoBox("Episodes (${seasonEpisodes.size})") {
                            if (seasons.size > 1) {
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    seasons.forEach { s -> Pill("Season $s", s == season) { season = s } }
                                }
                            } else if (seasonEpisodes.isEmpty()) {
                                Text("No episodes available.", color = colors.textSecondary, fontSize = 12.5.sp)
                            }
                        }
                    }
                    if (verticalEpisodeList) {
                        items(seasonEpisodes) { ep ->
                            KizakuVerticalEpisodeRowCard(
                                episode = ep,
                                fallbackPosterUrl = details.backdropUrl ?: details.posterUrl,
                                headers = details.posterHeaders,
                                onPlay = { onPlayEpisode(ep) },
                                onDownload = { onDownload(ep) },
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    } else if (seasonEpisodes.isNotEmpty()) {
                        item(key = "episodes_row") {
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(seasonEpisodes) { ep ->
                                    KizakuHorizontalEpisodeCard(ep, details.backdropUrl ?: details.posterUrl, details.posterHeaders) { onPlayEpisode(ep) }
                                }
                            }
                        }
                    }
                }

                BoxedDetailTab.COMMENTS -> {
                    item(key = "composer") {
                        InfoBox("Comments") {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = draft,
                                    onValueChange = { draft = it },
                                    placeholder = { Text("Share your thoughts…", fontSize = 12.sp) },
                                    singleLine = true,
                                    shape = CircleShape,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = colors.textPrimary,
                                        unfocusedTextColor = colors.textPrimary,
                                        focusedBorderColor = colors.accent,
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                RoundAction(Icons.AutoMirrored.Rounded.Send, "Post") {
                                    if (draft.isNotBlank()) {
                                        onPostComment(draft.trim())
                                        draft = ""
                                    }
                                }
                            }
                        }
                    }
                    items(comments) { c ->
                        InfoBox {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(c.author, color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(c.timeAgo, color = colors.textSecondary, fontSize = 11.sp)
                            }
                            Text(c.body, color = colors.textSecondary, fontSize = 12.5.sp, lineHeight = 18.sp)
                        }
                    }
                }
            }
        }

        // Scrim so scrolled cards never collide with the status bar icons.
        Box(
            Modifier.fillMaxWidth().align(Alignment.TopCenter)
                .background(Color.Black.copy(alpha = 0.55f)).statusBarsPadding()
        )

    }
    }
}

/** Large tappable portrait used by the cast and staff rows. */
@Composable
private fun PersonTile(
    title: String,
    subtitle: String,
    imageUrl: String?,
    headers: Map<String, String>,
    shape: androidx.compose.ui.graphics.Shape,
    imageSize: androidx.compose.ui.unit.Dp = 92.dp,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier.width(96.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(Modifier.size(imageSize).clip(shape).background(colors.accent.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
            Text(subtitle.take(2).uppercase(Locale.US), color = colors.textPrimary, fontSize = 20.sp)
            if (!imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = rememberKestrelImageRequest(imageUrl, headers),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Text(title, color = colors.textPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, color = colors.textSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun BoxedHero(
    cinema: Boolean,
    details: MediaDetails,
    extended: TmdbExtendedMediaDetails,
    isNotified: Boolean,
    onBack: () -> Unit,
    onToggleNotify: () -> Unit,
    onShare: () -> Unit
) {
    val colors = KestrelTheme.colors
    val subtitle = listOfNotNull(
        details.year?.toString(),
        details.showStatus,
        extended.contentRating ?: details.contentRating
    ).joinToString("  •  ")

    val screenHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    val heroHeight = (screenHeight * 0.66f).coerceIn(420f, 640f).dp

    Box(Modifier.fillMaxWidth().height(heroHeight)) {
        AsyncImage(
            model = rememberKestrelImageRequest(
                url = details.posterUrl ?: details.backdropUrl,
                headers = details.posterHeaders,
                width = 1440,
                height = 1920,
                hdQuality = true
            ),
            contentDescription = details.title,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.verticalGradient(0.62f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                }
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent))))
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RoundAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
            Spacer(Modifier.weight(1f))
            RoundAction(if (isNotified) Icons.Rounded.NotificationsActive else Icons.Outlined.Notifications, "Notify", onToggleNotify)
            RoundAction(Icons.Outlined.Share, "Share", onShare)
        }
        Row(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!details.logoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = rememberKestrelImageRequest(
                            url = details.logoUrl,
                            headers = details.posterHeaders,
                            width = 1080,
                            height = 360,
                            hdQuality = true
                        ),
                        contentDescription = details.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth(0.8f).height(104.dp)
                    )
                } else {
                    // Layered 3D title when there is no logo art.
                    Text(
                        text = details.title,
                        style = TextStyle(
                            color = Color.White, fontSize = if (cinema) 30.sp else 27.sp, fontWeight = FontWeight.Black,
                            shadow = Shadow(color = colors.accent.copy(alpha = 0.8f), offset = Offset(4f, 5f), blurRadius = 1f)
                        ),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (details.tags.isNotEmpty()) {
                    Text(details.tags.take(3).joinToString("  •  "), color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(subtitle, color = colors.textSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private val LocalFrostTint = androidx.compose.runtime.compositionLocalOf { Color(0xFF1A1D24) }

/** Translucent glass tinted with the poster colour, with a light edge. */
@Composable
private fun Modifier.frosted(radius: androidx.compose.ui.unit.Dp): Modifier {
    val shape = RoundedCornerShape(radius)
    val tint = LocalFrostTint.current
    return this.clip(shape)
        .background(lerp(tint, Color.White, 0.09f).copy(alpha = 0.55f))
        .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
}

@Composable
private fun PlainSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            title, color = KestrelTheme.colors.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 18.dp)
        )
        content()
    }
}

@Composable
private fun InfoBox(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth()
            .frosted(24.dp).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (title != null) {
            Text(title, color = KestrelTheme.colors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        content()
    }
}

@Composable
private fun Pill(text: String, selected: Boolean, tint: Color = KestrelTheme.colors.textPrimary, onClick: () -> Unit) {
    val colors = KestrelTheme.colors
    Text(
        text = text,
        color = if (selected) colors.onAccent else tint,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(CircleShape)
            .background(if (selected) colors.accent else Color.White.copy(alpha = 0.07f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    )
}

@Composable
private fun RoundAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(42.dp).clip(CircleShape).frosted(21.dp).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun ScallopSeal(text: String, size: androidx.compose.ui.unit.Dp, tint: Color, textSize: androidx.compose.ui.unit.TextUnit) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val path = Path()
            val base = this.size.minDimension * 0.42f
            val amp = this.size.minDimension * 0.055f
            for (step in 0..120) {
                val angle = step / 120f * 2f * PI.toFloat()
                val r = base + amp * sin(10 * angle)
                val x = center.x + r * cos(angle)
                val y = center.y + r * sin(angle)
                if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path, tint, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round))
        }
        Text(text, color = Color.White, fontSize = textSize, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
fun WavyProgressBar(
    progress: Float,
    activeColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cy = h / 2f
        val splitX = w * progress.coerceIn(0f, 1f)

        drawLine(
            color = trackColor,
            start = Offset(splitX, cy),
            end = Offset(w, cy),
            strokeWidth = 4.dp.toPx(),
            cap = StrokeCap.Round
        )

        val wavePath = Path()
        val amplitude = 3.2.dp.toPx()
        val wavelength = 18.dp.toPx()
        var x = 0f
        wavePath.moveTo(0f, cy)
        while (x <= splitX) {
            val y = cy + amplitude * sin((x / wavelength) * 2f * PI.toFloat())
            wavePath.lineTo(x, y)
            x += 3f
        }
        drawPath(
            path = wavePath,
            color = activeColor,
            style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

@Composable
fun KizakuVerticalEpisodeRowCard(
    episode: Episode,
    fallbackPosterUrl: String?,
    headers: Map<String, String>,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .frosted(20.dp)
            .clickable(onClick = onPlay)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(138.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
        ) {
            AsyncImage(
                model = rememberKestrelImageRequest(episode.posterUrl ?: fallbackPosterUrl, headers),
                contentDescription = episode.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(5.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "E${episode.episodeNumber ?: 1}",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .clickable(onClick = onDownload),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Download,
                    contentDescription = "Download Episode",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = episode.name.ifBlank { "Episode ${episode.episodeNumber ?: 1}" },
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${episode.runtimeMinutes ?: 24}m",
                    color = Color.White.copy(alpha = 0.74f),
                    fontSize = 11.sp
                )
                episode.rating?.let { r ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = String.format(Locale.US, "%.1f", r),
                            color = colors.accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            if (!episode.description.isNullOrBlank()) {
                Text(
                    text = episode.description.orEmpty(),
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

@Composable
fun KizakuHorizontalEpisodeCard(
    episode: Episode,
    fallbackPosterUrl: String?,
    headers: Map<String, String>,
    onPlay: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    val number = episode.episodeNumber ?: 1
    val airDate = remember(episode.airDateEpochMs) {
        episode.airDateEpochMs?.takeIf { it > 0L }?.let {
            java.text.SimpleDateFormat("d MMMM yyyy", Locale.US)
                .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
                .format(java.util.Date(it))
        }
    }
    Box(
        modifier = Modifier
            .width(312.dp)
            .height(204.dp)
            .clip(shape)
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
            .clickable(onClick = onPlay)
    ) {
        AsyncImage(
            model = rememberKestrelImageRequest(episode.posterUrl ?: fallbackPosterUrl, headers),
            contentDescription = episode.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0.25f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.92f))
            )
        )
        Column(
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = "S${episode.season ?: 1} E$number",
                color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(7.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
            Text(
                text = episode.name.ifBlank { "Episode $number" },
                color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (!episode.description.isNullOrBlank()) {
                Text(
                    text = episode.description.orEmpty(),
                    color = Color.White.copy(alpha = 0.82f), fontSize = 12.5.sp, lineHeight = 17.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                episode.runtimeMinutes?.let {
                    Text("${it}m", color = Color.White.copy(alpha = 0.75f), fontSize = 11.5.sp)
                    Spacer(Modifier.width(12.dp))
                }
                episode.rating?.takeIf { it > 0.0 }?.let {
                    Icon(Icons.Rounded.Star, null, tint = Color(0xFFF5C518), modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(3.dp))
                    Text(String.format(Locale.US, "%.1f", it), color = Color(0xFFF5C518), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.weight(1f))
                airDate?.let { Text(it, color = Color.White.copy(alpha = 0.75f), fontSize = 11.5.sp) }
            }
        }
    }
}
