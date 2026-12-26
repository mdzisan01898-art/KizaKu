// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.kizaku

import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.MangaCatalogPage
import com.kestrel.domain.model.MangaChapter
import com.kestrel.domain.model.MangaDetails
import com.kestrel.domain.model.MangaExtensionInstallState
import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaPage
import com.kestrel.domain.model.MangaSourceDescriptor
import com.kestrel.domain.model.MangaSummary
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.NovelChapterContent
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.ResolvedLinks
import com.kestrel.domain.model.StreamFormat
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.SubtitleTrack
import com.kestrel.domain.provider.MangaSourceProvider
import com.kestrel.domain.provider.SourceProvider
import com.kizaku.sdk.ZakuMediaType
import com.kizaku.sdk.ZakuProvider
import java.util.Locale

fun ZakuPluginRecord.isMangaCategory(): Boolean =
    categories.orEmpty().any { it.equals("manga", true) || it.equals("manhwa", true) || it.equals("comic", true) }

fun ZakuPluginRecord.isNovelCategory(): Boolean =
    categories.orEmpty().any { it.equals("novel", true) || it.equals("light novel", true) || it.equals("book", true) }

fun ZakuPluginRecord.isVideoCategory(): Boolean {
    val cats = categories.orEmpty()
    if (cats.isEmpty()) return true
    return cats.any {
        val c = it.lowercase(Locale.US)
        c in setOf("movie", "movies", "series", "tv", "anime", "live", "iptv", "drama")
    }
}

fun ZakuProvider.isMangaZakuProvider(): Boolean = ZakuMediaType.MANGA in supportedTypes
fun ZakuProvider.isNovelZakuProvider(): Boolean = ZakuMediaType.NOVEL in supportedTypes
fun ZakuProvider.isVideoZakuProvider(): Boolean = supportedTypes.any {
    it == ZakuMediaType.MOVIE || it == ZakuMediaType.SERIES || it == ZakuMediaType.ANIME || it == ZakuMediaType.LIVE
}

fun ZakuPluginRecord.toMangaExtensionMetadata(isNovel: Boolean): MangaExtensionMetadata {
    val prefix = if (isNovel) "zaku.novel" else "zaku.manga"
    val scheme = if (isNovel) "zaku-novel://" else "zaku-manga://"
    val srcId = "$prefix.$id"
    return MangaExtensionMetadata(
        id = srcId,
        repoId = "zaku_official",
        name = name,
        packageName = srcId,
        apkUrl = "$scheme$id",
        iconUrl = iconMedia?.imageUrl ?: baseUrl.takeIf { it.startsWith("http") }?.let {
            runCatching { "https://www.google.com/s2/favicons?sz=128&domain=${java.net.URI(it).host}" }.getOrNull()
        },
        versionName = version.ifBlank { "1.0.0" },
        versionCode = versionCode.coerceAtLeast(1),
        lang = language.ifBlank { "en" },
        sources = listOf(
            MangaSourceDescriptor(
                id = srcId,
                name = name,
                lang = language.ifBlank { "en" },
                baseUrl = baseUrl,
                isVideo = false
            )
        ),
        isEnabled = true,
        installState = MangaExtensionInstallState.INSTALLED
    )
}

/**
 * Exposes any video/movie/anime `.zaku` provider directly in KizaKu's Home provider selection bar.
 */
class ZakuSourceProviderAdapter(
    val record: ZakuPluginRecord,
    private val zaku: ZakuProvider
) : SourceProvider {
    override val providerId: String = "zaku.${record.id}"
    override val pluginId: String = "zaku.${record.id}"
    override val name: String = record.name.ifBlank { zaku.name }
    override val language: String = record.language.ifBlank { zaku.language }
    override val repoType: RepoType = RepoType.CLOUDSTREAM
    override val iconUrl: String? = record.iconMedia?.imageUrl ?: zaku.iconUrl
    override val supportedTypes: Set<MediaType> = zaku.supportedTypes.mapNotNull {
        when (it) {
            ZakuMediaType.MOVIE -> MediaType.MOVIE
            ZakuMediaType.SERIES -> MediaType.TV_SERIES
            ZakuMediaType.ANIME -> MediaType.ANIME
            ZakuMediaType.LIVE -> MediaType.LIVE
            ZakuMediaType.MANGA, ZakuMediaType.NOVEL -> null
        }
    }.toSet().ifEmpty { setOf(MediaType.MOVIE, MediaType.TV_SERIES, MediaType.ANIME) }
    override val hasCatalog: Boolean = true

    override suspend fun getCatalog(page: Int): Result<List<CatalogRow>> = runCatching {
        zaku.getHomeShelves(page).mapIndexed { idx, shelf ->
            CatalogRow(
                id = "${providerId}:shelf:${shelf.slug.ifBlank { idx.toString() }}",
                providerId = providerId,
                providerName = name,
                title = shelf.title,
                items = shelf.items.map { card -> card.toSummary() },
                hasNextPage = shelf.hasNextPage
            )
        }
    }

    override suspend fun search(query: String, page: Int): Result<List<MediaSummary>> = runCatching {
        zaku.search(query, page).map { it.toSummary() }
    }

    override suspend fun load(url: String): Result<MediaDetails> = runCatching {
        val d = zaku.loadMediaDetails(url)
        MediaDetails(
            id = "${providerId}:${d.id}",
            providerId = providerId,
            providerName = name,
            title = d.title,
            url = d.url,
            type = d.type.toMediaType(),
            posterUrl = d.posterUrl,
            backdropUrl = d.backdropUrl ?: d.posterUrl,
            plot = d.synopsis.takeIf { it.isNotBlank() },
            year = d.year,
            tags = d.genres,
            showStatus = d.status,
            episodes = d.episodes.map { ep ->
                Episode(
                    id = ep.id,
                    name = ep.title,
                    season = ep.season,
                    episodeNumber = ep.number.toInt().coerceAtLeast(1),
                    dataUrl = ep.url,
                    posterUrl = ep.thumbnailUrl
                )
            },
            playDataUrl = d.directPlayUrl ?: d.url
        )
    }

    override suspend fun getLinks(data: String): Result<ResolvedLinks> = runCatching {
        val streams = zaku.resolveStreams(data).mapIndexed { idx, s ->
            StreamSource(
                id = "${providerId}_s_${idx}_${s.url.hashCode()}",
                providerId = providerId,
                providerName = name,
                extractorName = s.serverName,
                url = s.url,
                qualityLabel = s.quality,
                qualityScore = when {
                    s.quality.contains("4k", true) || s.quality.contains("2160", true) -> 2160
                    s.quality.contains("1080", true) -> 1080
                    s.quality.contains("720", true) -> 720
                    s.quality.contains("480", true) -> 480
                    else -> 900
                },
                format = if (s.isHls || s.url.contains(".m3u8", true) || s.url.contains("/hls/", true) || s.url.contains("master.txt", true)) StreamFormat.HLS else StreamFormat.MP4,
                referer = s.headers.entries.firstOrNull { it.key.equals("referer", ignoreCase = true) }?.value,
                headers = s.headers,
                subtitles = s.subtitles.map { sub ->
                    SubtitleTrack(url = sub.url, language = sub.language, label = sub.label)
                },
                isConfirmed = true
            )
        }
        ResolvedLinks(streams = streams, subtitles = streams.flatMap { it.subtitles }.distinctBy { it.url })
    }

    private fun com.kizaku.sdk.ZakuMediaCard.toSummary(): MediaSummary = MediaSummary(
        id = "${providerId}:${id}",
        providerId = providerId,
        providerName = name,
        title = title,
        url = url,
        posterUrl = posterUrl,
        posterHeaders = posterHeaders,
        type = type.toMediaType(),
        year = year
    )

    private fun ZakuMediaType.toMediaType(): MediaType = when (this) {
        ZakuMediaType.MOVIE -> MediaType.MOVIE
        ZakuMediaType.SERIES -> MediaType.TV_SERIES
        ZakuMediaType.ANIME -> MediaType.ANIME
        ZakuMediaType.LIVE -> MediaType.LIVE
        ZakuMediaType.MANGA, ZakuMediaType.NOVEL -> MediaType.MOVIE
    }
}

/**
 * Exposes any MANGA or NOVEL `.zaku` provider natively inside KizaKu's Manga & Novel readers.
 */
class ZakuMangaSourceAdapter(
    val record: ZakuPluginRecord,
    private val zaku: ZakuProvider,
    val isNovel: Boolean
) : MangaSourceProvider {
    private val prefix = if (isNovel) "zaku.novel" else "zaku.manga"
    override val extensionId: String = "$prefix.${record.id}"
    override val sourceId: String = "$prefix.${record.id}"
    override val name: String = record.name.ifBlank { zaku.name }
    override val lang: String = record.language.ifBlank { zaku.language }
    override val baseUrl: String = record.baseUrl.ifBlank { zaku.baseUrl }
    override val supportsLatest: Boolean = true

    override suspend fun getPopular(page: Int): Result<MangaCatalogPage> = runCatching {
        val shelves = zaku.getHomeShelves(page)
        val items = shelves.flatMap { it.items }.distinctBy { it.url }.map { it.toMangaSummary() }
        MangaCatalogPage(items = items, hasNextPage = shelves.any { it.hasNextPage })
    }

    override suspend fun getLatest(page: Int): Result<MangaCatalogPage> = getPopular(page)

    override suspend fun search(query: String, page: Int): Result<MangaCatalogPage> = runCatching {
        val items = zaku.search(query, page).map { it.toMangaSummary() }
        MangaCatalogPage(items = items, hasNextPage = items.size >= 15)
    }

    override suspend fun getDetails(manga: MangaSummary): Result<MangaDetails> = runCatching {
        val d = zaku.loadMediaDetails(manga.url)
        val chapters = zaku.loadChapters(manga.url).ifEmpty {
            d.episodes.map { ep ->
                com.kizaku.sdk.ZakuChapter(
                    id = ep.id,
                    number = ep.number,
                    name = ep.title,
                    url = ep.url
                )
            }
        }
        MangaDetails(
            summary = manga.copy(
                title = d.title.ifBlank { manga.title },
                coverUrl = d.posterUrl ?: manga.coverUrl,
                description = d.synopsis.takeIf { it.isNotBlank() } ?: manga.description,
                status = d.status ?: manga.status
            ),
            description = d.synopsis.takeIf { it.isNotBlank() },
            genres = d.genres,
            chapters = chapters.mapIndexed { idx, ch ->
                MangaChapter(
                    id = ch.id.ifBlank { ch.url },
                    name = ch.name,
                    url = ch.url,
                    chapterNumber = ch.number.toFloat().takeIf { it > 0f } ?: (idx + 1).toFloat(),
                    dateUploadEpochMs = ch.dateUploadMs
                )
            }
        )
    }

    override suspend fun getChapters(manga: MangaSummary): Result<List<MangaChapter>> =
        getDetails(manga).map { it.chapters }

    override suspend fun getPages(chapter: MangaChapter): Result<List<MangaPage>> = runCatching {
        zaku.loadMangaPages(chapter.url).mapIndexed { idx, p ->
            MangaPage(index = if (p.index >= 0) p.index else idx, imageUrl = p.imageUrl, headers = p.headers)
        }
    }

    suspend fun loadNovelChapterContent(chapter: MangaChapter): Result<NovelChapterContent> = runCatching {
        val c = zaku.loadNovelContent(chapter.url)
            ?: error("Provider ${name} returned empty novel chapter content")
        NovelChapterContent(
            chapterId = chapter.id,
            chapterTitle = c.chapterTitle.ifBlank { chapter.name },
            chapterNumberLabel = if (chapter.chapterNumber > 0f) "Ch. ${chapter.chapterNumber}" else "",
            paragraphs = c.paragraphs
        )
    }

    private fun com.kizaku.sdk.ZakuMediaCard.toMangaSummary(): MangaSummary = MangaSummary(
        id = "$sourceId:$id",
        extensionId = extensionId,
        sourceId = sourceId,
        sourceName = name,
        title = title,
        url = url,
        coverUrl = posterUrl,
        coverHeaders = posterHeaders
    )
}
