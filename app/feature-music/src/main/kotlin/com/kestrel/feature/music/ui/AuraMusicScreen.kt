// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.music.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.rounded.ArrowCircleDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.AnisuAmbientCirclesBackground
import com.kestrel.core.designsystem.onPrimaryColor
import com.kestrel.core.designsystem.primaryColor
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.AnisuColorSwatch
import com.kestrel.domain.model.AnisuUiRedesignSettings
import com.kestrel.domain.model.DownloadStatus
import com.kestrel.domain.model.DownloadTask
import com.kestrel.domain.model.UserProfile
import com.kestrel.feature.music.model.MusicAppearanceStore
import com.kestrel.feature.music.model.MusicCardItem
import com.kestrel.feature.music.model.MusicCollectionDetail
import com.kestrel.feature.music.model.MusicItemType
import com.kestrel.feature.music.model.MusicMoodChip
import com.kestrel.feature.music.model.MusicPlayerUiState
import com.kestrel.feature.music.model.MusicSearchFilter
import com.kestrel.feature.music.model.MusicShelf
import com.kestrel.feature.music.model.MusicTrack
import com.kestrel.feature.music.model.upgradeMusicArtworkUrl
import com.kestrel.feature.music.viewmodel.MusicBrowseUiState
import com.kestrel.feature.music.viewmodel.MusicViewModel
import kotlinx.coroutines.flow.distinctUntilChanged

private enum class AuraLibrarySubPage(val title: String) {
    FAVORITES("Favorite Songs"),
    RECENT("Recently Played"),
    PLAYLISTS("Playlists"),
    DOWNLOADS("Offline Downloads")
}

private data class MusicBrowseCategorySpec(
    val title: String,
    val query: String,
    val startColor: Color,
    val endColor: Color
)

private val DefaultMusicBrowseCategories = listOf(
    MusicBrowseCategorySpec("All Music", "top music hits", Color(0xFF5A5247), Color(0xFF2B2721)),
    MusicBrowseCategorySpec("Hip-Hop/Rap", "hip hop rap hits", Color(0xFF7D2421), Color(0xFF3A0F0E)),
    MusicBrowseCategorySpec("Pop", "pop music hits", Color(0xFF47515E), Color(0xFF1F242D)),
    MusicBrowseCategorySpec("Electronic", "electronic dance hits", Color(0xFF7A5643), Color(0xFF33231C)),
    MusicBrowseCategorySpec("R&B/Soul", "r&b soul music", Color(0xFF58181F), Color(0xFF280A0E)),
    MusicBrowseCategorySpec("House", "house music mix", Color(0xFF63534A), Color(0xFF28211E)),
    MusicBrowseCategorySpec("Rock", "rock essentials", Color(0xFF334155), Color(0xFF151C26)),
    MusicBrowseCategorySpec("Indie", "indie alternative", Color(0xFF3B2E58), Color(0xFF181229))
)

/**
 * Standalone Aura Music Experience opened from Profile -> Music:
 * - Supports Default Aura Liquid Glass plus 11 custom Music Home styles
 * - Top-right profile avatar is replaced with Music Settings (styles + Echo Music providers)
 * - Powered 100% by real [MusicViewModel] & [MusicPlaybackController]
 */
@Composable
fun AuraMusicScreen(
    activeProfile: UserProfile,
    settings: AnisuUiRedesignSettings,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenStudioEqualizer: (() -> Unit)? = null,
    viewModel: MusicViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    LaunchedEffect(context) {
        MusicAppearanceStore.ensureInitialized(context)
    }

    val browseState by viewModel.browseState.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
    val isPlayerExpanded by viewModel.isPlayerExpanded.collectAsStateWithLifecycle()
    val appearance by MusicAppearanceStore.settings.collectAsStateWithLifecycle()

    // Sync persisted Echo Music provider selection into MusicViewModel when installed providers load.
    LaunchedEffect(appearance.selectedEchoProviderId, browseState.echoProviders) {
        val persistedId = appearance.selectedEchoProviderId
        if (persistedId != null && browseState.echoProviders.any { it.id == persistedId }) {
            if (browseState.selectedEchoProviderId != persistedId) {
                viewModel.selectEchoProvider(persistedId)
            }
        } else if (persistedId == null && browseState.selectedEchoProviderId != null) {
            viewModel.selectEchoProvider(null)
        }
    }

    var activeTab by rememberSaveable { mutableIntStateOf(0) } // 0=Home, 1=New, 2=Library, 3=Search
    var librarySubPage by rememberSaveable { mutableStateOf<AuraLibrarySubPage?>(null) }
    var trackMenuTarget by remember { mutableStateOf<MusicTrack?>(null) }
    var showMusicSettingsSheet by remember { mutableStateOf(false) }

    // Emerald active highlight on monochrome theme; otherwise follows user's Aura accent swatch.
    val activeNavColor = if (settings.colorSwatch == AnisuColorSwatch.WHITE) {
        Color(0xFF1ED760)
    } else {
        settings.colorSwatch.primaryColor()
    }
    val accent = settings.colorSwatch.primaryColor()
    val onAccent = settings.colorSwatch.onPrimaryColor()

    LaunchedEffect(browseState.toastMessage) {
        val msg = browseState.toastMessage ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        viewModel.dismissToast()
    }

    LaunchedEffect(activeTab) {
        when (activeTab) {
            0 -> viewModel.ensureHomeLoaded(force = false)
            1 -> {
                val newChip = browseState.chips.firstOrNull { it.id == "new_releases" || it.browseId == "FEmusic_new_releases" }
                    ?: MusicMoodChip(id = "new_releases", title = "New releases", browseId = "FEmusic_new_releases")
                if (browseState.shelves.isEmpty() || browseState.selectedChipId != newChip.id) {
                    viewModel.selectChip(newChip)
                }
            }
            3 -> viewModel.setSearchActive(true)
        }
        if (activeTab != 3 && browseState.searchActive) {
            viewModel.setSearchActive(false)
        }
    }

    BackHandler(enabled = true) {
        when {
            isPlayerExpanded -> viewModel.playbackController.closePlayerOverlay()
            showMusicSettingsSheet -> showMusicSettingsSheet = false
            trackMenuTarget != null -> trackMenuTarget = null
            browseState.activeDetail != null -> viewModel.closeCollection()
            activeTab == 2 && librarySubPage != null -> librarySubPage = null
            activeTab != 0 -> activeTab = 0
            else -> onClose()
        }
    }

    val hasMiniPlayer = playerState.currentTrack != null
    val bottomClearance = if (hasMiniPlayer) 180.dp else 112.dp
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF000000))
    ) {
        AnisuAmbientCirclesBackground(settings = settings)

        val detail = browseState.activeDetail
        if (detail != null) {
            AuraCollectionDetailView(
                detail = detail,
                isLoading = browseState.isLoadingDetail,
                accent = accent,
                onAccent = onAccent,
                bottomClearance = bottomClearance,
                onBack = { viewModel.closeCollection() },
                onPlayAll = {
                    detail.tracks.firstOrNull()?.let { first ->
                        viewModel.playTrack(
                            track = first,
                            queue = detail.tracks,
                            playlistTitle = detail.title,
                            sourceLabel = "Playing from ${detail.itemType.name.lowercase().replaceFirstChar { it.uppercase() }}"
                        )
                    }
                },
                onShufflePlay = {
                    val shuffled = detail.tracks.shuffled()
                    shuffled.firstOrNull()?.let { first ->
                        viewModel.playTrack(
                            track = first,
                            queue = shuffled,
                            playlistTitle = detail.title,
                            sourceLabel = "Shuffle • ${detail.title}"
                        )
                    }
                },
                onDownloadAll = { viewModel.downloadAllInCollection(detail) },
                onTrackClick = { track ->
                    viewModel.playTrack(
                        track = track,
                        queue = detail.tracks,
                        playlistTitle = detail.title,
                        sourceLabel = "Playing from ${detail.title}"
                    )
                },
                onTrackMore = { trackMenuTarget = it },
                onCardClick = { card, items, title -> viewModel.onCardClick(card, items, title) }
            )
        } else {
            when (activeTab) {
                0 -> {
                    AuraListenNowTab(
                        browseState = browseState,
                        accent = activeNavColor,
                        onAccent = onAccent,
                        bottomClearance = bottomClearance,
                        onChipSelected = { viewModel.selectChip(it) },
                        onSelectEchoProvider = { id ->
                            MusicAppearanceStore.setSelectedEchoProviderId(context, id)
                            viewModel.selectEchoProvider(id)
                        },
                        onCardClick = { card, items, title -> viewModel.onCardClick(card, items, title) },
                        onLoadMore = { viewModel.loadMoreHome() },
                        onRetry = { viewModel.ensureHomeLoaded(force = true) },
                        onOpenSettings = { showMusicSettingsSheet = true },
                        onOpenStudioEqualizer = onOpenStudioEqualizer,
                        onTrackMore = { trackMenuTarget = it },
                        onPlayReco = { viewModel.playTrack(track = it, queue = browseState.recoTracks, playlistTitle = "Recommended") },
                        onLoadMoreReco = { viewModel.loadMoreReco() }
                    )
                }
                1 -> AuraNewTab(
                    browseState = browseState,
                    accent = activeNavColor,
                    bottomClearance = bottomClearance,
                    onCardClick = { card, items, title -> viewModel.onCardClick(card, items, title) },
                    onRefresh = {
                        val newChip = MusicMoodChip(id = "new_releases", title = "New releases", browseId = "FEmusic_new_releases")
                        viewModel.selectChip(newChip)
                    },
                    onOpenSettings = { showMusicSettingsSheet = true }
                )
                2 -> {
                    val sub = librarySubPage
                    if (sub == null) {
                        AuraLibraryTab(
                            browseState = browseState,
                            accent = activeNavColor,
                            bottomClearance = bottomClearance,
                            onSelectSubPage = { librarySubPage = it },
                            onTrackClick = { track, list ->
                                viewModel.playTrack(track = track, queue = list, playlistTitle = "Library")
                            },
                            onTrackMore = { trackMenuTarget = it },
                            onOpenSettings = { showMusicSettingsSheet = true }
                        )
                    } else {
                        AuraLibrarySubPageView(
                            subPage = sub,
                            browseState = browseState,
                            accent = activeNavColor,
                            bottomClearance = bottomClearance,
                            onBack = { librarySubPage = null },
                            onTrackClick = { track, list ->
                                viewModel.playTrack(track = track, queue = list, playlistTitle = sub.title)
                            },
                            onTrackMore = { trackMenuTarget = it },
                            onPlayDownload = { viewModel.playOfflineDownload(it) },
                            onPauseDownload = { viewModel.pauseDownload(it) },
                            onResumeDownload = { viewModel.resumeDownload(it) },
                            onRetryDownload = { viewModel.retryDownload(it) },
                            onDeleteDownload = { viewModel.deleteDownload(it) }
                        )
                    }
                }
                3 -> AuraSearchTab(
                    browseState = browseState,
                    accent = activeNavColor,
                    bottomClearance = bottomClearance,
                    onQueryChange = { viewModel.onSearchQueryChanged(it) },
                    onSubmitSearch = { viewModel.submitSearch() },
                    onSelectSuggestion = { viewModel.onSelectSearchSuggestion(it) },
                    onSelectFilter = { viewModel.selectSearchFilter(it) },
                    onBrowseCategory = { q ->
                        viewModel.onSearchQueryChanged(q)
                        viewModel.submitSearch()
                    },
                    onCardClick = { card, items, title -> viewModel.onCardClick(card, items, title) },
                    onOpenSettings = { showMusicSettingsSheet = true }
                )
            }
        }

        // Bottom Floating Mini-Player + Detached Glass Dock
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AnimatedVisibility(
                visible = hasMiniPlayer,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                AuraFloatingMiniPlayer(
                    state = playerState,
                    accent = activeNavColor,
                    lightSurface = false,
                    onExpand = { viewModel.playbackController.openPlayerOverlay() },
                    onTogglePlayPause = { viewModel.playbackController.togglePlayPause() },
                    onSkipNext = { viewModel.playbackController.skipNext() }
                )
            }

            AuraDetachedBottomDock(
                activeTab = activeTab,
                accent = activeNavColor,
                lightSurface = false,
                onSelectTab = { tab ->
                    activeTab = tab
                    if (tab == 2) librarySubPage = null
                }
            )
        }

        // Full-Screen Player Overlay (Dispatches to selected style or Aura Default)
        AnimatedVisibility(
            visible = isPlayerExpanded && playerState.currentTrack != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            MusicPlayerSheet(
                controller = viewModel.playbackController,
                playerState = playerState,
                lyricsState = lyricsState,
                onDismiss = { viewModel.playbackController.closePlayerOverlay() },
                onOpenStudioEqualizer = onOpenStudioEqualizer
            )
        }

        if (showMusicSettingsSheet) {
            MusicSettingsSheet(
                appearance = appearance,
                echoProviders = browseState.echoProviders,
                selectedEchoProviderId = browseState.selectedEchoProviderId,
                accent = activeNavColor,
                onSelectPlayerStyle = { style ->
                    MusicAppearanceStore.setPlayerStyle(context, style)
                },
                onSelectHomeStyle = { style ->
                    MusicAppearanceStore.setHomeStyle(context, style)
                },
                onSelectEchoProvider = { providerId ->
                    MusicAppearanceStore.setSelectedEchoProviderId(context, providerId)
                    viewModel.selectEchoProvider(providerId)
                    activeTab = 0
                },
                onRefreshEchoProviders = {
                    viewModel.refreshEchoProviders()
                },
                onOpenStudioEqualizer = onOpenStudioEqualizer?.let { openEq ->
                    {
                        showMusicSettingsSheet = false
                        openEq()
                    }
                },
                onReturnToProfile = {
                    showMusicSettingsSheet = false
                    onClose()
                },
                onDismiss = { showMusicSettingsSheet = false }
            )
        }

        val menuTrack = trackMenuTarget
        if (menuTrack != null) {
            AuraTrackOptionsDialog(
                track = menuTrack,
                accent = activeNavColor,
                onDismiss = { trackMenuTarget = null },
                onPlayNext = {
                    viewModel.playNext(menuTrack)
                    trackMenuTarget = null
                },
                onAddToQueue = {
                    viewModel.addToQueue(menuTrack)
                    trackMenuTarget = null
                },
                onStartMix = {
                    viewModel.startMix(menuTrack)
                    trackMenuTarget = null
                },
                onWatchVideo = {
                    viewModel.watchTrackVideo(menuTrack)
                    trackMenuTarget = null
                },
                onDownload = {
                    viewModel.downloadTrack(menuTrack)
                    trackMenuTarget = null
                },
                onDeleteDownload = if (menuTrack.isDownloaded) {
                    {
                        viewModel.deleteDownloadByVideoId(menuTrack.videoId)
                        trackMenuTarget = null
                    }
                } else null
            )
        }
    }
}

@Composable
private fun AuraTopHeaderBar(
    title: String,
    subtitle: String? = null,
    accent: Color,
    onOpenSettings: () -> Unit,
    onOpenStudioEqualizer: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 31.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (onOpenStudioEqualizer != null) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                    .clickable(onClick = onOpenStudioEqualizer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.GraphicEq,
                    contentDescription = "Equalizer",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
        }
        // Replaces the previous blue circular profile avatar ("G") with Music Settings.
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f))
                .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                .clickable(onClick = onOpenSettings),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.Settings,
                contentDescription = "Music Settings",
                tint = Color.White,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

@Composable
private fun AuraListenNowTab(
    browseState: MusicBrowseUiState,
    accent: Color,
    onAccent: Color,
    bottomClearance: Dp,
    onChipSelected: (MusicMoodChip) -> Unit,
    onSelectEchoProvider: (String?) -> Unit,
    onCardClick: (MusicCardItem, List<MusicCardItem>, String) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenStudioEqualizer: (() -> Unit)?,
    onTrackMore: (MusicTrack) -> Unit,
    onPlayReco: (MusicTrack) -> Unit,
    onLoadMoreReco: () -> Unit
) {
    val listState = rememberLazyListState()
    val activeEcho = browseState.echoProviders.firstOrNull { it.id == browseState.selectedEchoProviderId }

    val showReco = browseState.selectedChipId == "home" && browseState.selectedEchoProviderId == null &&
        browseState.recoTracks.isNotEmpty()

    LaunchedEffect(listState, browseState.shelves.size, browseState.hasMoreHome, browseState.isLoadingMoreHome, showReco, browseState.recoTracks.size) {
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= (info.totalItemsCount - 3).coerceAtLeast(0)
        }
            .distinctUntilChanged()
            .collect { nearEnd ->
                if (nearEnd && showReco) {
                    onLoadMoreReco()
                } else if (nearEnd && browseState.hasMoreHome && !browseState.isLoading && !browseState.isLoadingMoreHome && browseState.shelves.isNotEmpty()) {
                    onLoadMore()
                }
            }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = bottomClearance),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item(key = "home_header") {
            AuraTopHeaderBar(
                title = "Listen Now",
                subtitle = activeEcho?.let { "Echo Music • ${it.name}" },
                accent = accent,
                onOpenSettings = onOpenSettings,
                onOpenStudioEqualizer = onOpenStudioEqualizer
            )
        }

        if (browseState.isLoading && browseState.shelves.isEmpty()) {
            item(key = "loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = accent)
                }
            }
        } else if (browseState.shelves.isEmpty() && browseState.errorMessage != null) {
            item(key = "error") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = browseState.errorMessage,
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 14.sp
                    )
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(accent)
                            .clickable(onClick = onRetry)
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, null, tint = Color.Black, modifier = Modifier.size(16.dp))
                        Text("Retry", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                    }
                }
            }
        } else {
            val featuredTitle = Regex("(?i)made for|for you|new music|new release")
            val namedFeatured = browseState.shelves.indexOfFirst { featuredTitle.containsMatchIn(it.title) && !it.isSongMix() }
            val featured = if (namedFeatured >= 0) namedFeatured else 2
            itemsIndexed(if (showReco) browseState.shelves.take(3) else browseState.shelves, key = { _, it -> "shelf_${it.id}" }) { index, shelf ->
                when {
                    shelf.isSongMix() -> AuraSongMixShelf(shelf, onCardClick, onTrackMore)
                    index == featured -> AuraFeaturedShelf(shelf, onCardClick)
                    else -> AuraShelfRow(shelf = shelf, accent = accent, onCardClick = onCardClick)
                }
            }
            if (showReco) {
                item(key = "reco_title") {
                    Text(
                        "Because you played ${browseState.recoSeed?.title.orEmpty()}",
                        color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
                items(browseState.recoTracks.size, key = { "reco_${browseState.recoTracks[it].videoId}" }) { index ->
                    val track = browseState.recoTracks[index]
                    AuraTrackListRow(track = track, accent = accent, onClick = { onPlayReco(track) }, onMore = { onTrackMore(track) })
                }
            }
            if (browseState.isLoadingMoreHome || (showReco && browseState.isLoadingReco)) {
                item(key = "loading_more") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = accent, modifier = Modifier.size(26.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun AuraNewTab(
    browseState: MusicBrowseUiState,
    accent: Color,
    bottomClearance: Dp,
    onCardClick: (MusicCardItem, List<MusicCardItem>, String) -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = bottomClearance),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item(key = "new_header") {
            AuraTopHeaderBar(
                title = "New",
                subtitle = "Fresh releases & charts",
                accent = accent,
                onOpenSettings = onOpenSettings
            )
        }
        if (browseState.isLoading && browseState.shelves.isEmpty()) {
            item {
                Box(modifier = Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = accent)
                }
            }
        } else if (browseState.shelves.isEmpty()) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                    TextButton(onClick = onRefresh) {
                        Text("Load New Releases", color = accent, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            items(browseState.shelves, key = { "new_${it.id}" }) { shelf ->
                AuraShelfRow(shelf = shelf, accent = accent, onCardClick = onCardClick)
            }
        }
    }
}

@Composable
private fun AuraLibraryTab(
    browseState: MusicBrowseUiState,
    accent: Color,
    bottomClearance: Dp,
    onSelectSubPage: (AuraLibrarySubPage) -> Unit,
    onTrackClick: (MusicTrack, List<MusicTrack>) -> Unit,
    onTrackMore: (MusicTrack) -> Unit,
    onOpenSettings: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = bottomClearance),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "lib_header") {
            AuraTopHeaderBar(
                title = "Library",
                accent = accent,
                onOpenSettings = onOpenSettings
            )
        }
        item(key = "lib_links") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(20.dp))
            ) {
                AuraLibraryNavRow(Icons.Rounded.Favorite, "Favorite Songs", "${browseState.likedTracks.size}", accent) {
                    onSelectSubPage(AuraLibrarySubPage.FAVORITES)
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f), modifier = Modifier.padding(horizontal = 16.dp))
                AuraLibraryNavRow(Icons.Rounded.History, "Recently Played", "${browseState.recentTracks.size}", accent) {
                    onSelectSubPage(AuraLibrarySubPage.RECENT)
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f), modifier = Modifier.padding(horizontal = 16.dp))
                AuraLibraryNavRow(Icons.Rounded.QueueMusic, "Playlists", "${browseState.shelves.size}", accent) {
                    onSelectSubPage(AuraLibrarySubPage.PLAYLISTS)
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f), modifier = Modifier.padding(horizontal = 16.dp))
                AuraLibraryNavRow(Icons.Rounded.OfflinePin, "Offline Downloads", "${browseState.downloadedTracks.size}", accent) {
                    onSelectSubPage(AuraLibrarySubPage.DOWNLOADS)
                }
            }
        }
        if (browseState.recentTracks.isNotEmpty()) {
            item(key = "lib_recent_title") {
                Text(
                    text = "Recently Played",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp)
                )
            }
            items(browseState.recentTracks.take(16), key = { "lib_r_${it.videoId}" }) { track ->
                AuraTrackListRow(
                    track = track,
                    accent = accent,
                    onClick = { onTrackClick(track, browseState.recentTracks) },
                    onMore = { onTrackMore(track) }
                )
            }
        }
    }
}

@Composable
private fun AuraLibraryNavRow(
    icon: ImageVector,
    title: String,
    count: String,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(title, color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Text(count, color = Color.White.copy(alpha = 0.50f), fontSize = 13.sp)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Color.White.copy(alpha = 0.42f))
    }
}

@Composable
private fun AuraLibrarySubPageView(
    subPage: AuraLibrarySubPage,
    browseState: MusicBrowseUiState,
    accent: Color,
    bottomClearance: Dp,
    onBack: () -> Unit,
    onTrackClick: (MusicTrack, List<MusicTrack>) -> Unit,
    onTrackMore: (MusicTrack) -> Unit,
    onPlayDownload: (DownloadTask) -> Unit,
    onPauseDownload: (String) -> Unit,
    onResumeDownload: (String) -> Unit,
    onRetryDownload: (String) -> Unit,
    onDeleteDownload: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = bottomClearance),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "sub_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    text = subPage.title,
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
        when (subPage) {
            AuraLibrarySubPage.FAVORITES -> {
                if (browseState.likedTracks.isEmpty()) {
                    item { AuraEmptyNotice("No favorite songs yet. Tap the heart icon in the player to save tracks.") }
                } else {
                    items(browseState.likedTracks, key = { "fav_${it.videoId}" }) { track ->
                        AuraTrackListRow(track, accent, { onTrackClick(track, browseState.likedTracks) }, { onTrackMore(track) })
                    }
                }
            }
            AuraLibrarySubPage.RECENT -> {
                if (browseState.recentTracks.isEmpty()) {
                    item { AuraEmptyNotice("Tracks you listen to will appear here.") }
                } else {
                    items(browseState.recentTracks, key = { "rec_${it.videoId}" }) { track ->
                        AuraTrackListRow(track, accent, { onTrackClick(track, browseState.recentTracks) }, { onTrackMore(track) })
                    }
                }
            }
            AuraLibrarySubPage.PLAYLISTS -> {
                val playlistCards = browseState.shelves.flatMap { it.items }
                    .filter { it.type == MusicItemType.PLAYLIST || it.type == MusicItemType.ALBUM }
                    .distinctBy { it.id }
                if (playlistCards.isEmpty()) {
                    item { AuraEmptyNotice("No saved playlists found from this provider yet.") }
                } else {
                    items(playlistCards, key = { "pl_${it.id}" }) { card ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(card.thumbnailUrl, 240), width = 140, height = 140),
                                contentDescription = card.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(54.dp).clip(RoundedCornerShape(12.dp))
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(card.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(card.subtitle, color = Color.White.copy(alpha = 0.56f), fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            AuraLibrarySubPage.DOWNLOADS -> {
                if (browseState.downloads.isEmpty()) {
                    item { AuraEmptyNotice("Downloaded tracks are stored for offline playback.") }
                } else {
                    items(browseState.downloads, key = { "dl_${it.id}" }) { task ->
                        AuraDownloadTaskRow(
                            task = task,
                            accent = accent,
                            onPlay = { onPlayDownload(task) },
                            onPause = { onPauseDownload(task.id) },
                            onResume = { onResumeDownload(task.id) },
                            onRetry = { onRetryDownload(task.id) },
                            onDelete = { onDeleteDownload(task.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AuraSearchTab(
    browseState: MusicBrowseUiState,
    accent: Color,
    bottomClearance: Dp,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onSelectSuggestion: (String) -> Unit,
    onSelectFilter: (MusicSearchFilter) -> Unit,
    onBrowseCategory: (String) -> Unit,
    onCardClick: (MusicCardItem, List<MusicCardItem>, String) -> Unit,
    onOpenSettings: () -> Unit
) {
    val keyboard = LocalSoftwareKeyboardController.current
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = bottomClearance),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "search_header") {
            AuraTopHeaderBar(
                title = "Search",
                accent = accent,
                onOpenSettings = onOpenSettings
            )
        }
        item(key = "search_bar") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.11f))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, null, tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (browseState.searchQuery.isEmpty()) {
                        Text("Artists, songs, albums, and more", color = Color.White.copy(alpha = 0.48f), fontSize = 14.sp)
                    }
                    BasicTextField(
                        value = browseState.searchQuery,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 14.5.sp),
                        cursorBrush = SolidColor(accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            keyboard?.hide()
                            onSubmitSearch()
                        }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (browseState.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Close, "Clear", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        item(key = "search_filters") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(MusicSearchFilter.entries, key = { it.name }) { filter ->
                    val active = browseState.searchFilter == filter
                    Text(
                        text = filter.label,
                        color = if (active) Color.Black else Color.White.copy(alpha = 0.85f),
                        fontSize = 12.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (active) accent else Color(0xFF1A1E26))
                            .clickable { onSelectFilter(filter) }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }
        if (browseState.isShowingSuggestions && browseState.searchSuggestions.isNotEmpty()) {
            items(browseState.searchSuggestions.take(8), key = { "sug_$it" }) { suggestion ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            keyboard?.hide()
                            onSelectSuggestion(suggestion)
                        }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Search, null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(suggestion, color = Color.White, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        } else if (browseState.isSearching) {
            item {
                Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = accent)
                }
            }
        } else if (browseState.searchResults.isNotEmpty()) {
            items(browseState.searchResults, key = { "sr_${it.id}" }) { shelf ->
                AuraShelfRow(shelf = shelf, accent = accent, onCardClick = onCardClick)
            }
        } else {
            item(key = "browse_categories") {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Browse Categories", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    DefaultMusicBrowseCategories.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                            pair.forEach { cat ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(84.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Brush.linearGradient(listOf(cat.startColor, cat.endColor)))
                                        .clickable { onBrowseCategory(cat.query) }
                                        .padding(14.dp),
                                    contentAlignment = Alignment.BottomStart
                                ) {
                                    Icon(
                                        imageVector = categoryLogo(cat.title),
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.55f),
                                        modifier = Modifier.align(Alignment.TopEnd).size(34.dp)
                                    )
                                    Text(cat.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun categoryLogo(title: String): ImageVector = when (title) {
    "Hip-Hop/Rap" -> Icons.Rounded.Mic
    "Pop" -> Icons.Rounded.Star
    "Electronic" -> Icons.Rounded.GraphicEq
    "R&B/Soul" -> Icons.Rounded.Favorite
    "House" -> Icons.Rounded.Headphones
    "Rock" -> Icons.Rounded.Bolt
    "Indie" -> Icons.Rounded.Album
    else -> Icons.Rounded.MusicNote
}

private fun MusicShelf.isSongMix(): Boolean =
    isTwoColumnCompactList ||
        (items.size >= 4 && items.all { it.type == MusicItemType.SONG } &&
            (title.contains("song", true) || title.contains("mix", true) || title.contains("pick", true)))

/** "Song mixes": swipeable columns of four flat track rows. */
@Composable
private fun AuraSongMixShelf(
    shelf: MusicShelf,
    onCardClick: (MusicCardItem, List<MusicCardItem>, String) -> Unit,
    onTrackMore: (MusicTrack) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(shelf.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(shelf.items.chunked(4)) { group ->
                Column(Modifier.width(284.dp)) {
                    group.forEach { card ->
                        Row(
                            modifier = Modifier.fillMaxWidth().height(54.dp).clickable { onCardClick(card, shelf.items, shelf.title) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(card.thumbnailUrl, 240), width = 140, height = 140),
                                contentDescription = card.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(8.dp))
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(card.title, color = Color.White, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(card.subtitle, color = Color.White.copy(alpha = 0.55f), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            card.toTrackOrNull()?.let { track ->
                                IconButton(onClick = { onTrackMore(track) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.MoreVert, "More", tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f), modifier = Modifier.padding(start = 52.dp))
                    }
                }
            }
        }
    }
}

/** Tall "Made for You" cards. */
@Composable
private fun AuraFeaturedShelf(
    shelf: MusicShelf,
    onCardClick: (MusicCardItem, List<MusicCardItem>, String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(shelf.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(shelf.items) { card ->
                Box(
                    modifier = Modifier.width(176.dp).height(236.dp).clip(RoundedCornerShape(16.dp))
                        .clickable { onCardClick(card, shelf.items, shelf.title) }
                ) {
                    AsyncImage(
                        model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(card.thumbnailUrl, 720), width = 480, height = 640),
                        contentDescription = card.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Column(
                        modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f))))
                            .padding(start = 12.dp, end = 12.dp, top = 40.dp, bottom = 12.dp)
                    ) {
                        Text("Made for You", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                        Text(card.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(card.subtitle, color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun AuraShelfRow(
    shelf: MusicShelf,
    accent: Color,
    onCardClick: (MusicCardItem, List<MusicCardItem>, String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            if (!shelf.strapline.isNullOrBlank()) {
                Text(
                    text = shelf.strapline.uppercase(),
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            }
            Text(
                text = shelf.title,
                color = Color.White,
                fontSize = 21.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(shelf.items, key = { "${shelf.id}_${it.id}" }) { card ->
                Column(
                    modifier = Modifier
                        .width(154.dp)
                        .clickable { onCardClick(card, shelf.items, shelf.title) },
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AsyncImage(
                        model = rememberKestrelImageRequest(
                            upgradeMusicArtworkUrl(card.thumbnailUrl, 480),
                            width = 320,
                            height = 320
                        ),
                        contentDescription = card.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(if (card.type == MusicItemType.ARTIST) CircleShape else RoundedCornerShape(16.dp))
                    )
                    Text(
                        text = card.title,
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (card.subtitle.isNotBlank()) {
                        Text(
                            text = card.subtitle,
                            color = Color.White.copy(alpha = 0.56f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AuraCollectionDetailView(
    detail: MusicCollectionDetail,
    isLoading: Boolean,
    accent: Color,
    onAccent: Color,
    bottomClearance: Dp,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onShufflePlay: () -> Unit,
    onDownloadAll: () -> Unit,
    onTrackClick: (MusicTrack) -> Unit,
    onTrackMore: (MusicTrack) -> Unit,
    onCardClick: (MusicCardItem, List<MusicCardItem>, String) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = bottomClearance),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "detail_top") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Spacer(Modifier.weight(1f))
                if (detail.tracks.isNotEmpty()) {
                    IconButton(onClick = onDownloadAll) {
                        Icon(Icons.Rounded.ArrowCircleDown, contentDescription = "Download All", tint = accent)
                    }
                }
            }
        }
        item(key = "detail_hero") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AsyncImage(
                    model = rememberKestrelImageRequest(
                        upgradeMusicArtworkUrl(detail.thumbnailUrl, 720),
                        width = 480,
                        height = 480
                    ),
                    contentDescription = detail.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(210.dp)
                        .shadow(22.dp, RoundedCornerShape(22.dp))
                        .clip(RoundedCornerShape(22.dp))
                )
                Text(
                    text = detail.title,
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (detail.subtitle.isNotBlank()) {
                    Text(
                        text = detail.subtitle,
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 13.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (detail.tracks.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(accent)
                                .clickable(onClick = onPlayAll),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, tint = onAccent)
                            Spacer(Modifier.width(6.dp))
                            Text("Play", color = onAccent, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                        }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.12f))
                                .clickable(onClick = onShufflePlay),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Shuffle, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Shuffle", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                        }
                    }
                }
            }
        }
        if (isLoading && detail.tracks.isEmpty()) {
            item {
                Box(modifier = Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = accent)
                }
            }
        }
        itemsIndexed(detail.tracks, key = { idx, t -> "dt_${idx}_${t.videoId}" }) { idx, track ->
            AuraTrackListRow(
                track = track,
                accent = accent,
                indexBadge = idx + 1,
                onClick = { onTrackClick(track) },
                onMore = { onTrackMore(track) }
            )
        }
        items(detail.shelves, key = { "ds_${it.id}" }) { shelf ->
            AuraShelfRow(shelf = shelf, accent = accent, onCardClick = onCardClick)
        }
    }
}

@Composable
private fun AuraTrackListRow(
    track: MusicTrack,
    accent: Color,
    onClick: () -> Unit,
    onMore: () -> Unit,
    indexBadge: Int? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (indexBadge != null) {
            Text(
                text = indexBadge.toString(),
                color = Color.White.copy(alpha = 0.45f),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.width(26.dp)
            )
        }
        AsyncImage(
            model = rememberKestrelImageRequest(
                upgradeMusicArtworkUrl(track.thumbnailUrl, 240),
                width = 140,
                height = 140
            ),
            contentDescription = track.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(50.dp)
                .clip(RoundedCornerShape(10.dp))
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = Color.White,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = track.displaySubtitle,
                color = Color.White.copy(alpha = 0.56f),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (track.isDownloaded) {
            Icon(Icons.Rounded.OfflinePin, "Downloaded", tint = accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
        }
        IconButton(onClick = onMore) {
            Icon(Icons.Rounded.MoreVert, contentDescription = "More", tint = Color.White.copy(alpha = 0.65f))
        }
    }
}

@Composable
private fun AuraDownloadTaskRow(
    task: DownloadTask,
    accent: Color,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .clickable(enabled = task.status == DownloadStatus.COMPLETED, onClick = onPlay)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = rememberKestrelImageRequest(
                upgradeMusicArtworkUrl(task.posterUrl.orEmpty(), 240),
                width = 140,
                height = 140
            ),
            contentDescription = task.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(task.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = when (task.status) {
                    DownloadStatus.COMPLETED -> "${task.qualityLabel} • Offline Ready"
                    DownloadStatus.DOWNLOADING -> "Downloading ${(task.progressFraction * 100).toInt()}%"
                    DownloadStatus.PAUSED -> "Paused"
                    DownloadStatus.FAILED -> task.errorMessage ?: "Failed"
                    DownloadStatus.QUEUED -> "Queued"
                    DownloadStatus.CANCELLED -> "Cancelled"
                },
                color = if (task.status == DownloadStatus.FAILED) Color(0xFFFF6B6B) else Color.White.copy(alpha = 0.56f),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.PAUSED) {
                LinearProgressIndicator(
                    progress = { task.progressFraction },
                    color = accent,
                    trackColor = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape)
                )
            }
        }
        when (task.status) {
            DownloadStatus.DOWNLOADING -> IconButton(onClick = onPause) {
                Icon(Icons.Rounded.Pause, "Pause", tint = Color.White)
            }
            DownloadStatus.PAUSED -> IconButton(onClick = onResume) {
                Icon(Icons.Rounded.PlayArrow, "Resume", tint = accent)
            }
            DownloadStatus.FAILED -> IconButton(onClick = onRetry) {
                Icon(Icons.Rounded.Refresh, "Retry", tint = accent)
            }
            DownloadStatus.COMPLETED -> IconButton(onClick = onPlay) {
                Icon(Icons.Rounded.PlayArrow, "Play", tint = accent)
            }
            else -> Unit
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Rounded.DeleteOutline, "Delete", tint = Color.White.copy(alpha = 0.6f))
        }
    }
}

@Composable
private fun AuraFloatingMiniPlayer(
    state: MusicPlayerUiState,
    accent: Color,
    lightSurface: Boolean,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit
) {
    val track = state.currentTrack ?: return
    val progress = if (state.durationMs > 0L) (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val bg = if (lightSurface) Color(0xFF1A1D24).copy(alpha = 0.94f) else Color(0xFF191C24).copy(alpha = 0.92f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(16.dp, RoundedCornerShape(20.dp))
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
            .clickable(onClick = onExpand)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(track.thumbnailUrl, 240), width = 120, height = 120),
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = Color.White.copy(alpha = 0.62f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onTogglePlayPause) {
                Icon(
                    if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (state.isPlaying) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
            IconButton(onClick = onSkipNext) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(24.dp))
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(Color.White.copy(alpha = 0.12f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .height(2.dp)
                    .background(accent)
            )
        }
    }
}

@Composable
private fun AuraDetachedBottomDock(
    activeTab: Int,
    accent: Color,
    lightSurface: Boolean,
    onSelectTab: (Int) -> Unit
) {
    val pillBg = if (lightSurface) Color(0xFFFFFFFF).copy(alpha = 0.94f) else Color(0xFF171A21).copy(alpha = 0.94f)
    val borderColor = if (lightSurface) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.14f)
    val inactiveTint = if (lightSurface) Color(0xFF4A4F5A) else Color.White.copy(alpha = 0.68f)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(58.dp)
                .shadow(14.dp, CircleShape)
                .clip(CircleShape)
                .background(pillBg)
                .border(1.dp, borderColor, CircleShape)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            AuraDockTabItem(Icons.Rounded.Home, "Home", activeTab == 0, accent, inactiveTint) { onSelectTab(0) }
            AuraDockTabItem(Icons.Rounded.GridView, "New", activeTab == 1, accent, inactiveTint) { onSelectTab(1) }
            AuraDockTabItem(Icons.Rounded.LibraryMusic, "Library", activeTab == 2, accent, inactiveTint) { onSelectTab(2) }
        }
        Box(
            modifier = Modifier
                .size(58.dp)
                .shadow(14.dp, CircleShape)
                .clip(CircleShape)
                .background(if (activeTab == 3) accent else pillBg)
                .border(1.dp, if (activeTab == 3) accent else borderColor, CircleShape)
                .clickable { onSelectTab(3) },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.Search,
                contentDescription = "Search",
                tint = if (activeTab == 3) Color.Black else inactiveTint,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun AuraDockTabItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    accent: Color,
    inactiveTint: Color,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = if (selected) accent else inactiveTint, modifier = Modifier.size(22.dp))
        Text(label, color = if (selected) accent else inactiveTint, fontSize = 10.5.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
private fun AuraTrackOptionsDialog(
    track: MusicTrack,
    accent: Color,
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onStartMix: () -> Unit,
    onWatchVideo: () -> Unit,
    onDownload: () -> Unit,
    onDeleteDownload: (() -> Unit)?
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141720),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = {
            Column {
                Text(track.title, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AuraDialogActionRow(Icons.Rounded.PlayArrow, "Play Next", Color.White, onPlayNext)
                AuraDialogActionRow(Icons.Rounded.QueueMusic, "Add to Queue", Color.White, onAddToQueue)
                AuraDialogActionRow(Icons.Rounded.Radio, "Start Mix", accent, onStartMix)
                AuraDialogActionRow(Icons.Rounded.SmartDisplay, "Watch Video", Color.White, onWatchVideo)
                AuraDialogActionRow(Icons.Outlined.Download, "Download Audio", accent, onDownload)
                if (onDeleteDownload != null) {
                    AuraDialogActionRow(Icons.Rounded.DeleteOutline, "Remove Download", Color(0xFFFF6B6B), onDeleteDownload)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = accent, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun AuraDialogActionRow(icon: ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, color = tint, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun AuraEmptyNotice(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color.White.copy(alpha = 0.56f), fontSize = 14.sp)
    }
}
