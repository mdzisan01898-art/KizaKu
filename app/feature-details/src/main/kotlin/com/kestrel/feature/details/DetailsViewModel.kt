// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.details

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kestrel.core.download.HighSpeedDownloadManager
import com.kestrel.data.repository.TmdbExtendedDetailsClient
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.LibraryEntry
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.PlaybackStartMode
import com.kestrel.domain.model.ProviderServerProgress
import com.kestrel.domain.model.ResolvedLinks
import com.kestrel.domain.model.ServerQueryOptions
import com.kestrel.domain.model.ServerSearchSettings
import com.kestrel.domain.model.ServerSearchTarget
import com.kestrel.domain.model.DefaultPlaybackQuality
import com.kestrel.domain.model.PreferredAudioLanguage
import com.kestrel.domain.model.StreamAutoSelector
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.MediaCommentItem
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.CastPersonFilmography
import com.kestrel.domain.model.StudioCredit
import com.kestrel.domain.model.TvStudioCatalog
import com.kestrel.domain.model.TmdbExtendedMediaDetails
import com.kestrel.domain.model.WatchedTitleNotification
import com.kestrel.domain.model.UiLayoutMode
import com.kestrel.domain.playback.PlaybackSession
import com.kestrel.domain.playback.PlaybackSessionManager
import com.kestrel.domain.repository.CatalogRepository
import com.kestrel.domain.repository.LibraryRepository
import com.kestrel.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import com.kestrel.domain.model.PlayerCustomizationSettings
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URLDecoder
import javax.inject.Inject

data class DetailsUiState(
    val isLoading: Boolean = true,
    val details: MediaDetails? = null,
    val errorMessage: String? = null,
    val selectedSeason: Int? = null,
    val libraryEntry: LibraryEntry? = null,
    val appCustomize: AppCustomizeSettings = AppCustomizeSettings(),
    val isResolvingLinks: Boolean = false,
    val resolvingEpisode: Episode? = null,
    val resolvedLinks: ResolvedLinks? = null,
    val linkError: String? = null,
    val isSourceSheetOpen: Boolean = false,
    val isAskWhereToPlayOpen: Boolean = false,
    val pendingPlayEpisode: Episode? = null,
    val serverSearchProgress: List<ProviderServerProgress> = emptyList(),
    val selectedServerFilterProviderId: String? = null,
    val completedServerCount: Int = 0,
    val totalServerCount: Int = 0,
    val isWaitingForAutoPlay: Boolean = false,
    val autoPlayEvent: Int = 0,
    val isDownloadSheetOpen: Boolean = false,
    val downloadTargetEpisode: Episode? = null,
    val isResolvingDownloads: Boolean = false,
    val downloadStreams: List<StreamSource> = emptyList(),
    val downloadServerProgress: List<ProviderServerProgress> = emptyList(),
    val downloadCompletedCount: Int = 0,
    val downloadTotalCount: Int = 0,
    val downloadError: String? = null,
    val downloadNotice: String? = null,
    val serverQueryOptions: ServerQueryOptions = ServerQueryOptions(),
    val allKnownProviders: List<ProviderServerProgress> = emptyList(),
    val selectedStreamId: String? = null,
    val isResolvingSelectedPlay: Boolean = false,
    val serverToastMessage: String? = null,
    /** TMDB cast / staff / tags / ratings used by the Anisu Glass streaming details page. */
    val extended: TmdbExtendedMediaDetails = TmdbExtendedMediaDetails(),
    /** TMDB-enriched copy of [details]; used to fill gaps on the Aura Glass details page. */
    val tmdbDetails: MediaDetails? = null,
    val isTitleNotified: Boolean = false,
    val localComments: List<MediaCommentItem> = emptyList(),
    /** Active Cast/Staff TMDB Filmography sheet state when user taps any cast image. */
    val selectedCastName: String? = null,
    val isLoadingCastFilmography: Boolean = false,
    val castFilmography: CastPersonFilmography? = null,
    val castFilmographyError: String? = null,
    /** Network / production company catalog overlay on the TV details page. */
    val selectedStudio: StudioCredit? = null,
    val isLoadingStudioCatalog: Boolean = false,
    val studioCatalog: TvStudioCatalog? = null,
    val studioCatalogError: String? = null
)

@HiltViewModel
class DetailsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val catalogRepository: CatalogRepository,
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository,
    private val playbackSessionManager: PlaybackSessionManager,
    private val highSpeedDownloadManager: HighSpeedDownloadManager,
    private val tmdbExtendedDetailsClient: TmdbExtendedDetailsClient
) : ViewModel() {

    private val providerId: String = decodeArg(savedStateHandle["providerId"])
    private val mediaUrl: String = decodeArg(savedStateHandle["url"])

    /** True when opened from Home "Continue watching": ask for the server right away and resume. */
    private val autoResume: Boolean = when (val raw = savedStateHandle.get<Any?>("resume")) {
        is Boolean -> raw
        is String -> raw.toBoolean()
        else -> false
    }
    private var autoResumeTriggered = false

    private val playerCustomization: StateFlow<PlayerCustomizationSettings> =
        settingsRepository.playerCustomizationSettings
            .stateIn(viewModelScope, SharingStarted.Eagerly, PlayerCustomizationSettings())

    private val serverSettings: StateFlow<ServerSearchSettings> = settingsRepository.serverSearchSettings
        .stateIn(viewModelScope, SharingStarted.Eagerly, ServerSearchSettings())

    private val _uiState = MutableStateFlow(DetailsUiState(appCustomize = settingsRepository.getCachedCustomizeSettings()))
    val uiState: StateFlow<DetailsUiState> = _uiState.asStateFlow()

    private var resolutionJob: Job? = null
    private var downloadResolutionJob: Job? = null
    private var enrichJob: Job? = null
    private var extendedJob: Job? = null
    private var castFilmographyJob: Job? = null
    private var tvExtendedJob: Job? = null
    private var studioCatalogJob: Job? = null
    private var lastOnlyOriginProvider: Boolean = false
    private var autoPlayedInCurrentSearch: Boolean = false
    private var lastSessionLinksPushAtMs: Long = 0L
    private var lastSessionLinksCount: Int = 0

    init {
        observeAppCustomize()
        load()
    }

    private fun observeAppCustomize() {
        viewModelScope.launch {
            settingsRepository.appCustomizeSettings.collectLatest { custom ->
                highSpeedDownloadManager.setRuntimeParallelQueueCap(
                    custom.anisuRedesign.playback.concurrentDownloads.coerceIn(1, 8)
                )
                _uiState.update { it.copy(appCustomize = custom) }
            }
        }
    }

    fun load() {
        if (providerId.isBlank() || mediaUrl.isBlank()) {
            _uiState.update { it.copy(isLoading = false, errorMessage = "Missing media reference") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val detailsResult = withTimeoutOrNull(26_000L) {
                catalogRepository.loadDetails(providerId, mediaUrl)
            } ?: Result.failure(IllegalStateException("Provider timed out loading details. Tap Retry to try again."))
            detailsResult
                .onSuccess { rawDetails ->
                    val inferredYear = rawDetails.year ?: Regex("""\((\d{4})\)|\b((?:19|20)\d{2})\b""")
                        .find(rawDetails.title)
                        ?.let { m -> (m.groupValues[1].ifBlank { m.groupValues[2] }).toIntOrNull() }
                        ?.takeIf { it in 1900..2100 }
                    val details = if (rawDetails.year == null && inferredYear != null) {
                        rawDetails.copy(year = inferredYear)
                    } else {
                        rawDetails
                    }
                    val firstSeason = details.episodes.mapNotNull { it.season }.minOrNull()
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            details = details,
                            selectedSeason = firstSeason
                        )
                    }
                    observeLibrary(details.id)
                    observeWatchedNotification(details.id, details.providerId)
                    enrichInBackground(details)
                    loadAnisuExtended(details)
                    if (autoResume && !autoResumeTriggered) {
                        autoResumeTriggered = true
                        viewModelScope.launch {
                            val entry = withTimeoutOrNull(2_500L) {
                                _uiState.first { it.libraryEntry != null }.libraryEntry
                            }
                            val resumeEpisode = details.episodes.firstOrNull { it.id == entry?.lastEpisodeId }
                                ?: details.episodes.firstOrNull()
                            resolveForPlay(resumeEpisode)
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "Failed to load details"
                        )
                    }
                }
        }
    }

    /**
     * Page opens instantly with the provider's own data; plot, artwork, cast, trailers, ratings and
     * episode details from the Stremio metadata addons are merged in piece by piece, each one the
     * moment it arrives (no waiting for the slowest addon).
     */
    private fun enrichInBackground(base: MediaDetails) {
        enrichJob?.cancel()
        enrichJob = viewModelScope.launch {
            catalogRepository.enrichDetailsProgressive(base)
                .catch { }
                .collect { enriched ->
                    _uiState.update { state ->
                        if (state.details?.id == base.id) state.copy(details = enriched) else state
                    }
                }
        }
    }

    /**
     * Anisu Glass details only: loads TMDB cast, staff, tags, rating distribution, studios and
     * franchise. Skipped entirely for the other interface styles (no extra network traffic).
     */
    private fun loadAnisuExtended(base: MediaDetails) {
        extendedJob?.cancel()
        extendedJob = viewModelScope.launch {
            val customize = settingsRepository.appCustomizeSettings.first()
            if (customize.uiLayoutMode != UiLayoutMode.ANISU_GLASS) return@launch
            val result = runCatching { tmdbExtendedDetailsClient.fetchExtendedForMedia(base) }.getOrNull()
                ?: return@launch
            _uiState.update { state ->
                if (state.details?.id == base.id) {
                    state.copy(extended = result.second, tmdbDetails = result.first)
                } else {
                    state
                }
            }
        }
    }

    /**
     * The TV details page needs TMDB networks and studios in every interface style. Waits for the
     * Anisu loader first so the same data is not fetched twice.
     */
    fun ensureExtendedLoadedForTv() {
        val base = _uiState.value.details ?: return
        tvExtendedJob?.cancel()
        tvExtendedJob = viewModelScope.launch {
            extendedJob?.join()
            if (_uiState.value.extended.tmdbId == null) {
                val result = runCatching { tmdbExtendedDetailsClient.fetchExtendedForMedia(base) }.getOrNull()
                    ?: return@launch
                _uiState.update { state ->
                    if (state.details?.id == base.id) {
                        state.copy(extended = result.second, tmdbDetails = result.first)
                    } else {
                        state
                    }
                }
            }
            // The TV "Networks & Studios" row reads one list: networks first, then companies.
            _uiState.update { state ->
                val extended = state.extended
                state.copy(
                    extended = extended.copy(
                        studios = (extended.networks + extended.studios).distinctBy { it.id }
                    )
                )
            }
        }
    }

    private fun observeLibrary(mediaId: String) {
        viewModelScope.launch {
            libraryRepository.observeEntry(mediaId).collectLatest { entry ->
                _uiState.update { it.copy(libraryEntry = entry) }
            }
        }
    }

    fun selectSeason(season: Int) {
        _uiState.update { it.copy(selectedSeason = season) }
    }

    fun toggleFavorite() {
        val details = _uiState.value.details ?: return
        viewModelScope.launch {
            libraryRepository.toggleFavorite(details)
        }
    }

    private var notifyObserveJob: Job? = null

    private fun observeWatchedNotification(mediaId: String, pId: String) {
        notifyObserveJob?.cancel()
        notifyObserveJob = viewModelScope.launch {
            settingsRepository.watchedTitleNotifications.collectLatest { list ->
                val subscribed = list.any { it.mediaId == mediaId && it.providerId == pId }
                _uiState.update { it.copy(isTitleNotified = subscribed) }
            }
        }
    }

    fun toggleTitleEpisodeNotify(onResult: (enabled: Boolean, title: String) -> Unit) {
        val details = _uiState.value.details ?: return
        viewModelScope.launch {
            val enabled = settingsRepository.toggleWatchedTitleNotification(
                WatchedTitleNotification(
                    mediaId = details.id,
                    providerId = details.providerId,
                    providerName = details.providerName.ifBlank { details.providerId },
                    title = details.title,
                    mediaUrl = details.url,
                    posterUrl = details.posterUrl ?: details.backdropUrl,
                    lastKnownEpisodeCount = details.episodes.size,
                    subscribedAtEpochMs = System.currentTimeMillis()
                )
            )
            _uiState.update { it.copy(isTitleNotified = enabled) }
            onResult(enabled, details.title)
        }
    }

    fun postComment(author: String, body: String) {
        val clean = body.trim()
        if (clean.isBlank()) return
        val comment = MediaCommentItem(
            id = "local_${System.currentTimeMillis()}",
            author = author.ifBlank { "You" },
            avatarColorHex = 0xFFF97316L,
            timeAgo = "Just now",
            body = clean,
            likes = 1
        )
        _uiState.update { it.copy(localComments = listOf(comment) + it.localComments) }
    }

    fun resolveProviderWebUrl(details: MediaDetails, extended: TmdbExtendedMediaDetails): String? {
        val directUrl = details.url.trim()
        if (directUrl.startsWith("http://", ignoreCase = true) || directUrl.startsWith("https://", ignoreCase = true)) {
            return directUrl
        }
        val playUrl = details.playDataUrl?.trim().orEmpty()
        if (playUrl.startsWith("http://", ignoreCase = true) || playUrl.startsWith("https://", ignoreCase = true)) {
            return playUrl
        }
        val home = extended.homepageUrl?.trim().orEmpty()
        if (home.startsWith("http://", ignoreCase = true) || home.startsWith("https://", ignoreCase = true)) {
            return home
        }
        val tmdbId = extended.tmdbId
        if (tmdbId != null) {
            val kind = if (details.type == MediaType.MOVIE) "movie" else "tv"
            return "https://www.themoviedb.org/$kind/$tmdbId"
        }
        return null
    }

    fun markWatched() {
        val details = _uiState.value.details ?: return
        val existing = _uiState.value.libraryEntry
        val firstEp = details.episodes.firstOrNull()
        viewModelScope.launch {
            if (existing != null && existing.lastPositionMs > 0L) {
                libraryRepository.removeFromHistory(details.id)
            } else {
                libraryRepository.saveProgress(
                    LibraryEntry(
                        mediaId = details.id,
                        providerId = details.providerId,
                        providerName = details.providerName,
                        title = details.title,
                        url = details.url,
                        type = details.type,
                        posterUrl = details.posterUrl,
                        isFavorite = existing?.isFavorite ?: false,
                        lastPositionMs = 60_000L,
                        durationMs = 60_000L,
                        lastEpisodeId = firstEp?.id,
                        lastEpisodeLabel = firstEp?.let {
                            if (it.season != null && it.episodeNumber != null) {
                                "S${it.season}E${it.episodeNumber} • ${it.name}"
                            } else it.name
                        }
                    )
                )
            }
        }
    }

    fun resolveForPlay(
        episode: Episode? = null,
        forceOriginOnly: Boolean? = null,
        forceShowSheet: Boolean = false,
        overrideQueryOptions: ServerQueryOptions? = null
    ) {
        val details = _uiState.value.details ?: return
        val targetEpisode = episode ?: details.episodes.firstOrNull()
        val settings = serverSettings.value

        if (settings.askWhereToPlay && forceOriginOnly == null && !forceShowSheet && overrideQueryOptions == null) {
            _uiState.update {
                it.copy(
                    isAskWhereToPlayOpen = true,
                    pendingPlayEpisode = targetEpisode
                )
            }
            return
        }

        val hasAnyMultiProviderEnabled = settings.searchAllInstalled ||
            settings.searchEveryNuvio ||
            settings.searchEveryStremio ||
            settings.searchEveryCloudStream ||
            settings.searchEveryVega ||
            settings.searchEveryZangetsu ||
            settings.searchEverySkyStream ||
            settings.searchEveryHikari ||
            settings.selectedNuvioIds.isNotEmpty() ||
            settings.selectedStremioIds.isNotEmpty() ||
            settings.selectedCloudStreamIds.isNotEmpty() ||
            settings.selectedVegaIds.isNotEmpty() ||
            settings.selectedZangetsuIds.isNotEmpty() ||
            settings.selectedSkyStreamIds.isNotEmpty() ||
            settings.selectedHikariIds.isNotEmpty()

        val onlyOrigin = forceOriginOnly ?: !hasAnyMultiProviderEnabled
        lastOnlyOriginProvider = onlyOrigin
        autoPlayedInCurrentSearch = false

        val episodeChanged = _uiState.value.resolvingEpisode?.id != targetEpisode?.id
        val effectiveQueryOptions = when {
            overrideQueryOptions != null -> overrideQueryOptions
            episodeChanged -> ServerQueryOptions(
                searchAcrossProviders = hasAnyMultiProviderEnabled,
                targetProviderId = if (hasAnyMultiProviderEnabled) null else details.providerId
            )
            !forceShowSheet -> _uiState.value.serverQueryOptions.copy(
                searchAcrossProviders = hasAnyMultiProviderEnabled,
                targetProviderId = if (hasAnyMultiProviderEnabled) null else details.providerId
            )
            else -> _uiState.value.serverQueryOptions
        }

        val dataUrl = targetEpisode?.dataUrl
            ?: details.playDataUrl
            ?: details.url

        val searchTarget = ServerSearchTarget(
            originProviderId = details.providerId,
            originDataUrl = dataUrl,
            title = details.title,
            mediaType = details.type,
            year = details.year,
            season = targetEpisode?.season,
            episode = targetEpisode?.episodeNumber,
            rawMediaUrl = details.url,
            queryOptions = effectiveQueryOptions
        )

        val playbackPrefs = _uiState.value.appCustomize.anisuRedesign.playback
        val playerCust = playerCustomization.value
        val resolvedPreferredQuality = when {
            playerCust.defaultPlaybackQuality != DefaultPlaybackQuality.AUTO -> playerCust.defaultPlaybackQuality
            else -> DefaultPlaybackQuality.entries.firstOrNull {
                it.displayName.equals(playbackPrefs.preferredQuality, ignoreCase = true) ||
                    (playbackPrefs.preferredQuality.contains("2160") && it.targetHeight == 2160) ||
                    (playbackPrefs.preferredQuality.contains("4k", ignoreCase = true) && it.targetHeight == 2160) ||
                    (playbackPrefs.preferredQuality.contains("1440") && it.targetHeight == 1440) ||
                    (playbackPrefs.preferredQuality.contains("1080") && it.targetHeight == 1080) ||
                    (playbackPrefs.preferredQuality.contains("720") && it.targetHeight == 720) ||
                    (playbackPrefs.preferredQuality.contains("480") && it.targetHeight == 480) ||
                    (playbackPrefs.preferredQuality.contains("360") && it.targetHeight == 360)
            } ?: DefaultPlaybackQuality.AUTO
        }
        val resolvedPreferredAudio = when {
            playerCust.defaultAudioLanguage != PreferredAudioLanguage.STREAM_DEFAULT -> playerCust.defaultAudioLanguage
            playbackPrefs.preferredLanguage.equals("Dub", ignoreCase = true) -> PreferredAudioLanguage.ENGLISH
            playbackPrefs.preferredLanguage.equals("Sub", ignoreCase = true) -> PreferredAudioLanguage.JAPANESE
            else -> PreferredAudioLanguage.entries.firstOrNull {
                it.displayName.equals(playbackPrefs.preferredLanguage, ignoreCase = true)
            } ?: PreferredAudioLanguage.STREAM_DEFAULT
        }

        val allowAutoSource = !forceShowSheet &&
            !settings.alwaysShowServerList &&
            playbackPrefs.autoSource

        val openSheetImmediately = !allowAutoSource ||
            (!playbackPrefs.fasterStart && settings.playbackStartMode == PlaybackStartMode.WAIT_FOR_MORE)

        val waitForAutoPlay = allowAutoSource

        resolutionJob?.cancel()
        resolutionJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isAskWhereToPlayOpen = false,
                    pendingPlayEpisode = null,
                    isResolvingLinks = true,
                    resolvingEpisode = targetEpisode,
                    resolvedLinks = null,
                    linkError = null,
                    isSourceSheetOpen = openSheetImmediately,
                    serverSearchProgress = emptyList(),
                    selectedServerFilterProviderId = if (effectiveQueryOptions.searchAcrossProviders) {
                        null
                    } else {
                        effectiveQueryOptions.targetProviderId
                    },
                    serverQueryOptions = effectiveQueryOptions,
                    selectedStreamId = null,
                    serverToastMessage = null,
                    completedServerCount = 0,
                    totalServerCount = 0,
                    isWaitingForAutoPlay = waitForAutoPlay
                )
            }

            catalogRepository.resolveLinksMultiServer(
                target = searchTarget,
                settings = settings,
                onlyOriginProvider = onlyOrigin
            )
                .catch { err ->
                    _uiState.update {
                        it.copy(
                            isResolvingLinks = false,
                            isWaitingForAutoPlay = false,
                            linkError = err.message ?: "Failed to resolve streams"
                        )
                    }
                }
                .collect { update ->
                    val links = ResolvedLinks(
                        streams = update.allStreams,
                        subtitles = update.allSubtitles
                    )
                    // When fasterStart is enabled, start on the first available playable stream (scored by preference).
                    // Only wait for all sources when fasterStart is off AND the playback mode is WAIT_FOR_MORE.
                    val waitForAllSources = !playbackPrefs.fasterStart &&
                        settings.playbackStartMode == PlaybackStartMode.WAIT_FOR_MORE
                    val shouldAutoPlayNow = !autoPlayedInCurrentSearch &&
                        _uiState.value.isWaitingForAutoPlay &&
                        update.allStreams.isNotEmpty() &&
                        (!waitForAllSources || update.isComplete)

                    val noStreamsAtEnd = update.isComplete && update.allStreams.isEmpty()
                    val errorMsg = if (noStreamsAtEnd) {
                        buildNoStreamsErrorMessage(update.providers)
                    } else null

                    _uiState.update { state ->
                        val mergedKnown = LinkedHashMap<String, ProviderServerProgress>()
                        state.allKnownProviders.forEach { mergedKnown[it.providerId] = it }
                        update.providers.forEach { mergedKnown[it.providerId] = it }
                        val knownList = mergedKnown.values.toList()

                        val activeFilter = state.selectedServerFilterProviderId
                        val keepFilter = activeFilter != null && knownList.any { it.providerId == activeFilter }
                        val firstMeaningfulError = update.providers
                            .mapNotNull { p -> p.errorMessage?.trim()?.takeIf { it.isNotBlank() } }
                            .firstOrNull { !it.contains("Unable to resolve host", ignoreCase = true) }
                        state.copy(
                            isResolvingLinks = !update.isComplete,
                            resolvedLinks = if (update.allStreams.isNotEmpty() || update.allSubtitles.isNotEmpty()) links else null,
                            serverSearchProgress = update.providers,
                            allKnownProviders = knownList,
                            selectedServerFilterProviderId = if (keepFilter) activeFilter else null,
                            completedServerCount = update.completedCount,
                            totalServerCount = update.totalCount,
                            linkError = errorMsg,
                            serverToastMessage = when {
                                noStreamsAtEnd -> firstMeaningfulError ?: errorMsg
                                else -> state.serverToastMessage
                            },
                            isWaitingForAutoPlay = if (shouldAutoPlayNow || update.isComplete) false else state.isWaitingForAutoPlay,
                            isSourceSheetOpen = when {
                                shouldAutoPlayNow -> false
                                noStreamsAtEnd && state.isWaitingForAutoPlay -> true
                                else -> state.isSourceSheetOpen
                            }
                        )
                    }

                    if (shouldAutoPlayNow) {
                        autoPlayedInCurrentSearch = true
                        lastSessionLinksPushAtMs = android.os.SystemClock.elapsedRealtime()
                        lastSessionLinksCount = update.allStreams.size
                        val orderedByPriority = applySourcePriorityOrder(
                            streams = update.allStreams,
                            priorityOrder = playbackPrefs.sourcePriorityOrder
                        )
                        val bestSource = StreamAutoSelector.pickBestSource(
                            sources = orderedByPriority,
                            quality = resolvedPreferredQuality,
                            primaryAudio = resolvedPreferredAudio,
                            fallbackAudio = playerCust.fallbackAudioLanguage
                        ) ?: orderedByPriority.first()
                        val stateNow = _uiState.value
                        val resumeMs = if (targetEpisode == null || targetEpisode.id == stateNow.libraryEntry?.lastEpisodeId) {
                            stateNow.libraryEntry?.lastPositionMs ?: 0L
                        } else 0L
                        playbackSessionManager.startSession(
                            PlaybackSession(
                                details = details,
                                selectedEpisode = targetEpisode,
                                selectedSource = bestSource,
                                links = links,
                                resumePositionMs = resumeMs
                            )
                        )
                        _uiState.update { it.copy(autoPlayEvent = it.autoPlayEvent + 1) }
                    } else if (autoPlayedInCurrentSearch && update.allStreams.isNotEmpty()) {
                        // Throttle live session list pushes during active video playback so 200-1000+
                        // provider searches never trigger constant PlayerScreen recompositions.
                        val nowElapsed = android.os.SystemClock.elapsedRealtime()
                        val grewSignificantly = (update.allStreams.size - lastSessionLinksCount) >= 10
                        if (update.isComplete || grewSignificantly || (nowElapsed - lastSessionLinksPushAtMs) >= 1_500L) {
                            lastSessionLinksPushAtMs = nowElapsed
                            lastSessionLinksCount = update.allStreams.size
                            playbackSessionManager.updateSession { current ->
                                if (current.details.id == details.id && current.selectedEpisode?.id == targetEpisode?.id) {
                                    current.copy(links = links)
                                } else {
                                    current
                                }
                            }
                        }
                    }
                }
        }
    }

    fun confirmAskWhereToPlay(onlyOriginProvider: Boolean) {
        val ep = _uiState.value.pendingPlayEpisode
        _uiState.update { it.copy(isAskWhereToPlayOpen = false, pendingPlayEpisode = null) }
        resolveForPlay(episode = ep, forceOriginOnly = onlyOriginProvider, forceShowSheet = false)
    }

    fun dismissAskWhereToPlay() {
        _uiState.update { it.copy(isAskWhereToPlayOpen = false, pendingPlayEpisode = null) }
    }

    fun refreshStreams() {
        val currentEp = _uiState.value.resolvingEpisode
        resolveForPlay(
            episode = currentEp,
            forceOriginOnly = lastOnlyOriginProvider,
            forceShowSheet = true
        )
    }

    fun selectServerFilter(providerId: String?) {
        _uiState.update { it.copy(selectedServerFilterProviderId = providerId) }
    }

    fun dismissSourcePicker() {
        if (!autoPlayedInCurrentSearch) {
            resolutionJob?.cancel()
            resolutionJob = null
        }
        _uiState.update {
            it.copy(
                isSourceSheetOpen = false,
                isResolvingLinks = false,
                isWaitingForAutoPlay = false,
                resolvedLinks = null,
                linkError = null
            )
        }
    }

    fun startPlayback(source: StreamSource) {
        val state = _uiState.value
        val details = state.details ?: return
        val links = state.resolvedLinks ?: ResolvedLinks(streams = listOf(source))
        val episode = state.resolvingEpisode
        val resumeMs = if (episode == null || episode.id == state.libraryEntry?.lastEpisodeId) {
            state.libraryEntry?.lastPositionMs ?: 0L
        } else {
            0L
        }
        autoPlayedInCurrentSearch = true

        playbackSessionManager.startSession(
            PlaybackSession(
                details = details,
                selectedEpisode = episode,
                selectedSource = source,
                links = links,
                resumePositionMs = resumeMs
            )
        )
        _uiState.update { it.copy(isSourceSheetOpen = false, isResolvingSelectedPlay = false) }
    }

    fun selectProviderFromDropdown(providerId: String?) {
        val currentOpts = _uiState.value.serverQueryOptions
        val provider = _uiState.value.allKnownProviders.firstOrNull { it.providerId == providerId }
        val nextSmart = if (provider != null && !provider.supportsSmartSearch) false else currentOpts.smartSearch
        val nextOpts = currentOpts.copy(
            targetProviderId = providerId,
            searchAcrossProviders = providerId == null,
            smartSearch = nextSmart
        )
        _uiState.update {
            it.copy(
                selectedServerFilterProviderId = providerId,
                serverQueryOptions = nextOpts,
                selectedStreamId = null
            )
        }
        // Do not cancel an in-flight multi-provider search when the user inspects "All Providers"
        // or a provider that is still actively fetching. Only run a targeted search once idle or
        // when the chosen provider already finished empty.
        val stateNow = _uiState.value
        val existingStreams = stateNow.resolvedLinks?.streams.orEmpty()
        val hasStreamsForSelection = if (providerId == null) {
            existingStreams.isNotEmpty()
        } else {
            existingStreams.any { it.providerId == providerId }
        }
        val shouldTriggerTargeted = when {
            providerId == null -> !stateNow.isResolvingLinks && !hasStreamsForSelection
            provider?.isFetching == true -> false
            !hasStreamsForSelection -> true
            provider != null && !provider.isFetching && provider.streams.isEmpty() -> true
            else -> false
        }
        if (shouldTriggerTargeted) {
            resolveForPlay(
                episode = stateNow.resolvingEpisode,
                forceOriginOnly = lastOnlyOriginProvider,
                forceShowSheet = true,
                overrideQueryOptions = nextOpts
            )
        }
    }

    fun updateServerQueryOptions(
        transform: (ServerQueryOptions) -> ServerQueryOptions,
        triggerSearch: Boolean = true
    ) {
        val details = _uiState.value.details
        val rawNext = transform(_uiState.value.serverQueryOptions)
        val nextOpts = if (!rawNext.searchAcrossProviders && rawNext.targetProviderId.isNullOrBlank() && details != null) {
            rawNext.copy(targetProviderId = details.providerId)
        } else {
            rawNext
        }
        val effectiveOnlyOrigin = !nextOpts.searchAcrossProviders
        lastOnlyOriginProvider = effectiveOnlyOrigin
        _uiState.update {
            it.copy(
                serverQueryOptions = nextOpts,
                selectedServerFilterProviderId = if (nextOpts.searchAcrossProviders) null else nextOpts.targetProviderId
            )
        }
        if (triggerSearch) {
            resolveForPlay(
                episode = _uiState.value.resolvingEpisode,
                forceOriginOnly = effectiveOnlyOrigin,
                forceShowSheet = true,
                overrideQueryOptions = nextOpts
            )
        }
    }

    fun selectStreamCard(stream: StreamSource?) {
        _uiState.update { state ->
            val nextId = if (stream != null && state.selectedStreamId == stream.id) null else stream?.id
            state.copy(selectedStreamId = nextId)
        }
    }

    fun dismissServerToast() {
        _uiState.update { it.copy(serverToastMessage = null) }
    }

    fun startStreamWithLazyResolution(source: StreamSource, onPlayReady: () -> Unit) {
        if (!source.isTorrent || source.url.startsWith("magnet:", ignoreCase = true) || source.rawTorrentJson.isNullOrBlank()) {
            startPlayback(source)
            onPlayReady()
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isResolvingSelectedPlay = true, serverToastMessage = null) }
            val resolved = catalogRepository.resolvePlayableStream(source).getOrElse { source }
            _uiState.update { it.copy(isResolvingSelectedPlay = false) }
            if (resolved.url.isBlank()) {
                _uiState.update { it.copy(serverToastMessage = "Could not resolve magnet link for this release") }
                return@launch
            }
            startPlayback(resolved)
            onPlayReady()
        }
    }

    fun startSelectedOrAutoPlayback(visibleStreams: List<StreamSource>, onPlayReady: () -> Unit) {
        if (visibleStreams.isEmpty()) return
        val selectedId = _uiState.value.selectedStreamId
        val target = visibleStreams.firstOrNull { it.id == selectedId } ?: visibleStreams.first()
        startStreamWithLazyResolution(target, onPlayReady)
    }

    fun resolveAndCopyStreamUrl(source: StreamSource, onResolvedUrl: (String) -> Unit) {
        viewModelScope.launch {
            val resolved = if (source.isTorrent && !source.url.startsWith("magnet:", true) && !source.rawTorrentJson.isNullOrBlank()) {
                catalogRepository.resolvePlayableStream(source).getOrElse { source }
            } else {
                source
            }
            val urlToCopy = resolved.url.ifBlank { resolved.torrentDownloadUrl.orEmpty() }
            if (urlToCopy.isNotBlank()) {
                onResolvedUrl(urlToCopy)
                _uiState.update { it.copy(serverToastMessage = "Copied link to clipboard") }
            } else {
                _uiState.update { it.copy(serverToastMessage = "No copyable link available for this release") }
            }
        }
    }

    // ==================== HIGH-SPEED DOWNLOAD PICKER ====================

    fun openDownloadPicker(episode: Episode? = null) {
        val details = _uiState.value.details ?: return
        val targetEpisode = episode ?: details.episodes.firstOrNull()
        val settings = serverSettings.value
        val dataUrl = targetEpisode?.dataUrl
            ?: details.playDataUrl
            ?: details.url

        val searchTarget = ServerSearchTarget(
            originProviderId = details.providerId,
            originDataUrl = dataUrl,
            title = details.title,
            mediaType = details.type,
            year = details.year,
            season = targetEpisode?.season,
            episode = targetEpisode?.episodeNumber,
            rawMediaUrl = details.url
        )

        downloadResolutionJob?.cancel()
        downloadResolutionJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isDownloadSheetOpen = true,
                    downloadTargetEpisode = targetEpisode,
                    isResolvingDownloads = true,
                    downloadStreams = emptyList(),
                    downloadServerProgress = emptyList(),
                    downloadCompletedCount = 0,
                    downloadTotalCount = 0,
                    downloadError = null
                )
            }

            catalogRepository.resolveLinksMultiServer(
                target = searchTarget,
                settings = settings,
                onlyOriginProvider = false
            )
                .catch { err ->
                    _uiState.update {
                        it.copy(
                            isResolvingDownloads = false,
                            downloadError = err.message ?: "Failed to load download servers"
                        )
                    }
                }
                .collect { update ->
                    val pb = _uiState.value.appCustomize.anisuRedesign.playback
                    val desiredQualityLabel = if (pb.downloadQuality.equals("Same as streaming", ignoreCase = true)) {
                        pb.preferredQuality
                    } else {
                        pb.downloadQuality
                    }
                    val targetHeight = parseQualityTargetHeight(desiredQualityLabel)
                    val sortedDownloadStreams = sortStreamsForDownload(
                        streams = update.allStreams,
                        targetHeight = targetHeight,
                        priorityOrder = pb.sourcePriorityOrder
                    )
                    val noStreamsAtEnd = update.isComplete && sortedDownloadStreams.isEmpty()
                    _uiState.update { state ->
                        state.copy(
                            isResolvingDownloads = !update.isComplete,
                            downloadStreams = sortedDownloadStreams,
                            downloadServerProgress = update.providers,
                            downloadCompletedCount = update.completedCount,
                            downloadTotalCount = update.totalCount,
                            downloadError = if (noStreamsAtEnd) {
                                buildNoStreamsErrorMessage(update.providers)
                            } else null
                        )
                    }
                }
        }
    }

    private fun parseQualityTargetHeight(label: String): Int {
        val lower = label.lowercase()
        return when {
            lower.contains("2160") || lower.contains("4k") -> 2160
            lower.contains("1440") -> 1440
            lower.contains("1080") -> 1080
            lower.contains("720") -> 720
            lower.contains("480") -> 480
            lower.contains("360") -> 360
            else -> 0
        }
    }

    private fun applySourcePriorityOrder(
        streams: List<StreamSource>,
        priorityOrder: List<String>
    ): List<StreamSource> {
        if (priorityOrder.isEmpty() || streams.size <= 1) return streams
        return streams.sortedByDescending { src ->
            val key = "${src.providerName} ${src.extractorName} ${src.qualityLabel}".lowercase()
            val matchIdx = priorityOrder.indexOfFirst { token ->
                token.isNotBlank() && key.contains(token.trim().lowercase())
            }
            if (matchIdx >= 0) (priorityOrder.size - matchIdx) * 100 else 0
        }
    }

    private fun sortStreamsForDownload(
        streams: List<StreamSource>,
        targetHeight: Int,
        priorityOrder: List<String>
    ): List<StreamSource> {
        if (streams.size <= 1) return streams
        return streams.sortedByDescending { src ->
            var score = 0
            if (priorityOrder.isNotEmpty()) {
                val key = "${src.providerName} ${src.extractorName}".lowercase()
                val idx = priorityOrder.indexOfFirst { token ->
                    token.isNotBlank() && key.contains(token.trim().lowercase())
                }
                if (idx >= 0) score += (priorityOrder.size - idx) * 2_000
            }
            if (targetHeight > 0) {
                val h = StreamAutoSelector.extractHeight(src)
                if (h == targetHeight) {
                    score += 4_000
                } else if (h > 0) {
                    score += (3_000 - kotlin.math.abs(h - targetHeight)).coerceAtLeast(0)
                }
            }
            score + src.qualityScore.coerceIn(0, 1_000)
        }
    }

    fun refreshDownloadSources() {
        openDownloadPicker(_uiState.value.downloadTargetEpisode)
    }

    fun dismissDownloadPicker() {
        downloadResolutionJob?.cancel()
        downloadResolutionJob = null
        _uiState.update {
            it.copy(
                isDownloadSheetOpen = false,
                isResolvingDownloads = false
            )
        }
    }

    fun startHighSpeedDownload(
        source: StreamSource,
        qualityLabel: String? = null,
        languageLabel: String? = null,
        overrideEpisode: Episode? = null
    ) {
        val state = _uiState.value
        val details = state.details ?: return
        val ep = overrideEpisode ?: state.downloadTargetEpisode ?: state.resolvingEpisode
        val task = highSpeedDownloadManager.enqueueDownload(
            details = details,
            episode = ep,
            source = source,
            qualityLabel = qualityLabel,
            languageLabel = languageLabel
        )
        _uiState.update {
            it.copy(
                isDownloadSheetOpen = false,
                downloadNotice = "High-speed download started (${task.qualityLabel} • ${task.languageLabel}) — view in Library → Downloads"
            )
        }
    }

    fun clearDownloadNotice() {
        _uiState.update { it.copy(downloadNotice = null) }
    }

    override fun onCleared() {
        resolutionJob?.cancel()
        downloadResolutionJob?.cancel()
        enrichJob?.cancel()
        super.onCleared()
    }

    private fun buildNoStreamsErrorMessage(providers: List<ProviderServerProgress>): String {
        if (providers.isEmpty()) {
            return "No enabled stream providers matched your server search settings."
        }
        val errors = providers.mapNotNull { p ->
            p.errorMessage?.lineSequence()?.firstOrNull()?.trim()?.takeIf { it.isNotBlank() }?.let { msg ->
                val shortMsg = if (msg.contains("Unable to resolve host", ignoreCase = true)) {
                    val host = Regex("\"([^\"]+)\"").find(msg)?.groupValues?.get(1) ?: "DNS error"
                    "Dead domain ($host)"
                } else msg.take(80)
                p.providerName to shortMsg
            }
        }
        val sortedErrors = errors.sortedBy { it.second.startsWith("Dead domain") }
        return if (sortedErrors.isNotEmpty()) {
            "No playable streams found across ${providers.size} server(s). ${
                sortedErrors.take(2).joinToString(" • ") { "${it.first}: ${it.second}" }
            }"
        } else {
            "No playable streams found across ${providers.size} server(s)."
        }
    }


    fun openCastFilmography(personName: String) {
        val clean = personName.trim()
        if (clean.isBlank()) return
        castFilmographyJob?.cancel()
        _uiState.update {
            it.copy(
                selectedCastName = clean,
                isLoadingCastFilmography = true,
                castFilmography = null,
                castFilmographyError = null
            )
        }
        castFilmographyJob = viewModelScope.launch {
            val result = runCatching {
                tmdbExtendedDetailsClient.fetchPersonFilmography(clean)
            }
            result.onSuccess { filmography ->
                if (filmography != null) {
                    _uiState.update {
                        it.copy(
                            isLoadingCastFilmography = false,
                            castFilmography = filmography,
                            castFilmographyError = null
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isLoadingCastFilmography = false,
                            castFilmographyError = "No TMDB titles found for $clean."
                        )
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoadingCastFilmography = false,
                        castFilmographyError = err.message ?: "Could not load TMDB filmography."
                    )
                }
            }
        }
    }

    fun dismissCastFilmography() {
        castFilmographyJob?.cancel()
        _uiState.update {
            it.copy(
                selectedCastName = null,
                isLoadingCastFilmography = false,
                castFilmography = null,
                castFilmographyError = null
            )
        }
    }

    fun openStudioOrNetworkCatalog(studio: StudioCredit) {
        studioCatalogJob?.cancel()
        _uiState.update {
            it.copy(
                selectedStudio = studio,
                isLoadingStudioCatalog = true,
                studioCatalog = null,
                studioCatalogError = null
            )
        }
        studioCatalogJob = viewModelScope.launch {
            val result = runCatching { tmdbExtendedDetailsClient.fetchStudioOrNetworkCatalog(studio) }
            // A newer request or a dismiss cancels this job; never write stale results.
            ensureActive()
            val catalog = result.getOrNull()
            _uiState.update {
                it.copy(
                    isLoadingStudioCatalog = false,
                    studioCatalog = catalog,
                    studioCatalogError = if (catalog == null) {
                        result.exceptionOrNull()?.message ?: "No TMDB titles found for ${studio.name}."
                    } else {
                        null
                    }
                )
            }
        }
    }

    fun dismissStudioOrNetworkCatalog() {
        studioCatalogJob?.cancel()
        _uiState.update {
            it.copy(
                selectedStudio = null,
                isLoadingStudioCatalog = false,
                studioCatalog = null,
                studioCatalogError = null
            )
        }
    }

    private fun decodeArg(raw: String?): String =
        if (raw.isNullOrBlank()) "" else runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
}
