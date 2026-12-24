// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player.upscale

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.opengl.GLSurfaceView
import android.util.AttributeSet
import android.view.Surface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import com.kestrel.core.preferences.SubtitleStudioPrefs
import com.kestrel.domain.model.AppCustomizeSettings
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Hardware-accelerated OpenGL ES 2.0 video surface for real-time Anime4K, Ghibli Style,
 * up-to-4K upscaling, Before/After Compare Wipe, and SDR grading.
 */
@UnstableApi
class KestrelUpscaleVideoView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : GLSurfaceView(context, attrs) {

    private var rendererRef: UpscaleGlRenderer? = null
    private val isInitialized = AtomicBoolean(false)
    private var continuousAnimEnabled = false

    fun initialize(
        onSurfaceReady: (Surface) -> Unit,
        onSurfaceDestroyed: (Surface) -> Unit,
        onOutputSizeChanged: (width: Int, height: Int) -> Unit,
        onGlError: (String) -> Unit
    ) {
        if (!isInitialized.compareAndSet(false, true)) return
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
        holder.setFormat(PixelFormat.RGBA_8888)
        preserveEGLContextOnPause = true
        keepScreenOn = true

        val glRenderer = UpscaleGlRenderer(
            requestRenderCallback = { requestRender() },
            onSurfaceReady = onSurfaceReady,
            onSurfaceDestroyed = onSurfaceDestroyed,
            onOutputSizeChanged = onOutputSizeChanged,
            onGlError = onGlError
        )
        rendererRef = glRenderer
        setRenderer(glRenderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun updateSettings(settings: VideoUpscaleSettings, isPlaying: Boolean) {
        rendererRef?.updateSettings(settings)
        val wantContinuous = settings.needsContinuousAnimation && isPlaying
        if (continuousAnimEnabled != wantContinuous) {
            continuousAnimEnabled = wantContinuous
            renderMode = if (wantContinuous) RENDERMODE_CONTINUOUSLY else RENDERMODE_WHEN_DIRTY
        }
        requestRender()
    }

    fun updateCompareSplit(splitFraction: Float) {
        rendererRef?.updateCompareSplit(splitFraction)
    }

    fun updateVideoGeometry(width: Int, height: Int, pixelWidthHeightRatio: Float) {
        rendererRef?.updateVideoGeometry(width, height, pixelWidthHeightRatio)
    }

    fun updateResizeMode(resizeMode: Int) {
        rendererRef?.updateResizeMode(resizeMode)
    }

    fun releaseResources() {
        val renderer = rendererRef ?: return
        queueEvent {
            renderer.releaseOnGlThread()
        }
    }
}

/**
 * Compose wrapper connecting [KestrelUpscaleVideoView] + overlaid transparent [SubtitleView]
 * directly to [ExoPlayer], enabling real-time Anime4K / Ghibli shaders and Compare split-screen
 * without touching ExoPlayer streams or network sources.
 */
@UnstableApi
@Composable
fun KestrelGlPlayerVideoSurface(
    exoPlayer: ExoPlayer,
    settings: VideoUpscaleSettings,
    resizeMode: Int,
    isPlaying: Boolean,
    compareSplitFraction: Float,
    customize: AppCustomizeSettings,
    subtitlePrefs: SubtitleStudioPrefs?,
    onGlError: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeCues by remember { mutableStateOf(exoPlayer.currentCues.cues) }
    var glViewRef by remember { mutableStateOf<KestrelUpscaleVideoView?>(null) }
    var firstFrameRendered by remember(exoPlayer) { mutableStateOf(false) }
    var attachedSurface by remember(exoPlayer) { mutableStateOf<Surface?>(null) }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                glViewRef?.updateVideoGeometry(
                    width = videoSize.width,
                    height = videoSize.height,
                    pixelWidthHeightRatio = videoSize.pixelWidthHeightRatio
                )
            }

            override fun onRenderedFirstFrame() {
                firstFrameRendered = true
            }

            override fun onCues(cueGroup: CueGroup) {
                activeCues = cueGroup.cues
            }
        }
        exoPlayer.addListener(listener)
        val initialSize = exoPlayer.videoSize
        if (initialSize.width > 0 && initialSize.height > 0) {
            glViewRef?.updateVideoGeometry(
                width = initialSize.width,
                height = initialSize.height,
                pixelWidthHeightRatio = initialSize.pixelWidthHeightRatio
            )
        }
        onDispose {
            exoPlayer.removeListener(listener)
            attachedSurface?.let { s ->
                runCatching { exoPlayer.clearVideoSurface(s) }
            }
            attachedSurface = null
        }
    }

    // Black-screen watchdog: if ExoPlayer plays audio and advances position for >1.8s on GL
    // without delivering a single rendered video frame, immediately fall back to native SurfaceView.
    LaunchedEffect(exoPlayer, firstFrameRendered, isPlaying) {
        if (firstFrameRendered || !isPlaying) return@LaunchedEffect
        val startPos = exoPlayer.currentPosition
        delay(1_800L)
        val advanced = exoPlayer.currentPosition - startPos
        val hasVideoTrack = exoPlayer.videoFormat != null || (exoPlayer.videoSize.width > 0 && exoPlayer.videoSize.height > 0)
        if (!firstFrameRendered && exoPlayer.playbackState == Player.STATE_READY && exoPlayer.isPlaying && (advanced > 450L || hasVideoTrack)) {
            onGlError("GL_BLACK_FRAME_WATCHDOG")
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                KestrelUpscaleVideoView(ctx).apply {
                    glViewRef = this
                    initialize(
                        onSurfaceReady = { surface ->
                            attachedSurface = surface
                            firstFrameRendered = false
                            exoPlayer.setVideoSurface(surface)
                            val vs = exoPlayer.videoSize
                            if (vs.width > 0 && vs.height > 0) {
                                updateVideoGeometry(vs.width, vs.height, vs.pixelWidthHeightRatio)
                            }
                        },
                        onSurfaceDestroyed = { surface ->
                            if (attachedSurface === surface) {
                                attachedSurface = null
                            }
                            runCatching { exoPlayer.clearVideoSurface(surface) }
                        },
                        onOutputSizeChanged = { _, _ -> },
                        onGlError = onGlError
                    )
                    updateResizeMode(resizeMode)
                    updateSettings(settings, isPlaying)
                    updateCompareSplit(compareSplitFraction)
                }
            },
            update = { view ->
                glViewRef = view
                view.updateResizeMode(resizeMode)
                view.updateSettings(settings, isPlaying)
                view.updateCompareSplit(compareSplitFraction)
            },
            onRelease = { view ->
                view.releaseResources()
                if (glViewRef === view) glViewRef = null
            },
            modifier = Modifier.fillMaxSize()
        )

        // Native ExoPlayer cues overlay (transparent SubtitleView styled with 24+ subtitle prefs)
        AndroidView(
            factory = { ctx ->
                SubtitleView(ctx).apply {
                    applyGlSubtitleStyle(this, customize, subtitlePrefs)
                    setCues(activeCues)
                }
            },
            update = { sv ->
                applyGlSubtitleStyle(sv, customize, subtitlePrefs)
                sv.setCues(activeCues)
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

@UnstableApi
private fun applyGlSubtitleStyle(
    sv: SubtitleView,
    customize: AppCustomizeSettings,
    subtitlePrefs: SubtitleStudioPrefs?
) {
    runCatching {
        sv.setApplyEmbeddedStyles(false)
        sv.setApplyEmbeddedFontSizes(false)
        val fgColor = subtitlePrefs?.textColorHex?.toInt() ?: customize.tvSubtitleTextColorHex.toInt()
        val bgColor = if (subtitlePrefs != null) {
            val baseBg = subtitlePrefs.backgroundColorHex.toInt()
            AndroidColor.argb(
                (subtitlePrefs.backgroundOpacity.coerceIn(0f, 1f) * 255f).toInt(),
                AndroidColor.red(baseBg),
                AndroidColor.green(baseBg),
                AndroidColor.blue(baseBg)
            )
        } else {
            customize.tvSubtitleBgColorHex.toInt()
        }
        val edgeColor = customize.tvSubtitleOutlineColorHex.toInt()
        val edgeType = if (customize.tvSubtitleOutline || subtitlePrefs != null) {
            CaptionStyleCompat.EDGE_TYPE_OUTLINE
        } else {
            CaptionStyleCompat.EDGE_TYPE_NONE
        }
        val typeface = if (customize.tvSubtitleBold) {
            Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        } else {
            Typeface.SANS_SERIF
        }
        sv.setStyle(
            CaptionStyleCompat(
                fgColor,
                bgColor,
                AndroidColor.TRANSPARENT,
                edgeType,
                edgeColor,
                typeface
            )
        )
        val sizeFactor = if (subtitlePrefs != null) {
            (subtitlePrefs.fontSizeSp.coerceIn(12, 36) / 20f)
        } else {
            (customize.tvSubtitleSizePercent.coerceIn(60, 200)) / 100f
        }
        sv.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * sizeFactor)
        val bottomFraction = (customize.tvSubtitleVerticalOffsetPercent.coerceIn(0, 35)) / 100f
        sv.setBottomPaddingFraction(bottomFraction)
    }
}
