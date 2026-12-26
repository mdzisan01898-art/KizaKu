// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.repository

import com.kestrel.domain.repository.PluginLoadPriority
import com.kestrel.core.di.IoDispatcher
import com.kestrel.data.local.PluginDao
import com.kestrel.data.local.toDomain
import com.kestrel.data.local.toEntity
import com.kestrel.core.preferences.ContentCatalogPrefsStore
import com.kestrel.domain.model.HomeDiscoverType
import com.kestrel.domain.model.HomeGenreFilter
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.MetaAddons
import com.kestrel.domain.model.MultiServerResolutionUpdate
import com.kestrel.domain.model.PluginInstallState
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.ProviderServerProgress
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.ResolvedLinks
import com.kestrel.domain.model.SearchContentCategory
import com.kestrel.domain.model.ServerSearchSettings
import com.kestrel.domain.model.ServerSearchTarget
import com.kestrel.domain.model.ServicePage
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.StreamingServiceFilter
import com.kestrel.domain.model.SubtitleTrack
import com.kestrel.domain.model.TrailerInfo
import com.kestrel.domain.provider.SourceProvider
import com.kestrel.domain.repository.CatalogRepository
import com.kestrel.domain.repository.EchoMusicItemKind
import com.kestrel.domain.repository.EchoMusicRuntimeBridge
import com.kestrel.domain.repository.PluginTestResult
import com.kestrel.domain.repository.PluginTestStage
import com.kestrel.domain.repository.PluginRuntimeLoader
import com.kestrel.domain.repository.ProviderCatalogResult
import com.kestrel.domain.repository.ProviderSearchResult
import com.kestrel.domain.repository.UniversalScraperRepository
import com.kestrel.pluginhost.builtin.BuiltInMetadataClient
import com.kestrel.pluginhost.metaaddons.MetaAddonConfig
import com.kestrel.pluginhost.metaaddons.MetaAddonHub
import com.kestrel.pluginhost.nuvio.CinemetaCatalogClient
import com.kestrel.pluginhost.nuvio.NuvioAdapter
import com.kestrel.pluginhost.nuvio.NuvioNiche
import com.kestrel.pluginhost.nuvio.ResolvedExternalIds
import com.kestrel.pluginhost.seanime.SeanimeDirectResolver
import com.kestrel.pluginhost.seanime.SeanimeProviderCapabilities
import com.kestrel.pluginhost.settings.ProviderSettingsStore
import com.kestrel.pluginhost.stremio.StremioAdapter
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

@Singleton
class CatalogRepositoryImpl @Inject constructor(
    private val pluginDao: PluginDao,
    private val installer: PluginInstaller,
    private val runtimeLoader: PluginRuntimeLoader,
    private val universalScraperRepository: UniversalScraperRepository,
    private val cinemetaCatalogClient: CinemetaCatalogClient,
    private val metaAddonHub: MetaAddonHub,
    private val providerSettingsStore: ProviderSettingsStore,
    private val echoMusicBridge: EchoMusicRuntimeBridge,
    private val json: Json,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : CatalogRepository {

    private data class CachedEntry<T>(
        val storedAtMs: Long,
        val value: T
    )

    private val syncMutex = Mutex()
    @Volatile
    private var syncedOnce = false

    private val detailsCache = object : LinkedHashMap<String, CachedEntry<MediaDetails>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedEntry<MediaDetails>>?): Boolean =
            size > MAX_DETAILS_CACHE
    }

    private val linksCache = object : LinkedHashMap<String, CachedEntry<ResolvedLinks>>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedEntry<ResolvedLinks>>?): Boolean =
            size > MAX_LINKS_CACHE
    }

    override val activeProviders: Flow<List<SourceProvider>> = runtimeLoader.activeProviders
    override val homeReloadRequests: Flow<Unit> = runtimeLoader.homeReloadRequests

    override suspend fun syncEnabledPlugins(force: Boolean) = withContext(ioDispatcher) {
        if (!force && syncedOnce) return@withContext
        syncMutex.withLock {
            if (!force && syncedOnce) return@withContext
            // Register Universal Scraper sites (e.g. YouTube) immediately so they don't wait on slow plugin APKs.
            runCatching { universalScraperRepository.syncActiveScrapers() }
            val allPlugins = pluginDao.getInstalledOrUpdatable().map { it.toDomain(json) }
            val activeIds = runtimeLoader.activeProviders.first().mapTo(HashSet()) { it.pluginId }
            val toLoad = mutableListOf<com.kestrel.domain.model.PluginMetadata>()
            allPlugins.forEach { plugin ->
                if (plugin.repoType != RepoType.STREMIO &&
                    (plugin.installState == PluginInstallState.INSTALLED ||
                        plugin.installState == PluginInstallState.UPDATE_AVAILABLE) &&
                    !installer.isInstalledOnDisk(plugin)
                ) {
                    runtimeLoader.unloadPlugin(plugin.id)
                    pluginDao.upsert(
                        plugin.copy(
                            localFilePath = null,
                            isEnabled = false,
                            installState = PluginInstallState.NOT_INSTALLED,
                            lastError = null
                        ).toEntity(json)
                    )
                } else if (plugin.isEnabled &&
                    (plugin.installState == PluginInstallState.INSTALLED ||
                        plugin.installState == PluginInstallState.UPDATE_AVAILABLE) &&
                    plugin.id !in activeIds
                ) {
                    toLoad.add(plugin)
                }
            }
            if (toLoad.isNotEmpty()) {
                suspend fun loadOne(plugin: com.kestrel.domain.model.PluginMetadata) {
                    val result = runtimeLoader.loadPlugin(plugin)
                    if (result.isFailure) {
                        pluginDao.upsert(
                            plugin.copy(
                                isEnabled = false,
                                lastError = result.exceptionOrNull()?.message ?: "Runtime load failed"
                            ).toEntity(json)
                        )
                    }
                }
                // PERF: the provider the user used last goes first, before the other plugins.
                val preferredId = PluginLoadPriority.preferredProviderId
                val preferred = toLoad.firstOrNull { plugin ->
                    preferredId != null && (preferredId == plugin.id || preferredId.startsWith("${plugin.id}:"))
                }
                if (preferred != null) {
                    toLoad.remove(preferred)
                    runCatching { loadOne(preferred) }
                        .onFailure { if (it is kotlin.coroutines.cancellation.CancellationException) throw it }
                }
                val loadSemaphore = Semaphore(MAX_CONCURRENT_PLUGIN_LOADS)
                supervisorScope {
                    toLoad.map { plugin ->
                        async {
                            loadSemaphore.withPermit { loadOne(plugin) }
                        }
                    }.awaitAll()
                }
            }
            universalScraperRepository.syncActiveScrapers()
            syncedOnce = true
        }
    }

    override fun fetchHomeCatalogsStream(
        providerFilterId: String?,
        page: Int
    ): Flow<ProviderCatalogResult> = channelFlow {
        // PERF: if the chosen provider is already loaded, don't wait for all other plugins.
        val alreadyLoaded = providerFilterId != null &&
            runtimeLoader.activeProviders.first().any { it.providerId == providerFilterId }
        if (!alreadyLoaded) syncEnabledPlugins(force = false)
        var activeNow = runtimeLoader.activeProviders.first()
        var matching = if (providerFilterId != null) {
            val direct = activeNow.filter { it.providerId == providerFilterId }
            if (direct.isNotEmpty()) direct else {
                syncEnabledPlugins(force = true)
                activeNow = runtimeLoader.activeProviders.first()
                activeNow.filter { it.providerId == providerFilterId }.ifEmpty {
                    listOfNotNull(runtimeLoader.getProvider(providerFilterId))
                }
            }
        } else {
            activeNow.filter { it.hasCatalog }
        }
        if (providerFilterId != null && matching.isEmpty()) {
            send(
                ProviderCatalogResult(
                    providerId = providerFilterId,
                    providerName = providerFilterId.substringAfter(':'),
                    rows = emptyList(),
                    errorMessage = "Provider is still initializing or unavailable. Tap Retry."
                )
            )
            return@channelFlow
        }

        val providers = if (providerFilterId == null) {
            val seenNuvioNiches = HashSet<NuvioNiche>()
            matching.filter { provider ->
                if (provider is NuvioAdapter && !provider.hasNativeScriptCatalog()) {
                    val niche = cinemetaCatalogClient.classifyNiche(
                        internalName = provider.providerId,
                        displayName = provider.name,
                        description = "",
                        language = provider.language,
                        supportedTypes = provider.supportedTypes
                    )
                    seenNuvioNiches.add(niche)
                } else {
                    true
                }
            }
        } else {
            matching
        }

        val timeoutMs = if (providerFilterId != null) SINGLE_PROVIDER_CATALOG_TIMEOUT_MS else PROVIDER_CATALOG_TIMEOUT_MS
        val semaphore = Semaphore(if (providerFilterId != null) 2 else MAX_CONCURRENT_CATALOG_PROVIDERS)
        supervisorScope {
            providers.forEach { provider ->
                launch {
                    val item = semaphore.withPermit {
                        val result = withTimeoutOrNull(timeoutMs) {
                            provider.getCatalog(page)
                        } ?: Result.failure(IllegalStateException("Provider timed out after ${timeoutMs / 1000L}s"))
                        ProviderCatalogResult(
                            providerId = provider.providerId,
                            providerName = provider.name,
                            rows = result.getOrDefault(emptyList()),
                            errorMessage = result.exceptionOrNull()?.message
                        )
                    }
                    send(item)
                }
            }
        }
    }.flowOn(ioDispatcher)

    override suspend fun fetchHomeCatalogs(
        providerFilterId: String?,
        page: Int
    ): List<ProviderCatalogResult> = fetchHomeCatalogsStream(providerFilterId, page).toList()

    override suspend fun searchAll(
        query: String,
        page: Int,
        providerFilterId: String?,
        providerFilterIds: Set<String>?
    ): List<ProviderSearchResult> = withContext(ioDispatcher) {
        if (query.isBlank()) return@withContext emptyList()
        syncEnabledPlugins(force = false)
        val allProviders = runtimeLoader.activeProviders.first()
        val effectiveIds = when {
            !providerFilterIds.isNullOrEmpty() -> providerFilterIds
            !providerFilterId.isNullOrBlank() -> setOf(providerFilterId)
            else -> null
        }
        val providers = if (effectiveIds != null) {
            allProviders.filter { it.providerId in effectiveIds || it.pluginId in effectiveIds }
        } else {
            allProviders
        }
        val semaphore = Semaphore(MAX_CONCURRENT_PROVIDERS)
        supervisorScope {
            providers.map { provider ->
                async {
                    semaphore.withPermit {
                        val result = provider.search(query.trim(), page)
                        ProviderSearchResult(
                            providerId = provider.providerId,
                            providerName = provider.name,
                            items = result.getOrDefault(emptyList()),
                            errorMessage = result.exceptionOrNull()?.message
                        )
                    }
                }
            }.awaitAll()
        }
    }

    override suspend fun loadDetails(providerId: String, url: String): Result<MediaDetails> =
        withContext(ioDispatcher) {
            val cacheKey = "$providerId|$url"
            val now = System.currentTimeMillis()
            synchronized(detailsCache) {
                detailsCache[cacheKey]?.takeIf { now - it.storedAtMs < DETAILS_CACHE_TTL_MS }?.value
            }?.let { return@withContext Result.success(it) }

            val result = if (providerId == MetaAddons.PROVIDER_ID || url.startsWith("tmdb://", true) || url.startsWith("anilist://", true)) {
                metaAddonHub.loadVirtualDetails(url)
            } else {
                val provider = findProviderWithFallback(providerId)
                if (provider == null) {
                    metaAddonHub.loadVirtualDetails(url).takeIf { it.isSuccess }
                        ?: return@withContext Result.failure(IllegalStateException("Provider unavailable ($providerId)"))
                } else {
                    provider.load(url)
                }
            }
            result.getOrNull()?.let { loaded ->
                synchronized(detailsCache) {
                    detailsCache[cacheKey] = CachedEntry(System.currentTimeMillis(), loaded)
                }
            }
            result
        }

    override suspend fun enrichDetails(details: MediaDetails): MediaDetails =
        withContext(ioDispatcher) {
            val fromHub = try {
                metaAddonHub.enrich(details)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                details
            }
            enrichWithStremioAddons(fromHub)
        }

    override fun enrichDetailsProgressive(details: MediaDetails): Flow<MediaDetails> = flow {
        var latest = details
        metaAddonHub.enrichProgressive(details)
            .catch { }
            .collect { updated ->
                latest = updated
                emit(updated)
            }
        val withStremio = runCatching { enrichWithStremioAddons(latest) }.getOrDefault(latest)
        if (withStremio != latest) {
            emit(withStremio)
        }
    }.flowOn(ioDispatcher)

    override suspend fun heroTrailer(item: MediaSummary): TrailerInfo? =
        withContext(ioDispatcher) {
            if (item.type == MediaType.LIVE) return@withContext null
            val fromHub = try {
                metaAddonHub.heroTrailer(
                    title = item.title,
                    year = item.year,
                    isMovie = item.type == MediaType.MOVIE,
                    url = item.url
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            fromHub ?: fetchStremioTrailers(
                title = item.title,
                year = item.year,
                mediaType = item.type,
                rawUrl = item.url
            ).firstOrNull()
        }

    override suspend fun heroTrailers(item: MediaSummary): List<TrailerInfo> =
        withContext(ioDispatcher) {
            if (item.type == MediaType.LIVE) return@withContext emptyList()
            supervisorScope {
                val hubDeferred = async {
                    try {
                        metaAddonHub.heroTrailers(
                            title = item.title,
                            year = item.year,
                            isMovie = item.type == MediaType.MOVIE,
                            url = item.url,
                            mediaId = item.id,
                            mediaType = item.type
                        )
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
                val stremioDeferred = async {
                    runCatching {
                        fetchStremioTrailers(
                            title = item.title,
                            year = item.year,
                            mediaType = item.type,
                            rawUrl = item.url
                        )
                    }.getOrDefault(emptyList())
                }
                val stremioTrailers = stremioDeferred.await()
                val hubTrailers = hubDeferred.await()
                (stremioTrailers + hubTrailers).distinctBy { it.url }
            }
        }

    override suspend fun invalidateCatalogCaches() {
        synchronized(detailsCache) { detailsCache.clear() }
        synchronized(linksCache) { linksCache.clear() }
        metaAddonHub.invalidateCaches()
    }

    override suspend fun fetchDiscoverCatalogRows(
        type: HomeDiscoverType,
        genre: HomeGenreFilter?,
        page: Int,
        forceRefresh: Boolean
    ): List<CatalogRow> = withContext(ioDispatcher) {
        try {
            val rows = metaAddonHub.discoverCatalogRows(type, genre, page, forceRefresh)
            if (ContentCatalogPrefsStore.current.hideAdultContent) {
                rows.mapNotNull { row ->
                    val filtered = row.items.filterNot { item ->
                        item.genres.any { it.equals("Hentai", true) || it.equals("Ecchi", true) || it.equals("Adult", true) }
                    }
                    if (filtered.isEmpty()) null else row.copy(items = filtered)
                }
            } else {
                rows
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    override suspend fun fetchServiceRows(service: StreamingServiceFilter): List<CatalogRow> =
        withContext(ioDispatcher) {
            try {
                metaAddonHub.serviceRows(service)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }

    override suspend fun fetchServicePage(service: StreamingServiceFilter, page: Int): ServicePage =
        withContext(ioDispatcher) {
            try {
                metaAddonHub.servicePage(service, page)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                ServicePage(emptyList(), hasMore = true, failed = true)
            }
        }

    override suspend fun fetchSearchDiscovery(service: StreamingServiceFilter): List<MediaSummary> =
        withContext(ioDispatcher) {
            try {
                metaAddonHub.searchDiscovery(service)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }

    override suspend fun searchSuggestions(
        query: String,
        service: StreamingServiceFilter
    ): List<MediaSummary> = withContext(ioDispatcher) {
        try {
            metaAddonHub.searchSuggestions(query, service)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    override suspend fun searchSuggestionsByCategory(
        query: String,
        category: SearchContentCategory
    ): List<MediaSummary> = withContext(ioDispatcher) {
        try {
            metaAddonHub.searchSuggestionsByCategory(query, category)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    override suspend fun discoverByGenre(
        genreId: Int,
        category: SearchContentCategory,
        page: Int
    ): ServicePage = withContext(ioDispatcher) {
        try {
            metaAddonHub.discoverByGenre(genreId, category, page)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            ServicePage(emptyList(), hasMore = true, failed = true)
        }
    }

    override suspend fun fetchGenreArtwork(
        category: SearchContentCategory
    ): Map<String, String> = withContext(ioDispatcher) {
        try {
            metaAddonHub.fetchGenreArtwork(category)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyMap()
        }
    }

    override suspend fun fetchVerifiedNewReleases(): List<MediaSummary> =
        withContext(ioDispatcher) {
            try {
                metaAddonHub.fetchVerifiedNewReleases()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }

    private fun getCachedLinks(providerId: String, dataUrl: String): ResolvedLinks? {
        val key = "$providerId|$dataUrl"
        val now = System.currentTimeMillis()
        return synchronized(linksCache) {
            linksCache[key]?.takeIf { now - it.storedAtMs < LINKS_CACHE_TTL_MS }?.value
        }
    }

    private fun putCachedLinks(providerId: String, dataUrl: String, resolved: ResolvedLinks) {
        if (resolved.streams.isEmpty() && resolved.subtitles.isEmpty()) return
        val key = "$providerId|$dataUrl"
        synchronized(linksCache) {
            linksCache[key] = CachedEntry(System.currentTimeMillis(), resolved)
        }
    }

    override suspend fun resolveLinks(providerId: String, dataUrl: String): Result<ResolvedLinks> =
        withContext(ioDispatcher) {
            getCachedLinks(providerId, dataUrl)?.let { return@withContext Result.success(it) }
            val provider = findProviderWithFallback(providerId)
                ?: return@withContext Result.failure(IllegalStateException("Provider unavailable ($providerId)"))
            val baseResult = provider.getLinks(dataUrl)
            val baseLinks = baseResult.getOrNull() ?: return@withContext baseResult

            // Also merge subtitles from any active Stremio subtitle addons when we have a Stremio-compatible ID.
            val extraSubs = fetchExtraStremioSubtitlesFromDataUrl(dataUrl, excludeProviderId = providerId)
            val merged = if (extraSubs.isEmpty()) {
                baseLinks
            } else {
                baseLinks.copy(subtitles = (baseLinks.subtitles + extraSubs).distinctBy { it.url })
            }
            putCachedLinks(providerId, dataUrl, merged)
            Result.success(merged)
        }

    override suspend fun resolvePlayableStream(source: StreamSource): Result<StreamSource> =
        withContext(ioDispatcher) {
            runCatching {
                val provider = runtimeLoader.getProvider(source.providerId)
                    ?: runtimeLoader.activeProviders.first().firstOrNull { it.providerId == source.providerId }
                val resolver = provider as? SeanimeDirectResolver
                if (resolver != null) {
                    resolver.resolveTorrentPlaybackUrl(source, timeoutMs = 18_000L).getOrElse { source }
                } else {
                    source
                }
            }
        }

    override fun resolveLinksMultiServer(
        target: ServerSearchTarget,
        settings: ServerSearchSettings,
        onlyOriginProvider: Boolean
    ): Flow<MultiServerResolutionUpdate> = channelFlow {
        var allActive = runtimeLoader.activeProviders.first()
        var originProvider = allActive.firstOrNull { it.providerId == target.originProviderId }
            ?: runtimeLoader.getProvider(target.originProviderId)
        if (originProvider == null || allActive.isEmpty()) {
            syncEnabledPlugins(force = false)
            allActive = runtimeLoader.activeProviders.first()
            originProvider = allActive.firstOrNull { it.providerId == target.originProviderId }
                ?: runtimeLoader.getProvider(target.originProviderId)
        }

        val stremioSubtitleAddons = allActive.filter { provider ->
            provider is StremioAdapter && provider.supportsSubtitles()
        }

        val explicitTargetId = target.queryOptions.targetProviderId
            ?.takeIf { it.isNotBlank() && !target.queryOptions.searchAcrossProviders }
        val explicitTargetProvider = explicitTargetId?.let { id ->
            allActive.firstOrNull { it.providerId == id } ?: runtimeLoader.getProvider(id)
        }

        val candidates = if (explicitTargetProvider != null) {
            listOf(explicitTargetProvider)
        } else if (onlyOriginProvider && originProvider != null) {
            val selected = LinkedHashMap<String, SourceProvider>()
            selected[originProvider.providerId] = originProvider
            // Always query active Stremio subtitle addons so external subtitles load for every video
            stremioSubtitleAddons.forEach { subAddon ->
                if (subAddon.providerId !in selected) {
                    selected[subAddon.providerId] = subAddon
                }
            }
            selected.values.toList()
        } else {
            val selected = LinkedHashMap<String, SourceProvider>()
            if (originProvider != null) {
                selected[originProvider.providerId] = originProvider
            }
            for (provider in allActive) {
                if (provider.providerId in selected) continue
                val isStremioSubtitleAddon = provider is StremioAdapter && provider.supportsSubtitles()
                val include = if (settings.searchAllInstalled || isStremioSubtitleAddon) {
                    true
                } else {
                    when (provider.repoType) {
                        RepoType.NUVIO -> settings.searchEveryNuvio ||
                            provider.providerId in settings.selectedNuvioIds ||
                            provider.pluginId in settings.selectedNuvioIds
                        RepoType.STREMIO -> settings.searchEveryStremio ||
                            provider.providerId in settings.selectedStremioIds ||
                            provider.pluginId in settings.selectedStremioIds
                        RepoType.CLOUDSTREAM -> settings.searchEveryCloudStream ||
                            provider.providerId in settings.selectedCloudStreamIds ||
                            provider.pluginId in settings.selectedCloudStreamIds
                        RepoType.VEGA -> settings.searchEveryVega ||
                            provider.providerId in settings.selectedVegaIds ||
                            provider.pluginId in settings.selectedVegaIds
                        RepoType.ZANGETSU -> settings.searchEveryZangetsu ||
                            provider.providerId in settings.selectedZangetsuIds ||
                            provider.pluginId in settings.selectedZangetsuIds
                        RepoType.SKYSTREAM -> settings.searchEverySkyStream ||
                            provider.providerId in settings.selectedSkyStreamIds ||
                            provider.pluginId in settings.selectedSkyStreamIds
                        RepoType.HIKARI -> settings.searchEveryHikari ||
                            provider.providerId in settings.selectedHikariIds ||
                            provider.pluginId in settings.selectedHikariIds
                        RepoType.ANYMEX, RepoType.ECHO, RepoType.SEANIME, RepoType.HOME_SERVER -> false
                        RepoType.LEGADO -> false
                    }
                }
                if (include) {
                    selected[provider.providerId] = provider
                }
            }
            val groupedByType = LinkedHashMap<RepoType, ArrayDeque<SourceProvider>>()
            val typeOrder = listOf(
                RepoType.NUVIO,
                RepoType.STREMIO,
                RepoType.CLOUDSTREAM,
                RepoType.HIKARI,
                RepoType.SKYSTREAM,
                RepoType.VEGA,
                RepoType.ZANGETSU,
                RepoType.ANYMEX,
                RepoType.HOME_SERVER,
                RepoType.ECHO,
                RepoType.SEANIME,
                RepoType.LEGADO
            )
            val orderedRaw = selected.values.sortedWith(
                compareBy<SourceProvider>(
                    { it.providerId != target.originProviderId },
                    { it.name.lowercase(Locale.US) }
                )
            )
            val originList = mutableListOf<SourceProvider>()
            orderedRaw.forEach { p ->
                if (p.providerId == target.originProviderId) {
                    originList.add(p)
                } else {
                    groupedByType.getOrPut(p.repoType) { ArrayDeque() }.addLast(p)
                }
            }
            val interleaved = ArrayList<SourceProvider>(selected.size)
            interleaved.addAll(originList)
            var addedInRound = true
            while (addedInRound) {
                addedInRound = false
                for (rt in typeOrder) {
                    val queue = groupedByType[rt] ?: continue
                    if (queue.isNotEmpty()) {
                        interleaved.add(queue.removeFirst())
                        addedInRound = true
                    }
                }
            }
            interleaved
        }

        if (candidates.isEmpty()) {
            send(
                MultiServerResolutionUpdate(
                    providers = emptyList(),
                    allStreams = emptyList(),
                    allSubtitles = emptyList(),
                    isComplete = true,
                    completedCount = 0,
                    totalCount = 0
                )
            )
            return@channelFlow
        }

        val stateMutex = Mutex()
        val progressByProvider = LinkedHashMap<String, ProviderServerProgress>()
        candidates.forEach { p ->
            progressByProvider[p.providerId] = ProviderServerProgress(
                providerId = p.providerId,
                providerName = p.name,
                repoType = p.repoType,
                isFetching = true
            )
        }

        fun snapshot(completed: Int): MultiServerResolutionUpdate {
            val list = progressByProvider.values.toList()
            val streams = list.flatMap { it.streams }
                .distinctBy { "${it.providerId}|${it.url.ifBlank { it.id }}" }
                .sortedWith(
                    compareByDescending<StreamSource> { it.isBestRelease }
                        .thenByDescending { it.isConfirmed }
                        .thenByDescending { it.qualityScore }
                        .thenByDescending { it.seeders ?: -1 }
                        .thenBy { it.providerId != target.originProviderId }
                )
            val subs = list.flatMap { it.subtitles }.distinctBy { it.url }
            return MultiServerResolutionUpdate(
                providers = list,
                allStreams = streams,
                allSubtitles = subs,
                isComplete = completed >= candidates.size,
                completedCount = completed,
                totalCount = candidates.size
            )
        }

        synchronized(linksCache) { linksCache.clear() }
        send(snapshot(completed = 0))

        val needsIdResolution = candidates.any {
            it.repoType == RepoType.NUVIO || (it.repoType == RepoType.STREMIO && it.providerId != BuiltInMetadataClient.PROVIDER_ID)
        }
        var completedCount = 0
        val emitIntervalMs = if (candidates.size > 30) 250L else MULTI_PROVIDER_EMIT_INTERVAL_MS
        val lastGlobalEmitAtMs = java.util.concurrent.atomic.AtomicLong(0L)
        val firstStreamEmitted = java.util.concurrent.atomic.AtomicBoolean(false)
        val globalFlushScheduled = java.util.concurrent.atomic.AtomicBoolean(false)
        val dirtyProviderIds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        val streamAccumulator = java.util.concurrent.ConcurrentHashMap<String, MutableList<StreamSource>>()
        val subAccumulator = java.util.concurrent.ConcurrentHashMap<String, MutableList<SubtitleTrack>>()

        supervisorScope {
            val searchScope = this
            val externalIdsDeferred = if (needsIdResolution) {
                val tmdbKey = findConfiguredTmdbKey(candidates)
                val cleanMetaTitle = cleanSearchQueryTitle(target.title).ifBlank { target.title }
                val inferredYear = target.year ?: extractYearFromTitle(target.title)
                async {
                    withTimeoutOrNull(EXTERNAL_ID_RESOLUTION_TIMEOUT_MS) {
                        runCatching {
                            cinemetaCatalogClient.resolveExternalIds(
                                title = cleanMetaTitle,
                                year = inferredYear,
                                mediaType = target.mediaType,
                                rawMediaUrl = target.rawMediaUrl,
                                originDataUrl = target.originDataUrl,
                                tmdbApiKey = tmdbKey
                            )
                        }.getOrDefault(ResolvedExternalIds())
                    } ?: ResolvedExternalIds()
                }
            } else {
                null
            }

            suspend fun flushDirtyProvidersAndEmit(force: Boolean = false) {
                val pendingSnapshot = stateMutex.withLock {
                    if (completedCount >= candidates.size && !force) return@withLock null
                    var changed = false
                    val ids = ArrayList<String>(dirtyProviderIds.size)
                    val iter = dirtyProviderIds.iterator()
                    while (iter.hasNext()) {
                        val id = iter.next()
                        iter.remove()
                        ids.add(id)
                    }
                    for (pid in ids) {
                        val existing = progressByProvider[pid] ?: continue
                        if (!existing.isFetching) continue
                        val rawStreams = streamAccumulator[pid]?.let { list ->
                            synchronized(list) { list.toList() }
                        }.orEmpty()
                        val rawSubs = subAccumulator[pid]?.let { list ->
                            synchronized(list) { list.toList() }
                        }.orEmpty()
                        val liveStreams = rawStreams
                            .distinctBy { "${it.url}|${it.extractorName}" }
                            .sortedByDescending { it.qualityScore }
                        val liveSubs = rawSubs
                            .distinctBy { "${it.url}|${it.language}" }
                        if (liveStreams.size != existing.streams.size || liveSubs.size != existing.subtitles.size) {
                            progressByProvider[pid] = existing.copy(
                                isFetching = true,
                                streams = liveStreams,
                                subtitles = liveSubs
                            )
                            changed = true
                        }
                    }
                    if (!changed && !force) return@withLock null
                    lastGlobalEmitAtMs.set(android.os.SystemClock.elapsedRealtime())
                    snapshot(completedCount)
                }
                if (pendingSnapshot != null) {
                    send(pendingSnapshot)
                }
            }

            fun scheduleLivePartial(providerId: String, isStream: Boolean) {
                dirtyProviderIds.add(providerId)
                // First playable stream emits immediately for instant faster-start playback.
                if (isStream && firstStreamEmitted.compareAndSet(false, true)) {
                    searchScope.launch { flushDirtyProvidersAndEmit(force = false) }
                    return
                }
                if (globalFlushScheduled.compareAndSet(false, true)) {
                    searchScope.launch {
                        try {
                            val now = android.os.SystemClock.elapsedRealtime()
                            val waitMs = (emitIntervalMs - (now - lastGlobalEmitAtMs.get())).coerceAtLeast(0L)
                            if (waitMs > 0L) kotlinx.coroutines.delay(waitMs)
                            flushDirtyProvidersAndEmit(force = false)
                        } finally {
                            globalFlushScheduled.set(false)
                            if (dirtyProviderIds.isNotEmpty() && globalFlushScheduled.compareAndSet(false, true)) {
                                searchScope.launch {
                                    try {
                                        kotlinx.coroutines.delay(emitIntervalMs)
                                        flushDirtyProvidersAndEmit(force = false)
                                    } finally {
                                        globalFlushScheduled.set(false)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            suspend fun processProvider(provider: SourceProvider) {
                val timeoutSec = if (settings.sameSearchTimeForAll) {
                    settings.globalSearchTimeoutSec
                } else {
                    settings.perExtensionTimeoutsSec[provider.providerId]
                        ?: settings.perExtensionTimeoutsSec[provider.pluginId]
                        ?: settings.globalSearchTimeoutSec
                }
                val timeoutMs = timeoutSec.coerceIn(5, 120) * 1000L

                val providerNeedsExternalIds =
                    (provider.repoType == RepoType.STREMIO && provider.providerId != BuiltInMetadataClient.PROVIDER_ID) ||
                        (provider.repoType == RepoType.NUVIO && (
                            provider.providerId != target.originProviderId ||
                                target.originDataUrl.startsWith("tmdb:tt", ignoreCase = true)
                            ))
                val resolvedExternalIds = if (providerNeedsExternalIds && externalIdsDeferred != null) {
                    externalIdsDeferred.await()
                } else {
                    ResolvedExternalIds()
                }

                val liveStreamsList = java.util.Collections.synchronizedList(ArrayList<StreamSource>())
                val liveSubsList = java.util.Collections.synchronizedList(ArrayList<SubtitleTrack>())
                streamAccumulator[provider.providerId] = liveStreamsList
                subAccumulator[provider.providerId] = liveSubsList

                var seanimeCaps: SeanimeProviderCapabilities? = null
                val onLiveStream: (StreamSource) -> Unit = { stream ->
                    liveStreamsList.add(stream)
                    runCatching { scheduleLivePartial(provider.providerId, isStream = true) }
                }
                val onLiveSubtitle: (SubtitleTrack) -> Unit = { sub ->
                    liveSubsList.add(sub)
                    runCatching { scheduleLivePartial(provider.providerId, isStream = false) }
                }

                val result = try {
                    withTimeoutOrNull(timeoutMs) {
                        val seanimeResolver = provider as? SeanimeDirectResolver
                        if (provider.repoType == RepoType.SEANIME && seanimeResolver != null) {
                            val direct = seanimeResolver.resolveDirectForTarget(target, timeoutMs)
                            seanimeCaps = direct.getOrNull()?.capabilities
                                ?: runCatching { seanimeResolver.probeCapabilities() }.getOrNull()
                            direct.map { it.links }
                        } else {
                            resolveForSingleProvider(
                                provider = provider,
                                target = target,
                                externalIds = resolvedExternalIds,
                                timeoutMs = timeoutMs,
                                forceFresh = true,
                                onStream = onLiveStream,
                                onSubtitle = onLiveSubtitle
                            )
                        }
                    } ?: if (synchronized(liveStreamsList) { liveStreamsList.isNotEmpty() }) {
                        Result.success(
                            ResolvedLinks(
                                streams = synchronized(liveStreamsList) { liveStreamsList.toList() }
                                    .distinctBy { "${it.url}|${it.extractorName}" },
                                subtitles = synchronized(liveSubsList) { liveSubsList.toList() }
                                    .distinctBy { "${it.url}|${it.language}" }
                            )
                        )
                    } else {
                        Result.failure(IllegalStateException("Timed out after ${timeoutSec}s"))
                    }
                } finally {
                    // Release per-provider live buffers once finalized so 1000+ providers stay light in RAM.
                    dirtyProviderIds.remove(provider.providerId)
                    streamAccumulator.remove(provider.providerId)
                    subAccumulator.remove(provider.providerId)
                }

                val (shouldEmitNow, pendingSnapshot, isDone) = stateMutex.withLock {
                    completedCount++
                    val resolved = result.getOrNull()
                    val errorMsg = result.exceptionOrNull()?.message
                    val fallbackStreams = synchronized(liveStreamsList) { liveStreamsList.toList() }
                    val fallbackSubs = synchronized(liveSubsList) { liveSubsList.toList() }
                    val streams = resolved?.streams?.takeIf { it.isNotEmpty() }
                        ?: fallbackStreams.distinctBy { "${it.url}|${it.extractorName}" }
                    val subs = resolved?.subtitles?.takeIf { it.isNotEmpty() }
                        ?: fallbackSubs.distinctBy { "${it.url}|${it.language}" }
                    progressByProvider[provider.providerId] = ProviderServerProgress(
                        providerId = provider.providerId,
                        providerName = provider.name,
                        repoType = provider.repoType,
                        isFetching = false,
                        streams = streams,
                        subtitles = subs,
                        errorMessage = errorMsg,
                        supportsSmartSearch = seanimeCaps?.canSmartSearch ?: false,
                        smartSearchFilters = seanimeCaps?.smartSearchFilters.orEmpty(),
                        isTorrentProvider = seanimeCaps?.isTorrentProvider ?: false
                    )
                    val done = completedCount >= candidates.size
                    val nowMs = android.os.SystemClock.elapsedRealtime()
                    val isFirstResult = streams.isNotEmpty() && firstStreamEmitted.compareAndSet(false, true)
                    val immediate = done ||
                        isFirstResult ||
                        (candidates.size <= 30 && streams.isNotEmpty()) ||
                        (nowMs - lastGlobalEmitAtMs.get()) >= emitIntervalMs
                    if (immediate) {
                        lastGlobalEmitAtMs.set(nowMs)
                        Triple(true, snapshot(completedCount), done)
                    } else {
                        Triple(false, null, false)
                    }
                }
                if (shouldEmitNow && pendingSnapshot != null) {
                    send(pendingSnapshot)
                } else if (!isDone && globalFlushScheduled.compareAndSet(false, true)) {
                    searchScope.launch {
                        try {
                            kotlinx.coroutines.delay(emitIntervalMs)
                            flushDirtyProvidersAndEmit(force = true)
                        } finally {
                            globalFlushScheduled.set(false)
                        }
                    }
                }
            }

            // Bounded worker pools so 200-1000+ installed providers only keep ~31 coroutines live.
            val originProviders = ArrayList<SourceProvider>(1)
            val jsQueue = Channel<SourceProvider>(Channel.UNLIMITED)
            val httpQueue = Channel<SourceProvider>(Channel.UNLIMITED)
            var jsCount = 0
            var httpCount = 0
            for (provider in candidates) {
                val isOrigin = provider.providerId == target.originProviderId
                val isJsProvider = provider.repoType == RepoType.NUVIO ||
                    provider.repoType == RepoType.VEGA ||
                    provider.repoType == RepoType.ZANGETSU ||
                    provider.repoType == RepoType.SKYSTREAM ||
                    provider.repoType == RepoType.ANYMEX
                when {
                    isOrigin -> originProviders.add(provider)
                    isJsProvider -> {
                        jsQueue.trySend(provider)
                        jsCount++
                    }
                    else -> {
                        httpQueue.trySend(provider)
                        httpCount++
                    }
                }
            }
            jsQueue.close()
            httpQueue.close()

            originProviders.forEach { provider ->
                launch { processProvider(provider) }
            }
            repeat(minOf(MAX_CONCURRENT_JS_SERVER_SEARCH, jsCount)) {
                launch {
                    for (provider in jsQueue) {
                        processProvider(provider)
                    }
                }
            }
            repeat(minOf(MAX_CONCURRENT_SERVER_SEARCH, httpCount)) {
                launch {
                    for (provider in httpQueue) {
                        processProvider(provider)
                    }
                }
            }
        }
    }.flowOn(ioDispatcher)

    private suspend fun resolveForSingleProvider(
        provider: SourceProvider,
        target: ServerSearchTarget,
        externalIds: ResolvedExternalIds,
        timeoutMs: Long,
        forceFresh: Boolean = true,
        onStream: (StreamSource) -> Unit = {},
        onSubtitle: (SubtitleTrack) -> Unit = {}
    ): Result<ResolvedLinks> {
        val treatAsMovie = target.mediaType == MediaType.MOVIE ||
            (externalIds.resolvedAsMovie == true && (target.season ?: 1) <= 1 && (target.episode ?: 1) <= 1)

        if (provider.providerId == target.originProviderId) {
            val resolvedTmdbId = externalIds.tmdbId?.takeIf { it.isNotBlank() }
            val effectiveOriginData = if (
                provider.repoType == RepoType.NUVIO &&
                target.originDataUrl.startsWith("tmdb:tt", ignoreCase = true) &&
                resolvedTmdbId != null
            ) {
                buildNuvioDataToken(resolvedTmdbId, target, forceMovie = treatAsMovie)
            } else {
                target.originDataUrl
            }
            if (!forceFresh) {
                getCachedLinks(provider.providerId, effectiveOriginData)?.let { cached ->
                    cached.streams.forEach(onStream)
                    cached.subtitles.forEach(onSubtitle)
                    return Result.success(cached)
                }
            }
            // Always fetch live, real-time servers (never serve stale cached links!)
            return provider.getLinksStreaming(
                data = effectiveOriginData,
                timeoutMs = timeoutMs,
                onStream = onStream,
                onSubtitle = onSubtitle
            )
        }

        if (provider.providerId == BuiltInMetadataClient.PROVIDER_ID && provider.providerId != target.originProviderId) {
            val enc: (String) -> String = { v -> java.net.URLEncoder.encode(v, "UTF-8") }
            val kind = when {
                target.mediaType == MediaType.ANIME -> "anime"
                treatAsMovie -> "movie"
                else -> "tv"
            }
            val cleanTitle = cleanSearchQueryTitle(target.title).ifBlank { target.title }
            val yearVal = target.year ?: extractYearFromTitle(target.title)
            val queryParts = mutableListOf(
                "kind=${enc(kind)}",
                "title=${enc(cleanTitle)}"
            )
            if (yearVal != null) queryParts += "year=$yearVal"
            target.season?.let { queryParts += "season=$it" }
            target.episode?.let { queryParts += "ep=$it" }
            val builtInUri = "builtin://play?${queryParts.joinToString("&")}"
            return provider.getLinksStreaming(builtInUri, timeoutMs, onStream, onSubtitle)
        }

        return when (provider.repoType) {
            RepoType.NUVIO -> {
                val idToUse = externalIds.tmdbId?.takeIf { it.isNotBlank() }
                    ?: externalIds.imdbId?.takeIf { it.isNotBlank() }
                    ?: return Result.success(ResolvedLinks())
                val token = buildNuvioDataToken(idToUse, target, forceMovie = treatAsMovie)
                if (!forceFresh) {
                    getCachedLinks(provider.providerId, token)?.let { return Result.success(it) }
                }
                provider.getLinksStreaming(token, timeoutMs, onStream, onSubtitle)
            }

            RepoType.STREMIO -> {
                val stremioAdapter = provider as? StremioAdapter
                if (stremioAdapter != null && !stremioAdapter.supportsStream() && !stremioAdapter.supportsSubtitles()) {
                    return Result.success(ResolvedLinks())
                }
                val stremioType = when {
                    treatAsMovie -> "movie"
                    target.mediaType == MediaType.ANIME && stremioAdapter?.supportsType("anime") == true -> "anime"
                    else -> "series"
                }
                val candidateIds = buildStremioCandidateIds(
                    target = target,
                    externalIds = externalIds,
                    isMovie = stremioType == "movie"
                )
                if (candidateIds.isEmpty()) return Result.success(ResolvedLinks())

                val chosenId = if (stremioAdapter != null) {
                    candidateIds.firstOrNull { id ->
                        (stremioAdapter.supportsStream() && stremioAdapter.acceptsId(id, "stream")) ||
                            (stremioAdapter.supportsSubtitles() && stremioAdapter.acceptsId(id, "subtitles"))
                    }
                } else {
                    candidateIds.firstOrNull()
                } ?: return Result.success(ResolvedLinks())

                val token = "$stremioType::$chosenId"
                if (!forceFresh) {
                    getCachedLinks(provider.providerId, token)?.let { return Result.success(it) }
                }
                provider.getLinksStreaming(token, timeoutMs, onStream, onSubtitle)
            }

            RepoType.SEANIME -> {
                val seanimeResolver = provider as? SeanimeDirectResolver
                    ?: return Result.success(ResolvedLinks())
                seanimeResolver.resolveDirectForTarget(target, timeoutMs).map { it.links }
            }

            RepoType.CLOUDSTREAM,
            RepoType.VEGA,
            RepoType.ZANGETSU,
            RepoType.SKYSTREAM,
            RepoType.HIKARI,
            RepoType.ANYMEX,
            RepoType.ECHO,
            RepoType.HOME_SERVER -> {
                val customQuery = target.queryOptions.customQuery.trim()
                val query = customQuery.ifBlank {
                    cleanSearchQueryTitle(target.title)
                }
                val inferredYear = if (customQuery.isBlank()) {
                    target.year ?: extractYearFromTitle(target.title)
                } else {
                    null
                }
                if (query.isBlank()) return Result.success(ResolvedLinks())
                var searchResults = provider.search(query, 1).getOrElse { return Result.failure(it) }
                if (searchResults.isEmpty()) {
                    val relaxedQuery = query
                        .replace(Regex("[:\\-–—'’\"!?]+"), " ")
                        .replace(Regex("\\s+"), " ")
                        .trim()
                    if (relaxedQuery.isNotBlank() && !relaxedQuery.equals(query, ignoreCase = true)) {
                        searchResults = provider.search(relaxedQuery, 1).getOrDefault(emptyList())
                    }
                }
                val bestMatch = pickBestSummaryMatch(
                    results = searchResults,
                    title = query,
                    year = inferredYear,
                    mediaType = target.mediaType
                ) ?: return Result.success(ResolvedLinks())
                val loaded = loadDetails(provider.providerId, bestMatch.url).getOrElse {
                    return Result.failure(it)
                }
                val linkData = if (loaded.episodes.isNotEmpty()) {
                    val s = target.season ?: 1
                    val e = target.episode ?: 1
                    val distinctSeasons = loaded.episodes.mapNotNull { it.season }.distinct().size
                    val matchedEp = loaded.episodes.firstOrNull { ep ->
                        (ep.season == null || ep.season == s) && ep.episodeNumber == e
                    } ?: if (target.season == null && target.episode == null) {
                        loaded.episodes.firstOrNull()
                    } else if (loaded.episodes.size == 1 && (treatAsMovie || (target.episode ?: 1) <= 1)) {
                        loaded.episodes.firstOrNull()
                    } else if (distinctSeasons <= 1) {
                        loaded.episodes.firstOrNull { ep -> ep.episodeNumber == e }
                    } else {
                        null
                    }
                    matchedEp?.dataUrl ?: return Result.success(ResolvedLinks())
                } else {
                    if (!treatAsMovie && target.mediaType != MediaType.MOVIE && (target.season != null || target.episode != null)) {
                        if (loaded.type == MediaType.MOVIE) return Result.success(ResolvedLinks())
                    }
                    loaded.playDataUrl ?: loaded.url
                }
                if (!forceFresh) {
                    getCachedLinks(provider.providerId, linkData)?.let { return Result.success(it) }
                }
                provider.getLinksStreaming(linkData, timeoutMs, onStream, onSubtitle)
            }

            // Legado book sources are text-only and never provide video links.
            RepoType.LEGADO -> Result.success(ResolvedLinks())
        }
    }

    /**
     * Enriches [details] using any user-installed Stremio metadata/trailer addons so installed
     * Stremio meta addons supply plots, logos, genres, directors, cast, and trailers.
     */
    private suspend fun enrichWithStremioAddons(details: MediaDetails): MediaDetails {
        val stremioAddons = runtimeLoader.activeProviders.first()
            .filterIsInstance<StremioAdapter>()
            .filter { it.providerId != details.providerId && (it.supportsMeta() || it.supportsTrailers()) }
        if (stremioAddons.isEmpty()) return details

        val externalIds = runCatching {
            cinemetaCatalogClient.resolveExternalIds(
                title = details.title,
                year = details.year,
                mediaType = details.type,
                rawMediaUrl = details.url,
                originDataUrl = details.playDataUrl,
                tmdbApiKey = findConfiguredTmdbKey(runtimeLoader.activeProviders.first())
            )
        }.getOrDefault(ResolvedExternalIds())

        val stremioType = when (details.type) {
            MediaType.MOVIE -> "movie"
            MediaType.ANIME -> "anime"
            else -> "series"
        }
        val baseIds = buildList {
            externalIds.imdbId?.takeIf { it.isNotBlank() }?.let { add(it) }
            externalIds.tmdbId?.takeIf { it.isNotBlank() }?.let { add("tmdb:$it") }
            extractPrefixedId(details.url)?.let { add(it) }
        }.distinct()
        if (baseIds.isEmpty()) return details

        val addonResults = supervisorScope {
            stremioAddons.take(4).map { addon ->
                async {
                    val effectiveType = if (stremioType == "anime" && !addon.supportsType("anime")) "series" else stremioType
                    val metaId = baseIds.firstOrNull { addon.acceptsId(it, "meta") }
                    val meta = if (metaId != null && addon.supportsMeta()) {
                        withTimeoutOrNull(6_000L) { addon.fetchMetaForId(effectiveType, metaId, 6_000L) }
                    } else {
                        null
                    }
                    val trailers = if (addon.supportsTrailers()) {
                        val trId = baseIds.firstOrNull { addon.acceptsId(it, "meta") || addon.acceptsId(it, "stream") }
                        if (trId != null) {
                            withTimeoutOrNull(5_000L) { addon.fetchTrailersForId(effectiveType, trId, 5_000L) }
                                .orEmpty()
                        } else {
                            emptyList()
                        }
                    } else {
                        emptyList()
                    }
                    meta to trailers
                }
            }.awaitAll()
        }

        var merged = details
        for ((meta, extraTrailers) in addonResults) {
            if (meta != null) {
                merged = merged.copy(
                    plot = merged.plot?.takeIf { it.isNotBlank() } ?: meta.plot,
                    posterUrl = merged.posterUrl?.takeIf { it.isNotBlank() } ?: meta.posterUrl,
                    backdropUrl = merged.backdropUrl?.takeIf { it.isNotBlank() } ?: meta.backdropUrl,
                    logoUrl = merged.logoUrl?.takeIf { it.isNotBlank() } ?: meta.logoUrl,
                    year = merged.year ?: meta.year,
                    durationMinutes = merged.durationMinutes ?: meta.durationMinutes,
                    rating = merged.rating ?: meta.rating,
                    director = merged.director?.takeIf { it.isNotBlank() } ?: meta.director,
                    tags = (merged.tags + meta.tags).distinctBy { it.lowercase(Locale.US) },
                    actors = if (merged.actors.isNotEmpty()) merged.actors else meta.actors,
                    trailers = (merged.trailers + meta.trailers).distinctBy { it.url }
                )
            }
            if (extraTrailers.isNotEmpty()) {
                merged = merged.copy(
                    trailers = (merged.trailers + extraTrailers).distinctBy { it.url }
                )
            }
        }
        return merged
    }

    private suspend fun fetchStremioTrailers(
        title: String,
        year: Int?,
        mediaType: MediaType,
        rawUrl: String
    ): List<TrailerInfo> {
        val stremioAddons = runtimeLoader.activeProviders.first()
            .filterIsInstance<StremioAdapter>()
            .filter { it.supportsTrailers() }
        if (stremioAddons.isEmpty()) return emptyList()

        val externalIds = runCatching {
            cinemetaCatalogClient.resolveExternalIds(
                title = title,
                year = year,
                mediaType = mediaType,
                rawMediaUrl = rawUrl,
                originDataUrl = rawUrl,
                tmdbApiKey = findConfiguredTmdbKey(runtimeLoader.activeProviders.first())
            )
        }.getOrDefault(ResolvedExternalIds())

        val stremioType = if (mediaType == MediaType.MOVIE) "movie" else "series"
        val ids = buildList {
            externalIds.imdbId?.takeIf { it.isNotBlank() }?.let { add(it) }
            externalIds.tmdbId?.takeIf { it.isNotBlank() }?.let { add("tmdb:$it") }
            extractPrefixedId(rawUrl)?.let { add(it) }
        }.distinct()
        if (ids.isEmpty()) return emptyList()

        return supervisorScope {
            stremioAddons.take(4).map { addon ->
                async {
                    val chosenId = ids.firstOrNull { addon.acceptsId(it, "meta") || addon.acceptsId(it, "stream") }
                        ?: return@async emptyList()
                    withTimeoutOrNull(5_000L) {
                        addon.fetchTrailersForId(stremioType, chosenId, 5_000L)
                    }.orEmpty()
                }
            }.awaitAll().flatten().distinctBy { it.url }
        }
    }

    private suspend fun fetchExtraStremioSubtitlesFromDataUrl(
        dataUrl: String,
        excludeProviderId: String
    ): List<SubtitleTrack> {
        val subAddons = runtimeLoader.activeProviders.first()
            .filterIsInstance<StremioAdapter>()
            .filter { it.providerId != excludeProviderId && it.supportsSubtitles() }
        if (subAddons.isEmpty()) return emptyList()

        val imdbMatch = Regex("""(tt\d{6,9}(?::\d+:\d+)?)""", RegexOption.IGNORE_CASE).find(dataUrl)?.groupValues?.get(1)
        val tmdbMatch = Regex("""tmdb:(?:(?:movie|tv|series):)?(\d{1,9}(?::\d+:\d+)?)""", RegexOption.IGNORE_CASE)
            .find(dataUrl)?.groupValues?.get(1)?.let { "tmdb:$it" }
        val candidateIds = listOfNotNull(imdbMatch, tmdbMatch).distinct()
        if (candidateIds.isEmpty()) return emptyList()

        val type = if (candidateIds.first().count { it == ':' } >= 2 || dataUrl.contains("series", ignoreCase = true)) {
            "series"
        } else {
            "movie"
        }

        return supervisorScope {
            subAddons.take(4).map { addon ->
                async {
                    val chosen = candidateIds.firstOrNull { addon.acceptsId(it, "subtitles") }
                        ?: return@async emptyList()
                    withTimeoutOrNull(8_000L) {
                        addon.fetchSubtitlesForId(type, chosen, 8_000L)
                    }.orEmpty()
                }
            }.awaitAll().flatten().distinctBy { it.url }
        }
    }

    private fun buildStremioCandidateIds(
        target: ServerSearchTarget,
        externalIds: ResolvedExternalIds,
        isMovie: Boolean
    ): List<String> {
        val suffix = if (!isMovie && target.season != null && target.episode != null) {
            ":${target.season}:${target.episode}"
        } else {
            ""
        }
        return buildList {
            externalIds.imdbId?.takeIf { it.isNotBlank() }?.let { add("$it$suffix") }
            externalIds.tmdbId?.takeIf { it.isNotBlank() }?.let { add("tmdb:$it$suffix") }
            extractPrefixedId(target.originDataUrl)?.let { raw ->
                add(if (raw.contains(":") && raw.count { it == ':' } >= 2) raw else "$raw$suffix")
            }
            extractPrefixedId(target.rawMediaUrl)?.let { raw ->
                add(if (raw.contains(":") && raw.count { it == ':' } >= 2) raw else "$raw$suffix")
            }
        }.distinct()
    }

    private fun extractPrefixedId(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val token = raw.substringAfter("::", raw).trim()
        return when {
            token.startsWith("kitsu:", ignoreCase = true) ||
                token.startsWith("mal:", ignoreCase = true) ||
                token.startsWith("anilist:", ignoreCase = true) -> token
            else -> null
        }
    }

    private fun buildNuvioDataToken(
        id: String,
        target: ServerSearchTarget,
        forceMovie: Boolean = false
    ): String {
        val mediaKind = if (forceMovie || target.mediaType == MediaType.MOVIE) "movie" else "tv"
        return if (mediaKind == "tv" && target.season != null && target.episode != null) {
            "tmdb:$id:$mediaKind:${target.season}:${target.episode}"
        } else {
            "tmdb:$id:$mediaKind"
        }
    }

    private fun pickBestSummaryMatch(
        results: List<MediaSummary>,
        title: String,
        year: Int?,
        mediaType: MediaType
    ): MediaSummary? {
        if (results.isEmpty()) return null
        val normTarget = normalizeTitle(title)
        if (normTarget.length < 2) return null
        val targetTokens = tokenizeTitle(title)
        val targetSeasonNum = extractTrailingSeasonOrPart(title)
        var best: MediaSummary? = null
        var bestScore = 0
        for (item in results) {
            val normItem = normalizeTitle(item.title)
            if (normItem.isBlank()) continue
            if (year != null && item.year != null && abs(year - item.year!!) > 2) continue
            val itemSeasonNum = extractTrailingSeasonOrPart(item.title)
            if (targetSeasonNum != null && itemSeasonNum != null && targetSeasonNum != itemSeasonNum) continue
            val itemTokens = tokenizeTitle(item.title)
            var score = 0
            if (normItem == normTarget) {
                score += 120
            } else if (targetTokens.isNotEmpty() && itemTokens.isNotEmpty()) {
                val intersection = targetTokens.intersect(itemTokens).size
                val union = targetTokens.union(itemTokens).size
                val jaccard = intersection.toDouble() / union.coerceAtLeast(1)
                val targetCoverage = intersection.toDouble() / targetTokens.size
                val itemCoverage = intersection.toDouble() / itemTokens.size
                when {
                    targetCoverage >= 0.99 && itemCoverage >= 0.60 -> score += 95
                    targetCoverage >= 0.99 && normTarget.length >= 4 -> score += 80
                    jaccard >= 0.65 -> score += (82 * jaccard).toInt()
                    (targetTokens.size >= 2 || normTarget.length >= 6) &&
                        targetCoverage >= 0.85 && itemCoverage >= 0.45 -> score += 62
                    normItem.length >= 4 && normTarget.length >= 4 &&
                        (normItem.contains(normTarget) || normTarget.contains(normItem)) &&
                        minOf(normItem.length, normTarget.length).toDouble() /
                        maxOf(normItem.length, normTarget.length).coerceAtLeast(1) >= 0.55 -> score += 68
                    else -> continue
                }
            } else if (normItem.length >= 4 && normTarget.length >= 4 &&
                (normItem.contains(normTarget) || normTarget.contains(normItem))
            ) {
                score += 65
            } else {
                continue
            }
            if (item.type == mediaType) score += 20
            if (year != null && item.year != null) {
                val diff = abs(year - item.year!!)
                if (diff == 0) score += 40 else if (diff == 1) score += 15
            }
            if (score >= 60 && score > bestScore) {
                bestScore = score
                best = item
            }
        }
        return best
    }

    private fun tokenizeTitle(raw: String): Set<String> {
        val stopWords = setOf(
            "the", "a", "an", "of", "and", "in", "on", "to", "for", "with",
            "sub", "subbed", "dub", "dubbed", "eng", "english", "hindi", "dual", "multi", "audio",
            "hd", "uhd", "fhd", "sd", "hq", "4k", "2160p", "1440p", "1080p", "720p", "540p", "480p", "360p",
            "hdr", "hdr10", "sdr", "dv", "dolby", "vision", "atmos",
            "webrip", "webdl", "web", "dl", "bluray", "bdrip", "brrip", "dvdrip", "hdrip", "cam", "camrip",
            "hdcam", "hdts", "telesync", "telecine", "tc", "ts", "predvd", "dvdscr",
            "hevc", "h264", "h265", "x264", "x265", "av1", "10bit", "8bit",
            "aac", "eac3", "ac3", "ddp", "ddp5", "dd5", "esub", "esubs", "msub", "msubs",
            "tamil", "telugu", "malayalam", "kannada", "bengali", "bangla", "punjabi", "korean", "japanese", "chinese",
            "spanish", "french", "german", "italian", "uncensored", "uncut", "unrated", "extended",
            "remastered", "imax", "proper", "repack", "org", "nf", "amzn", "dsnp", "hmax", "full",
            "movie", "series", "complete", "season", "seasons", "all", "episodes", "ova", "ona", "tv"
        )
        return raw
            .lowercase(Locale.US)
            .replace(Regex("""\(\d{4}\)"""), " ")
            .replace(Regex("""\[[^\]]*]"""), " ")
            .replace(Regex("""\b(?:19|20)\d{2}\b$"""), " ")
            .replace(Regex("""[^a-z0-9]+"""), " ")
            .trim()
            .split(" ")
            .filter { it.length >= 2 && it !in stopWords }
            .toSet()
    }

    private fun extractTrailingSeasonOrPart(raw: String): Int? {
        val m = Regex("""\b(?:season|s|part|cour)\s*0?(\d{1,2})\b""", RegexOption.IGNORE_CASE).find(raw)
        return m?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    private fun cleanSearchQueryTitle(raw: String): String {
        val beforePipe = raw.substringBefore('|')
        val cleaned = beforePipe
            .replace(Regex("""\(\s*(?:19|20)\d{2}\s*\)"""), " ")
            .replace(Regex("""\[[^\]]*]"""), " ")
            .replace(
                Regex(
                    """(?i)\b(hindi|english|bengali|bangla|tamil|telugu|malayalam|kannada|punjabi|korean|japanese|chinese|spanish|french|german|italian|dual\s*audio|multi\s*audio|subbed|dubbed|sub|dub|esubs?|msubs?|hdts|hdcam|camrip|cam|telesync|telecine|ts|tc|predvd|dvdscr|dvdrip|web[\s._-]?dl|web[\s._-]?rip|blu[\s._-]?ray|bdrip|brrip|hdrip|4k|uhd|fhd|hd|sd|2160p|1440p|1080p|720p|540p|480p|360p|hdr10\+?|sdr|dv|dolby\s*vision|atmos|hevc|x264|x265|h\.?264|h\.?265|av1|10bit|8bit|aac|eac3|ac3|ddp\s*\d?(?:\.\d)?|dd\s*\d?(?:\.\d)?|full\s*movie|uncut|unrated|extended|remastered|imax|proper|repack|org|nf|amzn|dsnp|hmax|hq)\b"""
                ),
                " "
            )
            .replace(Regex("""\b(?:19|20)\d{2}\s*$"""), " ")
            .replace(Regex("""[\s\-–—:|/\\]+$"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return cleaned.ifBlank {
            raw.replace(Regex("""\(\d{4}\)"""), " ").replace(Regex("""\s+"""), " ").trim()
        }
    }

    private fun extractYearFromTitle(raw: String): Int? =
        Regex("""\((\d{4})\)|\b((?:19|20)\d{2})\b""").find(raw)?.let { m ->
            (m.groupValues[1].ifBlank { m.groupValues[2] }).toIntOrNull()
        }

    private fun normalizeTitle(raw: String): String = raw
        .lowercase(Locale.US)
        .replace(Regex("""\(\d{4}\)"""), "")
        .replace(Regex("""\[[^\]]*]"""), "")
        .replace(
            Regex("""\b(hindi|english|bengali|bangla|tamil|telugu|malayalam|kannada|punjabi|korean|japanese|chinese|dual\s*audio|multi\s*audio|subbed|dubbed|sub|dub|esubs?|msubs?|4k|uhd|fhd|hd|sd|hq|2160p|1440p|1080p|720p|540p|480p|360p|hdr10\+?|sdr|hevc|x264|x265|h\.?264|h\.?265|av1|10bit|8bit|aac|eac3|ac3|ddp\d?|web[\s._-]?dl|web[\s._-]?rip|blu[\s._-]?ray|bdrip|brrip|dvdrip|hdrip|hdts|hdcam|camrip|cam|telesync|telecine|predvd|dvdscr|uncut|unrated|extended|remastered|imax|proper|repack)\b"""),
            ""
        )
        .replace(Regex("""\b(?:19|20)\d{2}\b$"""), "")
        .replace(Regex("[^a-z0-9]"), "")

    private fun findConfiguredTmdbKey(providers: List<SourceProvider>): String? {
        for (p in providers) {
            if (p.repoType == RepoType.NUVIO) {
                val values = providerSettingsStore.getValues(p.pluginId)
                val key = values["tmdbApiKey"] ?: values["tmdb_api_key"] ?: values["TMDB_API_KEY"]
                if (!key.isNullOrBlank()) return key.trim()
            }
        }
        return MetaAddonConfig.TMDB_API_KEYS.firstOrNull()
    }

    override suspend fun testPlugin(plugin: PluginMetadata): PluginTestResult = withContext(ioDispatcher) {
        val startedAt = System.currentTimeMillis()
        val stages = mutableListOf<PluginTestStage>()
        val isAlreadyInstalled = (plugin.installState == PluginInstallState.INSTALLED ||
            plugin.installState == PluginInstallState.UPDATE_AVAILABLE) &&
            installer.isInstalledOnDisk(plugin)

        var tempPlugin: PluginMetadata? = null
        var tempFile: java.io.File? = null
        try {
            // 1. Resolve or transiently load the provider (works for both installed & uninstalled!)
            var providers: List<SourceProvider> = emptyList()
            var echoMusicProviderId: String? = null

            if (isAlreadyInstalled) {
                providers = runtimeLoader.activeProviders.first().filter { it.pluginId == plugin.id }
                echoMusicProviderId = echoMusicBridge.installedMusicProviders.value
                    .firstOrNull { it.pluginId == plugin.id }?.id
                if (providers.isEmpty() && echoMusicProviderId == null) {
                    val loaded = runtimeLoader.loadPlugin(plugin).getOrNull().orEmpty()
                    providers = loaded
                    echoMusicProviderId = echoMusicBridge.installedMusicProviders.value
                        .firstOrNull { it.pluginId == plugin.id }?.id
                }
            } else {
                val probeId = "__test__:${plugin.id}"
                val probePlugin = if (plugin.repoType == RepoType.STREMIO) {
                    plugin.copy(id = probeId, installState = PluginInstallState.INSTALLED)
                } else {
                    val downloaded = withTimeoutOrNull(25_000L) {
                        installer.downloadAndVerify(
                            plugin.copy(
                                id = probeId,
                                repoId = "__test_cache__"
                            )
                        )
                    } ?: error("Download timed out while preparing test sandbox")
                    tempFile = downloaded
                    plugin.copy(
                        id = probeId,
                        localFilePath = downloaded.absolutePath,
                        installState = PluginInstallState.INSTALLED
                    )
                }
                tempPlugin = probePlugin
                val loaded = withTimeoutOrNull(20_000L) {
                    runtimeLoader.loadPlugin(probePlugin).getOrThrow()
                } ?: error("Provider failed to initialize within 20s")
                providers = loaded
                echoMusicProviderId = echoMusicBridge.installedMusicProviders.value
                    .firstOrNull { it.pluginId == probeId }?.id
            }

            // 2A. Echo Music provider diagnostic flow (Home -> Search -> Stream)
            if (echoMusicProviderId != null && providers.isEmpty()) {
                val homeRes = withTimeoutOrNull(18_000L) { echoMusicBridge.fetchHome(echoMusicProviderId) }
                val homeShelves = homeRes?.getOrNull().orEmpty()
                val homeItems = homeShelves.flatMap { it.items }
                val homeErr = homeRes?.exceptionOrNull()?.message
                stages.add(
                    PluginTestStage(
                        label = "Home",
                        passed = homeItems.isNotEmpty(),
                        detail = if (homeItems.isNotEmpty()) "${homeItems.size} items" else (homeErr ?: "Empty")
                    )
                )

                val searchRes = withTimeoutOrNull(16_000L) { echoMusicBridge.search(echoMusicProviderId, "weeknd") }
                val searchItems = searchRes?.getOrNull().orEmpty().flatMap { it.items }
                stages.add(
                    PluginTestStage(
                        label = "Search",
                        passed = searchItems.isNotEmpty(),
                        detail = if (searchItems.isNotEmpty()) "${searchItems.size} hits" else (searchRes?.exceptionOrNull()?.message ?: "Empty")
                    )
                )

                val candidateTrack = (homeItems + searchItems).firstOrNull { it.kind == EchoMusicItemKind.TRACK }
                    ?: run {
                        val coll = (homeItems + searchItems).firstOrNull {
                            it.kind == EchoMusicItemKind.ALBUM || it.kind == EchoMusicItemKind.PLAYLIST
                        }
                        if (coll != null) {
                            withTimeoutOrNull(12_000L) {
                                echoMusicBridge.loadCollection(echoMusicProviderId, coll.id, coll.kind).getOrNull()
                            }?.tracks?.firstOrNull()
                        } else null
                    }

                var streamOk = false
                if (candidateTrack != null) {
                    val streamRes = withTimeoutOrNull(15_000L) {
                        echoMusicBridge.resolveStream(echoMusicProviderId, candidateTrack.id)
                    }
                    val stream = streamRes?.getOrNull()
                    streamOk = stream != null && stream.url.isNotBlank()
                    stages.add(
                        PluginTestStage(
                            label = "Playback",
                            passed = streamOk,
                            detail = if (streamOk) "${stream!!.codec} OK" else (streamRes?.exceptionOrNull()?.message ?: "No audio URL")
                        )
                    )
                } else {
                    stages.add(PluginTestStage("Playback", false, "No test track found"))
                }

                val elapsed = System.currentTimeMillis() - startedAt
                val passed = homeItems.isNotEmpty() || searchItems.isNotEmpty() || streamOk
                val summary = stages.joinToString(" • ") { s ->
                    "${s.label}: ${if (s.passed) "✓ ${s.detail}" else "✗ ${s.detail}"}"
                } + " • ${elapsed}ms"
                return@withContext PluginTestResult(
                    pluginId = plugin.id,
                    passed = passed,
                    latencyMs = elapsed,
                    summary = summary,
                    stages = stages,
                    error = if (!passed) (homeErr ?: "Provider returned no playable items") else null
                )
            }

            // 2B. Video / Anime / Movie / Seanime / CloudStream / Nuvio / Stremio / Vega diagnostic flow
            val provider = providers.firstOrNull()
                ?: error("Provider loaded with 0 active sources")

            // Stage 1: Home / Catalog
            val catalogRes = withTimeoutOrNull(20_000L) { provider.getCatalog(1) }
            val catalogItems = catalogRes?.getOrNull().orEmpty().flatMap { it.items }
            val homePassed = catalogItems.isNotEmpty()
            stages.add(
                PluginTestStage(
                    label = "Home",
                    passed = homePassed,
                    detail = if (homePassed) "${catalogItems.size} items" else (catalogRes?.exceptionOrNull()?.message ?: "No catalog")
                )
            )

            // Fallback Search if Home is empty
            var testItem = catalogItems.firstOrNull()
            if (testItem == null) {
                for (q in listOf("one piece", "avengers", "naruto")) {
                    val sr = withTimeoutOrNull(14_000L) { provider.search(q, 1) }?.getOrNull().orEmpty()
                    if (sr.isNotEmpty()) {
                        testItem = sr.first()
                        stages.add(PluginTestStage("Search", true, "${sr.size} hits"))
                        break
                    }
                }
            }

            // Stage 2: Load Details / Episodes
            var details: MediaDetails? = null
            if (testItem != null) {
                val loadRes = withTimeoutOrNull(20_000L) { provider.load(testItem.url) }
                details = loadRes?.getOrNull()
                val epCount = details?.episodes?.size ?: 0
                val hasPlayable = !details?.playDataUrl.isNullOrBlank() || epCount > 0
                stages.add(
                    PluginTestStage(
                        label = "Details",
                        passed = details != null && hasPlayable,
                        detail = when {
                            details == null -> loadRes?.exceptionOrNull()?.message ?: "Load failed"
                            epCount > 0 -> "$epCount eps"
                            !details.playDataUrl.isNullOrBlank() -> "Movie OK"
                            else -> "0 episodes"
                        }
                    )
                )
            } else {
                stages.add(PluginTestStage("Details", false, "No item to load"))
            }

            // Stage 3: Servers / Playback Links
            val linkTarget = details?.playDataUrl ?: details?.episodes?.firstOrNull()?.dataUrl
            var streamCount = 0
            if (!linkTarget.isNullOrBlank()) {
                val linkRes = withTimeoutOrNull(22_000L) { provider.getLinks(linkTarget) }
                val resolved = linkRes?.getOrNull()
                streamCount = resolved?.streams?.size ?: 0
                stages.add(
                    PluginTestStage(
                        label = "Servers",
                        passed = streamCount > 0,
                        detail = if (streamCount > 0) "$streamCount stream(s)" else (linkRes?.exceptionOrNull()?.message ?: "0 servers")
                    )
                )
            } else {
                stages.add(PluginTestStage("Servers", false, "No episode/data URL"))
            }

            val elapsed = System.currentTimeMillis() - startedAt
            val passed = streamCount > 0 || (homePassed && details != null)
            val summary = stages.joinToString(" • ") { s ->
                "${s.label}: ${if (s.passed) "✓ ${s.detail}" else "✗ ${s.detail}"}"
            } + " • ${elapsed}ms"

            PluginTestResult(
                pluginId = plugin.id,
                passed = passed,
                latencyMs = elapsed,
                summary = summary,
                stages = stages,
                error = if (!passed) stages.firstOrNull { !it.passed }?.detail else null
            )
        } catch (t: Throwable) {
            val elapsed = System.currentTimeMillis() - startedAt
            val msg = t.message?.take(120) ?: t.javaClass.simpleName
            PluginTestResult(
                pluginId = plugin.id,
                passed = false,
                latencyMs = elapsed,
                summary = "Failed: $msg • ${elapsed}ms",
                stages = stages + PluginTestStage("Init", false, msg),
                error = msg
            )
        } finally {
            tempPlugin?.let { tp ->
                runCatching { runtimeLoader.unloadPlugin(tp.id) }
            }
            tempFile?.let { tf ->
                runCatching {
                    tf.setWritable(true)
                    tf.delete()
                }
            }
        }
    }

    private suspend fun findProviderWithFallback(providerId: String): com.kestrel.domain.provider.SourceProvider? {
        runtimeLoader.getProvider(providerId)?.let { return it }
        syncEnabledPlugins(force = true)
        runtimeLoader.getProvider(providerId)?.let { return it }

        val active = runtimeLoader.activeProviders.first()
        active.firstOrNull { it.providerId.equals(providerId, ignoreCase = true) }?.let { return it }

        val pluginKey = providerId.substringBefore(':')
        val suffixKey = providerId.substringAfter(':', "")
        return active.firstOrNull { cand ->
            cand.pluginId.equals(pluginKey, ignoreCase = true) ||
                cand.providerId.equals(pluginKey, ignoreCase = true) ||
                (suffixKey.isNotBlank() && cand.providerId.endsWith(":$suffixKey", ignoreCase = true)) ||
                cand.name.equals(providerId, ignoreCase = true)
        }
    }

    companion object {
        private const val MAX_CONCURRENT_PROVIDERS = 10
        private const val MAX_CONCURRENT_CATALOG_PROVIDERS = 6
        private const val MAX_CONCURRENT_SERVER_SEARCH = 24
        private const val MAX_CONCURRENT_JS_SERVER_SEARCH = 6
        private const val MAX_CONCURRENT_PLUGIN_LOADS = 6
        private const val MULTI_PROVIDER_EMIT_INTERVAL_MS = 180L
        private const val EXTERNAL_ID_RESOLUTION_TIMEOUT_MS = 12_000L
        private const val PROVIDER_CATALOG_TIMEOUT_MS = 38_000L
        private const val SINGLE_PROVIDER_CATALOG_TIMEOUT_MS = 48_000L
        private const val MAX_DETAILS_CACHE = 64
        private const val MAX_LINKS_CACHE = 48
        private const val DETAILS_CACHE_TTL_MS = 10L * 60L * 1000L
        private const val LINKS_CACHE_TTL_MS = 0L // Real-time fresh servers only (no stale cache)
    }
}
