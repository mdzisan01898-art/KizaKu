// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.cloudstream

import com.kestrel.core.network.VideoInterceptorRegistry
import com.kestrel.core.perf.BackgroundThreadPriority
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.ResolvedLinks
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.SubtitleTrack
import com.kestrel.domain.provider.SourceProvider
import com.kestrel.pluginhost.PluginSandbox
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.extractorApis
import okhttp3.Interceptor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.net.UnknownHostException
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLHandshakeException

/**
 * Adapts a single CloudStream [MainAPI] instance to Kizaku's [SourceProvider],
 * isolating every call inside [PluginSandbox].
 *
 * Streams every [com.lagradost.cloudstream3.ExtractorLink] and
 * [com.lagradost.cloudstream3.SubtitleFile] immediately inside loadLinks() callbacks
 * so fast extractors (NeoCDN, SRuby, etc.) appear in ~100-300ms instead of waiting
 * 8+ seconds for slow or dead extractors to time out.
 */
class CloudStreamAdapter(
    override val pluginId: String,
    override val providerId: String,
    private val api: MainAPI,
    private val sandbox: PluginSandbox
) : SourceProvider {

    override val name: String
        get() = api.name

    override val language: String
        get() = api.lang

    override val repoType: RepoType = RepoType.CLOUDSTREAM

    override val supportedTypes: Set<MediaType>
        get() = api.supportedTypes.map { CloudStreamMappers.mapTvType(it) }.toSet()

    override val hasCatalog: Boolean
        get() = api.hasMainPage

    override suspend fun getCatalog(page: Int): Result<List<CatalogRow>> =
        sandbox.execute(
            pluginId = pluginId,
            timeoutMs = maxOf(api.getMainPageTimeoutMs ?: 0L, 42_000L),
            maxRetries = 0
        ) {
            if (!api.hasMainPage) return@execute emptyList()
            val allSections = api.mainPage
                .filter { it.name.isNotBlank() || it.data.isNotBlank() }
                .ifEmpty { listOf(MainPageData("", "", false)) }

            val safePage = page.coerceAtLeast(1)
            val batchSections: List<MainPageData>
            val sectionPage: Int
            if (allSections.size > MAX_SECTIONS_PER_HOME_BATCH) {
                val startIndex = (safePage - 1) * MAX_SECTIONS_PER_HOME_BATCH
                if (startIndex >= allSections.size) {
                    batchSections = allSections.take(MAX_SECTIONS_PER_HOME_BATCH)
                    sectionPage = ((startIndex - allSections.size) / MAX_SECTIONS_PER_HOME_BATCH) + 2
                } else {
                    batchSections = allSections.drop(startIndex).take(MAX_SECTIONS_PER_HOME_BATCH)
                    sectionPage = 1
                }
            } else {
                batchSections = allSections
                sectionPage = safePage
            }

            val sectionErrors = Collections.synchronizedList(mutableListOf<Throwable>())
            val completedByIndex = ConcurrentHashMap<Int, List<CatalogRow>>()
            val sectionSemaphore = Semaphore(8)

            withTimeoutOrNull(CATALOG_SOFT_BUDGET_MS) {
                coroutineScope {
                    batchSections.mapIndexed { index, section ->
                        async {
                            sectionSemaphore.withPermit {
                                val req = MainPageRequest(
                                    name = section.name,
                                    data = section.data,
                                    horizontalImages = section.horizontalImages
                                )
                                var firstError: Throwable? = null
                                var response = withTimeoutOrNull(18_000L) {
                                    try {
                                        api.getMainPage(sectionPage, req)
                                    } catch (ce: CancellationException) {
                                        throw ce
                                    } catch (t: Throwable) {
                                        firstError = t
                                        sectionErrors.add(t)
                                        null
                                    }
                                }
                                if (response == null && firstError == null) {
                                    sectionErrors.add(IllegalStateException("Section '${section.name.ifBlank { name }}' timed out"))
                                }
                                val isFatal = firstError is UnknownHostException ||
                                    firstError is SSLHandshakeException ||
                                    firstError?.message?.let { msg ->
                                        "HTTP 403" in msg || "HTTP 404" in msg || "Unable to resolve host" in msg
                                    } == true
                                if (response == null && !isFatal) {
                                    delay(200L)
                                    response = withTimeoutOrNull(10_000L) {
                                        try {
                                            api.getMainPage(sectionPage, req)
                                        } catch (ce: CancellationException) {
                                            throw ce
                                        } catch (t: Throwable) {
                                            sectionErrors.add(t)
                                            null
                                        }
                                    }
                                }
                                val mappedRows = response?.items.orEmpty().map { list ->
                                    val row = CloudStreamMappers.mapHomePageList(
                                        list = list,
                                        providerId = providerId,
                                        providerName = name,
                                        hasNext = response?.hasNext == true || allSections.size > MAX_SECTIONS_PER_HOME_BATCH,
                                        baseUrl = api.mainUrl
                                    )
                                    if (row.items.size > MAX_ITEMS_PER_CATALOG_ROW) {
                                        row.copy(items = row.items.take(MAX_ITEMS_PER_CATALOG_ROW))
                                    } else row
                                }.filter { it.items.isNotEmpty() }
                                if (mappedRows.isNotEmpty()) {
                                    completedByIndex[index] = mappedRows
                                }
                            }
                        }
                    }.awaitAll()
                }
            }

            val rows = batchSections.indices.flatMap { completedByIndex[it].orEmpty() }
                .take(MAX_ROWS_PER_PROVIDER_CALL)
            if (rows.isEmpty() && sectionErrors.isNotEmpty()) {
                throw sectionErrors.first()
            }
            rows
        }

    companion object {
        private const val MAX_SECTIONS_PER_HOME_BATCH = 36
        private const val MAX_ITEMS_PER_CATALOG_ROW = 100
        private const val MAX_ROWS_PER_PROVIDER_CALL = 72
        private const val CATALOG_SOFT_BUDGET_MS = 40_000L

        private fun resolveVideoInterceptor(api: MainAPI, link: ExtractorLink): Interceptor? {
            // Check MainAPI.getVideoInterceptor(extractorLink) first (e.g. Gotaku's GotakuInterceptor
            // decrypting encrypted HLS manifests and AES segments), then matching ExtractorApi.
            val fromMainApi = runCatching {
                val method = api.javaClass.getMethod("getVideoInterceptor", ExtractorLink::class.java)
                method.invoke(api, link) as? Interceptor
            }.getOrNull()
            if (fromMainApi != null) return fromMainApi

            val match = runCatching {
                extractorApis.firstOrNull { ext ->
                    ext.name.equals(link.source, ignoreCase = true) ||
                        ext.name.equals(link.name, ignoreCase = true)
                }
            }.getOrNull() ?: return null

            return runCatching {
                val method = match.javaClass.getMethod("getVideoInterceptor", ExtractorLink::class.java)
                method.invoke(match, link) as? Interceptor
            }.getOrNull()
        }
    }

    override suspend fun search(query: String, page: Int): Result<List<MediaSummary>> =
        sandbox.execute(pluginId = pluginId, timeoutMs = 20_000L) {
            BackgroundThreadPriority.runWithElevatedPriority {
                val paged = try {
                    api.search(query, page)?.items
                } catch (_: NotImplementedError) {
                    if (page == 1) api.search(query) else emptyList()
                }
                paged.orEmpty().map {
                    CloudStreamMappers.mapSearchResponse(it, providerId, name, api.mainUrl)
                }
            }
        }

    override suspend fun load(url: String): Result<MediaDetails> =
        sandbox.execute(pluginId = pluginId, timeoutMs = 22_000L) {
            BackgroundThreadPriority.runWithElevatedPriority {
                val loaded = api.load(url) ?: error("$name returned no details for $url")
                CloudStreamMappers.mapLoadResponse(loaded, providerId, name, api.mainUrl)
            }
        }

    override suspend fun getLinks(data: String): Result<ResolvedLinks> =
        getLinks(data = data, timeoutMs = 25_000L)

    override suspend fun getLinks(data: String, timeoutMs: Long): Result<ResolvedLinks> =
        getLinksStreaming(
            data = data,
            timeoutMs = timeoutMs,
            onStream = {},
            onSubtitle = {}
        )

    override suspend fun getLinksStreaming(
        data: String,
        timeoutMs: Long,
        onStream: (StreamSource) -> Unit,
        onSubtitle: (SubtitleTrack) -> Unit
    ): Result<ResolvedLinks> {
        val collectedStreams = Collections.synchronizedList(mutableListOf<StreamSource>())
        val collectedSubtitles = Collections.synchronizedList(mutableListOf<SubtitleTrack>())
        val seenStreamKeys = ConcurrentHashMap.newKeySet<String>()
        val seenSubKeys = ConcurrentHashMap.newKeySet<String>()

        val result = sandbox.execute(
            pluginId = pluginId,
            timeoutMs = timeoutMs.coerceIn(4_000L, 45_000L),
            maxRetries = 0
        ) {
            BackgroundThreadPriority.runWithElevatedPriority {
                api.loadLinks(
                    data = data,
                    isCasting = false,
                    subtitleCallback = { sub ->
                        val mapped = CloudStreamMappers.mapSubtitleFile(sub)
                        if (mapped.url.isNotBlank() && seenSubKeys.add("${mapped.url}|${mapped.language}")) {
                            collectedSubtitles.add(mapped)
                            onSubtitle(mapped)
                        }
                    },
                    callback = { link ->
                        val mapped = CloudStreamMappers.mapExtractorLink(link, providerId, name)
                        if (mapped.url.isNotBlank() && seenStreamKeys.add("${mapped.url}|${mapped.extractorName}")) {
                            resolveVideoInterceptor(api, link)?.let { interceptor ->
                                VideoInterceptorRegistry.register(mapped.id, mapped.url, interceptor)
                            }
                            collectedStreams.add(mapped)
                            onStream(mapped)
                        }
                    }
                )
            }
            ResolvedLinks(
                streams = collectedStreams.sortedByDescending { it.qualityScore },
                subtitles = collectedSubtitles.toList()
            )
        }

        // Preserve any real-time streams already emitted before a late timeout or partial extractor error.
        return if (result.isFailure && collectedStreams.isNotEmpty()) {
            Result.success(
                ResolvedLinks(
                    streams = collectedStreams.sortedByDescending { it.qualityScore },
                    subtitles = collectedSubtitles.toList()
                )
            )
        } else {
            result
        }
    }
}
