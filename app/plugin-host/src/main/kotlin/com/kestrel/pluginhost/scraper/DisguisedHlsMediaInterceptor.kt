// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.scraper

import com.kestrel.core.network.KestrelCookieJar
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
 * High-speed ExoPlayer OkHttp interceptor fixing `Stream Playback Error: Source error`,
 * black-screen infinite buffering, and 403/416 CDN rejections across ALL anime/movie servers
 * (NeoCDN / workers.dev, SRuby, HydraX H264/AV1, Mirror, MegaVid, FileMoon, StreamWish, VidHide, Kwik).
 *
 * CRITICAL FIX vs legacy implementation:
 * - **Never** calls `body.bytes()`! Previously, chunked or extensionless MP4/MKV streams with
 *   `Content-Length == -1` satisfied `contentLength <= 14_000_000L`, causing OkHttp to download
 *   the ENTIRE multi-GB movie into RAM before returning the response (infinite black screen!).
 * - Uses strict zero-copy `Okio` `source.request(PEEK_BYTES)` streaming for `#EXTM3U`, MPEG-TS,
 *   MP4 (`ftyp`), and MKV/WebM (EBML) detection.
 * - Preserves adaptive 403 / 401 / 400 / 416 header self-healing with per-host winning-strategy
 *   cache for instant server switching.
 */
class DisguisedHlsMediaInterceptor : Interceptor {

    private enum class HeaderStrategy {
        ORIGINAL,
        REFERER_ONLY,
        NO_ORIGIN,
        STREAM_ORIGIN,
        UA_ONLY
    }

    companion object {
        private const val TS_SYNC_BYTE: Byte = 0x47
        private const val TS_PACKET_SIZE = 188
        private const val MAX_TS_PREAMBLE_SEARCH = 4096
        private const val PEEK_BYTES = 8192L

        private val HLS_MIME = "application/vnd.apple.mpegurl; charset=utf-8".toMediaType()
        private val TS_MIME = "video/mp2t".toMediaType()
        private val MP4_MIME = "video/mp4".toMediaType()
        private val MKV_MIME = "video/x-matroska".toMediaType()

        private val hostStrategyCache = ConcurrentHashMap<String, HeaderStrategy>()

        fun clearHostCache() {
            hostStrategyCache.clear()
        }
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val originalReq = chain.request()
        val host = originalReq.url.host.lowercase()
        val cachedStrategy = hostStrategyCache[host]

        val isSignedCloud = host.contains("r2.cloudflarestorage.com") ||
            host.contains("pixeldrain.") ||
            originalReq.url.encodedQuery.orEmpty().contains("X-Amz-Signature", ignoreCase = true)
        val initialReq = applyStrategy(
            baseReq = originalReq,
            strategy = if (isSignedCloud) HeaderStrategy.UA_ONLY else (cachedStrategy ?: HeaderStrategy.ORIGINAL),
            stripRange = false
        )
        val prevProbe = com.kestrel.core.network.KestrelGlobalInterceptors.isMediaHeaderProbe.get() ?: false
        com.kestrel.core.network.KestrelGlobalInterceptors.isMediaHeaderProbe.set(true)
        var resp = try {
            chain.proceed(initialReq)
        } finally {
            com.kestrel.core.network.KestrelGlobalInterceptors.isMediaHeaderProbe.set(prevProbe)
        }

        // Retry 416 Range Not Satisfiable without Range header
        if (resp.code == 416 && !initialReq.header("Range").isNullOrBlank()) {
            resp.close()
            val noRangeReq = applyStrategy(
                baseReq = originalReq,
                strategy = cachedStrategy ?: HeaderStrategy.ORIGINAL,
                stripRange = true
            )
            val prev2 = com.kestrel.core.network.KestrelGlobalInterceptors.isMediaHeaderProbe.get() ?: false
            com.kestrel.core.network.KestrelGlobalInterceptors.isMediaHeaderProbe.set(true)
            resp = try {
                chain.proceed(noRangeReq)
            } finally {
                com.kestrel.core.network.KestrelGlobalInterceptors.isMediaHeaderProbe.set(prev2)
            }
        }

        // Skip redundant header probing only for JSON APIs or explicit Cloudflare JS challenges
        val initialCt = resp.header("Content-Type").orEmpty().lowercase()
        val isWafOrDocument = resp.header("cf-mitigated").equals("challenge", ignoreCase = true) ||
            initialCt.contains("application/json")

        // Adaptive CDN header self-healing on 403 / 401 / 400
        if (resp.code in listOf(403, 401, 400) && !isWafOrDocument) {
            val fallbacks = listOf(
                HeaderStrategy.NO_ORIGIN,
                HeaderStrategy.REFERER_ONLY,
                HeaderStrategy.UA_ONLY,
                HeaderStrategy.STREAM_ORIGIN,
                HeaderStrategy.ORIGINAL
            ).filter { it != (cachedStrategy ?: HeaderStrategy.ORIGINAL) }

            for (strategy in fallbacks) {
                val candidateReq = applyStrategy(
                    baseReq = originalReq,
                    strategy = strategy,
                    stripRange = false
                )
                val prev3 = com.kestrel.core.network.KestrelGlobalInterceptors.isMediaHeaderProbe.get() ?: false
                com.kestrel.core.network.KestrelGlobalInterceptors.isMediaHeaderProbe.set(true)
                val candidateResp = try {
                    runCatching { chain.proceed(candidateReq) }.getOrNull()
                } finally {
                    com.kestrel.core.network.KestrelGlobalInterceptors.isMediaHeaderProbe.set(prev3)
                } ?: continue
                if (candidateResp.isSuccessful) {
                    resp.close()
                    hostStrategyCache[host] = strategy
                    resp = candidateResp
                    break
                } else {
                    candidateResp.close()
                }
            }
        }

        if (!resp.isSuccessful) return resp
        val body = resp.body ?: return resp
        if (body.contentLength() == 0L) return resp

        val queryLower = originalReq.url.encodedQuery.orEmpty().lowercase()
        val rawCt = resp.header("Content-Type").orEmpty().lowercase()
        if (rawCt.startsWith("video/") ||
            rawCt.startsWith("audio/") ||
            rawCt.contains("mpegurl") ||
            rawCt.contains("dash+xml") ||
            rawCt.contains("application/json") ||
            rawCt.contains("text/html") ||
            rawCt.contains("application/xhtml") ||
            rawCt.contains("text/vtt") ||
            rawCt.contains("application/x-subrip") ||
            host.contains("r2.cloudflarestorage.com") ||
            host.contains("pixeldrain.") ||
            host.contains("r2.dev") ||
            queryLower.contains("x-amz-signature=")
        ) {
            return resp
        }

        val pathLower = originalReq.url.encodedPath.lowercase()
        val mightBeDisguisedMedia =
            rawCt.isBlank() ||
            rawCt.startsWith("image/") ||
            rawCt.startsWith("text/") ||
            rawCt.contains("octet-stream") ||
            rawCt.contains("javascript") ||
            pathLower.endsWith(".ts") ||
            pathLower.endsWith(".m4s") ||
            pathLower.endsWith(".mp4") ||
            pathLower.endsWith(".mkv") ||
            pathLower.endsWith(".png") ||
            pathLower.endsWith(".jpg") ||
            pathLower.endsWith(".jpeg") ||
            pathLower.endsWith(".gif") ||
            pathLower.endsWith(".webp") ||
            pathLower.endsWith(".txt") ||
            pathLower.endsWith(".bin")

        if (!mightBeDisguisedMedia) return resp

        return try {
            val source = body.source()
            source.request(PEEK_BYTES)
            val buffered = source.buffer
            val available = minOf(buffered.size, PEEK_BYTES).toInt()
            if (available < 8) return resp

            val sample = buffered.clone().readByteArray(available.toLong())

            // Case 1: Disguised or BOM-prefixed HLS Manifest (#EXTM3U) — zero-copy
            val m3uOffset = findExtM3uOffset(sample)
            if (m3uOffset >= 0) {
                if (m3uOffset > 0) source.skip(m3uOffset.toLong())
                val origLen = body.contentLength()
                val adjustedLen = if (origLen > m3uOffset) origLen - m3uOffset else -1L
                val builder = resp.newBuilder()
                    .removeHeader("Content-Encoding")
                    .header("Content-Type", "application/vnd.apple.mpegurl; charset=utf-8")
                if (adjustedLen >= 0L) builder.header("Content-Length", adjustedLen.toString())
                else builder.removeHeader("Content-Length")
                return builder
                    .body(PassThroughSource(source).buffer().asResponseBody(HLS_MIME, adjustedLen))
                    .build()
            }

            // Case 2: MP4 container served as octet-stream / extensionless (e.g. NeoCDN / workers.dev)
            if (looksLikeMp4(sample)) {
                return resp.newBuilder()
                    .header("Content-Type", "video/mp4")
                    .body(PassThroughSource(source).buffer().asResponseBody(MP4_MIME, body.contentLength()))
                    .build()
            }

            // Case 3: MKV / WebM container served as octet-stream
            if (looksLikeEbml(sample)) {
                return resp.newBuilder()
                    .header("Content-Type", "video/x-matroska")
                    .body(PassThroughSource(source).buffer().asResponseBody(MKV_MIME, body.contentLength()))
                    .build()
            }

            // Case 4: Disguised MPEG-TS segment — zero-copy preamble skip
            val tsOffset = findVerifiedTsSyncOffset(sample)
            if (tsOffset >= 0) {
                if (tsOffset > 0) source.skip(tsOffset.toLong())
                val origLen = body.contentLength()
                val adjustedLen = if (origLen > tsOffset) origLen - tsOffset else -1L
                val builder = resp.newBuilder()
                    .removeHeader("Content-Encoding")
                    .header("Content-Type", "video/mp2t")
                if (adjustedLen >= 0L) builder.header("Content-Length", adjustedLen.toString())
                else builder.removeHeader("Content-Length")
                return builder
                    .body(PassThroughSource(source).buffer().asResponseBody(TS_MIME, adjustedLen))
                    .build()
            }

            resp
        } catch (_: Throwable) {
            resp
        }
    }

    private fun applyStrategy(
        baseReq: Request,
        strategy: HeaderStrategy,
        stripRange: Boolean
    ): Request {
        val builder = baseReq.newBuilder()
        val urlStr = baseReq.url.toString()
        val solvedUa = KestrelCookieJar.getUserAgentForHost(urlStr)
        val existingUa = solvedUa
            ?: baseReq.header("User-Agent")?.takeIf { it.isNotBlank() }
            ?: KestrelCookieJar.getEffectiveUserAgent(urlStr)
        val existingRef = baseReq.header("Referer")?.takeIf { it.isNotBlank() }

        builder.header("User-Agent", existingUa)
        if (baseReq.header("Accept").isNullOrBlank()) {
            builder.header("Accept", "*/*")
        }
        if (stripRange) {
            builder.removeHeader("Range")
        }

        when (strategy) {
            HeaderStrategy.ORIGINAL -> Unit
            HeaderStrategy.NO_ORIGIN -> {
                builder.removeHeader("Origin")
            }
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
                    "${u.scheme}://${u.authority}"
                }.getOrNull()
                if (!streamOrigin.isNullOrBlank()) {
                    builder.header("Referer", "$streamOrigin/")
                    builder.header("Origin", streamOrigin)
                }
            }
        }
        return builder.build()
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

    private fun findVerifiedTsSyncOffset(buf: ByteArray): Int {
        val maxOff = minOf(MAX_TS_PREAMBLE_SEARCH, buf.size - TS_PACKET_SIZE * 2 - 1)
        if (maxOff < 0) return -1
        for (off in 0..maxOff) {
            if (buf[off] == TS_SYNC_BYTE &&
                buf[off + TS_PACKET_SIZE] == TS_SYNC_BYTE &&
                buf[off + TS_PACKET_SIZE * 2] == TS_SYNC_BYTE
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
