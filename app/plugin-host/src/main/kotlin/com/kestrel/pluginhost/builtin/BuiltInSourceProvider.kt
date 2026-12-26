// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.builtin

import android.net.Uri
import com.kestrel.domain.model.BuiltInCatalogBridge
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.ResolvedLinks
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.SubtitleTrack
import com.kestrel.domain.provider.SourceProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * First-class "Built-in" provider combining:
 * - Keyless Metadata: TMDB web scraper / Cinemeta (Movies & Series) + AniList GraphQL (Anime & Movies)
 * - Live Playback Servers: 4KHDHub (4K/1080p/720p Multi-Lang), AniKoto (Sub/Dub Anime), AnimeSalt (Hindi Dub Anime)
 * - Dynamic Catalogs: Renders all enabled default (38+ genres) & user-created custom catalogs (e.g. "Korean movies").
 *
 * Selected by default in the Home provider switcher bar; users can switch to or deselect it for any plugin provider.
 */
@Singleton
class BuiltInSourceProvider @Inject constructor(
    private val metadataClient: BuiltInMetadataClient,
    private val playbackScrapers: BuiltInPlaybackScrapers
) : SourceProvider {

    override val providerId: String = BuiltInMetadataClient.PROVIDER_ID
    override val pluginId: String = BuiltInMetadataClient.PROVIDER_ID
    override val name: String = BuiltInMetadataClient.PROVIDER_NAME
    override val language: String = "Multi"
    override val repoType: RepoType = RepoType.STREMIO
    override val supportedTypes: Set<MediaType> = setOf(
        MediaType.MOVIE,
        MediaType.TV_SERIES,
        MediaType.ANIME,
        MediaType.OVA,
        MediaType.CARTOON
    )
    override val hasCatalog: Boolean = true

    override suspend fun getCatalog(page: Int): Result<List<CatalogRow>> = runCatching {
        val enabledRows = BuiltInCatalogBridge.homeRows
            .filter { it.enabled }
            .filterNot { it.id.equals("continue_watching", true) || it.id.equals("your_next_watch", true) }

        // Fetch up to 6 rows in parallel at a time to keep startup crisp and avoid rate limiting.
        val semaphore = Semaphore(6)
        coroutineScope {
            val fetched = enabledRows.map { cfg ->
                async {
                    semaphore.withPermit {
                        runCatching { metadataClient.fetchRow(cfg, page) }.getOrNull()
                    }
                }
            }.awaitAll()
            fetched.filterNotNull().filter { it.items.isNotEmpty() }
        }
    }

    override suspend fun search(query: String, page: Int): Result<List<MediaSummary>> = runCatching {
        metadataClient.searchAll(query = query, page = page)
    }

    override suspend fun load(url: String): Result<MediaDetails> =
        metadataClient.loadDetails(url)

    override suspend fun getLinks(data: String): Result<ResolvedLinks> =
        getLinks(data = data, timeoutMs = 15_000L)

    override suspend fun getLinks(data: String, timeoutMs: Long): Result<ResolvedLinks> =
        getLinksStreaming(data = data, timeoutMs = timeoutMs, onStream = {}, onSubtitle = {})

    override suspend fun getLinksStreaming(
        data: String,
        timeoutMs: Long,
        onStream: (StreamSource) -> Unit,
        onSubtitle: (SubtitleTrack) -> Unit
    ): Result<ResolvedLinks> = runCatching {
        val uri = Uri.parse(data)
        if (!uri.isHierarchical) {
            return@runCatching ResolvedLinks(emptyList(), emptyList())
        }
        val kind = uri.getQueryParameter("kind").orEmpty().lowercase()
        val title = uri.getQueryParameter("title").orEmpty().trim()
        val year = uri.getQueryParameter("year")?.toIntOrNull()
        val season = (uri.getQueryParameter("season")?.toIntOrNull() ?: 1).coerceAtLeast(1)
        val episode = (uri.getQueryParameter("ep")?.toIntOrNull() ?: 1).coerceAtLeast(1)
        val isAnime = kind == "anime" || !uri.getQueryParameter("anilist").isNullOrBlank()

        if (title.isBlank()) {
            return@runCatching ResolvedLinks(emptyList(), emptyList())
        }

        val partial = java.util.concurrent.CopyOnWriteArrayList<StreamSource>()
        val forward: (StreamSource) -> Unit = { s ->
            if (partial.none { it.url == s.url }) {
                partial.add(s)
                onStream(s)
            }
        }

        val finished = withTimeoutOrNull(timeoutMs.coerceIn(3_000L, 60_000L)) {
            playbackScrapers.resolveAllStreaming(
                title = title,
                year = year,
                isAnime = isAnime,
                season = season,
                episode = episode,
                onStream = forward
            )
        }

        val finalStreams = (finished ?: partial.toList())
            .distinctBy { it.url }
            .sortedByDescending { it.qualityScore }

        ResolvedLinks(streams = finalStreams, subtitles = emptyList())
    }
}
