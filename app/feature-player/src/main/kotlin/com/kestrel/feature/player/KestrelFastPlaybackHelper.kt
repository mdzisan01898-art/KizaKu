// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import com.kestrel.domain.model.StreamFormat
import com.kestrel.domain.model.StreamSource
import com.kestrel.core.network.DisguisedHlsMediaInterceptor
import com.kestrel.core.network.KestrelGlobalInterceptors
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * High-speed, zero-stutter Media3 playback helper designed for instant server switching,
 * 4K HDR/HEVC/AV1 streams, and full compatibility across every server type:
 * NeoCDN / Cloudflare Workers, SRuby HLS, HydraX [H264]/[AV1], Mirror, DASH, MKV, MP4, local files.
 *
 * Key fixes vs recreating ExoPlayer + OkHttpClient on every switch:
 * 1. Reuses ONE persistent player [OkHttpClient] with HTTP/2, connection pooling, and a single
 *    zero-copy [DisguisedHlsMediaInterceptor] (never stacks duplicate interceptors!).
 * 2. Always forwards exact per-source `User-Agent`, `Referer`, `Origin`, and custom `headers`
 *    for **ALL** formats (HLS, DASH, AND Progressive MP4/MKV/Workers.dev — fixing dropped headers!).
 * 3. Uses fast-start `DefaultLoadControl` (`bufferForPlaybackMs = 500ms`) so playback starts
 *    nearly instantaneously while buffering smoothly up to 60s ahead for zero stutter even in 4K.
 */
@OptIn(UnstableApi::class)
object KestrelFastPlaybackHelper {

    const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"

    @Volatile
    private var sharedPlayerClient: OkHttpClient? = null

    fun getOrCreatePlayerHttpClient(baseClient: OkHttpClient): OkHttpClient {
        sharedPlayerClient?.let { return it }
        synchronized(this) {
            sharedPlayerClient?.let { return it }
            val builder = baseClient.newBuilder()
                .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
                .connectionPool(ConnectionPool(20, 5, TimeUnit.MINUTES))
                .retryOnConnectionFailure(true)
                .followRedirects(true)
                .followSslRedirects(true)
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
            builder.interceptors().removeAll {
                it === KestrelGlobalInterceptors.cloudflareBypass || it === DisguisedHlsMediaInterceptor
            }
            builder.addInterceptor(DisguisedHlsMediaInterceptor)
            builder.addInterceptor(KestrelGlobalInterceptors.cloudflareBypass)
            return builder.build().also { sharedPlayerClient = it }
        }
    }

    fun buildFastLoadControl(): DefaultLoadControl =
        DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 60_000,
                /* bufferForPlaybackMs = */ 500,
                /* bufferForPlaybackAfterRebufferMs = */ 1_200
            )
            .setBackBuffer(
                /* backBufferDurationMs = */ 15_000,
                /* retainBackBufferFromKeyframe = */ true
            )
            .setTargetBufferBytes(96 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

    fun buildTrackSelector(context: Context): DefaultTrackSelector =
        DefaultTrackSelector(context).apply {
            parameters = buildUponParameters()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                .setExceedVideoConstraintsIfNecessary(true)
                .setExceedAudioConstraintsIfNecessary(true)
                .setExceedRendererCapabilitiesIfNecessary(true)
                .setAllowVideoNonSeamlessAdaptiveness(true)
                .setAllowVideoMixedMimeTypeAdaptiveness(true)
                .setAllowVideoMixedDecoderSupportAdaptiveness(true)
                .setAllowAudioMixedMimeTypeAdaptiveness(true)
                .setAllowAudioMixedSampleRateAdaptiveness(true)
                .setAllowAudioMixedChannelCountAdaptiveness(true)
                .build()
        }

    fun buildAudioAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .setUsage(C.USAGE_MEDIA)
            .build()

    fun createDataSourceFactoryForSource(
        context: Context,
        baseClient: OkHttpClient,
        source: StreamSource
    ): OkHttpDataSource.Factory {
        val playerClient = getOrCreatePlayerHttpClient(baseClient)
        val rawHeaders = LinkedHashMap<String, String>()
        source.headers.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) rawHeaders[k] = v
        }
        source.referer?.takeIf { it.isNotBlank() }?.let { ref ->
            if (rawHeaders.keys.none { it.equals("referer", ignoreCase = true) }) {
                rawHeaders["Referer"] = ref
            }
        }
        val userAgent = rawHeaders.entries
            .firstOrNull { it.key.equals("user-agent", ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }
            ?: DEFAULT_USER_AGENT

        val srcLower = source.url.lowercase()
        val isSignedCloud = srcLower.contains("r2.cloudflarestorage.com") ||
            srcLower.contains("pixeldrain.") ||
            srcLower.contains("x-amz-signature=")
        val requestHeaders = rawHeaders.filterKeys { k ->
            !k.equals("user-agent", ignoreCase = true) &&
                !k.equals("connection", ignoreCase = true) &&
                !k.equals("keep-alive", ignoreCase = true) &&
                !(isSignedCloud && (k.equals("referer", ignoreCase = true) || k.equals("origin", ignoreCase = true)))
        }

        return OkHttpDataSource.Factory(playerClient)
            .setUserAgent(userAgent)
            .setDefaultRequestProperties(requestHeaders)
    }

    fun inferMimeType(source: StreamSource): String? {
        val lower = source.url.lowercase()
        return when {
            source.format == StreamFormat.HLS ||
                ".m3u8" in lower || ".m3u" in lower || "/hls/" in lower || "m3u8" in lower ||
                "master.txt" in lower || "playlist.txt" in lower ||
                "format=hls" in lower || "type=hls" in lower || "mime=hls" in lower -> MimeTypes.APPLICATION_M3U8
            source.format == StreamFormat.DASH ||
                ".mpd" in lower || "/dash/" in lower -> MimeTypes.APPLICATION_MPD
            ".mp4" in lower || ".m4v" in lower -> MimeTypes.VIDEO_MP4
            ".mkv" in lower -> MimeTypes.VIDEO_MATROSKA
            ".webm" in lower -> MimeTypes.VIDEO_WEBM
            else -> null
        }
    }

    fun buildMediaSource(
        context: Context,
        baseClient: OkHttpClient,
        source: StreamSource,
        subtitleConfigs: List<MediaItem.SubtitleConfiguration>
    ): MediaSource {
        val uri: Uri = KestrelDecoderCompat.normalizePlaybackUri(source.url)
        val mimeType = inferMimeType(source)
        val mediaItem = MediaItem.Builder()
            .setUri(uri)
            .setSubtitleConfigurations(subtitleConfigs)
            .apply {
                if (mimeType != null) setMimeType(mimeType)
            }
            .build()

        val errorPolicy = DefaultLoadErrorHandlingPolicy(4)
        val isLocal = KestrelDecoderCompat.isLocalSource(source.url)
        if (isLocal) {
            val localDs = DefaultDataSource.Factory(context)
            return when (mimeType) {
                MimeTypes.APPLICATION_M3U8 -> HlsMediaSource.Factory(localDs)
                    .setAllowChunklessPreparation(true)
                    .setLoadErrorHandlingPolicy(errorPolicy)
                    .createMediaSource(mediaItem)
                MimeTypes.APPLICATION_MPD -> DashMediaSource.Factory(localDs)
                    .setLoadErrorHandlingPolicy(errorPolicy)
                    .createMediaSource(mediaItem)
                else -> ProgressiveMediaSource.Factory(localDs)
                    .setLoadErrorHandlingPolicy(errorPolicy)
                    .createMediaSource(mediaItem)
            }
        }

        val httpDs = createDataSourceFactoryForSource(context, baseClient, source)
        val dataSourceFactory = DefaultDataSource.Factory(context, httpDs)

        return when (mimeType) {
            MimeTypes.APPLICATION_M3U8 -> HlsMediaSource.Factory(httpDs)
                .setExtractorFactory(
                    DefaultHlsExtractorFactory(
                        DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                            DefaultTsPayloadReaderFactory.FLAG_IGNORE_H264_STREAM_ERROR or
                            DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS,
                        true
                    )
                )
                .setAllowChunklessPreparation(false)
                .setLoadErrorHandlingPolicy(errorPolicy)
                .createMediaSource(mediaItem)
            MimeTypes.APPLICATION_MPD -> DashMediaSource.Factory(httpDs)
                .setLoadErrorHandlingPolicy(errorPolicy)
                .createMediaSource(mediaItem)
            MimeTypes.VIDEO_MP4,
            MimeTypes.VIDEO_MATROSKA,
            MimeTypes.VIDEO_WEBM -> ProgressiveMediaSource.Factory(dataSourceFactory)
                .setLoadErrorHandlingPolicy(errorPolicy)
                .createMediaSource(mediaItem)
            else -> DefaultMediaSourceFactory(dataSourceFactory)
                .setLoadErrorHandlingPolicy(errorPolicy)
                .createMediaSource(mediaItem)
        }
    }

    /**
     * Hot-swaps to a new [StreamSource] on an EXISTING [ExoPlayer] instance in a few milliseconds
     * without tearing down MediaCodec decoders, audio session, or OkHttp connection pool!
     */
    fun hotSwapSource(
        player: ExoPlayer,
        context: Context,
        baseClient: OkHttpClient,
        source: StreamSource,
        subtitleConfigs: List<MediaItem.SubtitleConfiguration>,
        resumePositionMs: Long
    ) {
        val mediaSource = buildMediaSource(context, baseClient, source, subtitleConfigs)
        player.volume = 1f
        player.setMediaSource(mediaSource, /* resetPosition = */ resumePositionMs <= 0L)
        if (resumePositionMs > 0L) {
            player.seekTo(resumePositionMs)
        }
        player.prepare()
        player.playWhenReady = true
    }
}
