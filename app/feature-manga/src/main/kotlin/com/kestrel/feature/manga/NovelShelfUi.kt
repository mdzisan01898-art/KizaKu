// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.manga

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SortByAlpha
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.MangaChapter
import com.kestrel.domain.model.MangaDetails
import com.kestrel.domain.model.MangaProgressInfo
import com.kestrel.domain.model.MangaSummary
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Acrylic shelf glass tints inspired by the "My Favourite BOOKS" reference. */
internal val NovelShelfAmber = Color(0xFFEDA659)
internal val NovelShelfSky = Color(0xFF5CA8EB)
internal val NovelShelfSage = Color(0xFF72B58D)
internal val NovelShelfRose = Color(0xFFDF8CA0)

internal enum class NovelLibrarySortMode(val label: String, val icon: ImageVector) {
    LIST("List", Icons.AutoMirrored.Rounded.FormatListBulleted),
    BY_MONTH("By Month", Icons.Outlined.CalendarMonth),
    GENRE("Genre", Icons.Outlined.GridView),
    AUTHOR("Author", Icons.Outlined.PersonOutline),
    RATING("Rating", Icons.Outlined.StarOutline),
    ABC("Abc Title", Icons.Outlined.SortByAlpha)
}

internal enum class NovelHomeTab(val label: String) {
    SHELVES("Shelves"),
    LIBRARY("Library"),
    SOURCES("Sources")
}

/**
 * Translucent acrylic/glass bookshelf bar with top bevel highlight and subtle corner rivet pins
 * holding novel covers upright — designed exclusively for Novels.
 */
@Composable
internal fun NovelAcrylicShelfRow(
    title: String,
    items: List<MangaProgressInfo>,
    shelfTint: Color,
    onOpenBook: (MangaProgressInfo) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = rememberMangaThemeColors()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    Column(modifier = modifier.fillMaxWidth()) {
        // Shelf Header: Title on left, "<count> books  < >" on right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                color = colors.textPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "${items.size} book${if (items.size == 1) "" else "s"}",
                    color = colors.textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                    contentDescription = "Scroll left",
                    tint = colors.textMuted,
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .clickable {
                            scope.launch {
                                val target = (listState.firstVisibleItemIndex - 2).coerceAtLeast(0)
                                listState.animateScrollToItem(target)
                            }
                        }
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = "Scroll right",
                    tint = colors.textMuted,
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .clickable {
                            scope.launch {
                                val target = (listState.firstVisibleItemIndex + 2)
                                    .coerceAtMost((items.size - 1).coerceAtLeast(0))
                                listState.animateScrollToItem(target)
                            }
                        }
                )
            }
        }

        // Upright books standing inside the translucent acrylic ledge
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
        ) {
            LazyRow(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(items, key = { "${title}_${it.mangaId}" }) { book ->
                    NovelShelfBookCover(
                        title = book.title,
                        coverUrl = book.coverUrl,
                        onClick = { onOpenBook(book) }
                    )
                }
            }

            // Frosted acrylic/glass shelf bar overlapping lower 34% of the books + corner rivets
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .align(Alignment.BottomCenter)
                    .shadow(
                        elevation = 8.dp,
                        shape = RoundedCornerShape(10.dp),
                        ambientColor = shelfTint.copy(alpha = 0.40f),
                        spotColor = shelfTint.copy(alpha = 0.40f)
                    )
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                shelfTint.copy(alpha = if (colors.isLightTheme) 0.44f else 0.34f),
                                shelfTint.copy(alpha = if (colors.isLightTheme) 0.62f else 0.50f)
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.62f),
                                shelfTint.copy(alpha = 0.30f)
                            )
                        ),
                        shape = RoundedCornerShape(10.dp)
                    )
            ) {
                // Subtle metallic top lip sheen
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.15f),
                                    Color.White.copy(alpha = 0.55f),
                                    Color.White.copy(alpha = 0.15f)
                                )
                            )
                        )
                )
                // Left & right screw/rivet pins
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cy = size.height * 0.52f
                    val pinOffset = 10.dp.toPx()
                    val r = 4.dp.toPx()
                    listOf(pinOffset, size.width - pinOffset).forEach { cx ->
                        drawCircle(
                            color = Color.Black.copy(alpha = 0.25f),
                            radius = r + 1.dp.toPx(),
                            center = Offset(cx, cy + 1.dp.toPx())
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color(0xFFF3F4F6), Color(0xFF9CA3AF)),
                                center = Offset(cx - 1.dp.toPx(), cy - 1.dp.toPx()),
                                radius = r * 1.4f
                            ),
                            radius = r,
                            center = Offset(cx, cy)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NovelShelfBookCover(
    title: String,
    coverUrl: String?,
    onClick: () -> Unit,
    width: Dp = 104.dp,
    height: Dp = 152.dp
) {
    val colors = rememberMangaThemeColors()
    val req = rememberKestrelImageRequest(
        url = coverUrl,
        width = 400,
        height = 600,
        hdQuality = true
    )
    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .shadow(6.dp, RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surfaceHigh)
            .border(0.6.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        if (req != null) {
            AsyncImage(
                model = req,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = title,
                    color = colors.textPrimary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        // Subtle book spine edge shadow on the left
        Box(
            modifier = Modifier
                .width(6.dp)
                .fillMaxHeight()
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Black.copy(alpha = 0.28f), Color.Transparent)
                    )
                )
        )
    }
}

/**
 * Novel-only Library / Shelf-Book view inspired by the "Finished" reference image:
 * - Summary card with total book count + search + `+` button
 * - 2-column sort/filter pills (List, By Month, Genre, Author, Rating, Abc Title)
 * - Grouped 3-column crisp HD book grids (or list rows when List mode is active)
 */
@Composable
internal fun NovelLibraryShelfView(
    books: List<MangaProgressInfo>,
    sortMode: NovelLibrarySortMode,
    onSelectSortMode: (NovelLibrarySortMode) -> Unit,
    onOpenBook: (MangaProgressInfo) -> Unit,
    onSearchClick: () -> Unit,
    onAddClick: () -> Unit,
    bottomClearance: Dp
) {
    val colors = rememberMangaThemeColors()
    val grouped = remember(books, sortMode) {
        when (sortMode) {
            NovelLibrarySortMode.LIST -> listOf("All Books" to books.sortedByDescending { it.updatedAtEpochMs })
            NovelLibrarySortMode.BY_MONTH -> {
                val fmt = SimpleDateFormat("MMMM yyyy", Locale.US)
                books.sortedByDescending { it.updatedAtEpochMs }
                    .groupBy { if (it.updatedAtEpochMs > 0L) fmt.format(Date(it.updatedAtEpochMs)) else "Saved" }
                    .toList()
            }
            NovelLibrarySortMode.GENRE -> {
                books.groupBy { if (it.isFavorite) "Favourites" else "Reading" }.toList()
            }
            NovelLibrarySortMode.AUTHOR -> {
                books.groupBy { it.sourceName.ifBlank { "Novel Source" } }.toList()
            }
            NovelLibrarySortMode.RATING -> {
                val finished = books.filter { it.totalPages > 0 && it.lastPageRead + 1 >= it.totalPages }
                val active = books.filter { it !in finished }
                buildList {
                    if (active.isNotEmpty()) add("In Progress" to active)
                    if (finished.isNotEmpty()) add("Completed" to finished)
                }
            }
            NovelLibrarySortMode.ABC -> {
                books.sortedBy { it.title.lowercase(Locale.US) }
                    .groupBy { it.title.firstOrNull()?.uppercaseChar()?.toString() ?: "#" }
                    .toList()
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomClearance + 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Summary & 2-column Sort Pill Card
        item(key = "novel_lib_header_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.surfaceLow)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(22.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MenuBook,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "${books.size} book${if (books.size == 1) "" else "s"}",
                                color = colors.textPrimary,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        val favCount = books.count { it.isFavorite }
                        Text(
                            text = "$favCount in favourites",
                            color = colors.textSecondary,
                            fontSize = 12.5.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                                .clickable(onClick = onSearchClick),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = "Search", tint = colors.textPrimary, modifier = Modifier.size(19.dp))
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surfaceHigh)
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                                .clickable(onClick = onAddClick),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = "Add source", tint = colors.textPrimary, modifier = Modifier.size(20.dp))
                        }
                    }
                }

                // 2-column sort / view pills (exact match to Finished reference!)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NovelLibrarySortMode.entries.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { mode ->
                                val active = mode == sortMode
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (active) colors.accent else colors.surface)
                                        .border(
                                            1.dp,
                                            if (active) colors.accent else colors.borderSubtle,
                                            RoundedCornerShape(12.dp)
                                        )
                                        .clickable { onSelectSortMode(mode) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = mode.icon,
                                        contentDescription = null,
                                        tint = if (active) colors.onAccent else colors.textPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = mode.label,
                                        color = if (active) colors.onAccent else colors.textPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (books.isEmpty()) {
            item(key = "novel_lib_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(colors.surfaceLow)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(22.dp))
                        .padding(vertical = 36.dp, horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.MenuBook, null, tint = colors.accent.copy(alpha = 0.7f), modifier = Modifier.size(34.dp))
                        Text("Your bookshelf is empty", color = colors.textPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Open a novel source and tap Bookmark to place books onto your shelves.",
                            color = colors.textSecondary,
                            fontSize = 12.5.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            grouped.forEach { (groupTitle, groupBooks) ->
                item(key = "novel_grp_$groupTitle") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(colors.surfaceLow)
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(22.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = groupTitle,
                                color = colors.textPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Serif
                            )
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.surface)
                                    .border(1.dp, colors.borderSubtle, CircleShape)
                                    .padding(horizontal = 9.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Filled.MenuBook, null, tint = colors.textSecondary, modifier = Modifier.size(12.dp))
                                Text(
                                    text = "${groupBooks.size} book${if (groupBooks.size == 1) "" else "s"}",
                                    color = colors.textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        if (sortMode == NovelLibrarySortMode.LIST) {
                            groupBooks.forEach { book ->
                                val req = rememberKestrelImageRequest(book.coverUrl, width = 220, height = 320, hdQuality = true)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(colors.surface)
                                        .clickable { onOpenBook(book) }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(48.dp)
                                            .height(70.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(colors.surfaceHigh)
                                    ) {
                                        if (req != null) {
                                            AsyncImage(req, book.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(book.title, color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            book.lastChapterName ?: book.sourceName,
                                            color = colors.textSecondary,
                                            fontSize = 11.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = colors.textMuted)
                                }
                            }
                        } else {
                            // 3-column crisp HD book cover grid
                            groupBooks.chunked(3).forEach { rowBooks ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    rowBooks.forEach { book ->
                                        val req = rememberKestrelImageRequest(book.coverUrl, width = 360, height = 540, hdQuality = true)
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable { onOpenBook(book) },
                                            verticalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .aspectRatio(0.67f)
                                                    .shadow(4.dp, RoundedCornerShape(10.dp))
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(colors.surfaceHigh)
                                                    .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                                            ) {
                                                if (req != null) {
                                                    AsyncImage(
                                                        model = req,
                                                        contentDescription = book.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                }
                                            }
                                            Text(
                                                text = book.title,
                                                color = colors.textPrimary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                lineHeight = 15.sp
                                            )
                                        }
                                    }
                                    repeat(3 - rowBooks.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * New Novel Detail Page layout inspired by the centered-cover "Scavengers" reference:
 * - Soft blurred HD cover backdrop fading into canvas
 * - Centered crisp HD floating book cover + Title + Author
 * - 3-column stat cards (Rating, Chapters, Lang/Status)
 * - Reading Progress card with chapter label + percentage + sleek horizontal progress bar
 * - Synopsis section (expandable) + genre chips
 * - Prominent full-width "Continue reading" / "Start reading" CTA button
 * - Clean chapter list below
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NovelBookDetailContent(
    details: MangaDetails,
    progress: MangaProgressInfo?,
    filteredChapters: List<MangaChapter>,
    readIds: Set<String>,
    readCount: Int,
    totalChapters: Int,
    overallProgressFraction: Float,
    overallPercent: Int,
    resumeChapter: MangaChapter?,
    synopsisExpanded: Boolean,
    showUnreadOnly: Boolean,
    onToggleSynopsis: () -> Unit,
    onToggleUnread: (Boolean) -> Unit,
    onToggleSort: () -> Unit,
    onToggleFavorite: () -> Unit,
    onBack: () -> Unit,
    onShare: () -> Unit,
    onRefresh: () -> Unit,
    onReadChapter: (MangaChapter) -> Unit
) {
    val colors = rememberMangaDetailColors()
    val heroCoverReq = rememberKestrelImageRequest(
        url = details.summary.coverUrl,
        headers = details.summary.coverHeaders,
        width = 720,
        height = 1080,
        hdQuality = true
    )
    val authorText = details.summary.author?.takeIf { it.isNotBlank() }
        ?: details.artist?.takeIf { it.isNotBlank() }
        ?: details.summary.sourceName
    val ratingText = details.summary.rating?.takeIf { it > 0.0 }?.let {
        val norm = if (it > 5.0) it / 2.0 else it
        String.format(Locale.US, "%.1f/5", norm)
    } ?: "—"
    val statusText = details.summary.status?.takeIf { it.isNotBlank() } ?: "Ongoing"

    Box(modifier = Modifier.fillMaxSize().background(colors.canvas)) {
        // Blurred HD cover atmospheric backdrop at top
        if (heroCoverReq != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
            ) {
                AsyncImage(
                    model = heroCoverReq,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.55f,
                    modifier = Modifier.fillMaxSize().blur(42.dp)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    colors.canvas.copy(alpha = 0.25f),
                                    colors.canvas.copy(alpha = 0.72f),
                                    colors.canvas
                                )
                            )
                        )
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 112.dp)
        ) {
            // Top bar
            item(key = "nb_topbar") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceLow.copy(alpha = 0.72f))
                            .border(1.dp, colors.borderSubtle, CircleShape)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = colors.textPrimary, modifier = Modifier.size(20.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceLow.copy(alpha = 0.72f))
                                .border(1.dp, colors.borderSubtle, CircleShape)
                        ) {
                            Icon(Icons.Outlined.Refresh, "Refresh", tint = colors.textPrimary, modifier = Modifier.size(19.dp))
                        }
                        IconButton(
                            onClick = onShare,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceLow.copy(alpha = 0.72f))
                                .border(1.dp, colors.borderSubtle, CircleShape)
                        ) {
                            Icon(Icons.Outlined.Share, "Share", tint = colors.textPrimary, modifier = Modifier.size(19.dp))
                        }
                        IconButton(
                            onClick = onToggleFavorite,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceLow.copy(alpha = 0.72f))
                                .border(1.dp, colors.borderSubtle, CircleShape)
                        ) {
                            Icon(
                                imageVector = if (details.isFavorite) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                contentDescription = "Bookmark",
                                tint = if (details.isFavorite) colors.accent else colors.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Centered crisp HD Book Cover + Title + Author
            item(key = "nb_hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(164.dp)
                            .height(238.dp)
                            .shadow(18.dp, RoundedCornerShape(14.dp))
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surfaceHigh)
                            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                    ) {
                        if (heroCoverReq != null) {
                            AsyncImage(
                                model = heroCoverReq,
                                contentDescription = details.summary.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(8.dp)
                                .fillMaxHeight()
                                .background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.28f), Color.Transparent)))
                        )
                    }
                    Text(
                        text = details.summary.title,
                        color = colors.textPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        lineHeight = 27.sp
                    )
                    Text(
                        text = authorText,
                        color = colors.textSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // 3-Column Stat Cards (Rating / Chapters / Status)
            item(key = "nb_stats") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    NovelStatCard("Rating", ratingText, Icons.Filled.Star, Modifier.weight(1f))
                    NovelStatCard("Chapters", if (totalChapters > 0) "$totalChapters" else "—", Icons.Filled.MenuBook, Modifier.weight(1f))
                    NovelStatCard("Status", statusText.take(10), null, Modifier.weight(1f))
                }
            }

            // Reading Progress Card
            item(key = "nb_progress") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surfaceLow)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = resumeChapter?.name ?: "Ready to start",
                        color = colors.textPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Chapter $readCount of $totalChapters",
                            color = colors.textSecondary,
                            fontSize = 12.sp
                        )
                        Text(
                            text = "$overallPercent%",
                            color = colors.accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceHigh)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(overallProgressFraction.coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(colors.accent)
                        )
                    }
                }
            }

            // Synopsis + Genre Chips
            val desc = (details.description ?: details.summary.description).orEmpty().trim()
            if (desc.isNotBlank() || details.genres.isNotEmpty()) {
                item(key = "nb_synopsis") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Synopsis",
                            color = colors.textPrimary,
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (desc.isNotBlank()) {
                            Text(
                                text = desc,
                                color = colors.textSecondary,
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp,
                                maxLines = if (synopsisExpanded) Int.MAX_VALUE else 5,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable(onClick = onToggleSynopsis)
                            )
                            Text(
                                text = if (synopsisExpanded) "Show less" else "Read more",
                                color = colors.accent,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable(onClick = onToggleSynopsis)
                            )
                        }
                        if (details.genres.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                details.genres.take(8).forEach { g ->
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(colors.surfaceLow)
                                            .border(1.dp, colors.borderSubtle, CircleShape)
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text(g, color = colors.textSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Chapters List Header
            item(key = "nb_chapters_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                        .background(colors.surfaceLow)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Chapters", color = colors.textPrimary, fontSize = 16.5.sp, fontWeight = FontWeight.Bold)
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.surface)
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("${filteredChapters.size}", color = colors.textSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(false to "All", true to "Unread").forEach { (unread, label) ->
                                val active = showUnreadOnly == unread
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (active) colors.accent else colors.surface)
                                        .clickable { onToggleUnread(unread) }
                                        .padding(horizontal = 11.dp, vertical = 5.dp)
                                ) {
                                    Text(label, color = if (active) colors.onAccent else colors.textSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            IconButton(onClick = onToggleSort, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Outlined.SwapVert, "Sort", tint = colors.accent, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }

            if (filteredChapters.isEmpty()) {
                item(key = "nb_ch_empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clip(RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp))
                            .background(colors.surfaceLow)
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp))
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("No chapters available", color = colors.textSecondary, fontSize = 13.sp)
                    }
                }
            } else {
                items(count = filteredChapters.size, key = { i -> filteredChapters[i].id }) { i ->
                    val ch = filteredChapters[i]
                    val isLast = i == filteredChapters.lastIndex
                    val isRead = ch.id in readIds || ch.url in readIds
                    val isCurrent = ch.id == progress?.lastChapterId
                    val dateLabel = remember(ch.dateUploadEpochMs) {
                        if (ch.dateUploadEpochMs > 0L) SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(ch.dateUploadEpochMs)) else null
                    }
                    val shape = if (isLast) RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp) else RoundedCornerShape(0.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clip(shape)
                            .background(colors.surfaceLow)
                            .border(0.5.dp, colors.borderSubtle.copy(alpha = 0.5f), shape)
                            .clickable { onReadChapter(ch) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = ch.name,
                                    color = when {
                                        isCurrent -> colors.accent
                                        isRead -> colors.textMuted
                                        else -> colors.textPrimary
                                    },
                                    fontSize = 14.5.sp,
                                    fontWeight = if (isRead && !isCurrent) FontWeight.Normal else FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (dateLabel != null) {
                                    Text(dateLabel, color = colors.textMuted, fontSize = 11.5.sp)
                                }
                            }
                            if (isCurrent) {
                                Text("Reading", color = colors.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            } else if (isRead) {
                                Text("Read", color = colors.textMuted, fontSize = 11.5.sp)
                            }
                        }
                        if (!isLast) {
                            HorizontalDivider(color = colors.borderSubtle.copy(alpha = 0.5f), thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
            }
        }

        // Full-width floating "Continue reading" / "Start reading" button at bottom
        if (resumeChapter != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, colors.canvas.copy(alpha = 0.92f), colors.canvas)
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .shadow(10.dp, RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.accent)
                        .clickable { onReadChapter(resumeChapter) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (progress?.lastChapterId != null) "Continue reading" else "Start reading",
                        color = colors.onAccent,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun NovelStatCard(
    label: String,
    value: String,
    icon: ImageVector?,
    modifier: Modifier = Modifier
) {
    val colors = rememberMangaThemeColors()
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceLow)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = label,
            color = colors.textSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(icon, null, tint = colors.accent, modifier = Modifier.size(14.dp))
            }
            Text(
                text = value,
                color = colors.textPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
