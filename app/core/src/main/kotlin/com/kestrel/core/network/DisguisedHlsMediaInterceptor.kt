// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.network

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.Source
import okio.buffer

/**
 * Zero-copy streaming interceptor that fixes disguised/mislabeled media responses across all CDNs
 * (NeoCDN, Workers.dev, SRuby, HydraX, MegaCloud, VidHide, FileMoon, Kwik, Mirror):
 *
 * 1. Disguised `#EXTM3U` HLS playlists served as `.txt`/`.jpg`/`.png`/`text/plain`/`octet-stream`
 *    -> strips BOM/leading whitespace and forces `application/vnd.apple.mpegurl`.
 * 2. Disguised MPEG-TS chunks with fake leading PNG/GIF/JPEG/BMP bytes before the verified
 *    3-packet `0x47` sync triad -> skips ONLY the preamble bytes without buffering the segment.
 * 3. Extensionless or `application/octet-stream` MP4 (`ftyp`) and MKV/WebM (EBML) streams
 *    -> sets exact `video/mp4` or `video/x-matroska` MIME so ExoPlayer picks hardware extractors
 *    immediately without failing or buffering into RAM.
 *
 * Strictly zero-copy (`Okio` `request(PEEK_BYTES)`) — never calls `body.bytes()`!
 */
object DisguisedHlsMediaInterceptor : Interceptor {

    private const val TS_SYNC_BYTE: Byte = 0x47
    private const val TS_PACKET_SIZE = 188
    private const val MAX_PREFIX_SCAN = 1024
    private const val PEEK_BYTES = 2048L

    private val HLS_MIME = "application/vnd.apple.mpegurl".toMediaType()
    private val TS_MIME = "video/mp2t".toMediaType()
    private val MP4_MIME = "video/mp4".toMediaType()
    private val MKV_MIME = "video/x-matroska".toMediaType()

    private val DISGUISED_EXT_HINT = Regex(
        """\.(jpg|jpeg|png|gif|webp|bmp|ico|html|htm|css|js|txt|woff|woff2|svg|bin|dat|ts|m4s|mp4|mkv)(\?|$)""",
        RegexOption.IGNORE_CASE
    )

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)

        if (!response.isSuccessful) return response
        val body = response.body ?: return response
        if (body.contentLength() == 0L) return response

        val hostLower = request.url.host.lowercase()
        val queryLower = request.url.encodedQuery.orEmpty().lowercase()
        val rawContentType = response.header("Content-Type").orEmpty().lowercase()
        // Zero-overhead fast path for direct video CDNs & signed cloud URLs (Cloudflare R2, PixelDrain, etc.)
        // Never peek/wrap their streams with ForwardingSource — avoids stalling seeks & high-bitrate 4K/60fps.
        if (rawContentType.startsWith("video/") ||
            rawContentType.startsWith("audio/") ||
            rawContentType.contains("mpegurl") ||
            rawContentType.contains("dash+xml") ||
            rawContentType.contains("application/json") ||
            rawContentType.contains("text/html") ||
            rawContentType.contains("application/xhtml") ||
            rawContentType.contains("text/vtt") ||
            rawContentType.contains("application/x-subrip") ||
            hostLower.contains("r2.cloudflarestorage.com") ||
            hostLower.contains("pixeldrain.") ||
            hostLower.contains("r2.dev") ||
            queryLower.contains("x-amz-signature=")
        ) {
            return response
        }

        val urlStr = request.url.toString()
        val mightBeDisguisedMedia =
            rawContentType.isBlank() ||
            rawContentType.startsWith("image/") ||
            rawContentType.startsWith("text/") ||
            rawContentType.contains("octet-stream") ||
            rawContentType.contains("javascript") ||
            DISGUISED_EXT_HINT.containsMatchIn(urlStr)

        if (!mightBeDisguisedMedia) return response

        return try {
            val source = body.source()
            source.request(PEEK_BYTES)
            val buffered = source.buffer
            val available = minOf(buffered.size, PEEK_BYTES).toInt()
            if (available < 8) return response

            val sample = buffered.clone().readByteArray(available.toLong())

            // Case 1: Disguised HLS playlist (#EXTM3U)
            val extM3uOffset = findExtM3uOffset(sample)
            if (extM3uOffset >= 0) {
                if (extM3uOffset > 0) {
                    source.skip(extM3uOffset.toLong())
                }
                val origLen = body.contentLength()
                val adjustedLen = if (origLen > extM3uOffset) origLen - extM3uOffset else -1L
                val builder = response.newBuilder()
                    .removeHeader("Content-Encoding")
                    .header("Content-Type", "application/vnd.apple.mpegurl; charset=utf-8")
                if (adjustedLen >= 0L) {
                    builder.header("Content-Length", adjustedLen.toString())
                } else {
                    builder.removeHeader("Content-Length")
                }
                return builder
                    .body(PassThroughSource(source).buffer().asResponseBody(HLS_MIME, adjustedLen))
                    .build()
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
