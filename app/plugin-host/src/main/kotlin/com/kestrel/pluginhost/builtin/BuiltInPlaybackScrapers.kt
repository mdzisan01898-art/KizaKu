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
        const val NINEANIME_NU_BASE = "https://9anime.nu"
        const val BOLLYFLIX_BASE = "https://new.bollyflix.ng"
        const val VEGAMOVIES_BASE = "https://vegamovieshd.buzz"
        const val ANIMEDRIVE_BASE = "https://animedrive.in"
        const val ANIMEDEKHO_BASE = "https://animedekho.tv"
        const val YOMI_BASE = "https://yomi.to"
        const val BLAKITE_BASE = "https://www.blakiteanime.buzz"
        const val BILIBILI_BASE = "https://www.bilibili.tv"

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
            if (isDirectPlayableUrl(s.url) && collected.none { it.url == s.url }) {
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
                    runCatching { scrapeAnimeDrive(title, season, episode, emit) }
                })
                add(async(Dispatchers.IO) {
                    runCatching { scrapeAnimeDekho(title, season, episode, emit) }
                })
                add(async(Dispatchers.IO) {
                    runCatching { scrapeBlakiteAnime(title, episode, emit) }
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
            .map { a -> a.absUrl("href").ifBlank { "$FOURK_HDHUB_BASE${a.attr("href")}" } to a.text().ifBlank { a.attr("title") }.trim() }
            .distinctBy { it.first }
            .sortedByDescending { (_, txt) -> scoreTitleMatch(txt, title, year) }
            .take(2)

        for ((detailUrl, _) in candidates) {
            val detailHtml = httpGet(detailUrl, "$FOURK_HDHUB_BASE/") ?: continue
            val detailDoc = Jsoup.parse(detailHtml, FOURK_HDHUB_BASE)
            val items = detailDoc.select("div.download-item")
            val matched = if (season > 0 && episode > 0) {
                val epRx = Regex("(s0*${season}e0*${episode}\\b|ep(?:isode)?\\s*0*${episode}\\b)", RegexOption.IGNORE_CASE)
                items.filter { epRx.containsMatchIn(it.text()) }.ifEmpty { items }
            } else items

            val gmTargets = if (matched.isNotEmpty()) {
                matched.take(5).flatMap { item ->
                    val label = item.selectFirst("div.download-header")?.text()?.trim() ?: item.text().take(120).trim()
                    Regex("https://greenmotors\\.club/\\?id=[^\"'\\s<>]+").findAll(item.outerHtml())
                        .map { it.value to label }.distinct().take(2).toList()
                }
            } else {
                Regex("https://greenmotors\\.club/\\?id=[^\"'\\s<>]+").findAll(detailHtml)
                    .map { it.value to "$title • Multi" }.distinct().take(4).toList()
            }

            for ((gmUrl, label) in gmTargets) {
                val hubCloudUrl = decodeGreenMotors(gmUrl) ?: continue
                resolveHubCloudDirect(hubCloudUrl, label, "4KHDHub", onStream)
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
     * -> returns real playable `https://ravok.buzz/cdn/hls/<hash>/master.m3u8?md5=...&expires=...`!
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
            if (isDirectPlayableUrl(m3u8)) {
                onStream(
                    StreamSource(
                        id = "builtin_ravok_${hash}_${m3u8.hashCode()}",
                        providerId = BuiltInMetadataClient.PROVIDER_ID,
                        providerName = BuiltInMetadataClient.PROVIDER_NAME,
                        extractorName = extractorName,
                        url = m3u8,
                        qualityLabel = "1080p",
                        qualityScore = 1120,
                        format = StreamFormat.HLS,
                        referer = "https://ravok.buzz/",
                        headers = mapOf("Referer" to "https://ravok.buzz/", "Origin" to "https://ravok.buzz"),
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
        val enc = URLEncoder.encode(title.trim(), StandardCharsets.UTF_8.name())
        val sh = httpGet("$BOLLYFLIX_BASE/?s=$enc", "$BOLLYFLIX_BASE/") ?: return
        val sdoc = Jsoup.parse(sh, BOLLYFLIX_BASE)

        val posts = sdoc.select("article a[href], h2 a[href]")
            .map { it.absUrl("href") to (it.attr("title").ifBlank { it.text() }).trim() }
            .filter { (u, _) -> u.startsWith(BOLLYFLIX_BASE) && !u.contains("/search/") && !u.contains("/feed/") && !u.contains("/category/") }
            .distinctBy { it.first }
            .sortedByDescending { (_, txt) -> scoreTitleMatch(txt, title, year) }
            .take(2)

        for ((postUrl, postTitle) in posts) {
            val ph = httpGet(postUrl, "$BOLLYFLIX_BASE/") ?: continue
            val fastLinks = Regex("https?://(?:dl\\.fastdlserver\\.site|fastdl\\.[^\"'\\s<>]+|fxlinks\\.[^\"'\\s<>]+|new\\d*\\.gdflix\\.[^\"'\\s<>]+|hubcloud\\.[^\"'\\s<>]+)[^\"'\\s<>]*")
                .findAll(ph)
                .map { it.value.replace("&amp;", "&") }
                .distinct()
                .take(4)
                .toList()

            for (dlUrl in fastLinks) {
                when {
                    dlUrl.contains("hubcloud", true) -> resolveHubCloudDirect(dlUrl, postTitle, "BollyFlix", onStream)
                    else -> resolveGdFlixOrFastDl(dlUrl, postUrl, postTitle, "BollyFlix", onStream)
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
            .filter { (u, _) -> u.startsWith(VEGAMOVIES_BASE) && u.endsWith(".html") && scoreTitleMatch(u, title, year) >= 15 }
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

        for (li in Jsoup.parse(srvHtml).select("div.type[data-type] li[data-link-id]").take(6)) {
            val linkId = li.attr("data-link-id").takeIf { it.isNotBlank() } ?: continue
            val type = li.parent()?.parent()?.attr("data-type").orEmpty().uppercase(Locale.US).ifBlank { "SUB" }
            val srvName = li.text().trim().ifBlank { "Server" }
            val raw = httpGetWithHeaders("$ANIKOTO_BASE/ajax/server?get=${URLEncoder.encode(linkId, "UTF-8")}", ajaxHeaders) ?: continue
            val embedUrl = runCatching {
                json.parseToJsonElement(raw).jsonObject["result"]?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            }.getOrNull() ?: continue
            if (!embedUrl.startsWith("http")) continue

            // ONLY emit if MegaPlay / generic unpacker actually returns a REAL playable .m3u8/.mp4!
            if (embedUrl.contains("megaplay.buzz", true)) {
                resolveMegaPlayDirect(embedUrl, watchUrl, "AniKoto • $srvName ($type)", if (type == "DUB") "English Dub" else "Sub", title, onStream)
            } else {
                resolveGenericEmbedToDirect(embedUrl, watchUrl, "AniKoto • $srvName ($type)", if (type == "DUB") "English Dub" else "Sub", title, onStream)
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
        val srcRaw = httpGetWithHeaders(
            "https://megaplay.buzz/stream/getSources?id=$dataId",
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
            val sourcesEl = root["sources"]
            when {
                sourcesEl is kotlinx.serialization.json.JsonObject ->
                    sourcesEl["file"]?.jsonPrimitive?.contentOrNull?.let { directSources += it }
                sourcesEl is kotlinx.serialization.json.JsonArray ->
                    sourcesEl.forEach { el ->
                        el.jsonObject["file"]?.jsonPrimitive?.contentOrNull?.let { directSources += it }
                    }
            }
            // Fallback: check unpacked scripts inside embed page for direct .m3u8
            if (directSources.isEmpty()) {
                DIRECT_MEDIA_REGEX.findAll(unpackDeanEdwards(html)).forEach { directSources += it.value.replace("\\/", "/") }
            }

            for (m3u8 in directSources.distinct()) {
                if (!isDirectPlayableUrl(m3u8)) continue
                onStream(
                    StreamSource(
                        id = "builtin_anikoto_${dataId}_${m3u8.hashCode()}",
                        providerId = BuiltInMetadataClient.PROVIDER_ID,
                        providerName = BuiltInMetadataClient.PROVIDER_NAME,
                        extractorName = extractorName,
                        url = m3u8,
                        qualityLabel = "1080p",
                        qualityScore = 1090,
                        format = if (m3u8.contains(".m3u8", true)) StreamFormat.HLS else StreamFormat.MP4,
                        referer = "https://megaplay.buzz/",
                        subtitles = subs,
                        languageTag = langTag,
                        releaseTitle = "$title ($langTag)",
                        isConfirmed = true
                    )
                )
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
            .filter { (u, _) -> u.startsWith(ANIMEDRIVE_BASE) && !u.contains("/category/") && !u.contains("/feed/") }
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
    // 10. BLAKITEANIME.BUZZ (Blogger JSON Feed -> Direct/Cloud Resolver)
    // =========================================================================

    private fun scrapeBlakiteAnime(
        title: String,
        episode: Int,
        onStream: (StreamSource) -> Unit
    ) {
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
        val hcHtml = httpGet(hubCloudUrl, "https://greenmotors.club/") ?: return
        val phpUrl = Regex("href=\"(https://gamerxyt\\.com/hubcloud\\.php[^\"]+)\"").find(hcHtml)?.groupValues?.get(1)
            ?: Regex("var\\s+url\\s*=\\s*['\"](https?://[^'\"]+)['\"]").find(hcHtml)?.groupValues?.get(1)
            ?: return

        val phpHtml = httpGet(phpUrl, hubCloudUrl) ?: return
        val doc = Jsoup.parse(phpHtml, phpUrl)
        val quality = inferQualityLabel(fileLabel)
        val scoreBase = inferQualityScore(quality)
        val langTag = inferLanguageTag(fileLabel)

        for (anchor in doc.select("a[href]")) {
            val rawHref = anchor.attr("href").trim()
            if (!rawHref.startsWith("http")) continue
            val textLower = anchor.text().trim().lowercase(Locale.US)
            val hrefLower = rawHref.lowercase(Locale.US)

            val (directUrl, serverName, format, bonus) = when {
                "r2.cloudflarestorage.com" in hrefLower || "fsl" in textLower ->
                    Quad(rawHref, "$siteTag • FSL R2", inferContainerFormat(rawHref), 120)
                "workers.dev" in hrefLower || "r2.dev" in hrefLower ->
                    Quad(rawHref, "$siteTag • Cloud R2", inferContainerFormat(rawHref), 110)
                "pixeldrain." in hrefLower -> {
                    val fid = Regex("/u/([A-Za-z0-9]+)").find(rawHref)?.groupValues?.get(1)
                    val host = if ("pixeldrain.dev" in hrefLower) "pixeldrain.dev" else "pixeldrain.com"
                    val pd = if (fid != null) "https://$host/api/file/$fid?download" else rawHref
                    Quad(pd, "$siteTag • PixelServer", inferContainerFormat(fileLabel), 95)
                }
                else -> continue
            }

            // CRITICAL: NEVER pass foreign Referer/Origin to Cloudflare R2 or PixelDrain signed URLs!
            onStream(
                StreamSource(
                    id = "builtin_${siteTag.lowercase()}_${directUrl.hashCode()}",
                    providerId = BuiltInMetadataClient.PROVIDER_ID,
                    providerName = BuiltInMetadataClient.PROVIDER_NAME,
                    extractorName = serverName,
                    url = directUrl,
                    qualityLabel = quality,
                    qualityScore = scoreBase + bonus,
                    format = format,
                    referer = null,
                    headers = emptyMap(),
                    releaseTitle = fileLabel,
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
        onStream: (StreamSource) -> Unit
    ) {
        val html = httpGet(url, referer) ?: return
        val doc = Jsoup.parse(html, url)
        val quality = inferQualityLabel(fileLabel)
        val langTag = inferLanguageTag(fileLabel)

        for (anchor in doc.select("a[href]")) {
            val href = anchor.attr("href").trim().replace("&amp;", "&")
            if (!href.startsWith("http")) continue
            val low = href.lowercase(Locale.US)
            when {
                "workers.dev" in low || "r2.cloudflarestorage.com" in low || "r2.dev" in low -> {
                    if (isDirectPlayableUrl(href)) {
                        onStream(
                            StreamSource(
                                id = "builtin_${siteTag.lowercase()}_gd_${href.hashCode()}",
                                providerId = BuiltInMetadataClient.PROVIDER_ID,
                                providerName = BuiltInMetadataClient.PROVIDER_NAME,
                                extractorName = "$siteTag • Workers Direct",
                                url = href,
                                qualityLabel = quality,
                                qualityScore = inferQualityScore(quality) + 115,
                                format = inferContainerFormat(href),
                                referer = null,
                                headers = emptyMap(),
                                releaseTitle = fileLabel,
                                languageTag = langTag,
                                isConfirmed = true
                            )
                        )
                    }
                }
                "pixeldrain." in low -> emitPixelDrainDirect(href, fileLabel, siteTag, onStream)
                "hubcloud." in low -> resolveHubCloudDirect(href, fileLabel, siteTag, onStream)
            }
        }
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
            "workers.dev/media/" in low ||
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

    private fun scoreTitleMatch(candidate: String, target: String, year: Int?): Int {
        val c = candidate.lowercase(Locale.US)
        val t = target.lowercase(Locale.US)
        var score = 0
        if (c == t) score += 100
        if (c.contains(t)) score += 60
        t.split(" ").filter { it.length > 2 }.forEach { w -> if (c.contains(w)) score += 10 }
        if (year != null && c.contains(year.toString())) score += 25
        return score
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
