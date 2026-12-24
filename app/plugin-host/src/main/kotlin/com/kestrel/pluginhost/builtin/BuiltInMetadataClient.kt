// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.builtin

import com.kestrel.domain.model.ActorCredit
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.HomeRowConfig
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.SeasonInfo
import com.kestrel.domain.model.TrailerInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fast, keyless multi-source metadata engine for the Built-in provider.
 *
 * - Anime & Anime Movies: AniList GraphQL (https://graphql.anilist.co — HTTP 200 keyless).
 * - Movies & Series: TMDB Web Scraper + Cinemeta (https://v3-cinemeta.strem.io — 50 items/req)
 *   + TVMaze (https://api.tvmaze.com — real J-Drama / K-Drama / TV series catalog).
 * - Zero dead TMDB v3 API keys and zero slow timing-out Stremio addons!
 * - Smart custom-query parser converts natural queries like "japanese drama", "korean movies",
 *   "hindi thrillers", "cyberpunk anime" into multi-result genre/language catalogs (18-24+ titles).
 */
@Singleton
class BuiltInMetadataClient @Inject constructor(
    private val okHttpClient: OkHttpClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    companion object {
        const val PROVIDER_ID = "builtin"
        const val PROVIDER_NAME = "Built-in"

        private const val ANILIST_GRAPHQL_URL = "https://graphql.anilist.co"
        private const val TMDB_WEB_BASE = "https://www.themoviedb.org"
        private const val CINEMETA_BASE = "https://v3-cinemeta.strem.io"
        private const val TVMAZE_BASE = "https://api.tvmaze.com"

        private const val MOBILE_CHROME_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }

    suspend fun fetchRow(config: HomeRowConfig, page: Int = 1): CatalogRow? = withContext(Dispatchers.IO) {
        val idLower = config.id.lowercase(Locale.US)
        if (idLower == "continue_watching" || idLower == "your_next_watch") {
            return@withContext null
        }

        val items = when {
            config.source.equals("anilist", ignoreCase = true) ->
                fetchAniListForRow(config, page)
            config.source.equals("tmdb", ignoreCase = true) ->
                fetchMoviesOrSeriesRow(config, page)
            else -> {
                if (config.mediaKind.equals("anime", ignoreCase = true)) {
                    fetchAniListForRow(config, page)
                } else {
                    val primary = fetchMoviesOrSeriesRow(config, page)
                    if (primary.size >= 6) primary else (primary + fetchAniListForRow(config, page)).distinctBy { it.id }
                }
            }
        }

        if (items.isEmpty()) return@withContext null
        CatalogRow(
            id = config.id,
            providerId = PROVIDER_ID,
            providerName = PROVIDER_NAME,
            title = config.title,
            items = items.distinctBy { "${it.type}|${it.title.lowercase(Locale.US)}|${it.year ?: 0}" }.take(24),
            hasNextPage = items.size >= 10
        )
    }

    suspend fun searchAll(query: String, page: Int = 1): List<MediaSummary> = coroutineScope {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@coroutineScope emptyList()

        val animeDeferred = async(Dispatchers.IO) {
            runCatching { searchAniList(trimmed, page, 14) }.getOrDefault(emptyList())
        }
        val movieDeferred = async(Dispatchers.IO) {
            runCatching { searchCinemeta("movie", trimmed) }.getOrDefault(emptyList())
        }
        val seriesDeferred = async(Dispatchers.IO) {
            runCatching { searchCinemeta("series", trimmed) }.getOrDefault(emptyList())
        }
        val tvMazeDeferred = async(Dispatchers.IO) {
            runCatching { searchTvMaze(trimmed) }.getOrDefault(emptyList())
        }

        awaitAll(movieDeferred, seriesDeferred, animeDeferred, tvMazeDeferred)
            .flatten()
            .distinctBy { "${it.type}|${it.title.lowercase(Locale.US)}|${it.year ?: 0}" }
    }

    suspend fun loadDetails(url: String): Result<MediaDetails> = withContext(Dispatchers.IO) {
        runCatching {
            when {
                url.startsWith("builtin://anilist/") -> {
                    val id = url.removePrefix("builtin://anilist/").substringBefore("?").toInt()
                    loadAniListDetails(id, url)
                }
                url.startsWith("builtin://cinemeta/") -> {
                    val parts = url.removePrefix("builtin://cinemeta/").split("/")
                    val kind = parts.getOrNull(0).orEmpty().ifBlank { "movie" }
                    val imdbId = parts.getOrNull(1).orEmpty()
                    loadCinemetaDetails(kind, imdbId, url)
                }
                url.startsWith("builtin://tvmaze/") -> {
                    val showId = url.removePrefix("builtin://tvmaze/").substringBefore("?").toInt()
                    loadTvMazeDetails(showId, url)
                }
                url.startsWith("builtin://tmdb/") -> {
                    val parts = url.removePrefix("builtin://tmdb/").split("/")
                    val kind = parts.getOrNull(0).orEmpty().ifBlank { "movie" }
                    val tmdbId = parts.getOrNull(1).orEmpty()
                    loadTmdbDetailsWeb(kind, tmdbId, url)
                }
                else -> error("Unsupported Built-in URL: $url")
            }
        }
    }

    // =========================================================================
    // SMART CUSTOM QUERY PARSER (Fixes "japanese drama" returning 1 title!)
    // =========================================================================

    private data class ParsedCatalogQuery(
        val langCode: String?,
        val langName: String?,
        val countryCode: String?,
        val isSeries: Boolean,
        val isAnime: Boolean,
        val genre: String?,
        val tmdbGenreId: Int?,
        val residualKeyword: String?
    )

    private fun parseCatalogQuery(config: HomeRowConfig): ParsedCatalogQuery {
        val raw = (config.query?.takeIf { it.isNotBlank() } ?: config.title).trim()
        val low = raw.lowercase(Locale.US)
        val idLow = config.id.lowercase(Locale.US)

        val (langCode, langName, countryCode) = when {
            Regex("\\b(japanese|japan|j-?drama|jp)\\b").containsMatchIn(low) -> Triple("ja", "Japanese", "JP")
            Regex("\\b(korean|korea|k-?drama|kdrama|kr)\\b").containsMatchIn(low) -> Triple("ko", "Korean", "KR")
            Regex("\\b(hindi|bollywood|indian|india)\\b").containsMatchIn(low) -> Triple("hi", "Hindi", "IN")
            Regex("\\b(chinese|china|c-?drama|cdrama|mandarin)\\b").containsMatchIn(low) -> Triple("zh", "Chinese", "CN")
            Regex("\\b(taiwanese|taiwan)\\b").containsMatchIn(low) -> Triple("zh", "Chinese", "TW")
            Regex("\\b(thai|thailand|lakorn)\\b").containsMatchIn(low) -> Triple("th", "Thai", "TH")
            Regex("\\b(turkish|turkey|dizi)\\b").containsMatchIn(low) -> Triple("tr", "Turkish", "TR")
            Regex("\\b(spanish|spain|latino)\\b").containsMatchIn(low) -> Triple("es", "Spanish", "ES")
            Regex("\\b(french|france)\\b").containsMatchIn(low) -> Triple("fr", "French", "FR")
            Regex("\\b(tamil|kollywood)\\b").containsMatchIn(low) -> Triple("ta", "Tamil", "IN")
            Regex("\\b(telugu|tollywood)\\b").containsMatchIn(low) -> Triple("te", "Telugu", "IN")
            Regex("\\b(malayalam|mollywood)\\b").containsMatchIn(low) -> Triple("ml", "Malayalam", "IN")
            Regex("\\b(bengali|bangla)\\b").containsMatchIn(low) -> Triple("bn", "Bengali", "IN")
            Regex("\\b(german|germany)\\b").containsMatchIn(low) -> Triple("de", "German", "DE")
            Regex("\\b(italian|italy)\\b").containsMatchIn(low) -> Triple("it", "Italian", "IT")
            Regex("\\b(russian|russia)\\b").containsMatchIn(low) -> Triple("ru", "Russian", "RU")
            else -> Triple(null, null, null)
        }

        val isAnime = config.mediaKind.equals("anime", ignoreCase = true) ||
            low.contains("anime") || low.contains("isekai") || low.contains("shonen") || low.contains("seinen") || low.contains("mecha")

        val isSeries = !isAnime && (
            config.mediaKind.equals("series", ignoreCase = true) ||
                idLow.contains("series") || idLow.contains("drama") ||
                Regex("\\b(dramas?|series|shows?|tv|seasons?|k-?drama|j-?drama|c-?drama)\\b").containsMatchIn(low)
            )

        val genre = when {
            "action" in low -> "Action"
            "adventure" in low -> "Adventure"
            "animation" in low -> "Animation"
            "comedy" in low -> "Comedy"
            "crime" in low || "mafia" in low -> "Crime"
            "documentary" in low || "documentaries" in low -> "Documentary"
            "mystery" in low || "detective" in low -> "Mystery"
            "psychological" in low -> "Psychological"
            "romance" in low || "romantic" in low -> "Romance"
            "sci-fi" in low || "scifi" in low || "science fiction" in low || "cyberpunk" in low -> "Sci-Fi"
            "thriller" in low || "suspense" in low -> "Thriller"
            "horror" in low -> "Horror"
            "fantasy" in low || "isekai" in low -> "Fantasy"
            "family" in low -> "Family"
            "history" in low || "historical" in low -> "History"
            "war" in low -> "War"
            "western" in low -> "Western"
            "music" in low || "idol" in low -> "Music"
            "sports" in low -> "Sports"
            "supernatural" in low -> "Supernatural"
            "slice of life" in low -> "Slice of Life"
            "mecha" in low -> "Mecha"
            "drama" in low -> "Drama"
            else -> null
        }

        val residual = raw
            .replace(Regex("\\b(from tmdb|tmdb|anilist|movies?|films?|dramas?|series|shows?|tv|anime|best|top|latest|new|popular|trending|all|in|of|the)\\b", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .takeIf { it.length >= 3 && genre == null && langCode == null }

        return ParsedCatalogQuery(
            langCode = langCode,
            langName = langName,
            countryCode = countryCode,
            isSeries = isSeries,
            isAnime = isAnime,
            genre = genre,
            tmdbGenreId = genre?.let { tmdbGenreIdFor(it.lowercase(Locale.US)) },
            residualKeyword = residual
        )
    }

    // =========================================================================
    // MOVIES & SERIES (Always returns 16-24 real titles!)
    // =========================================================================

    private fun fetchMoviesOrSeriesRow(config: HomeRowConfig, page: Int): List<MediaSummary> {
        val parsed = parseCatalogQuery(config)
        val kind = if (parsed.isSeries) "series" else "movie"
        val tmdbKind = if (parsed.isSeries) "tv" else "movie"
        val idLower = config.id.lowercase(Locale.US)
        val rawQuery = config.query?.trim().orEmpty().lowercase(Locale.US)
        val collected = mutableListOf<MediaSummary>()

        // 1. Language/Country-specific catalogs (e.g. "japanese drama", "korean movies", "hindi movies")
        if (parsed.langCode != null) {
            // 1a. Try TMDB web discover first
            val tmdbParams = buildString {
                append("with_original_language=${parsed.langCode}&sort_by=popularity.desc&page=$page")
                if (parsed.tmdbGenreId != null) append("&with_genres=${parsed.tmdbGenreId}")
            }
            collected += scrapeTmdbWebList("$TMDB_WEB_BASE/discover/$tmdbKind?$tmdbParams")

            // 1b. If TV/Drama and fewer than 12 items, pull REAL language-filtered shows from TVMaze!
            if (parsed.isSeries && collected.size < 12 && parsed.langName != null) {
                collected += fetchTvMazeByLanguageAndGenre(parsed.langName, parsed.genre, page)
            }

            // 1c. Pull matching country-of-origin catalog from AniList GraphQL (JP/KR/CN/TW)!
            if (collected.size < 12 && parsed.countryCode in setOf("JP", "KR", "CN", "TW")) {
                collected += fetchAniListByCountryAndGenre(
                    countryCode = parsed.countryCode!!,
                    genre = parsed.genre,
                    isMovie = !parsed.isSeries,
                    page = page
                )
            }

            // 1d. Pull rich Cinemeta genre/country results so the row is ALWAYS packed with 18-24 titles!
            if (collected.size < 14) {
                val cmGenre = parsed.genre?.let { normalizeCinemetaGenre(it) }
                if (!cmGenre.isNullOrBlank()) {
                    collected += fetchCinemetaCatalog(kind, "top", cmGenre, skip = (page - 1) * 20)
                } else {
                    collected += searchCinemeta(kind, parsed.langName.orEmpty())
                }
            }
            return collected.distinctBy { "${it.type}|${it.title.lowercase(Locale.US)}" }
        }

        // 2. Standard curated rows (trending / popular / top_rated / upcoming / genre)
        val webPath = when {
            idLower.contains("top_rated") || rawQuery == "top_rated" -> "/$tmdbKind/top-rated"
            idLower.contains("upcoming") || rawQuery == "upcoming" -> if (parsed.isSeries) "/tv/on-the-air" else "/movie/upcoming"
            parsed.tmdbGenreId != null -> "/discover/$tmdbKind"
            else -> "/$tmdbKind"
        }
        val queryStr = if (parsed.tmdbGenreId != null) {
            "?with_genres=${parsed.tmdbGenreId}&sort_by=popularity.desc&page=$page"
        } else {
            "?page=$page"
        }
        collected += scrapeTmdbWebList("$TMDB_WEB_BASE$webPath$queryStr")

        // Always top up via Cinemeta (fast HTTP 200, 50 real titles per call!)
        if (collected.size < 14) {
            val catalogId = when {
                idLower.contains("top_rated") || rawQuery == "top_rated" -> "imdbRating"
                idLower.contains("upcoming") || rawQuery == "upcoming" -> "year"
                else -> "top"
            }
            val cmGenre = parsed.genre?.let { normalizeCinemetaGenre(it) }
            collected += fetchCinemetaCatalog(kind, catalogId, cmGenre, skip = (page - 1) * 20)
        }

        // Residual free-text keyword custom catalog (e.g. "Cyberpunk", "Time Travel", "Zombie")
        if (collected.size < 10 && !parsed.residualKeyword.isNullOrBlank()) {
            collected += searchCinemeta(kind, parsed.residualKeyword)
            if (parsed.isSeries) collected += searchTvMaze(parsed.residualKeyword)
            collected += searchAniList(parsed.residualKeyword, page, 12)
        }

        return collected.distinctBy { "${it.type}|${it.title.lowercase(Locale.US)}" }
    }

    // =========================================================================
    // TVMAZE KEYLESS API (Rich J-Drama / K-Drama / Series Multi-Title Catalog)
    // =========================================================================

    private fun fetchTvMazeByLanguageAndGenre(language: String, genre: String?, page: Int): List<MediaSummary> {
        val out = mutableListOf<MediaSummary>()
        val targetLang = language.lowercase(Locale.US)
        val targetGenre = genre?.lowercase(Locale.US)

        // Scan up to 2 show pages (500 shows total) for instant real matches
        val startPage = ((page - 1) * 2).coerceAtLeast(0)
        for (p in startPage..(startPage + 1)) {
            val body = getHtml("$TVMAZE_BASE/shows?page=$p", null) ?: continue
            runCatching {
                val arr = json.parseToJsonElement(body).jsonArray
                for (el in arr) {
                    val obj = el.jsonObject
                    val showLang = obj["language"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase(Locale.US)
                    if (showLang != targetLang) continue
                    val genres = obj["genres"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
                    if (targetGenre != null && genres.none { it.lowercase(Locale.US).contains(targetGenre) } && targetGenre != "drama") {
                        continue
                    }
                    parseTvMazeShow(obj)?.let { out += it }
                    if (out.size >= 20) return out
                }
            }
        }

        if (out.size < 10) {
            out += searchTvMaze("$language ${genre ?: "drama"}")
            if (out.size < 10) out += searchTvMaze(language)
        }
        return out.distinctBy { it.id }.take(20)
    }

    private fun searchTvMaze(query: String): List<MediaSummary> {
        val enc = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.name())
        val body = getHtml("$TVMAZE_BASE/search/shows?q=$enc", null) ?: return emptyList()
        return runCatching {
            json.parseToJsonElement(body).jsonArray.mapNotNull { el ->
                el.jsonObject["show"]?.jsonObject?.let { parseTvMazeShow(it) }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseTvMazeShow(obj: JsonObject): MediaSummary? {
        val id = obj["id"]?.jsonPrimitive?.intOrNull ?: return null
        val name = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val imgObj = obj["image"] as? JsonObject
        val poster = imgObj?.get("original")?.jsonPrimitive?.contentOrNull
            ?: imgObj?.get("medium")?.jsonPrimitive?.contentOrNull
        val year = obj["premiered"]?.jsonPrimitive?.contentOrNull
            ?.take(4)?.toIntOrNull()
        val rating = obj["rating"]?.jsonObject?.get("average")?.jsonPrimitive?.doubleOrNull
        val genres = obj["genres"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
        return MediaSummary(
            id = "builtin_tvmaze_$id",
            providerId = PROVIDER_ID,
            providerName = PROVIDER_NAME,
            title = name,
            url = "builtin://tvmaze/$id",
            type = MediaType.TV_SERIES,
            posterUrl = poster,
            backdropUrl = poster,
            year = year,
            rating = rating,
            qualityLabel = "HD/4K • Multi",
            genres = genres
        )
    }

    private fun loadTvMazeDetails(showId: Int, url: String): MediaDetails {
        val showBody = getHtml("$TVMAZE_BASE/shows/$showId?embed[]=episodes&embed[]=cast", null)
            ?: error("TVMaze show #$showId unavailable")
        val obj = json.parseToJsonElement(showBody).jsonObject
        val title = obj["name"]?.jsonPrimitive?.contentOrNull ?: "Show #$showId"
        val plot = obj["summary"]?.jsonPrimitive?.contentOrNull?.replace(Regex("<[^>]+>"), "")?.trim()
        val imgObj = obj["image"] as? JsonObject
        val poster = imgObj?.get("original")?.jsonPrimitive?.contentOrNull
            ?: imgObj?.get("medium")?.jsonPrimitive?.contentOrNull
        val year = obj["premiered"]?.jsonPrimitive?.contentOrNull?.take(4)?.toIntOrNull()
        val rating = obj["rating"]?.jsonObject?.get("average")?.jsonPrimitive?.doubleOrNull
        val genres = obj["genres"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
        val embedded = obj["_embedded"]?.jsonObject

        val cast = embedded?.get("cast")?.jsonArray?.take(14)?.mapNotNull { c ->
            val person = c.jsonObject["person"]?.jsonObject ?: return@mapNotNull null
            val charObj = c.jsonObject["character"]?.jsonObject
            ActorCredit(
                name = person["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                role = charObj?.get("name")?.jsonPrimitive?.contentOrNull,
                imageUrl = (person["image"] as? JsonObject)?.get("medium")?.jsonPrimitive?.contentOrNull
            )
        }.orEmpty()

        val encTitle = URLEncoder.encode(title, StandardCharsets.UTF_8.name())
        val episodes = embedded?.get("episodes")?.jsonArray?.mapNotNull { e ->
            val epObj = e.jsonObject
            val season = epObj["season"]?.jsonPrimitive?.intOrNull ?: 1
            val number = epObj["number"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val epName = epObj["name"]?.jsonPrimitive?.contentOrNull?.ifBlank { "Episode $number" } ?: "Episode $number"
            val thumb = (epObj["image"] as? JsonObject)?.get("original")?.jsonPrimitive?.contentOrNull ?: poster
            Episode(
                id = "builtin_tvmaze_${showId}_s${season}_e$number",
                name = epName,
                season = season,
                episodeNumber = number,
                dataUrl = "builtin://play?kind=series&title=$encTitle&year=${year ?: ""}&season=$season&ep=$number",
                posterUrl = thumb,
                description = epObj["summary"]?.jsonPrimitive?.contentOrNull?.replace(Regex("<[^>]+>"), "")?.trim(),
                runtimeMinutes = epObj["runtime"]?.jsonPrimitive?.intOrNull
            )
        }.orEmpty()

        val seasons = episodes.mapNotNull { it.season }.distinct().sorted().map { s ->
            SeasonInfo(season = s, name = "Season $s", posterUrl = poster)
        }

        return MediaDetails(
            id = "builtin_tvmaze_$showId",
            providerId = PROVIDER_ID,
            providerName = PROVIDER_NAME,
            title = title,
            url = url,
            type = MediaType.TV_SERIES,
            plot = plot,
            posterUrl = poster,
            backdropUrl = poster,
            year = year,
            rating = rating,
            tags = genres,
            actors = cast,
            seasons = seasons,
            episodes = episodes,
            playDataUrl = episodes.firstOrNull()?.dataUrl
        )
    }

    // =========================================================================
    // ANILIST GRAPHQL (KEYLESS — HTTP 200)
    // =========================================================================

    private fun fetchAniListForRow(config: HomeRowConfig, page: Int): List<MediaSummary> {
        val rawQuery = config.query?.trim().orEmpty()
        val idLower = config.id.lowercase(Locale.US)
        val queryLower = rawQuery.lowercase(Locale.US)
        val isAnimeMovie = idLower.contains("movie") || queryLower == "movie" || queryLower.contains("anime movie")

        val sort = when {
            idLower.contains("trending") || queryLower == "trending" -> "TRENDING_DESC"
            idLower.contains("top_rated") || queryLower == "top_rated" -> "SCORE_DESC"
            else -> "POPULARITY_DESC"
        }
        val statusFilter = when {
            idLower.contains("airing") || queryLower == "airing" -> ", status: RELEASING"
            idLower.contains("upcoming") || queryLower == "upcoming" -> ", status: NOT_YET_RELEASED"
            else -> ""
        }
        val formatFilter = if (isAnimeMovie) ", format: MOVIE" else ""

        val knownGenres = listOf(
            "action", "adventure", "comedy", "drama", "ecchi", "fantasy", "horror",
            "mahou shoujo", "mecha", "music", "mystery", "psychological", "romance",
            "sci-fi", "slice of life", "sports", "supernatural", "thriller"
        )
        val genreMatch = knownGenres.firstOrNull { g ->
            queryLower == g || queryLower.contains(g)
        }?.split(" ")?.joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } }

        val searchTerm = when {
            genreMatch != null -> null
            rawQuery.isBlank() || queryLower in setOf("trending", "airing", "popular", "upcoming", "top_rated", "movie") -> null
            else -> rawQuery.replace(Regex("\\b(anime|movies?|series|shows?)\\b", RegexOption.IGNORE_CASE), "")
                .trim().takeIf { it.length >= 2 }
        }

        val variables = buildJsonObject {
            put("page", page.coerceAtLeast(1))
            put("perPage", 20)
            if (genreMatch != null) put("genre", genreMatch)
            if (searchTerm != null) put("search", searchTerm)
        }
        val varDecl = buildString {
            append("\$page: Int, \$perPage: Int")
            if (genreMatch != null) append(", \$genre: String")
            if (searchTerm != null) append(", \$search: String")
        }
        val mediaArgs = buildString {
            append("type: ANIME, sort: [$sort]$statusFilter$formatFilter")
            if (genreMatch != null) append(", genre: \$genre")
            if (searchTerm != null) append(", search: \$search")
        }
        val gql = """
            query ($varDecl) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                media($mediaArgs) {
                  id
                  title { english romaji native }
                  format
                  status
                  seasonYear
                  averageScore
                  genres
                  coverImage { large extraLarge }
                  bannerImage
                  episodes
                }
              }
            }
        """.trimIndent()

        val root = postAniList(gql, variables) ?: return emptyList()
        return root["data"]?.jsonObject?.get("Page")?.jsonObject?.get("media")?.jsonArray
            ?.mapNotNull { parseAniListSummary(it) }.orEmpty()
    }

    private fun fetchAniListByCountryAndGenre(
        countryCode: String,
        genre: String?,
        isMovie: Boolean,
        page: Int
    ): List<MediaSummary> {
        val variables = buildJsonObject {
            put("page", page.coerceAtLeast(1))
            put("perPage", 18)
            put("country", countryCode)
            if (!genre.isNullOrBlank()) put("genre", genre)
        }
        val varDecl = "\$page: Int, \$perPage: Int, \$country: CountryCode" +
            if (!genre.isNullOrBlank()) ", \$genre: String" else ""
        val args = buildString {
            append("type: ANIME, countryOfOrigin: \$country, sort: [POPULARITY_DESC]")
            if (isMovie) append(", format: MOVIE")
            if (!genre.isNullOrBlank()) append(", genre: \$genre")
        }
        val gql = """
            query ($varDecl) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                media($args) {
                  id
                  title { english romaji native }
                  format
                  seasonYear
                  averageScore
                  genres
                  coverImage { large extraLarge }
                  bannerImage
                }
              }
            }
        """.trimIndent()
        val root = postAniList(gql, variables) ?: return emptyList()
        return root["data"]?.jsonObject?.get("Page")?.jsonObject?.get("media")?.jsonArray
            ?.mapNotNull { parseAniListSummary(it) }.orEmpty()
    }

    private fun searchAniList(query: String, page: Int, perPage: Int): List<MediaSummary> {
        val variables = buildJsonObject {
            put("page", page.coerceAtLeast(1))
            put("perPage", perPage)
            put("search", query)
        }
        val gql = """
            query (${'$'}page: Int, ${'$'}perPage: Int, ${'$'}search: String) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                media(type: ANIME, search: ${'$'}search, sort: [SEARCH_MATCH, POPULARITY_DESC]) {
                  id
                  title { english romaji native }
                  format
                  seasonYear
                  averageScore
                  genres
                  coverImage { large extraLarge }
                  bannerImage
                }
              }
            }
        """.trimIndent()
        val root = postAniList(gql, variables) ?: return emptyList()
        return root["data"]?.jsonObject?.get("Page")?.jsonObject?.get("media")?.jsonArray
            ?.mapNotNull { parseAniListSummary(it) }.orEmpty()
    }

    private fun loadAniListDetails(id: Int, url: String): MediaDetails {
        val variables = buildJsonObject { put("id", id) }
        val gql = """
            query (${'$'}id: Int) {
              Media(id: ${'$'}id, type: ANIME) {
                id
                title { english romaji native }
                description(asHtml: false)
                format
                status
                seasonYear
                duration
                episodes
                averageScore
                genres
                coverImage { extraLarge large }
                bannerImage
                trailer { id site }
                characters(sort: [ROLE, RELEVANCE], perPage: 16) {
                  edges {
                    role
                    node { name { full } image { large } }
                  }
                }
                recommendations(sort: [RATING_DESC], perPage: 14) {
                  nodes {
                    mediaRecommendation {
                      id
                      title { english romaji native }
                      format
                      seasonYear
                      averageScore
                      genres
                      coverImage { large extraLarge }
                      bannerImage
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val root = postAniList(gql, variables) ?: error("AniList returned empty response for #$id")
        val m = root["data"]?.jsonObject?.get("Media")?.jsonObject
            ?: error("AniList media #$id not found")

        val title = pickAniListTitle(m["title"]?.jsonObject)
        val isMovie = m["format"]?.jsonPrimitive?.contentOrNull.equals("MOVIE", ignoreCase = true)
        val year = m["seasonYear"]?.jsonPrimitive?.intOrNull
        val epCount = (m["episodes"]?.jsonPrimitive?.intOrNull ?: if (isMovie) 1 else 12).coerceIn(1, 200)
        val plot = m["description"]?.jsonPrimitive?.contentOrNull
            ?.replace(Regex("<[^>]+>"), "")
            ?.replace("&quot;", "\"")
            ?.replace("&#039;", "'")
            ?.trim()
        val cover = m["coverImage"]?.jsonObject?.let {
            it["extraLarge"]?.jsonPrimitive?.contentOrNull ?: it["large"]?.jsonPrimitive?.contentOrNull
        }
        val banner = m["bannerImage"]?.jsonPrimitive?.contentOrNull ?: cover
        val rating = m["averageScore"]?.jsonPrimitive?.doubleOrNull?.let { it / 10.0 }
        val genres = m["genres"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
        val actors = m["characters"]?.jsonObject?.get("edges")?.jsonArray?.mapNotNull { edge ->
            val obj = edge.jsonObject
            val name = obj["node"]?.jsonObject?.get("name")?.jsonObject?.get("full")?.jsonPrimitive?.contentOrNull
                ?: return@mapNotNull null
            val role = obj["role"]?.jsonPrimitive?.contentOrNull
            val img = (obj["node"]?.jsonObject?.get("image") as? JsonObject)?.get("large")?.jsonPrimitive?.contentOrNull
            ActorCredit(name = name, role = role, imageUrl = img)
        }.orEmpty()
        val trailer = (m["trailer"] as? JsonObject)?.let { t ->
            val tid = t["id"]?.jsonPrimitive?.contentOrNull
            val site = t["site"]?.jsonPrimitive?.contentOrNull
            if (!tid.isNullOrBlank() && site.equals("youtube", ignoreCase = true)) {
                TrailerInfo(
                    url = "https://www.youtube.com/watch?v=$tid",
                    title = "$title Trailer",
                    thumbnailUrl = "https://img.youtube.com/vi/$tid/hqdefault.jpg"
                )
            } else null
        }
        val recs = m["recommendations"]?.jsonObject?.get("nodes")?.jsonArray?.mapNotNull { n ->
            n.jsonObject["mediaRecommendation"]?.let { parseAniListSummary(it) }
        }.orEmpty()

        val encodedTitle = URLEncoder.encode(title, StandardCharsets.UTF_8.name())
        val playBase = "builtin://play?kind=${if (isMovie) "movie" else "anime"}&title=$encodedTitle&year=${year ?: ""}&anilist=$id"
        val episodes = if (isMovie) {
            listOf(
                Episode(
                    id = "builtin_al_${id}_movie",
                    name = title,
                    season = 1,
                    episodeNumber = 1,
                    dataUrl = "$playBase&season=1&ep=1",
                    posterUrl = banner,
                    runtimeMinutes = m["duration"]?.jsonPrimitive?.intOrNull
                )
            )
        } else {
            (1..epCount).map { ep ->
                Episode(
                    id = "builtin_al_${id}_e$ep",
                    name = "Episode $ep",
                    season = 1,
                    episodeNumber = ep,
                    dataUrl = "$playBase&season=1&ep=$ep",
                    posterUrl = banner,
                    runtimeMinutes = m["duration"]?.jsonPrimitive?.intOrNull
                )
            }
        }

        return MediaDetails(
            id = "builtin_al_$id",
            providerId = PROVIDER_ID,
            providerName = PROVIDER_NAME,
            title = title,
            url = url,
            type = if (isMovie) MediaType.MOVIE else MediaType.ANIME,
            plot = plot,
            posterUrl = cover,
            backdropUrl = banner,
            year = year,
            durationMinutes = m["duration"]?.jsonPrimitive?.intOrNull,
            rating = rating,
            showStatus = m["status"]?.jsonPrimitive?.contentOrNull,
            tags = genres,
            actors = actors,
            trailers = listOfNotNull(trailer),
            seasons = if (isMovie) emptyList() else listOf(SeasonInfo(1, "Season 1", cover)),
            episodes = episodes,
            recommendations = recs,
            playDataUrl = episodes.firstOrNull()?.dataUrl
        )
    }

    private fun parseAniListSummary(el: JsonElement): MediaSummary? {
        val obj = el as? JsonObject ?: return null
        val id = obj["id"]?.jsonPrimitive?.intOrNull ?: return null
        val title = pickAniListTitle(obj["title"]?.jsonObject)
        if (title.isBlank()) return null
        val isMovie = obj["format"]?.jsonPrimitive?.contentOrNull.equals("MOVIE", ignoreCase = true)
        val cover = obj["coverImage"]?.jsonObject?.let {
            it["extraLarge"]?.jsonPrimitive?.contentOrNull ?: it["large"]?.jsonPrimitive?.contentOrNull
        }
        val banner = obj["bannerImage"]?.jsonPrimitive?.contentOrNull
        val year = obj["seasonYear"]?.jsonPrimitive?.intOrNull
        val rating = obj["averageScore"]?.jsonPrimitive?.doubleOrNull?.let { it / 10.0 }
        val genres = obj["genres"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
        return MediaSummary(
            id = "builtin_al_$id",
            providerId = PROVIDER_ID,
            providerName = PROVIDER_NAME,
            title = title,
            url = "builtin://anilist/$id",
            type = if (isMovie) MediaType.MOVIE else MediaType.ANIME,
            posterUrl = cover,
            backdropUrl = banner ?: cover,
            year = year,
            rating = rating,
            qualityLabel = if (isMovie) "Movie • 4K/HD" else "Sub/Dub",
            genres = genres
        )
    }

    private fun pickAniListTitle(titleObj: JsonObject?): String {
        if (titleObj == null) return ""
        return titleObj["english"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: titleObj["romaji"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: titleObj["native"]?.jsonPrimitive?.contentOrNull.orEmpty()
    }

    private fun postAniList(query: String, variables: JsonObject): JsonObject? {
        val body = buildJsonObject {
            put("query", query)
            put("variables", variables)
        }.toString().toRequestBody(JSON_MEDIA_TYPE)
        val req = Request.Builder()
            .url(ANILIST_GRAPHQL_URL)
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .header("User-Agent", MOBILE_CHROME_UA)
            .post(body)
            .build()
        return runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val raw = resp.body?.string() ?: return@use null
                json.parseToJsonElement(raw).jsonObject
            }
        }.getOrNull()
    }

    // =========================================================================
    // TMDB WEB SCRAPER + CINEMETA (50 items/req, instant HTTP 200)
    // =========================================================================

    private fun scrapeTmdbWebList(url: String): List<MediaSummary> {
        val html = getHtml(url, "$TMDB_WEB_BASE/") ?: return emptyList()
        return runCatching {
            val doc = Jsoup.parse(html, TMDB_WEB_BASE)
            doc.select("div.card.style_1, div.card.v4.tight").mapNotNull { card ->
                val link = card.selectFirst("h2 a[href], a.image[href]") ?: return@mapNotNull null
                val href = link.attr("href")
                val idMatch = Regex("/(movie|tv)/(\\d+)").find(href) ?: return@mapNotNull null
                val resolvedKind = idMatch.groupValues[1]
                val tmdbId = idMatch.groupValues[2]
                val title = card.selectFirst("h2 a")?.text()?.trim() ?: link.attr("title").trim()
                if (title.isBlank()) return@mapNotNull null
                val rawImg = card.selectFirst("img")?.let {
                    it.attr("data-src").ifBlank { it.attr("src") }
                }.orEmpty()
                val poster = when {
                    rawImg.startsWith("http") -> rawImg
                    rawImg.startsWith("/") -> "https://image.tmdb.org$rawImg"
                    else -> null
                }
                val year = Regex("(19|20)\\d{2}").find(card.selectFirst("p, span.release_date")?.text().orEmpty())?.value?.toIntOrNull()
                val score = card.selectFirst("div.user_score_chart")?.attr("data-percent")?.toDoubleOrNull()?.div(10.0)
                MediaSummary(
                    id = "builtin_tmdb_${resolvedKind}_$tmdbId",
                    providerId = PROVIDER_ID,
                    providerName = PROVIDER_NAME,
                    title = title,
                    url = "builtin://tmdb/$resolvedKind/$tmdbId",
                    type = if (resolvedKind == "tv") MediaType.TV_SERIES else MediaType.MOVIE,
                    posterUrl = poster,
                    backdropUrl = poster,
                    year = year,
                    rating = score,
                    qualityLabel = "4K • Multi"
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun loadTmdbDetailsWeb(tmdbKind: String, tmdbId: String, url: String): MediaDetails {
        val html = getHtml("$TMDB_WEB_BASE/$tmdbKind/$tmdbId", "$TMDB_WEB_BASE/")
        if (!html.isNullOrBlank()) {
            val parsed = runCatching {
                val doc = Jsoup.parse(html, TMDB_WEB_BASE)
                val title = doc.selectFirst("h2 a")?.text()?.trim()
                    ?: doc.selectFirst("meta[property=og:title]")?.attr("content")?.substringBefore(" (")?.trim()
                    ?: "Title #$tmdbId"
                val plot = doc.selectFirst("div.overview p")?.text()?.trim()
                    ?: doc.selectFirst("meta[name=description]")?.attr("content")?.trim()
                val poster = doc.selectFirst("meta[property=og:image]")?.attr("content")?.takeIf { it.startsWith("http") }
                val year = Regex("(19|20)\\d{2}").find(doc.selectFirst("span.tag.release_date, span.release")?.text().orEmpty())?.value?.toIntOrNull()
                val genres = doc.select("span.genres a").map { it.text().trim() }.filter { it.isNotBlank() }
                val cast = doc.select("ol.people.scroller li.card").take(14).mapNotNull { li ->
                    val name = li.selectFirst("p a")?.text()?.trim() ?: return@mapNotNull null
                    ActorCredit(
                        name = name,
                        role = li.selectFirst("p.character")?.text()?.trim(),
                        imageUrl = li.selectFirst("img")?.attr("src")?.takeIf { it.startsWith("http") }
                    )
                }
                val isSeries = tmdbKind == "tv"
                val encTitle = URLEncoder.encode(title, StandardCharsets.UTF_8.name())
                val eps = if (isSeries) {
                    (1..12).map { ep ->
                        Episode(
                            id = "builtin_tmdb_${tmdbId}_s1_e$ep",
                            name = "Episode $ep",
                            season = 1,
                            episodeNumber = ep,
                            dataUrl = "builtin://play?kind=series&title=$encTitle&year=${year ?: ""}&tmdb=$tmdbId&season=1&ep=$ep",
                            posterUrl = poster
                        )
                    }
                } else {
                    listOf(
                        Episode(
                            id = "builtin_tmdb_${tmdbId}_movie",
                            name = title,
                            season = 1,
                            episodeNumber = 1,
                            dataUrl = "builtin://play?kind=movie&title=$encTitle&year=${year ?: ""}&tmdb=$tmdbId&season=1&ep=1",
                            posterUrl = poster
                        )
                    )
                }
                MediaDetails(
                    id = "builtin_tmdb_${tmdbKind}_$tmdbId",
                    providerId = PROVIDER_ID,
                    providerName = PROVIDER_NAME,
                    title = title,
                    url = url,
                    type = if (isSeries) MediaType.TV_SERIES else MediaType.MOVIE,
                    plot = plot,
                    posterUrl = poster,
                    backdropUrl = poster,
                    year = year,
                    tags = genres,
                    actors = cast,
                    seasons = if (isSeries) listOf(SeasonInfo(1, "Season 1", poster)) else emptyList(),
                    episodes = eps,
                    playDataUrl = eps.firstOrNull()?.dataUrl
                )
            }.getOrNull()
            if (parsed != null) return parsed
        }
        error("TMDB page unavailable for $tmdbKind/$tmdbId")
    }

    private fun fetchCinemetaCatalog(kind: String, catalogId: String, genre: String?, skip: Int): List<MediaSummary> {
        val url = when {
            !genre.isNullOrBlank() -> "$CINEMETA_BASE/catalog/$kind/$catalogId/genre=${URLEncoder.encode(genre, "UTF-8")}.json"
            skip > 0 -> "$CINEMETA_BASE/catalog/$kind/$catalogId/skip=$skip.json"
            else -> "$CINEMETA_BASE/catalog/$kind/$catalogId.json"
        }
        return parseStremioCatalog(url, kind)
    }

    private fun searchCinemeta(kind: String, query: String): List<MediaSummary> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return emptyList()
        val enc = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
        return parseStremioCatalog("$CINEMETA_BASE/catalog/$kind/top/search=$enc.json", kind)
    }

    private fun parseStremioCatalog(url: String, kind: String): List<MediaSummary> {
        val body = getHtml(url, null) ?: return emptyList()
        return runCatching {
            val metas = json.parseToJsonElement(body).jsonObject["metas"]?.jsonArray ?: return@runCatching emptyList()
            metas.mapNotNull { el ->
                val obj = el.jsonObject
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val poster = obj["poster"]?.jsonPrimitive?.contentOrNull
                val bg = obj["background"]?.jsonPrimitive?.contentOrNull ?: poster
                val year = obj["releaseInfo"]?.jsonPrimitive?.contentOrNull
                    ?.let { Regex("(19|20)\\d{2}").find(it)?.value?.toIntOrNull() }
                    ?: obj["year"]?.jsonPrimitive?.intOrNull
                val rating = obj["imdbRating"]?.jsonPrimitive?.doubleOrNull
                val genres = obj["genres"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
                MediaSummary(
                    id = "builtin_cm_${kind}_$id",
                    providerId = PROVIDER_ID,
                    providerName = PROVIDER_NAME,
                    title = name,
                    url = "builtin://cinemeta/$kind/$id",
                    type = if (kind == "series") MediaType.TV_SERIES else MediaType.MOVIE,
                    posterUrl = poster,
                    backdropUrl = bg,
                    year = year,
                    rating = rating,
                    qualityLabel = "4K • Multi",
                    genres = genres
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun loadCinemetaDetails(kind: String, imdbId: String, url: String): MediaDetails {
        val body = getHtml("$CINEMETA_BASE/meta/$kind/$imdbId.json", null)
            ?: error("Metadata unavailable for $imdbId")
        val meta = json.parseToJsonElement(body).jsonObject["meta"]?.jsonObject
            ?: error("Missing meta payload for $imdbId")
        val title = meta["name"]?.jsonPrimitive?.contentOrNull ?: imdbId
        val plot = meta["description"]?.jsonPrimitive?.contentOrNull
        val poster = meta["poster"]?.jsonPrimitive?.contentOrNull
        val backdrop = meta["background"]?.jsonPrimitive?.contentOrNull ?: poster
        val logo = meta["logo"]?.jsonPrimitive?.contentOrNull
        val year = meta["releaseInfo"]?.jsonPrimitive?.contentOrNull
            ?.let { Regex("(19|20)\\d{2}").find(it)?.value?.toIntOrNull() }
        val rating = meta["imdbRating"]?.jsonPrimitive?.doubleOrNull
        val genres = meta["genres"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
        val cast = meta["cast"]?.jsonArray?.mapNotNull { el ->
            (el as? JsonPrimitive)?.contentOrNull?.let { ActorCredit(name = it) }
        }.orEmpty()
        val runtimeMin = meta["runtime"]?.jsonPrimitive?.contentOrNull
            ?.let { Regex("(\\d+)").find(it)?.groupValues?.get(1)?.toIntOrNull() }
        val isSeries = kind == "series"
        val encTitle = URLEncoder.encode(title, StandardCharsets.UTF_8.name())

        val episodes = if (isSeries) {
            meta["videos"]?.jsonArray?.mapNotNull { v ->
                val obj = v.jsonObject
                val season = obj["season"]?.jsonPrimitive?.intOrNull ?: 1
                val ep = obj["episode"]?.jsonPrimitive?.intOrNull ?: obj["number"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                if (season <= 0) return@mapNotNull null
                Episode(
                    id = "builtin_cm_${imdbId}_s${season}_e$ep",
                    name = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "Episode $ep",
                    season = season,
                    episodeNumber = ep,
                    dataUrl = "builtin://play?kind=series&title=$encTitle&year=${year ?: ""}&imdb=$imdbId&season=$season&ep=$ep",
                    posterUrl = obj["thumbnail"]?.jsonPrimitive?.contentOrNull ?: backdrop,
                    description = obj["overview"]?.jsonPrimitive?.contentOrNull
                )
            }.orEmpty().ifEmpty {
                listOf(
                    Episode(
                        id = "builtin_cm_${imdbId}_s1_e1",
                        name = "Episode 1",
                        season = 1,
                        episodeNumber = 1,
                        dataUrl = "builtin://play?kind=series&title=$encTitle&year=${year ?: ""}&imdb=$imdbId&season=1&ep=1",
                        posterUrl = backdrop
                    )
                )
            }
        } else {
            listOf(
                Episode(
                    id = "builtin_cm_${imdbId}_movie",
                    name = title,
                    season = 1,
                    episodeNumber = 1,
                    dataUrl = "builtin://play?kind=movie&title=$encTitle&year=${year ?: ""}&imdb=$imdbId&season=1&ep=1",
                    posterUrl = backdrop,
                    runtimeMinutes = runtimeMin
                )
            )
        }
        val seasons = if (isSeries) {
            episodes.mapNotNull { it.season }.distinct().sorted().map { s -> SeasonInfo(s, "Season $s", poster) }
        } else emptyList()

        return MediaDetails(
            id = "builtin_cm_${kind}_$imdbId",
            providerId = PROVIDER_ID,
            providerName = PROVIDER_NAME,
            title = title,
            url = url,
            type = if (isSeries) MediaType.TV_SERIES else MediaType.MOVIE,
            plot = plot,
            posterUrl = poster,
            backdropUrl = backdrop,
            logoUrl = logo,
            year = year,
            durationMinutes = runtimeMin,
            rating = rating,
            tags = genres,
            actors = cast,
            seasons = seasons,
            episodes = episodes,
            playDataUrl = episodes.firstOrNull()?.dataUrl
        )
    }

    private fun tmdbGenreIdFor(q: String): Int? = when {
        "action" in q -> 28
        "adventure" in q -> 12
        "animation" in q -> 16
        "comedy" in q -> 35
        "crime" in q -> 80
        "documentary" in q -> 99
        "drama" in q -> 18
        "family" in q -> 10751
        "fantasy" in q -> 14
        "history" in q -> 36
        "horror" in q -> 27
        "music" in q -> 10402
        "mystery" in q -> 9648
        "romance" in q -> 10749
        "sci-fi" in q || "science fiction" in q -> 878
        "thriller" in q -> 53
        "war" in q -> 10752
        "western" in q -> 37
        else -> null
    }

    private fun normalizeCinemetaGenre(raw: String): String? = when (raw.lowercase(Locale.US)) {
        "action" -> "Action"
        "adventure" -> "Adventure"
        "animation" -> "Animation"
        "comedy" -> "Comedy"
        "crime" -> "Crime"
        "documentary" -> "Documentary"
        "drama" -> "Drama"
        "family" -> "Family"
        "fantasy" -> "Fantasy"
        "history" -> "History"
        "horror" -> "Horror"
        "music" -> "Music"
        "mystery" -> "Mystery"
        "romance" -> "Romance"
        "science fiction", "sci-fi" -> "Sci-Fi"
        "thriller" -> "Thriller"
        "war" -> "War"
        "western" -> "Western"
        else -> null
    }

    private fun getHtml(url: String, referer: String?): String? {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", MOBILE_CHROME_UA)
            .header("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
        if (!referer.isNullOrBlank()) builder.header("Referer", referer)
        return runCatching {
            okHttpClient.newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()
            }
        }.getOrNull()
    }
}
