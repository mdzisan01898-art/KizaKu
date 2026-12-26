// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.network

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.Source
import okio.buffer
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/**
 * Zero-copy streaming interceptor fixing disguised/mislabeled media responses AND 403/401/400/416
 * CDN header rejections across all CDNs (Gotaku, NeoCDN, Workers.dev, SRuby, HydraX, MegaCloud,
 * VidHide, FileMoon, Kwik, Mirror, MovieBlast):
 *
 * 1. Adaptive 403/401/400 header self-healing (`ORIGINAL` -> `NO_ORIGIN` -> `REFERER_ONLY` ->
 *    `UA_ONLY` -> `STREAM_ORIGIN`) with per-host winning-strategy cache for instant server starts.
 *    Skips non-GET requests, JSON/HTML APIs, and Cloudflare challenges so API calls are untouched.
 * 2. Retries `416 Range Not Satisfiable` once without the `Range` header.
 * 3. Disguised `#EXTM3U` HLS playlists served as `.txt`/`.jpg`/`.png`/`text/plain`/`octet-stream`
 *    -> strips BOM/leading whitespace and forces `application/vnd.apple.mpegurl`.
 * 4. Disguised MPEG-TS chunks with fake leading PNG/GIF/JPEG/BMP bytes before the verified
 *    3-packet `0x47` sync triad -> skips ONLY the preamble bytes without buffering the segment.
 * 5. Extensionless or `application/octet-stream` MP4 (`ftyp`) and MKV/WebM (EBML) streams
 *    -> sets exact `video/mp4` or `video/x-matroska` MIME so ExoPlayer picks hardware extractors
 *    immediately without failing or buffering into RAM.
 *
 * Strictly zero-copy (`Okio` `request(PEEK_BYTES)`) — never calls `body.bytes()`!
 */
object DisguisedHlsMediaInterceptor : Interceptor {

    private enum class HeaderStrategy {
        ORIGINAL,
        NO_ORIGIN,
        REFERER_ONLY,
        UA_ONLY,
        STREAM_ORIGIN
    }

    private const val TS_SYNC_BYTE: Byte = 0x47
    private const val TS_PACKET_SIZE = 188
    private const val MAX_PREFIX_SCAN = 4096
    private const val PEEK_BYTES = 8192L
    private const val MAX_PLAYLIST_DEDUPE_BYTES = 512L * 1024L

    private val HLS_MIME = "application/vnd.apple.mpegurl; charset=utf-8".toMediaType()
    private val TS_MIME = "video/mp2t".toMediaType()
    private val MP4_MIME = "video/mp4".toMediaType()
    private val MKV_MIME = "video/x-matroska".toMediaType()

    private val DISGUISED_EXT_HINT = Regex(
        """\.(jpg|jpeg|png|gif|webp|bmp|ico|html|htm|css|js|txt|woff|woff2|svg|bin|dat|ts|m4s|mp4|mkv)(\?|$)""",
        RegexOption.IGNORE_CASE
    )
    private val MEDIA_PATH_HINT = Regex(
        """(\.(m3u8|m3u|mpd|ts|m4s|mp4|m4v|mkv|webm|aac|mp3)(\?|$|#)|/(hls|dash|playlist|master|manifest|stream|video|chunk|seg|segment|proxy)/|master\.txt|playlist\.txt)""",
        RegexOption.IGNORE_CASE
    )

    private val hostStrategyCache = ConcurrentHashMap<String, HeaderStrategy>()

    fun clearHostCache() {
        hostStrategyCache.clear()
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val originalReq = chain.request()
        val hostLower = originalReq.url.host.lowercase()
        val queryLower = originalReq.url.encodedQuery.orEmpty().lowercase()
        val urlStr = originalReq.url.toString()
        val isGet = originalReq.method.equals("GET", ignoreCase = true)
        val isSignedCloud = hostLower.contains("r2.cloudflarestorage.com") ||
            hostLower.contains("pixeldrain.") ||
            queryLower.contains("x-amz-signature=")
        val isApiLike = !isGet ||
            originalReq.header("Accept").orEmpty().let { a ->
                a.contains("application/json", ignoreCase = true) ||
                    a.contains("text/html", ignoreCase = true)
            } ||
            urlStr.contains("/api/", ignoreCase = true) ||
            urlStr.contains("/ajax/", ignoreCase = true) ||
            urlStr.contains(".json", ignoreCase = true)
        val canProbeHeaders = !isApiLike && (
            originalReq.header("Range") != null ||
                isSignedCloud ||
                MEDIA_PATH_HINT.containsMatchIn(urlStr) ||
                originalReq.header("Referer") != null ||
                originalReq.header("Origin") != null
            )

        val cachedStrategy = if (canProbeHeaders) hostStrategyCache[hostLower] else null
        val startStrategy = when {
            isSignedCloud && isGet -> HeaderStrategy.UA_ONLY
            cachedStrategy != null -> cachedStrategy
            else -> HeaderStrategy.ORIGINAL
        }
        val needsCustomSanitize = originalReq.header("Connection") != null ||
            originalReq.header("Keep-Alive") != null ||
            originalReq.header("Accept-Encoding")?.let { !it.equals("identity", ignoreCase = true) } == true
        val initialReq = if (canProbeHeaders && (
                startStrategy != HeaderStrategy.ORIGINAL ||
                    needsCustomSanitize ||
                    shouldApplySolvedUa(originalReq, urlStr)
                )
        ) {
            applyStrategy(originalReq, startStrategy, stripRange = false)
        } else {
            originalReq
        }

        var response = proceedWithProbeFlag(chain, initialReq, markProbe = canProbeHeaders)

        // Retry 416 Range Not Satisfiable without Range header
        if (response.code == 416 && isGet && !initialReq.header("Range").isNullOrBlank() && !chain.call().isCanceled()) {
            response.close()
            val noRangeReq = applyStrategy(originalReq, startStrategy, stripRange = true)
            response = proceedWithProbeFlag(chain, noRangeReq, markProbe = canProbeHeaders)
        }

        // Skip redundant header probing only for JSON APIs or explicit Cloudflare JS challenges.
        // Do NOT skip `text/html` on 403/401/400 because Nginx/Cloudflare CDN hotlink rejections
        // ("403 Forbidden" / "Access Denied") almost always use `Content-Type: text/html`.
        val initialCt = response.header("Content-Type").orEmpty().lowercase()
        val isExplicitCfChallenge = response.header("cf-mitigated").equals("challenge", ignoreCase = true)
        val isJsonApi = initialCt.contains("application/json")
        val isHtmlTurnstileChallenge = (initialCt.contains("text/html") || initialCt.contains("application/xhtml")) &&
            runCatching {
                val peek = response.peekBody(8192L).string()
                KestrelCookieJar.isCloudflareOrWafHtml(peek) &&
                    ("cf-turnstile" in peek.lowercase() || "challenge-platform" in peek.lowercase() ||
                        "__cf_chl_opt" in peek.lowercase() || "just a moment" in peek.lowercase())
            }.getOrDefault(false)

        // Adaptive CDN header self-healing on 403 / 401 / 400 (Gotaku, MegaCloud, HydraX, etc.)
        if (canProbeHeaders && response.code in listOf(403, 401, 400) &&
            !isExplicitCfChallenge && !isJsonApi && !isHtmlTurnstileChallenge &&
            !chain.call().isCanceled()
        ) {
            val fallbacks = listOf(
                HeaderStrategy.NO_ORIGIN,
                HeaderStrategy.REFERER_ONLY,
                HeaderStrategy.UA_ONLY,
                HeaderStrategy.STREAM_ORIGIN,
                HeaderStrategy.ORIGINAL
            ).filter { it != startStrategy }

            for (strategy in fallbacks) {
                if (chain.call().isCanceled()) break
                val candidateReq = applyStrategy(originalReq, strategy, stripRange = false)
                val candidateResp = runCatching {
                    proceedWithProbeFlag(chain, candidateReq, markProbe = true)
                }.getOrNull() ?: continue
                if (candidateResp.isSuccessful) {
                    response.close()
                    hostStrategyCache[hostLower] = strategy
                    response = candidateResp
                    break
                } else {
                    candidateResp.close()
                }
            }
        }

        if (!response.isSuccessful) return response
        val body = response.body ?: return response
        if (body.contentLength() == 0L) return response

        val rawContentType = response.header("Content-Type").orEmpty().lowercase()
        // Zero-overhead fast path for signed cloud URLs & non-TS direct video/audio/subtitle responses.
        if (rawContentType.startsWith("audio/") ||
            rawContentType.contains("dash+xml") ||
            rawContentType.contains("application/json") ||
            rawContentType.contains("text/vtt") ||
            rawContentType.contains("application/x-subrip") ||
            hostLower.contains("r2.cloudflarestorage.com") ||
            hostLower.contains("pixeldrain.") ||
            hostLower.contains("r2.dev") ||
            queryLower.contains("x-amz-signature=")
        ) {
            return response
        }

        val isMpegUrlDeclared = rawContentType.contains("mpegurl")
        val isVideoMp2tDeclared = rawContentType.contains("mp2t")
        if (rawContentType.startsWith("video/") && !isVideoMp2tDeclared) {
            return response
        }

        val isHtmlDeclared = rawContentType.contains("text/html") || rawContentType.contains("application/xhtml")
        val mightBeDisguisedMedia =
            isMpegUrlDeclared ||
            isVideoMp2tDeclared ||
            rawContentType.isBlank() ||
            rawContentType.startsWith("image/") ||
            rawContentType.startsWith("text/") ||
            rawContentType.contains("octet-stream") ||
            rawContentType.contains("javascript") ||
            DISGUISED_EXT_HINT.containsMatchIn(urlStr) ||
            (isHtmlDeclared && canProbeHeaders)

        if (!mightBeDisguisedMedia) return response

        return try {
            val source = body.source()
            source.request(PEEK_BYTES)
            val buffered = source.buffer
            val available = minOf(buffered.size, PEEK_BYTES).toInt()
            if (available < 8) return response

            // Ultra-fast skip for genuine MPEG-TS segments (first byte already 0x47 sync byte)
            if (isVideoMp2tDeclared && buffered.size > 0L && buffered[0L] == TS_SYNC_BYTE) {
                return response
            }

            val sample = buffered.clone().readByteArray(available.toLong())

            // Never misclassify genuine HTML documents unless they actually carry an HLS playlist
            if (isHtmlDeclared && looksLikeHtmlDocument(sample)) {
                return response
            }

            // Case 1: Disguised, BOM-prefixed, or double-#EXTM3U HLS playlist
            val extM3uOffset = findExtM3uOffset(sample)
            if (extM3uOffset >= 0) {
                if (extM3uOffset > 0) {
                    source.skip(extM3uOffset.toLong())
                }
                val origLen = body.contentLength()
                // Clean adjacent duplicate `#EXTM3U` headers (seen on Ravok/proxy anime mirrors) on small playlists only
                if (hasDuplicateExtM3uHeader(sample, extM3uOffset)) {
                    val exceedsMax = source.request(MAX_PLAYLIST_DEDUPE_BYTES + 1L)
                    if (!exceedsMax && source.buffer.size <= MAX_PLAYLIST_DEDUPE_BYTES) {
                        val rawPlaylist = source.readUtf8()
                        val cleaned = collapseDuplicateExtM3u(rawPlaylist)
                        val bytes = cleaned.toByteArray(Charsets.UTF_8)
                        return response.newBuilder()
                            .removeHeader("Content-Encoding")
                            .header("Content-Type", "application/vnd.apple.mpegurl; charset=utf-8")
                            .header("Content-Length", bytes.size.toString())
                            .body(Buffer().write(bytes).asResponseBody(HLS_MIME, bytes.size.toLong()))
                            .build()
                    }
                }
                val adjustedLen = if (origLen > extM3uOffset) origLen - extM3uOffset else -1L
                val builder = response.newBuilder()
                    .removeHeader("Content-Encoding")
                    .header("Content-Type", "application/vnd.apple.mpegurl; charset=utf-8")
                if (extM3uOffset > 0) {
                    builder.removeHeader("Content-Range")
                }
                if (adjustedLen >= 0L) {
                    builder.header("Content-Length", adjustedLen.toString())
                } else {
                    builder.removeHeader("Content-Length")
                }
                return builder
                    .body(PassThroughSource(source).buffer().asResponseBody(HLS_MIME, adjustedLen))
                    .build()
            }

            if (isMpegUrlDeclared || isHtmlDeclared) {
                return response
            }

            // Case 2: Disguised or octet-stream MP4 container (ISO BMFF 'ftyp' box at bytes 4..7)
            if (looksLikeMp4(sample)) {
                return response.newBuilder()
                    .header("Content-Type", "video/mp4")
                    .body(PassThroughSource(source).buffer().asResponseBody(MP4_MIME, body.contentLength()))
                    .build()
            }

            // Case 3: Disguised or octet-stream MKV / WebM container (EBML header 0x1A45DFA3)
            if (looksLikeEbml(sample)) {
                return response.newBuilder()
                    .header("Content-Type", "video/x-matroska")
                    .body(PassThroughSource(source).buffer().asResponseBody(MKV_MIME, body.contentLength()))
                    .build()
            }

            // Case 4: Disguised MPEG-TS segment (pure or with fake leading image preamble)
            val tsOffset = findVerifiedTsSyncOffset(sample)
            if (tsOffset >= 0) {
                if (tsOffset > 0) {
                    source.skip(tsOffset.toLong())
                }
                val origLen = body.contentLength()
                val adjustedLen = if (origLen > tsOffset) origLen - tsOffset else -1L
                val builder = response.newBuilder()
                    .removeHeader("Content-Encoding")
                    .header("Content-Type", "video/mp2t")
                if (tsOffset > 0) {
                    builder.removeHeader("Content-Range")
                }
                if (adjustedLen >= 0L) {
                    builder.header("Content-Length", adjustedLen.toString())
                } else {
                    builder.removeHeader("Content-Length")
                }
                return builder
                    .body(PassThroughSource(source).buffer().asResponseBody(TS_MIME, adjustedLen))
                    .build()
            }

            response
        } catch (_: Throwable) {
            response
        }
    }

    private fun proceedWithProbeFlag(
        chain: Interceptor.Chain,
        request: Request,
        markProbe: Boolean
    ): Response {
        if (!markProbe) return chain.proceed(request)
        val prev = KestrelGlobalInterceptors.isMediaHeaderProbe.get() ?: false
        KestrelGlobalInterceptors.isMediaHeaderProbe.set(true)
        return try {
            chain.proceed(request)
        } finally {
            KestrelGlobalInterceptors.isMediaHeaderProbe.set(prev)
        }
    }

    private fun shouldApplySolvedUa(req: Request, urlStr: String): Boolean {
        val solvedUa = KestrelCookieJar.getUserAgentForHost(urlStr) ?: return false
        val explicitUa = req.header("User-Agent")?.trim().orEmpty()
        if (explicitUa.isBlank()) return true
        // Preserve explicit non-browser custom app UAs (e.g. "MovieBlast", "okhttp/...")
        if (!explicitUa.contains("Mozilla/", ignoreCase = true)) return false
        return explicitUa != solvedUa
    }

    private fun applyStrategy(
        baseReq: Request,
        strategy: HeaderStrategy,
        stripRange: Boolean
    ): Request {
        val builder = baseReq.newBuilder()
        val urlStr = baseReq.url.toString()
        val explicitUa = baseReq.header("User-Agent")?.trim()?.takeIf { it.isNotBlank() }
        val isCustomAppUa = explicitUa != null && !explicitUa.contains("Mozilla/", ignoreCase = true)
        val solvedUa = if (isCustomAppUa) null else KestrelCookieJar.getUserAgentForHost(urlStr)
        val effectiveUa = solvedUa
            ?: explicitUa
            ?: KestrelCookieJar.getEffectiveUserAgent(urlStr)
        val existingRef = baseReq.header("Referer")?.takeIf { it.isNotBlank() }

        // Strip hop-by-hop / stale encoding headers that break HTTP/2 or trigger gzip confusion
        builder.removeHeader("Connection")
        builder.removeHeader("Keep-Alive")
        baseReq.header("Accept-Encoding")?.let { enc ->
            if (!enc.equals("identity", ignoreCase = true)) builder.removeHeader("Accept-Encoding")
        }

        builder.header("User-Agent", effectiveUa)
        if (baseReq.header("Accept").isNullOrBlank()) {
            builder.header("Accept", "*/*")
        }
        if (stripRange) {
            builder.removeHeader("Range")
        }

        when (strategy) {
            HeaderStrategy.ORIGINAL -> Unit
            HeaderStrategy.NO_ORIGIN -> builder.removeHeader("Origin")
            HeaderStrategy.REFERER_ONLY -> {
                builder.removeHeader("Origin")
                if (!existingRef.isNullOrBlank()) {
                    builder.header("Referer", existingRef)
                }
            }
            HeaderStrategy.UA_ONLY -> {
                builder.removeHeader("Origin")
                builder.removeHeader("Referer")
            }
            HeaderStrategy.STREAM_ORIGIN -> {
                val streamOrigin = runCatching {
                    val u = URI(urlStr)
                    val p = u.port
                    if (p > 0 && p != 80 && p != 443) "${u.scheme}://${u.host}:$p" else "${u.scheme}://${u.host}"
                }.getOrNull()
                if (!streamOrigin.isNullOrBlank()) {
                    builder.header("Referer", "$streamOrigin/")
                    builder.header("Origin", streamOrigin)
                }
            }
        }
        return builder.build()
    }

    private fun looksLikeHtmlDocument(bytes: ByteArray): Boolean {
        val head = String(bytes, 0, minOf(bytes.size, 256), Charsets.UTF_8).trimStart().lowercase()
        return head.startsWith("<!doctype html") ||
            head.startsWith("<html") ||
            head.startsWith("<head") ||
            head.startsWith("<body") ||
            head.startsWith("<script")
    }

    private fun hasDuplicateExtM3uHeader(bytes: ByteArray, firstOffset: Int): Boolean {
        val sub = String(bytes, firstOffset, minOf(bytes.size - firstOffset, 128), Charsets.UTF_8)
        return Regex("""^#EXTM3U(?:\s+#EXTM3U)+""").containsMatchIn(sub)
    }

    private fun collapseDuplicateExtM3u(playlist: String): String {
        val trimmed = playlist.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        return trimmed.replace(Regex("""^#EXTM3U(?:\s*[\r\n]+\s*#EXTM3U)+"""), "#EXTM3U")
    }

    private fun findExtM3uOffset(bytes: ByteArray): Int {
        var i = 0
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            i = 3
        }
        val limit = minOf(bytes.size - 7, 512)
        if (limit < i) return -1
        for (pos in i..limit) {
            if (bytes[pos] == '#'.code.toByte() &&
                bytes[pos + 1] == 'E'.code.toByte() &&
                bytes[pos + 2] == 'X'.code.toByte() &&
                bytes[pos + 3] == 'T'.code.toByte() &&
                bytes[pos + 4] == 'M'.code.toByte() &&
                bytes[pos + 5] == '3'.code.toByte() &&
                bytes[pos + 6] == 'U'.code.toByte()
            ) {
                return pos
            }
        }
        return -1
    }

    private fun looksLikeMp4(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        return bytes[4] == 'f'.code.toByte() &&
            bytes[5] == 't'.code.toByte() &&
            bytes[6] == 'y'.code.toByte() &&
            bytes[7] == 'p'.code.toByte()
    }

    private fun looksLikeEbml(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        return bytes[0] == 0x1A.toByte() &&
            bytes[1] == 0x45.toByte() &&
            bytes[2] == 0xDF.toByte() &&
            bytes[3] == 0xA3.toByte()
    }

    private fun findVerifiedTsSyncOffset(bytes: ByteArray): Int {
        val maxOff = minOf(MAX_PREFIX_SCAN, bytes.size - TS_PACKET_SIZE * 2 - 1)
        if (maxOff < 0) return -1
        for (off in 0..maxOff) {
            if (bytes[off] == TS_SYNC_BYTE &&
                bytes[off + TS_PACKET_SIZE] == TS_SYNC_BYTE &&
                bytes[off + TS_PACKET_SIZE * 2] == TS_SYNC_BYTE
            ) {
                return off
            }
        }
        return -1
    }

    private class PassThroughSource(delegate: Source) : ForwardingSource(delegate) {
        override fun read(sink: Buffer, byteCount: Long): Long = super.read(sink, byteCount)
    }
}
