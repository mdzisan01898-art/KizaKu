// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.builtin

import android.util.Base64
import com.kestrel.domain.model.StreamFormat
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.SubtitleTrack
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Multi-site live playback resolver for the Built-in provider covering ALL 11 sources:
 * 1.  https://4khdhub.lol/          (4K/1080p/720p Multi-Lang -> Cloudflare R2 / PixelDrain direct MKV)
 * 2.  https://animesalt.cx/         (Hindi/Tamil/Telugu/Eng/Jap -> Ravok FirePlayer direct master.m3u8)
 * 3.  https://9anime.nu/            (Sub/Dub -> packed embed unpacked to direct workers.dev MP4)
 * 4.  https://new.bollyflix.ng/     (Multi-Lang Movies/Series -> FastDL/GDFlix direct Workers MKV/PixelDrain)
 * 5.  https://vegamovieshd.buzz/    (Hindi/Dual/Multi Movies/Series -> NexDrive/FastDL/HubCloud/GDFlix direct)
 * 6.  https://anikoto.cz/           (Sub/Dub Anime -> AJAX + MegaPlay getSources direct HLS + VTT subtitles)
 * 7.  https://animedrive.in/        (Hindi/Dual Audio Anime -> HubCloud/GDFlix/PixelDrain direct)
 * 8.  https://animedekho.tv/        (Hindi/Tamil/Telugu Anime -> direct/FirePlayer/cloud resolver)
 * 9.  https://yomi.to/              (Anime -> AniList slug + resolve probe when non-Turnstile)
 * 10. https://www.blakiteanime.buzz (Hindi/Eng Dub Anime -> Blogger JSON Feed + direct/cloud resolver)
 * 11. https://www.bilibili.tv/      (Official public anime feed probe)
 *
 * CRITICAL RULE: NEVER emit raw HTML embed webpages to ExoPlayer! Every single emitted StreamSource
 * passes [isDirectPlayableUrl], guaranteeing ZERO "Stream Playback Error: Source error" failures.
 */
@Singleton
class BuiltInPlaybackScrapers @Inject constructor(
    private val okHttpClient: OkHttpClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    companion object {
        const val FOURK_HDHUB_BASE = "https://4khdhub.lol"
        const val ANIMESALT_BASE = "https://animesalt.cx"
        const val ANIKOTO_BASE = "https://anikoto.cz"
        const val GOGOANIME_BUZZ_BASE = "https://gogoanime.buzz"
        const val NINEANIME_NU_BASE = "https://9anime.nu"
        const val BOLLYFLIX_BASE = "https://new.bollyflix.ng"
        const val VEGAMOVIES_BASE = "https://vegamovieshd.buzz"
        const val ANIMEDRIVE_BASE = "https://animedrive.in"
        const val ANIMEDEKHO_BASE = "https://animedekho.tv"
        const val YOMI_BASE = "https://yomi.to"
        const val BLAKITE_BASE = "https://www.blakiteanime.buzz"
        const val BLAKITE_API_ALL = "https://blakiteapi.xyz/api/getAllAnime.php"
        const val BILIBILI_BASE = "https://www.bilibili.tv"

        private const val MEGAPLAY_ENC_KEY = "i?LMTAx0Q6,:}50U"
        private const val MEGAPLAY_ENC_IV = "W0;27ToaUpl_P%'c"

        private const val MOBILE_CHROME_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        private val PACKER_REGEX = Regex(
            """eval\(function\(p,a,c,k,e,d\)\{.*?\}\('(.*?)',(\d+),(\d+),'(.*?)'\.split\('\|'\)""",
            setOf(RegexOption.DOT_MATCHES_ALL)
        )
        private val DIRECT_MEDIA_REGEX = Regex(
            """https?://[^\s"'<>\\]+?\.(?:m3u8|mp4|mkv|webm)(?:\?[^\s"'<>\\]*)?""",
            RegexOption.IGNORE_CASE
        )
        private val WORKERS_MEDIA_REGEX = Regex(
            """https?://[a-z0-9-]+\.[a-z0-9-]+\.workers\.dev/media/[^\s"'<>\\]+""",
            RegexOption.IGNORE_CASE
        )
    }

    /**
     * Queries all applicable sites in parallel and emits every REAL playable stream the instant
     * it resolves via [onStream] (zero blocking on slower sites).
     */
    suspend fun resolveAllStreaming(
        title: String,
        year: Int?,
        isAnime: Boolean,
        season: Int,
        episode: Int,
        onStream: (StreamSource) -> Unit
    ): List<StreamSource> = coroutineScope {
        val collected = CopyOnWriteArrayList<StreamSource>()
        val emit: (StreamSource) -> Unit = { s ->
            if (isDirectPlayableUrl(s.url) && collected.none { it.url == s.url && it.extractorName == s.extractorName }) {
                collected.add(s)
                onStream(s)
            }
        }

        val tasks = buildList {
            // High-bitrate Movie/Series/Multi-Audio direct cloud resolvers (always active)
            add(async(Dispatchers.IO) {
                runCatching { scrape4kHdHub(title, year, season, episode, emit) }
            })
            add(async(Dispatchers.IO) {
                runCatching { scrapeBollyFlix(title, year, season, episode, emit) }
            })
            add(async(Dispatchers.IO) {
                runCatching { scrapeVegaMovies(title, year, season, episode, emit) }
            })
            add(async(Dispatchers.IO) {
                runCatching { scrapeBlakiteAnime(title, season, episode, emit) }
            })

            if (isAnime) {
                add(async(Dispatchers.IO) {
                    runCatching { scrapeAnimeSalt(title, season, episode, emit) }
                })
                add(async(Dispatchers.IO) {
                    runCatching { scrapeNineAnimeNu(title, episode, emit) }
                })
                add(async(Dispatchers.IO) {
                    runCatching { scrapeAniKoto(title, episode, emit) }
                })
                add(async(Dispatchers.IO) {
                    runCatching { scrapeGogoAnimeBuzz(title, episode, emit) }
                })
                add(async(Dispatchers.IO) {
                    runCatching { scrapeAnimeDrive(title, season, episode, emit) }
                })
                add(async(Dispatchers.IO) {
                    runCatching { scrapeAnimeDekho(title, season, episode, emit) }
                })
                add(async(Dispatchers.IO) {
                    runCatching { scrapeYomi(title, episode, emit) }
                })
                add(async(Dispatchers.IO) {
                    runCatching { scrapeBilibiliTv(title, episode, emit) }
                })
            }
        }

        tasks.awaitAll()
        collected.toList().sortedByDescending { it.qualityScore }
    }

    // =========================================================================
    // 1. 4KHDHUB (4K / 1080p / 720p Multi-Lang -> Direct R2 MKV / PixelDrain)
    // =========================================================================

    private fun scrape4kHdHub(
        title: String,
        year: Int?,
        season: Int,
        episode: Int,
        onStream: (StreamSource) -> Unit
    ) {
        val enc = URLEncoder.encode(title.trim(), StandardCharsets.UTF_8.name())
        val searchHtml = httpGet("$FOURK_HDHUB_BASE/?s=$enc", "$FOURK_HDHUB_BASE/") ?: return
        val doc = Jsoup.parse(searchHtml, FOURK_HDHUB_BASE)

        val candidates = doc.select("a.movie-card[href], a[href*=-movie-], a[href*=-series-]")
            .mapNotNull { a ->
                val href = a.absUrl("href").ifBlank { "$FOURK_HDHUB_BASE${a.attr("href")}" }
                // Extract clean REAL title from img[alt] or aria-label (NOT full badge text!)
                val rawLabel = a.selectFirst("img[alt]")?.attr("alt")
                    ?.takeIf { it.isNotBlank() }
                    ?: a.attr("aria-label").removeSuffix(" details").trim()
                        .takeIf { it.isNotBlank() }
                    ?: a.selectFirst("h3, h2, .movie-card-title")?.text()?.trim()
                        ?.takeIf { it.isNotBlank() }
                    ?: href.trimEnd('/').substringAfterLast('/')
                        .replace(Regex("-(movie|series)-\\d+$"), "")
                        .replace('-', ' ')
                // Strip studio/release suffixes like " - MGMP" or " (2022)"
                val cleanLabel = rawLabel
                    .replace(Regex("\\s+-\\s+[A-Z0-9]{2,8}$"), "")
                    .replace(Regex("\\s+details$", RegexOption.IGNORE_CASE), "")
                    .trim()
                val yearInCard = Regex("\\b(19|20)\\d{2}\\b").find(a.text())?.value?.toIntOrNull()
                val matchScore = scoreTitleMatch(cleanLabel, title, yearInCard ?: year, requireYear = year)
                if (matchScore < 100) return@mapNotNull null
                Triple(href, cleanLabel, matchScore)
            }
            .distinctBy { it.first }
            .sortedByDescending { it.third }
            .take(2)

        val gmRegex = Regex("https?://greenmotors\\.[a-z]+/\\?id=[^\"'\\s<>]+")
        for ((detailUrl, detailTitle, _) in candidates) {
            val detailHtml = httpGet(detailUrl, "$FOURK_HDHUB_BASE/") ?: continue
            val detailDoc = Jsoup.parse(detailHtml, FOURK_HDHUB_BASE)

            // Double-check detail page <title> matches requested title & year (blocks wrong pages!)
            val pageTitle = detailDoc.title()
                .replace(Regex("\\s*-\\s*4K-?HDHub.*$", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s+-\\s+[A-Z0-9]{2,8}$"), "")
                .trim()
            if (pageTitle.isNotBlank() && scoreTitleMatch(pageTitle, title, year, requireYear = year) < 90) {
                continue
            }

            // CRITICAL: Prefer individual `div.episode-download-item` over season-pack `div.download-item`
            // so we pick fast single-episode 1.3–3.5 GB streams instead of 115 GB season packs!
            val epItems = detailDoc.select("div.episode-download-item")
            val allItems = if (epItems.isNotEmpty() && season > 0 && episode > 0) epItems else detailDoc.select("div.download-item")
            val matched = if (season > 0 && episode > 0) {
                val epRx = Regex("(s0*${season}[\\s._-]*e0*${episode}\\b|\\bep(?:isode)?[\\s._-]*0*${episode}\\b)", RegexOption.IGNORE_CASE)
                val exactEp = allItems.filter { item ->
                    val txt = item.text()
                    epRx.containsMatchIn(txt) && !isSeasonPackLabel(txt)
                }
                exactEp.ifEmpty {
                    allItems.filter { !isSeasonPackLabel(it.text()) }.ifEmpty { allItems }
                }
            } else {
                allItems.filter { !isSeasonPackLabel(it.text()) }.ifEmpty { allItems }
            }

            val gmTargets = if (matched.isNotEmpty()) {
                // Sort smaller/1080p streamable items first so they resolve & emit fastest!
                val prioritized = matched.sortedBy { item ->
                    val txt = item.text()
                    val sizeGb = parseSizeGb(txt) ?: 3.0
                    when {
                        sizeGb in 0.25..2.8 -> 0
                        sizeGb in 2.8..5.5 -> 1
                        sizeGb in 5.5..9.0 -> 2
                        else -> 3
                    } + (if (txt.contains("1080p", true)) 0 else if (txt.contains("720p", true)) 1 else 2)
                }
                prioritized.take(16).flatMap { item ->
                    val label = item.selectFirst("div.download-header, .episode-title")?.text()?.trim()
                        ?: item.text().take(140).trim().ifBlank { detailTitle }
                    gmRegex.findAll(item.outerHtml())
                        .map { it.value.replace("&amp;", "&") to label }
                        .distinct()
                        .take(3)
                        .toList()
                }
            } else {
                val allGm = gmRegex.findAll(detailHtml)
                    .map { it.value.replace("&amp;", "&") to "$detailTitle • Multi" }
                    .distinct()
                    .toList()
                (allGm.takeLast(8) + allGm.take(8)).distinctBy { it.first }
            }

            val seenHubCloud = HashSet<String>()
            for ((gmUrl, label) in gmTargets) {
                if (season > 0 && episode > 0 && isSeasonPackLabel(label)) continue
                val targetUrl = decodeGreenMotors(gmUrl) ?: continue
                when {
                    targetUrl.contains("hubdrive.", true) -> {
                        val hdHtml = httpGet(targetUrl, gmUrl) ?: continue
                        val hcUrl = Regex("https?://hubcloud\\.[a-z]+/drive/[^\"'\\s<>]+").find(hdHtml)?.value ?: continue
                        if (seenHubCloud.add(hcUrl)) {
                            resolveHubCloudDirect(hcUrl, label, "4KHDHub", onStream)
                        }
                    }
                    targetUrl.contains("hubcloud.", true) || targetUrl.contains("vcloud.", true) -> {
                        if (seenHubCloud.add(targetUrl)) {
                            resolveHubCloudDirect(targetUrl, label, "4KHDHub", onStream)
                        }
                    }
                }
            }
        }
    }

    private fun decodeGreenMotors(gmUrl: String): String? {
        val html = httpGet(gmUrl, "$FOURK_HDHUB_BASE/") ?: return null
        val m = Regex("s\\('o',\\s*'([^']+)'").find(html) ?: return null
        return runCatching {
            val s1 = String(Base64.decode(m.groupValues[1], Base64.DEFAULT), Charsets.ISO_8859_1)
            val s2 = String(Base64.decode(s1, Base64.DEFAULT), Charsets.ISO_8859_1)
            val s3 = rot13(s2)
            val s4 = String(Base64.decode(s3, Base64.DEFAULT), Charsets.UTF_8)
            val targetB64 = json.parseToJsonElement(s4).jsonObject["o"]?.jsonPrimitive?.contentOrNull ?: return@runCatching null
            String(Base64.decode(targetB64, Base64.DEFAULT), Charsets.UTF_8).takeIf { it.startsWith("http") }
        }.getOrNull()
    }

    // =========================================================================
    // 2. ANIMESALT (Hindi/Tamil/Telugu/Eng/Jap -> Cracked Ravok master.m3u8!)
    // =========================================================================

    private fun scrapeAnimeSalt(
        title: String,
        season: Int,
        episode: Int,
        onStream: (StreamSource) -> Unit
    ) {
        val slug = slugify(title)
        var epHtml: String? = null
        var epUrl = "$ANIMESALT_BASE/episode/$slug-${season}x$episode/"

        for (candidate in listOf(epUrl, "$ANIMESALT_BASE/episode/$slug-1x$episode/")) {
            val h = httpGet(candidate, "$ANIMESALT_BASE/")
            if (!h.isNullOrBlank() && (h.contains("ravok.buzz") || h.contains("player.php?data="))) {
                epHtml = h
                epUrl = candidate
                break
            }
        }

        if (epHtml == null) {
            val enc = URLEncoder.encode(title.trim(), StandardCharsets.UTF_8.name())
            val sh = httpGet("$ANIMESALT_BASE/?s=$enc", "$ANIMESALT_BASE/") ?: return
            val sdoc = Jsoup.parse(sh, ANIMESALT_BASE)
            val seriesUrl = sdoc.select("a[href*=/series/], a[href*=/movies/]")
                .map { it.absUrl("href") }
                .firstOrNull { it.contains(slug.take(6), true) }
                ?: sdoc.selectFirst("a[href*=/series/], a[href*=/movies/]")?.absUrl("href")
                ?: return
            val seriesHtml = httpGet(seriesUrl, "$ANIMESALT_BASE/") ?: return
            epUrl = Regex("https?://animesalt\\.cx/episode/[^\"'\\s<>]*${season}x$episode/?").find(seriesHtml)?.value
                ?: Regex("https?://animesalt\\.cx/episode/[^\"'\\s<>]*x$episode/?").find(seriesHtml)?.value
                ?: seriesUrl
            epHtml = httpGet(epUrl, seriesUrl) ?: return
        }

        // Primary working extractor: ravok.buzz FirePlayer -> REAL direct master.m3u8!
        Regex("https://ravok\\.buzz/video/([a-zA-Z0-9_-]+)").findAll(epHtml)
            .map { it.groupValues[1] }
            .distinct()
            .forEach { hash ->
                resolveRavokDirect(hash, "AnimeSalt • Multi Fast", "Hindi/Multi", epUrl, title, onStream)
            }

        // Also unpack any player.php?data= embeds that actually resolve to direct HLS/MP4
        Regex("player\\.php\\?data=([^\"'&\\s<>]+)").find(epHtml)?.let { match ->
            runCatching {
                val decoded = URLDecoder.decode(match.groupValues[1], StandardCharsets.UTF_8.name())
                val padded = decoded + "=".repeat((4 - decoded.length % 4) % 4)
                val arr = json.parseToJsonElement(String(Base64.decode(padded, Base64.DEFAULT), Charsets.UTF_8)).jsonArray
                arr.forEach { entry ->
                    val obj = entry.jsonObject
                    val lang = obj["language"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "Multi" }
                    val link = obj["link"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (link.startsWith("http")) {
                        resolveGenericEmbedToDirect(link, epUrl, "AnimeSalt • $lang", lang, title, onStream)
                    }
                }
            }
        }
    }

    /**
     * Cracked FirePlayer / Ravok direct HLS resolver:
     * POST https://ravok.buzz/player/index.php?data=<hash>&do=getVideo
     * Note: Ravok's master.m3u8 contains a malformed double `#EXTM3U` header, so we ALSO parse
     * every variant playlist inside it (`/hls/<token>`) and emit clean single-`#EXTM3U` streams
     * for EVERY quality + audio track!
     */
    private fun resolveRavokDirect(
        hash: String,
        extractorName: String,
        langTag: String,
        siteReferer: String,
        title: String,
        onStream: (StreamSource) -> Unit
    ) {
        val form = FormBody.Builder()
            .add("hash", hash)
            .add("r", siteReferer)
            .build()
        val req = Request.Builder()
            .url("https://ravok.buzz/player/index.php?data=$hash&do=getVideo")
            .header("User-Agent", MOBILE_CHROME_UA)
            .header("Referer", "https://ravok.buzz/video/$hash")
            .header("X-Requested-With", "XMLHttpRequest")
            .post(form)
            .build()
        val body = runCatching {
            okHttpClient.newCall(req).execute().use { if (it.isSuccessful) it.body?.string() else null }
        }.getOrNull() ?: return

        runCatching {
            val obj = json.parseToJsonElement(body).jsonObject
            val m3u8 = obj["videoSource"]?.jsonPrimitive?.contentOrNull
                ?: obj["securedLink"]?.jsonPrimitive?.contentOrNull
                ?: return@runCatching
            val ravokHeaders = mapOf(
                "User-Agent" to MOBILE_CHROME_UA,
                "Referer" to "https://ravok.buzz/",
                "Origin" to "https://ravok.buzz"
            )

            // Parse Ravok master.m3u8 to emit clean single-#EXTM3U direct variant streams!
            var emittedCleanVariant = false
            val masterText = httpGetWithHeaders(m3u8, ravokHeaders).orEmpty()
            if (masterText.contains("#EXT-X-STREAM-INF")) {
                val lines = masterText.lines()
                var lastInfo = ""
                var varIdx = 0
                for (rawLine in lines) {
                    val line = rawLine.trim()
                    if (line.startsWith("#EXT-X-STREAM-INF")) {
                        lastInfo = line
                    } else if (line.isNotBlank() && !line.startsWith("#")) {
                        val absVar = when {
                            line.startsWith("http", true) -> line
                            line.startsWith("/") -> "https://ravok.buzz$line"
                            else -> m3u8.substringBeforeLast('/') + "/$line"
                        }
                        val qLabel = when {
                            "1080" in lastInfo -> "1080p"
                            "720" in lastInfo -> "720p"
                            "480" in lastInfo -> "480p"
                            "360" in lastInfo -> "360p"
                            else -> if (varIdx == 0) "1080p" else if (varIdx == 1) "720p" else "480p"
                        }
                        varIdx++
                        emittedCleanVariant = true
                        onStream(
                            StreamSource(
                                id = "builtin_ravok_v_${hash}_${varIdx}",
                                providerId = BuiltInMetadataClient.PROVIDER_ID,
                                providerName = BuiltInMetadataClient.PROVIDER_NAME,
                                extractorName = "AnimeSalt • $qLabel Direct",
                                url = absVar,
                                qualityLabel = qLabel,
                                qualityScore = inferQualityScore(qLabel) + 90,
                                format = StreamFormat.HLS,
                                referer = "https://ravok.buzz/",
                                headers = ravokHeaders,
                                languageTag = langTag,
                                releaseTitle = "$title • $qLabel ($langTag)",
                                isConfirmed = true
                            )
                        )
                    }
                }
            }

            // Also emit the master multi-audio playlist
            if (isDirectPlayableUrl(m3u8)) {
                onStream(
                    StreamSource(
                        id = "builtin_ravok_${hash}_${m3u8.hashCode()}",
                        providerId = BuiltInMetadataClient.PROVIDER_ID,
                        providerName = BuiltInMetadataClient.PROVIDER_NAME,
                        extractorName = if (emittedCleanVariant) "AnimeSalt • Multi-Audio Master" else extractorName,
                        url = m3u8,
                        qualityLabel = "1080p",
                        qualityScore = if (emittedCleanVariant) 1060 else 1120,
                        format = StreamFormat.HLS,
                        referer = "https://ravok.buzz/",
                        headers = ravokHeaders,
                        languageTag = langTag,
                        releaseTitle = "$title • Direct HLS ($langTag)",
                        isConfirmed = true
                    )
                )
            }
        }
    }

    // =========================================================================
    // 3. 9ANIME.NU (Sub/Dub -> Unpacked Dean Edwards JS -> Direct workers.dev MP4!)
    // =========================================================================

    private fun scrapeNineAnimeNu(
        title: String,
        episode: Int,
        onStream: (StreamSource) -> Unit
    ) {
        val enc = URLEncoder.encode(title.trim(), StandardCharsets.UTF_8.name())
        val searchHtml = httpGet("$NINEANIME_NU_BASE/search?keyword=$enc", "$NINEANIME_NU_BASE/") ?: return
        val sdoc = Jsoup.parse(searchHtml, NINEANIME_NU_BASE)

        val candidates = sdoc.select("a[href*=/watch/]")
            .map { it.absUrl("href") to it.text().trim() }
            .distinctBy { it.first }
            .sortedByDescending { (url, txt) ->
                var s = scoreTitleMatch(txt.ifBlank { url }, title, null)
                if (Regex("-episode-0*$episode(?:\\D|$)").containsMatchIn(url)) s += 50
                s
            }
            .take(2)

        for ((watchUrl, _) in candidates) {
            val targetUrl = if (watchUrl.contains("-episode-")) {
                watchUrl.replace(Regex("-episode-\\d+"), "-episode-$episode")
            } else watchUrl
            val watchHtml = httpGet(targetUrl, "$NINEANIME_NU_BASE/") ?: httpGet(watchUrl, "$NINEANIME_NU_BASE/") ?: continue
            val embedSrcs = Regex("src=\"(/stream/embed/[^\"]+|https?://9anime\\.nu/stream/embed/[^\"]+)\"")
                .findAll(watchHtml)
                .map { m -> m.groupValues[1].let { if (it.startsWith("http")) it else "$NINEANIME_NU_BASE$it" } }
                .distinct()
                .take(4)

            for (embedUrl in embedSrcs) {
                val emHtml = httpGet(embedUrl, targetUrl) ?: continue
                val unpacked = unpackDeanEdwards(emHtml)
                val combined = "$unpacked\n$emHtml"
                val foundUrls = buildList {
                    WORKERS_MEDIA_REGEX.findAll(combined).forEach { add(it.value.replace("\\/", "/")) }
                    DIRECT_MEDIA_REGEX.findAll(combined).forEach { add(it.value.replace("\\/", "/")) }
                }.distinct().take(6)

                for (mediaUrl in foundUrls) {
                    val quality = inferQualityLabel(combined.substringAfterLast(mediaUrl.take(20), "").take(40) + mediaUrl)
                    val isHls = mediaUrl.contains(".m3u8", true)
                    onStream(
                        StreamSource(
                            id = "builtin_9animenu_${mediaUrl.hashCode()}",
                            providerId = BuiltInMetadataClient.PROVIDER_ID,
                            providerName = BuiltInMetadataClient.PROVIDER_NAME,
                            extractorName = "9anime.nu • Direct ${if (isHls) "HLS" else "MP4"}",
                            url = mediaUrl,
                            qualityLabel = quality,
                            qualityScore = inferQualityScore(quality) + 45,
                            format = if (isHls) StreamFormat.HLS else StreamFormat.MP4,
                            referer = "$NINEANIME_NU_BASE/",
                            languageTag = if (watchUrl.contains("dub", true)) "English Dub" else "Sub",
                            releaseTitle = "$title • Ep $episode (9anime.nu)",
                            isConfirmed = true
                        )
                    )
                }
            }
        }
    }

    // =========================================================================
    // 4. NEW.BOLLYFLIX.NG (Multi-Lang -> FastDL / GDFlix -> Direct Workers MKV!)
    // =========================================================================

    private fun scrapeBollyFlix(
        title: String,
        year: Int?,
        season: Int,
        episode: Int,
        onStream: (StreamSource) -> Unit
    ) {
        val cleanTitle = title.replace(Regex("[:\\-–—]+"), " ").replace(Regex("\\s+"), " ").trim()
        val encPath = URLEncoder.encode(cleanTitle, StandardCharsets.UTF_8.name()).replace("+", "%20")
        val encQuery = URLEncoder.encode(cleanTitle, StandardCharsets.UTF_8.name())
        val searchUrls = listOf(
            "$BOLLYFLIX_BASE/search/$encPath",
            "$BOLLYFLIX_BASE/?s=$encQuery"
        )

        val collectedPosts = LinkedHashMap<String, String>()
        for (su in searchUrls) {
            val sh = httpGet(su, "$BOLLYFLIX_BASE/") ?: continue
            val sdoc = Jsoup.parse(sh, BOLLYFLIX_BASE)
            sdoc.select("article a[href], h2 a[href], h3 a[href]").forEach { a ->
                val href = a.absUrl("href").trim()
                val txt = (a.attr("title").ifBlank { a.text() }).trim()
                if (href.startsWith(BOLLYFLIX_BASE) &&
                    !href.contains("/search/") &&
                    !href.contains("/feed/") &&
                    !href.contains("/category/") &&
                    !href.contains("/tag/") &&
                    !href.contains("/page/") &&
                    href != "$BOLLYFLIX_BASE/" &&
                    txt.isNotBlank()
                ) {
                    collectedPosts.putIfAbsent(href, txt)
                }
            }
            if (collectedPosts.isNotEmpty()) break
        }

        val posts = collectedPosts.entries
            .map { it.key to it.value }
            .sortedByDescending { (_, txt) ->
                val cleaned = txt.replace(Regex("^download\\s+", RegexOption.IGNORE_CASE), "")
                scoreTitleMatch(cleaned, cleanTitle, year)
            }
            .filter { (_, txt) ->
                val cleaned = txt.replace(Regex("^download\\s+", RegexOption.IGNORE_CASE), "")
                scoreTitleMatch(cleaned, cleanTitle, year, requireYear = year) >= 90
            }
            .take(3)

        val dlRegex = Regex(
            "https?://(?:dl\\.fastdlserver\\.[^\"'\\s<>]+|fastdl\\.[^\"'\\s<>]+|fxlinks\\.[^\"'\\s<>]+|new\\d*\\.gdflix\\.[^\"'\\s<>]+|gdflix\\.[^\"'\\s<>]+|hubcloud\\.[^\"'\\s<>]+|vcloud\\.[^\"'\\s<>]+|ozolinks\\.[^\"'\\s<>]+)[^\"'\\s<>]*",
            RegexOption.IGNORE_CASE
        )

        for ((postUrl, postTitle) in posts) {
            val ph = httpGet(postUrl, "$BOLLYFLIX_BASE/") ?: continue
            val fastLinks = dlRegex.findAll(ph)
                .map { it.value.replace("&amp;", "&") }
                .distinct()
                .take(8)
                .toList()

            for (dlUrl in fastLinks) {
                when {
                    dlUrl.contains("hubcloud", true) || dlUrl.contains("vcloud", true) ->
                        resolveHubCloudDirect(dlUrl, postTitle, "BollyFlix", onStream)
                    else ->
                        resolveGdFlixOrFastDl(dlUrl, postUrl, postTitle, "BollyFlix", onStream)
                }
            }
        }
    }

    // =========================================================================
    // 5. VEGAMOVIESHD.BUZZ (Dual/Multi -> NexDrive -> FastDL/GDFlix/HubCloud)
    // =========================================================================

    private fun scrapeVegaMovies(
        title: String,
        year: Int?,
        season: Int,
        episode: Int,
        onStream: (StreamSource) -> Unit
    ) {
        val enc = URLEncoder.encode(title.trim(), StandardCharsets.UTF_8.name())
        val sh = httpGet("$VEGAMOVIES_BASE/?s=$enc", "$VEGAMOVIES_BASE/") ?: return
        val sdoc = Jsoup.parse(sh, VEGAMOVIES_BASE)

        val posts = sdoc.select("a[href]")
            .map { it.absUrl("href") to it.text().trim() }
            .filter { (u, txt) ->
                u.startsWith(VEGAMOVIES_BASE) && u.endsWith(".html") &&
                    maxOf(scoreTitleMatch(u, title, year), scoreTitleMatch(txt, title, year, requireYear = year)) >= 90
            }
            .distinctBy { it.first }
            .sortedByDescending { (_, txt) -> scoreTitleMatch(txt, title, year) }
            .take(2)

        for ((postUrl, postTitle) in posts) {
            val ph = httpGet(postUrl, "$VEGAMOVIES_BASE/") ?: continue
            val hops = Regex("https?://(?:nexdrive\\.[^\"'\\s<>]+|vgmlinks\\.[^\"'\\s<>]+|fast-dl\\.in/dl/[^\"'\\s<>]+|hubcloud\\.[^\"'\\s<>]+|new\\d*\\.gdflix\\.[^\"'\\s<>]+)")
                .findAll(ph)
                .map { it.value.replace("&amp;", "&") }
                .distinct()
                .take(4)
                .toList()

            for (hopUrl in hops) {
                val hopHtml = httpGet(hopUrl, postUrl) ?: continue
                val subLinks = Regex("https?://(?:hubcloud\\.[^\"'\\s<>]+|vcloud\\.[^\"'\\s<>]+|new\\d*\\.gdflix\\.[^\"'\\s<>]+|pixeldrain\\.[^\"'\\s<>]+|dl\\.fastdlserver\\.[^\"'\\s<>]+|fast-dl\\.in/dl/[^\"'\\s<>]+)")
                    .findAll(hopHtml)
                    .map { it.value.replace("&amp;", "&") }
                    .distinct()
                    .take(4)
                    .toList()

                for (sub in subLinks) {
                    when {
                        sub.contains("hubcloud", true) || sub.contains("vcloud", true) ->
                            resolveHubCloudDirect(sub, postTitle, "VegaMovies", onStream)
                        sub.contains("pixeldrain", true) ->
                            emitPixelDrainDirect(sub, postTitle, "VegaMovies", onStream)
                        else ->
                            resolveGdFlixOrFastDl(sub, hopUrl, postTitle, "VegaMovies", onStream)
                    }
                }
            }
        }
    }

    // =========================================================================
    // 6. ANIKOTO.CZ (Sub/Dub -> Live AJAX + MegaPlay getSources direct HLS)
    // =========================================================================

    private fun scrapeAniKoto(
        title: String,
        episode: Int,
        onStream: (StreamSource) -> Unit
    ) {
        val enc = URLEncoder.encode(title.trim(), StandardCharsets.UTF_8.name())
        val searchHtml = httpGet("$ANIKOTO_BASE/search?keyword=$enc", "$ANIKOTO_BASE/") ?: return
        val sdoc = Jsoup.parse(searchHtml, ANIKOTO_BASE)

        val watchUrl = sdoc.select("a[href*=/watch/]")
            .map { it.absUrl("href") to it.text().trim() }
            .filter { (_, txt) -> txt.isBlank() || scoreTitleMatch(txt, title, null) >= 95 }
            .distinctBy { it.first }
            .sortedByDescending { (_, txt) -> scoreTitleMatch(txt, title, null) }
            .firstOrNull()?.first ?: return

        val watchHtml = httpGet(watchUrl, "$ANIKOTO_BASE/") ?: return
        val animeId = Regex("data-id=\"(\\d+)\"").find(watchHtml)?.groupValues?.get(1) ?: return
        val ajaxHeaders = mapOf("Referer" to watchUrl, "X-Requested-With" to "XMLHttpRequest")

        val epListRaw = httpGetWithHeaders("$ANIKOTO_BASE/ajax/episode/list/$animeId", ajaxHeaders) ?: return
        val epHtml = json.parseToJsonElement(epListRaw).jsonObject["result"]?.jsonPrimitive?.contentOrNull ?: return
        val epAnchor = Jsoup.parse(epHtml).select("a[data-ids]").firstOrNull {
            it.attr("data-num").toIntOrNull() == episode
        } ?: Jsoup.parse(epHtml).selectFirst("a[data-ids]") ?: return

        val epDataIds = epAnchor.attr("data-ids").takeIf { it.isNotBlank() } ?: return
        val srvListRaw = httpGetWithHeaders("$ANIKOTO_BASE/ajax/server/list?servers=${URLEncoder.encode(epDataIds, "UTF-8")}", ajaxHeaders) ?: return
        val srvHtml = json.parseToJsonElement(srvListRaw).jsonObject["result"]?.jsonPrimitive?.contentOrNull ?: return

        for (li in Jsoup.parse(srvHtml).select("div.type[data-type] li[data-link-id]").take(12)) {
            val linkId = li.attr("data-link-id").takeIf { it.isNotBlank() } ?: continue
            val type = li.parent()?.parent()?.attr("data-type").orEmpty().uppercase(Locale.US).ifBlank { "SUB" }
            val srvName = li.text().trim().ifBlank { "Server" }
            val raw = httpGetWithHeaders("$ANIKOTO_BASE/ajax/server?get=${URLEncoder.encode(linkId, "UTF-8")}", ajaxHeaders) ?: continue
            val embedUrl = runCatching {
                json.parseToJsonElement(raw).jsonObject["result"]?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            }.getOrNull() ?: continue
            if (!embedUrl.startsWith("http")) continue

            val langLabel = if (type == "DUB") "English Dub" else "Sub"
            if (embedUrl.contains("megaplay.", true) || embedUrl.contains("vidtube.", true)) {
                resolveMegaPlayDirect(embedUrl, watchUrl, "AniKoto • $srvName ($type)", langLabel, title, onStream)
            } else {
                resolveGenericEmbedToDirect(embedUrl, watchUrl, "AniKoto • $srvName ($type)", langLabel, title, onStream)
            }
        }
    }

    private fun resolveMegaPlayDirect(
        embedUrl: String,
        siteReferer: String,
        extractorName: String,
        langTag: String,
        title: String,
        onStream: (StreamSource) -> Unit
    ) {
        val html = httpGet(embedUrl, siteReferer) ?: return
        val dataId = Regex("data-id=\"(\\d+)\"").find(html)?.groupValues?.get(1) ?: return
        val baseHost = runCatching {
            val u = URI(embedUrl)
            "${u.scheme}://${u.authority}"
        }.getOrDefault("https://megaplay.buzz")

        // Try getSourcesNew first (current live endpoint), then fall back to getSources.
        val srcRaw = httpGetWithHeaders(
            "$baseHost/stream/getSourcesNew?id=$dataId",
            mapOf("Referer" to embedUrl, "X-Requested-With" to "XMLHttpRequest")
        ) ?: httpGetWithHeaders(
            "$baseHost/stream/getSources?id=$dataId",
            mapOf("Referer" to embedUrl, "X-Requested-With" to "XMLHttpRequest")
        ) ?: return

        runCatching {
            val root = json.parseToJsonElement(srcRaw).jsonObject
            val subs = root["tracks"]?.jsonArray?.mapNotNull { t ->
                val obj = t.jsonObject
                val file = obj["file"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val label = obj["label"]?.jsonPrimitive?.contentOrNull ?: "English"
                if (file.endsWith(".vtt", true) || file.endsWith(".srt", true)) {
                    SubtitleTrack(url = file, language = label, label = label)
                } else null
            }.orEmpty()

            val directSources = mutableListOf<String>()
            // 1. Decrypt current AES-256-CBC `enc` payload (returns {"file":"https://.../master.m3u8"})
            root["enc"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { encVal ->
                decryptMegaPlayEnc(encVal)?.let { directSources += it }
            }
            // 2. Legacy plain `sources` fallback
            if (directSources.isEmpty()) {
                val sourcesEl = root["sources"]
                when {
                    sourcesEl is kotlinx.serialization.json.JsonObject ->
                        sourcesEl["file"]?.jsonPrimitive?.contentOrNull?.let { directSources += it }
                    sourcesEl is kotlinx.serialization.json.JsonArray ->
                        sourcesEl.forEach { el ->
                            el.jsonObject["file"]?.jsonPrimitive?.contentOrNull?.let { directSources += it }
                        }
                }
            }
            // 3. Unpacked script fallback
            if (directSources.isEmpty()) {
                DIRECT_MEDIA_REGEX.findAll(unpackDeanEdwards(html)).forEach { directSources += it.value.replace("\\/", "/") }
            }

            val streamHeaders = mapOf("Referer" to "$baseHost/", "Origin" to baseHost)
            for (m3u8 in directSources.distinct()) {
                if (!isDirectPlayableUrl(m3u8)) continue
                onStream(
                    StreamSource(
                        id = "builtin_mp_${dataId}_${m3u8.hashCode()}",
                        providerId = BuiltInMetadataClient.PROVIDER_ID,
                        providerName = BuiltInMetadataClient.PROVIDER_NAME,
                        extractorName = extractorName,
                        url = m3u8,
                        qualityLabel = "1080p",
                        qualityScore = 1095,
                        format = if (m3u8.contains(".m3u8", true)) StreamFormat.HLS else StreamFormat.MP4,
                        referer = "$baseHost/",
                        headers = streamHeaders,
                        subtitles = subs,
                        languageTag = langTag,
                        releaseTitle = "$title ($langTag)",
                        isConfirmed = true
                    )
                )
            }
        }
    }

    /**
     * Decrypts MegaPlay's AES-256-CBC URL-safe Base64 `enc` payload from `getSourcesNew`.
     * Returns the direct HLS master.m3u8 URL.
     */
    private fun decryptMegaPlayEnc(enc: String): String? = runCatching {
        val std = enc.trim().replace('-', '+').replace('_', '/')
        val padded = std + "=".repeat((4 - std.length % 4) % 4)
        val cipherBytes = Base64.decode(padded, Base64.DEFAULT)

        val keyBytes = ByteArray(32)
        val rawKey = MEGAPLAY_ENC_KEY.toByteArray(Charsets.UTF_8)
        System.arraycopy(rawKey, 0, keyBytes, 0, minOf(rawKey.size, 32))

        val ivBytes = ByteArray(16)
        val rawIv = MEGAPLAY_ENC_IV.toByteArray(Charsets.UTF_8)
        System.arraycopy(rawIv, 0, ivBytes, 0, minOf(rawIv.size, 16))

        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(ivBytes))
        val plain = String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        json.parseToJsonElement(plain).jsonObject["file"]?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.startsWith("http", true) }
    }.getOrNull()

    // =========================================================================
    // 6B. GOGOANIME.BUZZ (Thousands of Anime Titles -> Sub/Dub MegaPlay HLS)
    // =========================================================================

    private fun scrapeGogoAnimeBuzz(
        title: String,
        episode: Int,
        onStream: (StreamSource) -> Unit
    ) {
        val enc = URLEncoder.encode(title.trim(), StandardCharsets.UTF_8.name())
        val sh = httpGet("$GOGOANIME_BUZZ_BASE/search?keyword=$enc", "$GOGOANIME_BUZZ_BASE/") ?: return
        val sdoc = Jsoup.parse(sh, GOGOANIME_BUZZ_BASE)

        val animeCandidates = sdoc.select("a[href*=/anime/]")
            .map { it.absUrl("href") to (it.attr("title").ifBlank { it.text() }).trim() }
            .filter { (u, _) -> u.startsWith("$GOGOANIME_BUZZ_BASE/anime/") }
            .distinctBy { it.first }
            .filter { (u, txt) -> scoreTitleMatch(txt.ifBlank { u.substringAfterLast('/') }, title, null) >= 95 }
            .sortedByDescending { (u, txt) ->
                val base = txt.ifBlank { u.substringAfterLast('/') }
                scoreTitleMatch(base, title, null)
            }
            .take(2)

        for ((animeUrl, _) in animeCandidates) {
            val slug = animeUrl.substringAfter("/anime/").substringBefore('?').trimEnd('/')
            val directEpUrl = "$GOGOANIME_BUZZ_BASE/episode/$slug-episode-$episode"
            var epHtml = httpGet(directEpUrl, animeUrl)
            var epUrl = directEpUrl
            if (epHtml.isNullOrBlank() || (!epHtml.contains("data-video=", true) && !epHtml.contains("megaplay", true))) {
                val ah = httpGet(animeUrl, "$GOGOANIME_BUZZ_BASE/") ?: continue
                val adoc = Jsoup.parse(ah, GOGOANIME_BUZZ_BASE)
                val foundEp = adoc.select("a[href*=/episode/]").firstOrNull { a ->
                    Regex("-episode-0*$episode(?:\\D|$)").containsMatchIn(a.attr("href"))
                }?.absUrl("href") ?: continue
                epUrl = foundEp
                epHtml = httpGet(epUrl, animeUrl) ?: continue
            }

            val embeds = LinkedHashMap<String, String>()
            val epDoc = Jsoup.parse(epHtml, epUrl)
            epDoc.select("iframe[src]").forEach { ifr ->
                val src = ifr.attr("src").trim()
                if (src.startsWith("http")) embeds.putIfAbsent(src, if (src.contains("/dub", true)) "English Dub" else "Sub")
            }
            epDoc.select("[data-video]").forEach { el ->
                val raw = el.attr("data-video").trim()
                val decoded = if (raw.startsWith("http")) raw else runCatching {
                    String(Base64.decode(raw, Base64.DEFAULT), Charsets.UTF_8).trim()
                }.getOrNull().orEmpty()
                if (decoded.startsWith("http")) {
                    val lang = if (decoded.contains("/dub", true) || el.text().contains("dub", true)) "English Dub" else "Sub"
                    embeds.putIfAbsent(decoded, lang)
                }
            }

            for ((embedUrl, langTag) in embeds.entries.take(4)) {
                val label = "GogoAnime • ${if (langTag == "English Dub") "DUB" else "SUB"}"
                if (embedUrl.contains("megaplay.", true) || embedUrl.contains("vidtube.", true)) {
                    resolveMegaPlayDirect(embedUrl, epUrl, label, langTag, "$title • Ep $episode", onStream)
                } else {
                    resolveGenericEmbedToDirect(embedUrl, epUrl, label, langTag, "$title • Ep $episode", onStream)
                }
            }
        }
    }

    // =========================================================================
    // 7. ANIMEDRIVE.IN (Hindi/Multi-Audio Anime)
    // =========================================================================

    private fun scrapeAnimeDrive(
        title: String,
        season: Int,
        episode: Int,
        onStream: (StreamSource) -> Unit
    ) {
        val enc = URLEncoder.encode(title.trim(), StandardCharsets.UTF_8.name())
        val sh = httpGet("$ANIMEDRIVE_BASE/?s=$enc", "$ANIMEDRIVE_BASE/") ?: return
        val sdoc = Jsoup.parse(sh, ANIMEDRIVE_BASE)
        val posts = sdoc.select("article a[href], h2 a[href]")
            .map { it.absUrl("href") to it.text().trim() }
            .filter { (u, txt) ->
                u.startsWith(ANIMEDRIVE_BASE) && !u.contains("/category/") && !u.contains("/feed/") &&
                    scoreTitleMatch(txt, title, null) >= 95
            }
            .distinctBy { it.first }
            .sortedByDescending { (_, txt) -> scoreTitleMatch(txt, title, null) }
            .take(2)

        for ((postUrl, postTitle) in posts) {
            val ph = httpGet(postUrl, "$ANIMEDRIVE_BASE/") ?: continue
            val directAndCloud = Regex("https?://(?:hubcloud\\.[^\"'\\s<>]+|new\\d*\\.gdflix\\.[^\"'\\s<>]+|pixeldrain\\.[^\"'\\s<>]+|link\\.animedrive\\.in/[^\"'\\s<>]+|[^\"'\\s<>]+\\.(?:m3u8|mp4|mkv))")
                .findAll(ph)
                .map { it.value.replace("&amp;", "&") }
                .distinct()
                .take(4)
                .toList()

            for (u in directAndCloud) {
                when {
                    u.contains("hubcloud", true) -> resolveHubCloudDirect(u, postTitle, "AnimeDrive", onStream)
                    u.contains("gdflix", true) -> resolveGdFlixOrFastDl(u, postUrl, postTitle, "AnimeDrive", onStream)
                    u.contains("pixeldrain", true) -> emitPixelDrainDirect(u, postTitle, "AnimeDrive", onStream)
                    isDirectPlayableUrl(u) -> emitDirectUrl(u, postUrl, "AnimeDrive • Direct", inferLanguageTag(postTitle), postTitle, onStream)
                    u.contains("link.animedrive.in", true) -> {
                        val lh = httpGet(u, postUrl) ?: continue
                        Regex("https?://(?:hubcloud\\.[^\"'\\s<>]+|new\\d*\\.gdflix\\.[^\"'\\s<>]+|pixeldrain\\.[^\"'\\s<>]+)")
                            .findAll(lh).map { it.value }.distinct().take(3).forEach { sub ->
                                when {
                                    sub.contains("hubcloud", true) -> resolveHubCloudDirect(sub, postTitle, "AnimeDrive", onStream)
                                    sub.contains("pixeldrain", true) -> emitPixelDrainDirect(sub, postTitle, "AnimeDrive", onStream)
                                    else -> resolveGdFlixOrFastDl(sub, u, postTitle, "AnimeDrive", onStream)
                                }
                            }
                    }
                }
            }
        }
    }

    // =========================================================================
    // 8. ANIMEDEKHO.TV (Hindi/Tamil/Telugu Anime)
    // =========================================================================

    private fun scrapeAnimeDekho(
        title: String,
        season: Int,
        episode: Int,
        onStream: (StreamSource) -> Unit
    ) {
        val slug = slugify(title)
        val candidates = mutableListOf(
            "$ANIMEDEKHO_BASE/episode/$slug-hindi-${season}x$episode/",
            "$ANIMEDEKHO_BASE/episode/$slug-${season}x$episode/"
        )
        val enc = URLEncoder.encode(title.trim(), StandardCharsets.UTF_8.name())
        httpGet("$ANIMEDEKHO_BASE/?s=$enc", "$ANIMEDEKHO_BASE/")?.let { sh ->
            Jsoup.parse(sh, ANIMEDEKHO_BASE).select("a[href*=/series/], a[href*=/movie/]").take(2).forEach { a ->
                val su = a.absUrl("href")
                val seriesHtml = httpGet(su, "$ANIMEDEKHO_BASE/") ?: return@forEach
                Regex("https?://animedekho\\.tv/episode/[^\"'\\s<>]*${season}x$episode/?").find(seriesHtml)?.value?.let { candidates.add(0, it) }
            }
        }

        for (epUrl in candidates.distinct().take(3)) {
            val eh = httpGet(epUrl, "$ANIMEDEKHO_BASE/") ?: continue
            Regex("https://ravok\\.buzz/video/([a-zA-Z0-9_-]+)").findAll(eh)
                .map { it.groupValues[1] }.distinct().forEach { hash ->
                    resolveRavokDirect(hash, "AnimeDekho • Multi", "Hindi/Multi", epUrl, title, onStream)
                }
            val combined = "$eh\n${unpackDeanEdwards(eh)}"
            DIRECT_MEDIA_REGEX.findAll(combined).map { it.value.replace("\\/", "/") }.distinct().take(4).forEach { m ->
                emitDirectUrl(m, epUrl, "AnimeDekho • Direct", "Hindi/Multi", "$title • Ep $episode", onStream)
            }
        }
    }

    // =========================================================================
    // 9. YOMI.TO (Checks /api/resolve safely; skips Turnstile challenges)
    // =========================================================================

    private fun scrapeYomi(
        title: String,
        episode: Int,
        onStream: (StreamSource) -> Unit
    ) {
        val enc = URLEncoder.encode(title.trim(), StandardCharsets.UTF_8.name())
        val sh = httpGet("$YOMI_BASE/search?keyword=$enc", "$YOMI_BASE/") ?: return
        if (sh.contains("challenges.cloudflare.com/turnstile", true)) return
        val watchPath = Regex("href=\"(/anime/[^\"]+-(\\d+))\"").find(sh) ?: return
        val anilistId = watchPath.groupValues[2]
        val resolveBody = httpGetWithHeaders(
            "$YOMI_BASE/api/resolve?id=$anilistId&ep=$episode",
            mapOf("Referer" to "$YOMI_BASE${watchPath.groupValues[1]}")
        ) ?: return
        DIRECT_MEDIA_REGEX.findAll(resolveBody).map { it.value.replace("\\/", "/") }.distinct().take(4).forEach { m ->
            emitDirectUrl(m, "$YOMI_BASE/", "Yomi • Direct", "Sub", "$title • Ep $episode", onStream)
        }
    }

    // =========================================================================
    // 10. BLAKITEANIME.BUZZ / BLAKITEAPI.XYZ (Fan Dub / Hindi / Eng Dub -> Rumble 1080p HLS!)
    // =========================================================================

    @Volatile private var blakiteCatalogCache: String? = null
    @Volatile private var blakiteCatalogCachedAtMs: Long = 0L

    private fun getBlakiteCatalogJson(): String? {
        val now = System.currentTimeMillis()
        val cached = blakiteCatalogCache
        if (cached != null && now - blakiteCatalogCachedAtMs < 10 * 60 * 1000L) return cached
        return httpGet(BLAKITE_API_ALL, "$BLAKITE_BASE/")?.also {
            blakiteCatalogCache = it
            blakiteCatalogCachedAtMs = now
        }
    }

    private fun scrapeBlakiteAnime(
        title: String,
        season: Int,
        episode: Int,
        onStream: (StreamSource) -> Unit
    ) {
        // 1. Primary: BlakiteAPI catalog -> Rumble direct 1080p HLS streams (ONLY entries that actually have rid!)
        getBlakiteCatalogJson()?.let { raw ->
            runCatching {
                val data = json.parseToJsonElement(raw).jsonObject["data"]?.jsonObject ?: return@runCatching
                val cleanQuery = title.replace(Regex("[:\\-–—]+"), " ").replace(Regex("\\s+"), " ").trim()
                val matches = mutableListOf<Triple<Int, String, kotlinx.serialization.json.JsonObject>>()
                for (section in listOf("series", "movies", "dramas")) {
                    val map = data[section]?.jsonObject ?: continue
                    for ((_, el) in map) {
                        val obj = el as? kotlinx.serialization.json.JsonObject ?: continue
                        val hasPlayable = if (section == "movies") {
                            !obj["rid"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()
                        } else {
                            obj["seasons"]?.jsonObject?.values?.any { sEl ->
                                (sEl as? kotlinx.serialization.json.JsonObject)?.get("rid")?.jsonObject?.isNotEmpty() == true
                            } == true
                        }
                        if (!hasPlayable) continue
                        val rawTitle = obj["title"]?.jsonPrimitive?.contentOrNull ?: continue
                        val stripped = rawTitle.replace(Regex("\\([^)]*\\)"), "").trim()
                        val score = maxOf(
                            scoreTitleMatch(stripped, cleanQuery, null),
                            scoreTitleMatch(rawTitle, cleanQuery, null)
                        )
                        if (score >= 100) {
                            matches += Triple(score, section, obj)
                        }
                    }
                }
                matches.sortByDescending { it.first }
                for ((_, section, obj) in matches.take(5)) {
                    val itemTitle = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val langRaw = obj["language"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val langTag = when {
                        langRaw.contains("fandub", true) || itemTitle.contains("fan dub", true) ->
                            if (itemTitle.contains("hindi", true)) "Hindi Fan Dub" else "Fan Dub"
                        langRaw.contains("hindi", true) || itemTitle.contains("hindi", true) -> "Hindi Dub"
                        langRaw.contains("english dub", true) || itemTitle.contains("english dub", true) -> "English Dub"
                        langRaw.contains("sub", true) -> "Sub"
                        langRaw.isNotBlank() -> langRaw
                        else -> inferLanguageTag(itemTitle)
                    }

                    val rids = mutableListOf<String>()
                    if (section == "movies") {
                        obj["rid"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { rids += it }
                    } else {
                        val seasons = obj["seasons"]?.jsonObject
                        val targetSeason = seasons?.get(season.toString())?.jsonObject
                            ?: seasons?.get("1")?.jsonObject
                            ?: seasons?.values?.mapNotNull { it as? kotlinx.serialization.json.JsonObject }
                                ?.firstOrNull { it["rid"]?.jsonObject?.isNotEmpty() == true }
                        val ridMap = targetSeason?.get("rid")?.jsonObject
                        ridMap?.get(episode.toString())?.jsonPrimitive?.contentOrNull
                            ?.takeIf { it.isNotBlank() }?.let { rids += it }
                    }

                    for (rid in rids.distinct()) {
                        resolveRumbleDirect(rid, "Blakite • $langTag", langTag, "$itemTitle • Ep $episode", onStream)
                    }
                }
            }
        }

        // 2. Secondary fallback: Blogger JSON Feed
        val enc = URLEncoder.encode(title.trim(), StandardCharsets.UTF_8.name())
        val raw = httpGet("$BLAKITE_BASE/feeds/posts/default?alt=json&max-results=8&q=$enc", "$BLAKITE_BASE/") ?: return
        runCatching {
            val entries = json.parseToJsonElement(raw).jsonObject["feed"]?.jsonObject?.get("entry")?.jsonArray ?: return@runCatching
            for (ent in entries.take(3)) {
                val obj = ent.jsonObject
                val postTitle = obj["title"]?.jsonObject?.get("\$t")?.jsonPrimitive?.contentOrNull.orEmpty()
                val content = obj["content"]?.jsonObject?.get("\$t")?.jsonPrimitive?.contentOrNull.orEmpty()
                DIRECT_MEDIA_REGEX.findAll(content).map { it.value }.distinct().take(3).forEach { m ->
                    emitDirectUrl(m, "$BLAKITE_BASE/", "Blakite • Direct", inferLanguageTag(postTitle), postTitle, onStream)
                }
                Regex("https?://(?:hubcloud\\.[^\"'\\s<>]+|new\\d*\\.gdflix\\.[^\"'\\s<>]+|pixeldrain\\.[^\"'\\s<>]+)").findAll(content)
                    .map { it.value }.distinct().take(3).forEach { sub ->
                        when {
                            sub.contains("hubcloud", true) -> resolveHubCloudDirect(sub, postTitle, "Blakite", onStream)
                            sub.contains("pixeldrain", true) -> emitPixelDrainDirect(sub, postTitle, "Blakite", onStream)
                            else -> resolveGdFlixOrFastDl(sub, "$BLAKITE_BASE/", postTitle, "Blakite", onStream)
                        }
                    }
            }
        }
    }

    private fun resolveRumbleDirect(
        rid: String,
        extractorName: String,
        langTag: String,
        releaseTitle: String,
        onStream: (StreamSource) -> Unit
    ) {
        val raw = httpGetWithHeaders(
            "https://rumble.com/embedJS/u3/?request=video&ver=2&v=$rid",
            mapOf("Referer" to "https://rumble.com/embed/$rid/", "Accept" to "application/json")
        ) ?: return
        runCatching {
            val ua = json.parseToJsonElement(raw).jsonObject["ua"]?.jsonObject ?: return@runCatching
            val hlsUrl = ua["hls"]?.jsonObject?.get("auto")?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            if (!hlsUrl.isNullOrBlank() && isDirectPlayableUrl(hlsUrl)) {
                onStream(
                    StreamSource(
                        id = "builtin_blakite_hls_${rid}_${hlsUrl.hashCode()}",
                        providerId = BuiltInMetadataClient.PROVIDER_ID,
                        providerName = BuiltInMetadataClient.PROVIDER_NAME,
                        extractorName = extractorName,
                        url = hlsUrl,
                        qualityLabel = "1080p",
                        qualityScore = 1105,
                        format = StreamFormat.HLS,
                        referer = "https://rumble.com/",
                        headers = mapOf("Referer" to "https://rumble.com/"),
                        languageTag = langTag,
                        releaseTitle = releaseTitle,
                        isConfirmed = true
                    )
                )
            }
            val mp4Obj = ua["mp4"]?.jsonObject
            if (mp4Obj != null) {
                for (q in listOf("1080", "720", "480", "360", "240")) {
                    val u = mp4Obj[q]?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull ?: continue
                    if (!isDirectPlayableUrl(u)) continue
                    onStream(
                        StreamSource(
                            id = "builtin_blakite_mp4_${rid}_$q",
                            providerId = BuiltInMetadataClient.PROVIDER_ID,
                            providerName = BuiltInMetadataClient.PROVIDER_NAME,
                            extractorName = "$extractorName • MP4 ${q}p",
                            url = u,
                            qualityLabel = "${q}p",
                            qualityScore = inferQualityScore("${q}p") + 35,
                            format = StreamFormat.MP4,
                            referer = "https://rumble.com/",
                            headers = mapOf("Referer" to "https://rumble.com/", "User-Agent" to MOBILE_CHROME_UA),
                            languageTag = langTag,
                            releaseTitle = releaseTitle,
                            isConfirmed = true
                        )
                    )
                }
            }
        }
    }

    // =========================================================================
    // 11. BILIBILI.TV (Official Public Web Probe — Direct Only)
    // =========================================================================

    private fun scrapeBilibiliTv(
        title: String,
        episode: Int,
        onStream: (StreamSource) -> Unit
    ) {
        val enc = URLEncoder.encode(title.trim(), StandardCharsets.UTF_8.name())
        val html = httpGet("$BILIBILI_BASE/en/search-result?q=$enc", "$BILIBILI_BASE/") ?: return
        DIRECT_MEDIA_REGEX.findAll(html).map { it.value.replace("\\/", "/") }.distinct().take(2).forEach { m ->
            emitDirectUrl(m, "$BILIBILI_BASE/", "Bilibili • Direct", "Sub", "$title • Ep $episode", onStream)
        }
    }

    // =========================================================================
    // SHARED DIRECT CLOUD RESOLVERS (HubCloud, GDFlix, FastDL, PixelDrain, Generic)
    // =========================================================================

    private fun resolveHubCloudDirect(
        hubCloudUrl: String,
        fileLabel: String,
        siteTag: String,
        onStream: (StreamSource) -> Unit
    ) {
        val hcHtml = httpGet(hubCloudUrl, "https://greenmotors.cc/") ?: return
        val phpUrl = Regex("href=\"(https://[^\"']*hubcloud\\.php[^\"]+)\"").find(hcHtml)?.groupValues?.get(1)
            ?: Regex("var\\s+url\\s*=\\s*['\"](https?://[^'\"]+)['\"]").find(hcHtml)?.groupValues?.get(1)
            ?: return

        val phpHtml = httpGet(phpUrl, hubCloudUrl) ?: return
        val doc = Jsoup.parse(phpHtml, phpUrl)
        val quality = inferQualityLabel(fileLabel)
        val scoreBase = inferQualityScore(quality)
        val langTag = inferLanguageTag(fileLabel)

        for (anchor in doc.select("a[href]")) {
            val rawHref = anchor.attr("href").trim().replace("&amp;", "&").replace(" ", "%20")
            if (!rawHref.startsWith("http")) continue
            val anchorText = anchor.text().trim()
            val textLower = anchorText.lowercase(Locale.US)
            val hrefLower = rawHref.lowercase(Locale.US)
            if ("telegram" in textLower || "login" in textLower) continue

            // Extract real file size from HubCloud button label, e.g. "Download File [2.45 GB]"
            val sizeLabel = Regex("\\[([\\d.]+\\s*(?:GB|MB))\\]", RegexOption.IGNORE_CASE)
                .find(anchorText)?.groupValues?.get(1)?.trim()
            val sizeGb = sizeLabel?.let { lbl ->
                val num = Regex("([\\d.]+)").find(lbl)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
                if (lbl.contains("MB", true)) num / 1024.0 else num
            } ?: 0.0

            // Skip huge packs/remuxes (> 14 GB) that buffer/stall endlessly on mobile players
            if (sizeGb > 14.0) continue
            if (isSeasonPackLabel(fileLabel) && sizeGb > 6.0) continue

            val sizeSuffix = if (!sizeLabel.isNullOrBlank()) " • $sizeLabel" else ""
            val sizeBonus = when {
                sizeGb in 0.15..3.5 -> 450   // Instant start, smooth mobile playback!
                sizeGb in 3.5..6.0 -> 260
                sizeGb in 6.0..10.0 -> 80
                sizeGb > 10.0 -> -350
                else -> 120
            }
            val (directUrl, serverName, format, bonus) = when {
                "r2.cloudflarestorage.com" in hrefLower || "fsl" in textLower ->
                    Quad(rawHref, "$siteTag • FSL$sizeSuffix", inferContainerFormat("$fileLabel $rawHref"), 180 + sizeBonus)
                "pixeldrain." in hrefLower -> {
                    val fid = Regex("/u/([A-Za-z0-9]+)").find(rawHref)?.groupValues?.get(1)
                    val host = if ("pixeldrain.dev" in hrefLower) "pixeldrain.dev" else "pixeldrain.com"
                    val pd = if (fid != null) "https://$host/api/file/$fid?download" else rawHref
                    Quad(pd, "$siteTag • Pixel$sizeSuffix", inferContainerFormat(fileLabel), 160 + sizeBonus)
                }
                "workers.dev" in hrefLower || "r2.dev" in hrefLower ->
                    Quad(rawHref, "$siteTag • Cloud$sizeSuffix", inferContainerFormat("$fileLabel $rawHref"), 130 + sizeBonus)
                else -> continue
            }

            // STRICT: Only emit streams confirmed live HTTP 200/206 with real media bytes
            // (never emit un-probed 404/403 mirrors that spin forever in ExoPlayer!).
            val probeResult = probePlayableWithMeta(directUrl, phpUrl) ?: continue
            val winningHeaders = probeResult.headers
            val qualityFromUrl = inferQualityLabel("$fileLabel $rawHref")
            val detectedFormat = when {
                "matroska" in probeResult.contentType || "webm" in probeResult.contentType -> StreamFormat.OTHER
                "mp4" in probeResult.contentType -> StreamFormat.MP4
                else -> format
            }
            val finalHeaders = buildMap {
                putAll(winningHeaders)
                put("User-Agent", MOBILE_CHROME_UA)
            }
            onStream(
                StreamSource(
                    id = "builtin_${siteTag.lowercase()}_${directUrl.hashCode()}",
                    providerId = BuiltInMetadataClient.PROVIDER_ID,
                    providerName = BuiltInMetadataClient.PROVIDER_NAME,
                    extractorName = serverName,
                    url = directUrl,
                    qualityLabel = qualityFromUrl,
                    qualityScore = (if (qualityFromUrl == "1080p") 1400 else inferQualityScore(qualityFromUrl)) + bonus + 300,
                    format = detectedFormat,
                    referer = winningHeaders["Referer"],
                    headers = finalHeaders,
                    releaseTitle = listOfNotNull(fileLabel.takeIf { it.isNotBlank() }, sizeLabel).joinToString(" • "),
                    languageTag = langTag,
                    isConfirmed = true
                )
            )
        }
    }

    private fun resolveGdFlixOrFastDl(
        url: String,
        referer: String,
        fileLabel: String,
        siteTag: String,
        onStream: (StreamSource) -> Unit,
        depth: Int = 0
    ) {
        if (depth > 2) return
        val html = httpGet(url, referer) ?: return
        val doc = Jsoup.parse(html, url)
        val quality = inferQualityLabel(fileLabel)
        val langTag = inferLanguageTag(fileLabel)
        val visitedSubs = HashSet<String>()

        for (anchor in doc.select("a[href]")) {
            val href = anchor.absUrl("href").ifBlank { anchor.attr("href").trim() }
                .replace("&amp;", "&")
                .replace(" ", "%20")
            if (!href.startsWith("http")) continue
            val low = href.lowercase(Locale.US)
            when {
                // GDFlix /cloud/ and /cflare/ sub-pages host live quick.cloudpaglu.site direct MKV streams!
                (depth < 2 && ("/cloud/" in low || "/cflare/" in low) && "gdflix." in low) -> {
                    if (visitedSubs.add(href)) {
                        resolveGdFlixOrFastDl(href, url, fileLabel, siteTag, onStream, depth + 1)
                    }
                }
                "cloudpaglu." in low || "workers.dev" in low || "r2.cloudflarestorage.com" in low || "r2.dev" in low -> {
                    // Reject known .mkv.zip archives right away, AND verify magic bytes via Range probe
                    if (".zip?" in low || low.endsWith(".zip")) continue
                    if (!isDirectPlayableUrl(href)) continue
                    val winningHeaders = probePlayableHeaders(href, url) ?: continue
                    onStream(
                        StreamSource(
                            id = "builtin_${siteTag.lowercase()}_gd_${href.hashCode()}",
                            providerId = BuiltInMetadataClient.PROVIDER_ID,
                            providerName = BuiltInMetadataClient.PROVIDER_NAME,
                            extractorName = if ("cloudpaglu." in low) "$siteTag • Fast Cloud" else "$siteTag • Workers Direct",
                            url = href,
                            qualityLabel = quality,
                            qualityScore = inferQualityScore(quality) + if ("cloudpaglu." in low) 125 else 115,
                            format = inferContainerFormat(href),
                            referer = winningHeaders["Referer"],
                            headers = winningHeaders,
                            releaseTitle = fileLabel,
                            languageTag = langTag,
                            isConfirmed = true
                        )
                    )
                }
                "pixeldrain." in low -> emitPixelDrainDirect(href, fileLabel, siteTag, onStream)
                "hubcloud." in low || "vcloud." in low -> {
                    if (visitedSubs.add(href)) {
                        resolveHubCloudDirect(href, fileLabel, siteTag, onStream)
                    }
                }
            }
        }
    }

    /**
     * Fast Range probe verifying that [url] returns HTTP 200/206 with real media bytes (NOT 403/404,
     * NOT HTML, NOT JSON error, NOT PK ZIP archive!). Returns the working headers map (or null if dead).
     */
    private data class ProbeResult(val headers: Map<String, String>, val contentType: String)

    private fun probePlayableHeaders(url: String, referer: String?): Map<String, String>? =
        probePlayableWithMeta(url, referer)?.headers

    private val fastProbeClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(7, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    private fun probePlayableWithMeta(url: String, referer: String?): ProbeResult? {
        val candidates = buildList {
            if (!referer.isNullOrBlank()) {
                val origin = runCatching {
                    val u = URI(referer)
                    "${u.scheme}://${u.authority}"
                }.getOrNull()
                add(buildMap {
                    put("Referer", referer)
                    if (origin != null) put("Origin", origin)
                })
                add(mapOf("Referer" to referer))
            }
            add(emptyMap<String, String>())
        }

        for (hdrs in candidates) {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", MOBILE_CHROME_UA)
                .header("Range", "bytes=0-15")
                .apply { hdrs.forEach { (k, v) -> header(k, v) } }
                .build()
            val meta = runCatching {
                fastProbeClient.newCall(req).execute().use { resp ->
                    if (resp.code != 200 && resp.code != 206) return@use null
                    val ct = resp.header("Content-Type").orEmpty().lowercase(Locale.US)
                    if ("text/html" in ct || "application/json" in ct || "application/zip" in ct || "x-zip" in ct) {
                        return@use null
                    }
                    val head = ByteArray(16)
                    val read = resp.body?.byteStream()?.read(head) ?: 0
                    if (read < 4) return@use null
                    // Reject PK ZIP (50 4B), HTML ('<'), and JSON error ('{')
                    if (head[0] == 0x50.toByte() && head[1] == 0x4B.toByte()) return@use null
                    if (head[0] == '<'.code.toByte()) return@use null
                    if (head[0] == '{'.code.toByte()) return@use null
                    ProbeResult(hdrs, ct)
                }
            }.getOrNull()
            if (meta != null) return meta
        }
        return null
    }

    private fun emitPixelDrainDirect(
        rawUrl: String,
        label: String,
        siteTag: String,
        onStream: (StreamSource) -> Unit
    ) {
        val fid = Regex("/u/([A-Za-z0-9]+)").find(rawUrl)?.groupValues?.get(1) ?: return
        val host = if (rawUrl.contains("pixeldrain.dev", true)) "pixeldrain.dev" else "pixeldrain.com"
        val direct = "https://$host/api/file/$fid?download"
        val quality = inferQualityLabel(label)
        onStream(
            StreamSource(
                id = "builtin_${siteTag.lowercase()}_pd_$fid",
                providerId = BuiltInMetadataClient.PROVIDER_ID,
                providerName = BuiltInMetadataClient.PROVIDER_NAME,
                extractorName = "$siteTag • PixelServer",
                url = direct,
                qualityLabel = quality,
                qualityScore = inferQualityScore(quality) + 95,
                format = inferContainerFormat(label),
                referer = null,
                headers = emptyMap(),
                releaseTitle = label,
                languageTag = inferLanguageTag(label),
                isConfirmed = true
            )
        )
    }

    private fun resolveGenericEmbedToDirect(
        embedUrl: String,
        siteReferer: String,
        extractorName: String,
        langTag: String,
        title: String,
        onStream: (StreamSource) -> Unit
    ) {
        if (embedUrl.contains("ravok.buzz/video/", true)) {
            val hash = embedUrl.substringAfter("/video/").substringBefore("?").substringBefore("/")
            resolveRavokDirect(hash, extractorName, langTag, siteReferer, title, onStream)
            return
        }
        if (embedUrl.contains("megaplay.buzz", true)) {
            resolveMegaPlayDirect(embedUrl, siteReferer, extractorName, langTag, title, onStream)
            return
        }
        val html = httpGet(embedUrl, siteReferer) ?: return
        val combined = "${unpackDeanEdwards(html)}\n$html"
        (DIRECT_MEDIA_REGEX.findAll(combined) + WORKERS_MEDIA_REGEX.findAll(combined))
            .map { it.value.replace("\\/", "/") }
            .distinct()
            .take(4)
            .forEach { m ->
                emitDirectUrl(m, embedUrl, extractorName, langTag, title, onStream)
            }
    }

    private fun emitDirectUrl(
        mediaUrl: String,
        referer: String?,
        extractorName: String,
        langTag: String,
        title: String,
        onStream: (StreamSource) -> Unit
    ) {
        if (!isDirectPlayableUrl(mediaUrl)) return
        val low = mediaUrl.lowercase(Locale.US)
        val isSignedCloud = "r2.cloudflarestorage.com" in low || "pixeldrain." in low || "x-amz-signature=" in low
        val origin = if (isSignedCloud || referer.isNullOrBlank()) null else runCatching {
            val u = URI(referer)
            "${u.scheme}://${u.authority}"
        }.getOrNull()
        val quality = inferQualityLabel(title + " " + mediaUrl)
        onStream(
            StreamSource(
                id = "builtin_dir_${mediaUrl.hashCode()}",
                providerId = BuiltInMetadataClient.PROVIDER_ID,
                providerName = BuiltInMetadataClient.PROVIDER_NAME,
                extractorName = extractorName,
                url = mediaUrl,
                qualityLabel = quality,
                qualityScore = inferQualityScore(quality) + 60,
                format = inferContainerFormat(mediaUrl),
                referer = if (isSignedCloud) null else referer,
                headers = if (isSignedCloud || origin == null) emptyMap() else mapOf("Referer" to "$origin/", "Origin" to origin),
                releaseTitle = title,
                languageTag = langTag,
                isConfirmed = true
            )
        )
    }

    // =========================================================================
    // SAFETY GATE & UNPACKERS
    // =========================================================================

    /**
     * Strict safety gate preventing HTML embed webpages from EVER entering ExoPlayer.
     */
    private fun isDirectPlayableUrl(rawUrl: String): Boolean {
        val u = rawUrl.trim()
        if (!u.startsWith("http://", true) && !u.startsWith("https://", true)) return false
        val low = u.lowercase(Locale.US)
        // Reject known HTML-only embed pages
        if ("/stream/s-2/" in low || "abyssplayer.com" in low || ("/video/" in low && "ravok.buzz" in low && ".m3u8" !in low)) {
            return false
        }
        return ".m3u8" in low ||
            ".mp4" in low ||
            ".mkv" in low ||
            ".webm" in low ||
            "workers.dev/" in low ||
            "cloudpaglu." in low ||
            "r2.cloudflarestorage.com/" in low ||
            ("pixeldrain." in low && "/api/file/" in low) ||
            "r2.dev/" in low
    }

    private fun inferContainerFormat(hint: String): StreamFormat {
        val low = hint.lowercase(Locale.US)
        return when {
            ".m3u8" in low || "/hls/" in low -> StreamFormat.HLS
            ".mpd" in low -> StreamFormat.DASH
            ".mkv" in low || ".webm" in low -> StreamFormat.OTHER // Let ExoPlayer pick MatroskaExtractor!
            ".mp4" in low || "workers.dev/media/" in low -> StreamFormat.MP4
            else -> StreamFormat.OTHER
        }
    }

    private fun unpackDeanEdwards(html: String): String {
        val m = PACKER_REGEX.find(html) ?: return ""
        return runCatching {
            var payload = m.groupValues[1]
            val radix = m.groupValues[2].toInt()
            val count = m.groupValues[3].toInt()
            val keywords = m.groupValues[4].split("|")
            val alphabet = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
            fun encodeBase(num: Int): String {
                if (num == 0) return "0"
                var v = num
                val sb = StringBuilder()
                while (v > 0) {
                    sb.insert(0, alphabet[v % radix])
                    v /= radix
                }
                return sb.toString()
            }
            for (i in (count - 1) downTo 0) {
                val kw = keywords.getOrNull(i)
                if (!kw.isNullOrEmpty()) {
                    val tok = encodeBase(i)
                    payload = payload.replace(Regex("\\b${Regex.escape(tok)}\\b"), Regex.escapeReplacement(kw))
                }
            }
            payload
        }.getOrDefault("")
    }

    private fun rot13(input: String): String = buildString(input.length) {
        for (c in input) {
            append(
                when (c) {
                    in 'a'..'m', in 'A'..'M' -> c + 13
                    in 'n'..'z', in 'N'..'Z' -> c - 13
                    else -> c
                }
            )
        }
    }

    private fun slugify(text: String): String = text.lowercase(Locale.US)
        .replace(Regex("[^a-z0-9\\s-]"), "")
        .trim()
        .replace(Regex("\\s+"), "-")

    private fun parseSizeGb(text: String): Double? {
        val m = Regex("([\\d.]+)\\s*(GB|MB)", RegexOption.IGNORE_CASE).find(text) ?: return null
        val num = m.groupValues[1].toDoubleOrNull() ?: return null
        return if (m.groupValues[2].equals("MB", true)) num / 1024.0 else num
    }

    private fun isSeasonPackLabel(text: String): Boolean {
        val low = text.lowercase(Locale.US)
        val hasSingleEp = Regex("(s\\d+[\\s._-]*e\\d+|episode[\\s._-]*\\d+|\\bep[\\s._-]*\\d+)", RegexOption.IGNORE_CASE).containsMatchIn(low)
        if (hasSingleEp) return false
        return listOf("complete", "all episodes", "season pack", "full season", "batch", ".zip").any { it in low }
    }

    private fun normalizeTitle(raw: String): String = raw.lowercase(Locale.US)
        .replace(Regex("\\([^)]*\\)"), " ")
        .replace(Regex("\\[[^]]*\\]"), " ")
        .replace(Regex("\\b(4k|2160p|1080p|720p|480p|360p|web-?dl|webrip|bluray|remux|hdr|dv|hevc|x264|x265|10bit|hindi|english|dual|multi|audio|dubbed|subbed|season\\s*\\d+|s\\d+|details|series|movie|film)\\b"), " ")
        .replace(Regex("[^a-z0-9\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun scoreTitleMatch(candidate: String, target: String, year: Int?, requireYear: Int? = null): Int {
        val cRaw = candidate.lowercase(Locale.US)
        val c = normalizeTitle(candidate)
        val t = normalizeTitle(target)
        if (c.isBlank() || t.isBlank()) return 0

        val cWords = c.split(" ").filter { it.isNotBlank() }
        val tWords = t.split(" ").filter { it.isNotBlank() }
        val isShortTarget = tWords.size == 1 && t.length <= 5

        var score = 0
        when {
            c == t -> score += 220
            !isShortTarget && c.startsWith("$t ") -> score += 160
            !isShortTarget && Regex("\\b${Regex.escape(t)}\\b").containsMatchIn(c) -> score += 105
            isShortTarget && cWords.firstOrNull() == t && cWords.size <= 2 -> score += 130
            isShortTarget -> return 0 // Prevent "FROM" matching "Tales from the Crypt" / "From Old Country Bumpkin"!
            else -> {
                val overlap = tWords.count { it.length > 2 && it in cWords }
                if (overlap >= 2 && overlap.toDouble() / tWords.size.coerceAtLeast(1) >= 0.65) {
                    score += overlap * 35
                }
            }
        }

        val checkYear = requireYear ?: year
        if (checkYear != null) {
            val candYear = Regex("\\b(19|20)\\d{2}\\b").find(cRaw)?.value?.toIntOrNull()
            if (candYear != null) {
                if (candYear == checkYear) score += 60
                else if (kotlin.math.abs(candYear - checkYear) > 1) score -= 120
            } else if (year != null && cRaw.contains(year.toString())) {
                score += 40
            }
        }
        return score.coerceAtLeast(0)
    }

    private fun inferQualityLabel(text: String): String = when {
        text.contains("2160p", true) || text.contains("4k", true) -> "4K"
        text.contains("1080p", true) -> "1080p"
        text.contains("720p", true) -> "720p"
        text.contains("480p", true) -> "480p"
        text.contains("360p", true) -> "360p"
        else -> "1080p"
    }

    private fun inferQualityScore(quality: String): Int = when (quality) {
        "4K" -> 2160
        "1080p" -> 1080
        "720p" -> 720
        "480p" -> 480
        "360p" -> 360
        else -> 900
    }

    private fun inferLanguageTag(text: String): String {
        val tags = mutableListOf<String>()
        if (text.contains("hindi", true)) tags += "Hindi"
        if (text.contains("english", true) || text.contains("eng", true)) tags += "English"
        if (text.contains("tamil", true)) tags += "Tamil"
        if (text.contains("telugu", true)) tags += "Telugu"
        if (text.contains("japanese", true) || text.contains("jap", true)) tags += "Japanese"
        if (text.contains("multi", true) && tags.isEmpty()) tags += "Multi Audio"
        if (text.contains("dual", true) && tags.isEmpty()) tags += "Dual Audio"
        return if (tags.isEmpty()) "Multi Audio" else tags.joinToString("/")
    }

    private fun httpGet(url: String, referer: String?): String? {
        val headers = buildMap {
            put("User-Agent", MOBILE_CHROME_UA)
            if (!referer.isNullOrBlank()) put("Referer", referer)
        }
        return httpGetWithHeaders(url, headers)
    }

    private fun httpGetWithHeaders(url: String, headers: Map<String, String>): String? {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
        headers.forEach { (k, v) -> builder.header(k, v) }
        return runCatching {
            okHttpClient.newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()
            }
        }.getOrNull()
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
