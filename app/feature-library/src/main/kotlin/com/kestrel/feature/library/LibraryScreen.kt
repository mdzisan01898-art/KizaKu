// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.library

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.AnisuAmbientCirclesBackground
import com.kestrel.core.designsystem.AnisuFrostedCard
import com.kestrel.core.designsystem.AnisuFrostedTopBar
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.WithoutPlatformOverscroll
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.onPrimaryColor
import com.kestrel.core.designsystem.posterReveal
import com.kestrel.core.designsystem.primaryColor
import com.kestrel.core.designsystem.rememberIsTvLayout
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.download.HighSpeedDownloadManager
import com.kestrel.domain.model.AppDeviceMode
import com.kestrel.domain.model.DownloadStatus
import com.kestrel.domain.model.DownloadTask
import com.kestrel.domain.model.FrostedBlurSettings
import com.kestrel.domain.model.LibraryEntry
import com.kestrel.domain.model.StreamMetadataParser

@Composable
fun LibraryScreen(
    onOpenEntry: (LibraryEntry) -> Unit = {},
    onOpenExtensions: () -> Unit = {},
    onPlayOffline: () -> Unit = {},
    onPlayOfflineMusic: (DownloadTask) -> Unit = {},
    downloadsOnly: Boolean = false,
    onBack: (() -> Unit)? = null,
    appDeviceMode: AppDeviceMode = AppDeviceMode.AUTO,
    tvPosterScale: Float = 1.0f,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (rememberIsTvLayout(appDeviceMode)) {
        TvLibraryScreen(
            state = state,
            onSelectTab = viewModel::selectTab,
            onClearHistory = viewModel::clearHistory,
            onOpenEntry = onOpenEntry,
            onPlayOfflineDownload = { task ->
                if (task.providerId == HighSpeedDownloadManager.MUSIC_PROVIDER_ID) {
                    onPlayOfflineMusic(task)
                } else if (viewModel.playOfflineDownload(task)) {
                    onPlayOffline()
                }
            },
            posterScale = tvPosterScale,
            modifier = modifier
        )
        return
    }

    val colors = KestrelTheme.colors
    val blur = state.anisuSettings.frostedBlur
    val accent = if (state.isAnisuGlass) state.anisuSettings.colorSwatch.primaryColor() else colors.accent
    val onAccent = if (state.isAnisuGlass) state.anisuSettings.colorSwatch.onPrimaryColor() else colors.onAccent
    val navClearance = kestrelNavClearance()
    var searchQuery by remember { mutableStateOf("") }

    val filteredDownloads = remember(state.downloads, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) state.downloads
        else state.downloads.filter {
            it.title.lowercase().contains(q) ||
                it.serverName.lowercase().contains(q) ||
                it.qualityLabel.lowercase().contains(q) ||
                it.languageLabel.lowercase().contains(q) ||
                (it.episodeLabel?.lowercase()?.contains(q) == true)
        }
    }
    val downloadGroups = remember(filteredDownloads) {
        buildDownloadShowGroups(filteredDownloads)
    }
    var selectedDownloadGroupKey by remember { mutableStateOf<String?>(null) }
    val activeDownloadGroup = remember(downloadGroups, selectedDownloadGroupKey) {
        val key = selectedDownloadGroupKey ?: return@remember null
        downloadGroups.firstOrNull { it.groupKey == key && it.isSeriesGroup }
    }
    LaunchedEffect(activeDownloadGroup, selectedDownloadGroupKey) {
        if (selectedDownloadGroupKey != null && activeDownloadGroup == null) {
            selectedDownloadGroupKey = null
        }
    }
    BackHandler(enabled = selectedDownloadGroupKey != null) {
        selectedDownloadGroupKey = null
    }

    val tabEntries = when (state.selectedTab) {
        LibraryTab.DOWNLOADS -> emptyList()
        LibraryTab.FAVORITES -> state.favorites
        LibraryTab.HISTORY -> state.history
    }

    val filteredEntries = remember(tabEntries, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) tabEntries
        else tabEntries.filter {
            it.title.lowercase().contains(q) ||
                it.providerName.lowercase().contains(q) ||
                (it.lastEpisodeLabel?.lowercase()?.contains(q) == true)
        }
    }

    LaunchedEffect(downloadsOnly) {
        if (downloadsOnly && state.selectedTab != LibraryTab.DOWNLOADS) {
            viewModel.selectTab(LibraryTab.DOWNLOADS)
        }
    }

    val effectiveTab = if (downloadsOnly) LibraryTab.DOWNLOADS else state.selectedTab

    val tabs = remember {
        listOf(
            LibraryTab.DOWNLOADS to "Downloads",
            LibraryTab.FAVORITES to "Favorites",
            LibraryTab.HISTORY to "History"
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        AnisuAmbientCirclesBackground(settings = state.anisuSettings)

        WithoutPlatformOverscroll {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (downloadsOnly) Modifier else Modifier.statusBarsPadding()),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = if (downloadsOnly) 92.dp else 12.dp,
                    bottom = navClearance + 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                flingBehavior = rememberKestrelFling()
            ) {
                item(key = "library_search") {
                    AnisuFrostedCard(
                        blurSettings = blur,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                                cursorBrush = SolidColor(accent),
                                modifier = Modifier.weight(1f),
                                decorationBox = { inner ->
                                    if (searchQuery.isEmpty()) {
                                        Text(
                                            text = if (effectiveTab == LibraryTab.DOWNLOADS) {
                                                "Search downloads, quality, language..."
                                            } else {
                                                "Search your library..."
                                            },
                                            color = Color.White.copy(alpha = 0.5f),
                                            fontSize = 14.sp
                                        )
                                    }
                                    inner()
                                }
                            )
                            if (searchQuery.isNotEmpty()) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Clear",
                                    tint = Color.White.copy(alpha = 0.65f),
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clickable { searchQuery = "" }
                                )
                            } else if (effectiveTab == LibraryTab.HISTORY && state.history.isNotEmpty()) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteSweep,
                                    contentDescription = "Clear history",
                                    tint = Color(0xFFFB7185),
                                    modifier = Modifier
                                        .size(19.dp)
                                        .clickable { viewModel.clearHistory() }
                                )
                            }
                        }
                    }
                }

                if (!downloadsOnly) {
                    item(key = "library_tabs") {
                        AnisuFrostedCard(
                            blurSettings = blur,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(5.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                tabs.forEach { (tab, label) ->
                                    val selected = state.selectedTab == tab
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(13.dp))
                                            .background(if (selected) accent else Color.Transparent)
                                            .clickable { viewModel.selectTab(tab) }
                                            .padding(vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            color = if (selected) onAccent else Color.White.copy(alpha = 0.72f),
                                            fontSize = 13.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (effectiveTab == LibraryTab.DOWNLOADS) {
                    if (filteredDownloads.isEmpty()) {
                        item(key = "downloads_empty") {
                            AnisuFrostedCard(
                                blurSettings = blur,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 34.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(CircleShape)
                                            .background(accent.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Download,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(25.dp)
                                        )
                                    }
                                    Text(
                                        text = if (searchQuery.isNotBlank()) "No downloads match \"$searchQuery\"" else "No downloads yet",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    Text(
                                        text = "Tap the Download button on any movie or episode to select quality, language, and server for high-speed offline viewing.",
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp,
                                        color = Color.White.copy(alpha = 0.65f)
                                    )
                                }
                            }
                        }
                    } else if (activeDownloadGroup != null) {
                        item(key = "dl_group_header_${activeDownloadGroup.groupKey}") {
                            AnisuFrostedCard(
                                blurSettings = blur,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.08f))
                                            .border(0.75.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                                            .clickable { selectedDownloadGroupKey = null },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                            contentDescription = "Back to shows",
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .width(42.dp)
                                            .aspectRatio(2f / 3f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color.White.copy(alpha = 0.08f))
                                    ) {
                                        if (!activeDownloadGroup.posterUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = rememberKestrelImageRequest(activeDownloadGroup.posterUrl, emptyMap(), 120, 180),
                                                contentDescription = activeDownloadGroup.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = activeDownloadGroup.title,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${activeDownloadGroup.tasks.size} episode${if (activeDownloadGroup.tasks.size == 1) "" else "s"} • ${StreamMetadataParser.formatBytes(activeDownloadGroup.totalBytes)}",
                                            fontSize = 12.sp,
                                            color = Color.White.copy(alpha = 0.65f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        items(
                            items = activeDownloadGroup.tasks,
                            key = { "dl_ep_${it.id}" }
                        ) { task ->
                            AuraDownloadTaskCard(
                                task = task,
                                blurSettings = blur,
                                accent = accent,
                                onAccent = onAccent,
                                onPlayOffline = {
                                    if (task.providerId == HighSpeedDownloadManager.MUSIC_PROVIDER_ID) {
                                        onPlayOfflineMusic(task)
                                    } else if (viewModel.playOfflineDownload(task)) {
                                        onPlayOffline()
                                    }
                                },
                                onPause = { viewModel.pauseDownload(task.id) },
                                onResume = { viewModel.resumeDownload(task.id) },
                                onRetry = { viewModel.retryDownload(task.id) },
                                onDelete = { viewModel.deleteDownload(task.id) }
                            )
                        }
                    } else {
                        items(
                            items = downloadGroups,
                            key = { "dl_grp_${it.groupKey}" }
                        ) { group ->
                            if (group.isSeriesGroup) {
                                AuraDownloadGroupCard(
                                    group = group,
                                    blurSettings = blur,
                                    accent = accent,
                                    onOpen = { selectedDownloadGroupKey = group.groupKey }
                                )
                            } else {
                                val task = group.tasks.first()
                                AuraDownloadTaskCard(
                                    task = task,
                                    blurSettings = blur,
                                    accent = accent,
                                    onAccent = onAccent,
                                    onPlayOffline = {
                                        if (task.providerId == HighSpeedDownloadManager.MUSIC_PROVIDER_ID) {
                                            onPlayOfflineMusic(task)
                                        } else if (viewModel.playOfflineDownload(task)) {
                                            onPlayOffline()
                                        }
                                    },
                                    onPause = { viewModel.pauseDownload(task.id) },
                                    onResume = { viewModel.resumeDownload(task.id) },
                                    onRetry = { viewModel.retryDownload(task.id) },
                                    onDelete = { viewModel.deleteDownload(task.id) }
                                )
                            }
                        }
                    }
                } else if (filteredEntries.isEmpty()) {
                    item(key = "library_empty") {
                        val (emptyIcon, emptyTitle, emptySubtitle) = when (state.selectedTab) {
                            LibraryTab.FAVORITES -> Triple(
                                Icons.Outlined.Bookmarks,
                                "No favorites saved yet",
                                "Bookmark titles from any details page to build your collection."
                            )
                            else -> Triple(
                                Icons.Outlined.History,
                                "Watch history is empty",
                                "Everything you stream inside Kizaku will show up right here."
                            )
                        }
                        AnisuFrostedCard(
                            blurSettings = blur,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 34.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = emptyIcon,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(25.dp)
                                    )
                                }
                                Text(
                                    text = if (searchQuery.isNotBlank()) "No matches for \"$searchQuery\"" else emptyTitle,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = emptySubtitle,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = Color.White.copy(alpha = 0.65f)
                                )
                            }
                        }
                    }
                } else {
                    items(
                        items = filteredEntries,
                        key = { "${state.selectedTab.name}_${it.providerId}_${it.mediaId}" }
                    ) { entry ->
                        AuraLibraryEntryCard(
                            entry = entry,
                            blurSettings = blur,
                            accent = accent,
                            showProgress = state.selectedTab != LibraryTab.FAVORITES && entry.durationMs > 0L,
                            onOpen = { onOpenEntry(entry) },
                            onRemove = when (state.selectedTab) {
                                LibraryTab.FAVORITES -> { { viewModel.removeFavorite(entry.mediaId) } }
                                else -> { { viewModel.removeFromHistory(entry.mediaId) } }
                            }
                        )
                    }
                }
            }
        }

        if (downloadsOnly) {
            AnisuFrostedTopBar(
                title = "Downloads",
                onBack = onBack,
                blurSettings = blur
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuraDownloadGroupCard(
    group: DownloadShowGroup,
    blurSettings: FrostedBlurSettings,
    accent: Color,
    onOpen: () -> Unit
) {
    val allCompleted = group.completedCount == group.tasks.size
    val hasActive = group.downloadingCount > 0 || group.queuedCount > 0
    val hasFailed = group.failedCount > 0
    val pct = (group.aggregateProgress * 100f).toInt().coerceIn(0, 100)

    AnisuFrostedCard(
        blurSettings = blurSettings,
        modifier = Modifier
            .fillMaxWidth()
            .posterReveal()
            .clickable(onClick = onOpen)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(70.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(0.85.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                ) {
                    if (!group.posterUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = rememberKestrelImageRequest(group.posterUrl, emptyMap(), 180, 270),
                            contentDescription = group.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))
                                )
                            )
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .border(0.6.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "${group.tasks.size} EP",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = group.title,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AuraDownloadTagChip(
                            label = "${group.completedCount}/${group.tasks.size} Offline",
                            highlighted = allCompleted,
                            accent = accent
                        )
                        if (group.totalBytes > 0L) {
                            AuraDownloadTagChip(
                                label = StreamMetadataParser.formatBytes(group.totalBytes),
                                highlighted = false,
                                accent = accent
                            )
                        }
                        if (group.qualitiesSummary.isNotBlank()) {
                            AuraDownloadTagChip(
                                label = group.qualitiesSummary,
                                highlighted = false,
                                accent = accent
                            )
                        }
                    }
                    val statusText = when {
                        allCompleted -> "Tap to view all downloaded episodes"
                        hasActive -> "${group.downloadingCount + group.queuedCount} active • $pct% overall"
                        hasFailed -> "${group.failedCount} failed • Tap to manage episodes"
                        else -> "${group.pausedCount} paused • Tap to view episodes"
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (allCompleted) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircleOutline,
                                contentDescription = null,
                                tint = Color(0xFF4ADE80),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = statusText,
                            fontSize = 11.5.sp,
                            fontWeight = if (allCompleted || hasActive) FontWeight.SemiBold else FontWeight.Normal,
                            color = when {
                                allCompleted -> Color(0xFF4ADE80)
                                hasFailed -> Color(0xFFFCA5A5)
                                hasActive -> accent
                                else -> Color.White.copy(alpha = 0.65f)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (!allCompleted) {
                LinearProgressIndicator(
                    progress = { group.aggregateProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape),
                    color = if (hasFailed && !hasActive) Color(0xFFFB7185) else accent,
                    trackColor = Color.White.copy(alpha = 0.12f)
                )
            }
        }
    }
}

internal data class DownloadShowGroup(
    val groupKey: String,
    val title: String,
    val posterUrl: String?,
    val tasks: List<DownloadTask>,
    val isSeriesGroup: Boolean,
    val completedCount: Int,
    val downloadingCount: Int,
    val queuedCount: Int,
    val pausedCount: Int,
    val failedCount: Int,
    val totalBytes: Long,
    val aggregateProgress: Float,
    val qualitiesSummary: String
)

internal fun buildDownloadShowGroups(tasks: List<DownloadTask>): List<DownloadShowGroup> {
    if (tasks.isEmpty()) return emptyList()
    val grouped = LinkedHashMap<String, MutableList<DownloadTask>>()
    tasks.forEach { task ->
        val key = if (task.providerId == HighSpeedDownloadManager.MUSIC_PROVIDER_ID) {
            "music_${task.id}"
        } else {
            val base = task.mediaId.takeIf { it.isNotBlank() }
                ?: task.title.lowercase().trim()
            "show_$base"
        }
        grouped.getOrPut(key) { mutableListOf() }.add(task)
    }
    return grouped.entries.map { (key, list) ->
        val sorted = list.sortedWith(
            compareBy<DownloadTask>(
                { it.seasonNumber ?: 0 },
                { it.episodeNumber ?: 0 },
                { it.createdAtEpochMs }
            )
        )
        val first = sorted.first()
        val isSeries = sorted.size > 1 || sorted.any {
            !it.episodeId.isNullOrBlank() || it.episodeNumber != null || it.seasonNumber != null
        }
        val completed = sorted.count { it.status == DownloadStatus.COMPLETED }
        val downloading = sorted.count { it.status == DownloadStatus.DOWNLOADING }
        val queued = sorted.count { it.status == DownloadStatus.QUEUED }
        val paused = sorted.count { it.status == DownloadStatus.PAUSED }
        val failed = sorted.count { it.status == DownloadStatus.FAILED }
        val totalBytes = sorted.sumOf {
            if (it.totalBytes > 0L) it.totalBytes else it.downloadedBytes
        }
        val avgProgress = if (sorted.isEmpty()) 0f else {
            sorted.map { if (it.status == DownloadStatus.COMPLETED) 1f else it.progressFraction.coerceIn(0f, 1f) }
                .average()
                .toFloat()
                .coerceIn(0f, 1f)
        }
        val qualities = sorted.mapNotNull { it.qualityLabel.takeIf { q -> q.isNotBlank() } }
            .distinct()
            .take(2)
            .joinToString("/")
        DownloadShowGroup(
            groupKey = key,
            title = first.title,
            posterUrl = sorted.firstNotNullOfOrNull { it.posterUrl?.takeIf { u -> u.isNotBlank() } },
            tasks = sorted,
            isSeriesGroup = isSeries && first.providerId != HighSpeedDownloadManager.MUSIC_PROVIDER_ID,
            completedCount = completed,
            downloadingCount = downloading,
            queuedCount = queued,
            pausedCount = paused,
            failedCount = failed,
            totalBytes = totalBytes,
            aggregateProgress = avgProgress,
            qualitiesSummary = qualities
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuraDownloadTaskCard(
    task: DownloadTask,
    blurSettings: FrostedBlurSettings,
    accent: Color,
    onAccent: Color,
    onPlayOffline: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit
) {
    val isCompleted = task.status == DownloadStatus.COMPLETED
    val isDownloading = task.status == DownloadStatus.DOWNLOADING
    val isPaused = task.status == DownloadStatus.PAUSED
    val isFailed = task.status == DownloadStatus.FAILED
    val pct = (task.progressFraction * 100f).toInt().coerceIn(0, 100)

    AnisuFrostedCard(
        blurSettings = blurSettings,
        modifier = Modifier
            .fillMaxWidth()
            .posterReveal()
            .clickable(enabled = isCompleted, onClick = onPlayOffline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(68.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(0.85.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                ) {
                    if (!task.posterUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = rememberKestrelImageRequest(task.posterUrl, emptyMap(), 180, 270),
                            contentDescription = task.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.58f))
                                )
                            )
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(if (isCompleted) accent else Color.Black.copy(alpha = 0.6f))
                            .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when {
                                isCompleted -> Icons.Outlined.PlayArrow
                                isFailed -> Icons.Outlined.ErrorOutline
                                else -> Icons.Outlined.Download
                            },
                            contentDescription = null,
                            tint = if (isCompleted) onAccent else Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = task.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!task.episodeLabel.isNullOrBlank()) {
                        Text(
                            text = task.episodeLabel!!,
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.66f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AuraDownloadTagChip(label = task.qualityLabel, highlighted = true, accent = accent)
                        AuraDownloadTagChip(label = task.languageLabel, highlighted = false, accent = accent)
                        AuraDownloadTagChip(label = task.serverName.take(14), highlighted = false, accent = accent)
                    }

                    val statusLine = when (task.status) {
                        DownloadStatus.DOWNLOADING -> {
                            val speed = StreamMetadataParser.formatSpeed(task.speedBytesPerSec)
                            val threads = if (task.activeThreads > 1) " • ${task.activeThreads}x Turbo" else ""
                            val sizeInfo = if (task.totalBytes > 0L) {
                                "${StreamMetadataParser.formatBytes(task.downloadedBytes)} / ${StreamMetadataParser.formatBytes(task.totalBytes)}"
                            } else {
                                StreamMetadataParser.formatBytes(task.downloadedBytes)
                            }
                            "$speed$threads • $sizeInfo ($pct%)"
                        }
                        DownloadStatus.QUEUED -> "Queued • Starting multi-connection download..."
                        DownloadStatus.PAUSED -> "Paused • ${StreamMetadataParser.formatBytes(task.downloadedBytes)}${if (task.totalBytes > 0L) " / ${StreamMetadataParser.formatBytes(task.totalBytes)}" else ""} ($pct%)"
                        DownloadStatus.COMPLETED -> "Offline Ready • ${StreamMetadataParser.formatBytes(task.totalBytes.coerceAtLeast(task.downloadedBytes))}"
                        DownloadStatus.FAILED -> task.errorMessage ?: "Download failed"
                        DownloadStatus.CANCELLED -> "Cancelled"
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (isCompleted) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircleOutline,
                                contentDescription = null,
                                tint = Color(0xFF4ADE80),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = statusLine,
                            fontSize = 11.5.sp,
                            fontWeight = if (isDownloading || isCompleted) FontWeight.SemiBold else FontWeight.Normal,
                            color = when {
                                isCompleted -> Color(0xFF4ADE80)
                                isFailed -> Color(0xFFFCA5A5)
                                isDownloading -> accent
                                else -> Color.White.copy(alpha = 0.65f)
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (!isCompleted) {
                LinearProgressIndicator(
                    progress = { task.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape),
                    color = if (isFailed) Color(0xFFFB7185) else accent,
                    trackColor = Color.White.copy(alpha = 0.12f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when {
                    isCompleted -> {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(accent)
                                .clickable(onClick = onPlayOffline),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PlayArrow,
                                contentDescription = null,
                                tint = onAccent,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Play Offline",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = onAccent
                            )
                        }
                    }
                    isDownloading -> {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.09f))
                                .border(0.85.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                                .clickable(onClick = onPause),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.Pause, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pause", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                    isPaused -> {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(accent.copy(alpha = 0.18f))
                                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .clickable(onClick = onResume),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Resume", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = accent)
                        }
                    }
                    else -> {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(accent.copy(alpha = 0.18f))
                                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .clickable(onClick = onRetry),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = accent)
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.07f))
                        .border(0.75.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                        .clickable(onClick = onDelete),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete Download",
                        tint = Color(0xFFFB7185),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AuraLibraryEntryCard(
    entry: LibraryEntry,
    blurSettings: FrostedBlurSettings,
    accent: Color,
    showProgress: Boolean,
    onOpen: () -> Unit,
    onRemove: () -> Unit
) {
    val progress = if (entry.durationMs > 0L) {
        (entry.lastPositionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    AnisuFrostedCard(
        blurSettings = blurSettings,
        modifier = Modifier
            .fillMaxWidth()
            .posterReveal()
            .clickable(onClick = onOpen)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(72.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(0.85.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
            ) {
                if (!entry.posterUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = rememberKestrelImageRequest(entry.posterUrl, emptyMap(), 180, 270),
                        contentDescription = entry.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.58f))
                        .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = "Play",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = entry.title,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!entry.lastEpisodeLabel.isNullOrBlank()) {
                    Text(
                        text = entry.lastEpisodeLabel!!,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AuraDownloadTagChip(
                        label = entry.providerName.ifBlank { entry.type.name },
                        highlighted = false,
                        accent = accent
                    )
                    if (showProgress) {
                        val remainingMin = ((entry.durationMs - entry.lastPositionMs).coerceAtLeast(0L) / 60_000L)
                        Text(
                            text = if (remainingMin > 0L) "${remainingMin}m left" else "Watched",
                            fontSize = 11.5.sp,
                            color = Color.White.copy(alpha = 0.62f)
                        )
                    }
                }
                if (showProgress) {
                    Spacer(modifier = Modifier.height(2.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape),
                        color = accent,
                        trackColor = Color.White.copy(alpha = 0.14f)
                    )
                }
            }

            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Remove",
                    tint = Color.White.copy(alpha = 0.65f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun AuraDownloadTagChip(
    label: String,
    highlighted: Boolean,
    accent: Color
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (highlighted) accent.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.08f))
            .border(
                width = 0.75.dp,
                color = if (highlighted) accent.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.12f),
                shape = RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            color = if (highlighted) accent else Color.White.copy(alpha = 0.85f),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}
