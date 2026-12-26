// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player.upscale

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.opengl.GLSurfaceView
import android.util.AttributeSet
import android.util.Log
import android.view.Surface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import com.kestrel.core.preferences.SubtitleStudioPrefs
import com.kestrel.domain.model.AppCustomizeSettings
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay

/**
 * Safe OpenGL ES 2.0 [GLSurfaceView.EGLConfigChooser] that never throws
 * `IllegalArgumentException: No configs match configSpec` on devices whose GPU/surface
 * only exposes RGB_888, RGB_565, or non-zero depth/stencil configs.
 */
private class SafeEs2ConfigChooser(
    private val onNoConfig: () -> Unit
) : GLSurfaceView.EGLConfigChooser {
    override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
        val candidates = listOf(
            intArrayOf(
                EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                EGL10.EGL_SURFACE_TYPE, EGL10.EGL_WINDOW_BIT,
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 0,
                EGL10.EGL_STENCIL_SIZE, 0,
                EGL10.EGL_NONE
            ),
            intArrayOf(
                EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                EGL10.EGL_SURFACE_TYPE, EGL10.EGL_WINDOW_BIT,
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_NONE
            ),
            intArrayOf(
                EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                EGL10.EGL_SURFACE_TYPE, EGL10.EGL_WINDOW_BIT,
                EGL10.EGL_RED_SIZE, 5,
                EGL10.EGL_GREEN_SIZE, 6,
                EGL10.EGL_BLUE_SIZE, 5,
                EGL10.EGL_NONE
            ),
            intArrayOf(
                EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                EGL10.EGL_SURFACE_TYPE, EGL10.EGL_WINDOW_BIT,
                EGL10.EGL_NONE
            )
        )
        val numConfig = IntArray(1)
        val single = arrayOfNulls<EGLConfig>(1)
        for (spec in candidates) {
            if (egl.eglChooseConfig(display, spec, single, 1, numConfig) &&
                numConfig[0] > 0 &&
                single[0] != null
            ) {
                return single[0]!!
            }
        }
        // Final fallback: enumerate any EGL config exposed by the display.
        if (egl.eglGetConfigs(display, single, 1, numConfig) && numConfig[0] > 0 && single[0] != null) {
            return single[0]!!
        }
        onNoConfig()
        throw IllegalStateException("No compatible OpenGL ES 2.0 EGLConfig available")
    }

    companion object {
        private const val EGL_OPENGL_ES2_BIT = 4
    }
}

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
        try {
            setEGLContextClientVersion(2)
            setEGLConfigChooser(SafeEs2ConfigChooser { post { onGlError("NO_EGL_CONFIG") } })
            runCatching { holder.setFormat(PixelFormat.RGBA_8888) }
            preserveEGLContextOnPause = true
            keepScreenOn = true

            val glRenderer = UpscaleGlRenderer(
                requestRenderCallback = { runCatching { requestRender() } },
                onSurfaceReady = onSurfaceReady,
                onSurfaceDestroyed = onSurfaceDestroyed,
                onOutputSizeChanged = onOutputSizeChanged,
                onGlError = onGlError
            )
            rendererRef = glRenderer
            setRenderer(glRenderer)
            renderMode = RENDERMODE_WHEN_DIRTY
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to configure KestrelUpscaleVideoView", t)
            post { onGlError(t.message ?: "GL_INIT_FAILED") }
        }
    }

    fun updateSettings(settings: VideoUpscaleSettings, isPlaying: Boolean) {
        rendererRef?.updateSettings(settings)
        val wantContinuous = settings.needsContinuousAnimation && isPlaying
        if (continuousAnimEnabled != wantContinuous) {
            continuousAnimEnabled = wantContinuous
            runCatching {
                renderMode = if (wantContinuous) RENDERMODE_CONTINUOUSLY else RENDERMODE_WHEN_DIRTY
            }
        }
        runCatching { requestRender() }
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

    fun currentSurface(): Surface? = rendererRef?.currentValidSurface()

    /**
     * Must be invoked AFTER ExoPlayer has detached from the surface on the main thread,
     * guaranteeing MediaCodec never writes to a released BufferQueue.
     */
    fun releaseResources() {
        val renderer = rendererRef ?: return
        renderer.markPlayerDetached()
        runCatching {
            queueEvent {
                renderer.releaseOnGlThread()
            }
        }
    }

    companion object {
        private const val TAG = "KestrelUpscaleView"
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
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentExoPlayer by rememberUpdatedState(exoPlayer)
    val currentOnGlError by rememberUpdatedState(onGlError)
    var activeCues by remember(exoPlayer) { mutableStateOf(runCatching { exoPlayer.currentCues.cues }.getOrDefault(emptyList())) }
    var glViewRef by remember { mutableStateOf<KestrelUpscaleVideoView?>(null) }
    var firstFrameRendered by remember(exoPlayer) { mutableStateOf(false) }
    var attachedSurface by remember(exoPlayer) { mutableStateOf<Surface?>(null) }
    val surfaceActive = remember(exoPlayer) { AtomicBoolean(true) }

    DisposableEffect(lifecycleOwner, glViewRef) {
        val view = glViewRef
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> runCatching { view?.onResume() }
                Lifecycle.Event.ON_PAUSE -> runCatching { view?.onPause() }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(exoPlayer) {
        surfaceActive.set(true)
        firstFrameRendered = false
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
        runCatching { exoPlayer.addListener(listener) }
        // Re-attach the existing valid GL decoder surface when ExoPlayer changes (e.g. source switch)
        // without destroying shaders/FBOs/SurfaceTexture.
        val existingSurface = glViewRef?.currentSurface()
        if (existingSurface != null && existingSurface.isValid) {
            runCatching {
                attachedSurface = existingSurface
                exoPlayer.setVideoSurface(existingSurface)
            }.onFailure { err ->
                currentOnGlError(err.message ?: "REATTACH_SURFACE_FAILED")
            }
        }
        val initialSize = runCatching { exoPlayer.videoSize }.getOrNull()
        if (initialSize != null && initialSize.width > 0 && initialSize.height > 0) {
            glViewRef?.updateVideoGeometry(
                width = initialSize.width,
                height = initialSize.height,
                pixelWidthHeightRatio = initialSize.pixelWidthHeightRatio
            )
        }
        onDispose {
            surfaceActive.set(false)
            runCatching { exoPlayer.removeListener(listener) }
            attachedSurface?.let { s ->
                runCatching { exoPlayer.clearVideoSurface(s) }
            }
            attachedSurface = null
        }
    }

    // Black-screen watchdog: if ExoPlayer plays audio and advances position for >3.5s on GL
    // without delivering a single rendered video frame, fall back to native SurfaceView.
    LaunchedEffect(exoPlayer, firstFrameRendered, isPlaying) {
        if (firstFrameRendered || !isPlaying) return@LaunchedEffect
        val startPos = runCatching { exoPlayer.currentPosition }.getOrDefault(0L)
        delay(3_500L)
        if (!surfaceActive.get() || firstFrameRendered) return@LaunchedEffect
        val advanced = runCatching { exoPlayer.currentPosition - startPos }.getOrDefault(0L)
        val hasVideoTrack = runCatching {
            exoPlayer.videoFormat != null || (exoPlayer.videoSize.width > 0 && exoPlayer.videoSize.height > 0)
        }.getOrDefault(false)
        val readyAndPlaying = runCatching {
            exoPlayer.playbackState == Player.STATE_READY && exoPlayer.isPlaying
        }.getOrDefault(false)
        if (!firstFrameRendered && readyAndPlaying && (advanced > 900L && hasVideoTrack)) {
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
                            if (!surface.isValid) return@initialize
                            val player = currentExoPlayer
                            runCatching {
                                attachedSurface = surface
                                firstFrameRendered = false
                                player.setVideoSurface(surface)
                                val vs = player.videoSize
                                if (vs.width > 0 && vs.height > 0) {
                                    updateVideoGeometry(vs.width, vs.height, vs.pixelWidthHeightRatio)
                                }
                            }.onFailure { err ->
                                currentOnGlError(err.message ?: "SET_SURFACE_FAILED")
                            }
                        },
                        onSurfaceDestroyed = { surface ->
                            if (attachedSurface === surface) {
                                attachedSurface = null
                            }
                            runCatching { currentExoPlayer.clearVideoSurface(surface) }
                        },
                        onOutputSizeChanged = { _, _ -> },
                        onGlError = { msg -> currentOnGlError(msg) }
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
                attachedSurface?.let { s ->
                    runCatching { currentExoPlayer.clearVideoSurface(s) }
                }
                attachedSurface = null
                view.releaseResources()
                runCatching { view.onPause() }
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
