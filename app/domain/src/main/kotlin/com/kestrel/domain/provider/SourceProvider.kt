// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.provider

import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.ResolvedLinks
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.SubtitleTrack

/**
 * Unified content provider contract implemented inside :plugin-host by
 * CloudStreamAdapter, NuvioAdapter, StremioAdapter, and UniversalScraperSourceProvider.
 * Feature modules depend strictly on this interface and domain models.
 */
interface SourceProvider {
    val providerId: String
    val pluginId: String
    val name: String
    val language: String
    val repoType: RepoType
    val supportedTypes: Set<MediaType>
    val hasCatalog: Boolean
    val iconUrl: String?
        get() = null

    suspend fun getCatalog(page: Int = 1): Result<List<CatalogRow>>
    suspend fun search(query: String, page: Int = 1): Result<List<MediaSummary>>
    suspend fun load(url: String): Result<MediaDetails>
    suspend fun getLinks(data: String): Result<ResolvedLinks>
    suspend fun getLinks(data: String, timeoutMs: Long): Result<ResolvedLinks> = getLinks(data)

    /**
     * Real-time streaming link resolution.
     * Providers that invoke callbacks incrementally (e.g. CloudStream loadLinks / Hikari)
     * override this to emit every [StreamSource] and [SubtitleTrack] the instant its
     * extractor responds, instead of blocking until the slowest dead server times out.
     */
    suspend fun getLinksStreaming(
        data: String,
        timeoutMs: Long,
        onStream: (StreamSource) -> Unit,
        onSubtitle: (SubtitleTrack) -> Unit = {}
    ): Result<ResolvedLinks> = getLinks(data, timeoutMs).also { result ->
        result.getOrNull()?.let { resolved ->
            resolved.streams.forEach(onStream)
            resolved.subtitles.forEach(onSubtitle)
        }
    }
}
