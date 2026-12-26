// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kestrel.core.preferences.AppUiStylePrefsStore
import com.kestrel.core.preferences.KizakuLandscapePlayerStyle
import com.kestrel.core.preferences.KizakuPortraitPlayerStyle
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.PlayerCustomizationSettings
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.playback.PlaybackSession
import com.kestrel.feature.player.upscale.ColorAndShadersSheet
import com.kestrel.feature.player.upscale.VideoUpscaleSettings

/**
 * Adaptive Portrait <-> Landscape Player Host.
 * Connects all UI styles from Settings -> Appearance -> App UI Style, separate Audio/Sub/Ep/Source
 * sheets, and the full-width horizontal Anime4K + Ghibli + Compare split-screen overlay.
 */
@Composable
fun KestrelAdaptivePlayerHost(
    activity: Activity?,
    session: PlaybackSession,
    playerCust: PlayerCustomizationSettings,
    initialLandscape: Boolean,
    isPlaying: Boolean,
    isBuffering: Boolean,
    isMuted: Boolean,
    controlsVisible: Boolean,
    isControlsLocked: Boolean,
    positionMs: Long,
    durationMs: Long,
    playbackSpeed: Float,
    aspectLabel: String,
    activeAudioLabel: String,
    activeSubtitleLabel: String,
    previousEpisode: Episode?,
    nextEpisode: Episode?,
    autoPlayNext: Boolean,
    activeSkipSegment: SkipSegment?,
    upscaleSettings: VideoUpscaleSettings = VideoUpscaleSettings.DEFAULT,
    onUpdateUpscaleSettings: (VideoUpscaleSettings) -> Unit = {},
    compareBeforeAfter: Boolean = false,
    onToggleCompare: (Boolean) -> Unit = {},
    compareSplitFraction: Float = 0.5f,
    onUpdateCompareSplit: (Float) -> Unit = {},
    videoSurface: @Composable () -> Unit,
    onToggleControls: () -> Unit,
    onToggleLock: () -> Unit,
    onBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onToggleMute: () -> Unit,
    onSeekByMs: (Long) -> Unit,
    onSeekToFraction: (Float) -> Unit,
    onSkipSegment: (SkipSegment) -> Unit,
    onSelectEpisode: (Episode) -> Unit,
    onSelectSource: (StreamSource) -> Unit = {},
    onSelectAudioTrack: (String) -> Unit = {},
    onSelectSubtitleTrack: (String) -> Unit = {},
    onOpenEpisodesSheet: () -> Unit,
    onOpenSourcesSheet: () -> Unit,
    onOpenAudioSubtitlesSheet: () -> Unit,
    hindiDubActive: Boolean = false,
    onOpenAiDubSheet: () -> Unit = {},
    onOpenSpeedSheet: () -> Unit,
    onCycleAspectRatio: () -> Unit,
    onToggleAutoPlayNext: (Boolean) -> Unit,
    onEnterPip: () -> Unit,
    onInteract: () -> Unit,
    onlineSubtitleContent: @Composable () -> Unit = {},
    audioTracks: List<String> = emptyList(),
    subtitleTracks: List<String> = emptyList(),
    internalEngineLabel: String? = null,
    isBackupEngineActive: Boolean = false,
    onToggleInternalEngine: (() -> Unit)? = null,
    onOrientationChanged: (Boolean) -> Unit = {},
    onOverlayOpenChanged: (Boolean) -> Unit = {},
    onHudSpinnerActiveChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        AppUiStylePrefsStore.initialize(context)
    }

    val uiStyle by AppUiStylePrefsStore.state.collectAsStateWithLifecycle()
    var isLandscapeMode by remember(initialLandscape) { mutableStateOf(initialLandscape) }
    var activeDrawer by remember { mutableStateOf(KizakuPlayerDrawerKind.NONE) }
    var showColorShadersDrawer by remember { mutableStateOf(false) }

    LaunchedEffect(isLandscapeMode) {
        onOrientationChanged(isLandscapeMode)
    }
    LaunchedEffect(activeDrawer, showColorShadersDrawer) {
        onOverlayOpenChanged(activeDrawer != KizakuPlayerDrawerKind.NONE || showColorShadersDrawer)
    }
    val hudHandlesSpinner = (isLandscapeMode && uiStyle.landscapePlayerStyle != KizakuLandscapePlayerStyle.KIZAKU_CINEMA) ||
        (!isLandscapeMode && uiStyle.portraitPlayerStyle == KizakuPortraitPlayerStyle.CLASSIC_PORTRAIT)
    LaunchedEffect(hudHandlesSpinner) {
        onHudSpinnerActiveChanged(hudHandlesSpinner)
    }

    DisposableEffect(activity, isLandscapeMode) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (isLandscapeMode) {
            controller?.hide(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = isLandscapeMode,
            transitionSpec = {
                (fadeIn(tween(220, easing = FastOutSlowInEasing)) + scaleIn(initialScale = 0.97f))
                    .togetherWith(fadeOut(tween(170, easing = FastOutSlowInEasing)) + scaleOut(targetScale = 0.98f))
            },
            label = "kestrelPlayerOrientationMode",
            modifier = Modifier.fillMaxSize()
        ) { landscape ->
            if (landscape) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF14171C))
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = {
                                if (activeDrawer != KizakuPlayerDrawerKind.NONE) {
                                    activeDrawer = KizakuPlayerDrawerKind.NONE
                                } else if (!showColorShadersDrawer) {
                                    onToggleControls()
                                }
                            })
                        }
                ) {
                    videoSurface()

                    when (uiStyle.landscapePlayerStyle) {
                        KizakuLandscapePlayerStyle.KIZAKU_CINEMA -> {
                            KestrelCinemaPlayerHud(
                                session = session,
                                playerCust = playerCust,
                                isPlaying = isPlaying,
                                visible = controlsVisible && activeDrawer == KizakuPlayerDrawerKind.NONE && !showColorShadersDrawer,
                                isLocked = isControlsLocked,
                                positionMs = positionMs,
                                durationMs = durationMs,
                                playbackSpeed = playbackSpeed,
                                aspectLabel = aspectLabel,
                                activeAudioLabel = activeAudioLabel,
                                activeSubtitleLabel = activeSubtitleLabel,
                                hasPreviousEpisode = previousEpisode != null,
                                hasNextEpisode = nextEpisode != null,
                                activeSkipSegment = activeSkipSegment,
                                onToggleLock = onToggleLock,
                                onBack = onBack,
                                onSwitchToPortrait = { isLandscapeMode = false },
                                onTogglePlayPause = onTogglePlayPause,
                                onSeekByMs = onSeekByMs,
                                onSeekToFraction = onSeekToFraction,
                                onSkipSegment = onSkipSegment,
                                onPreviousEpisode = { previousEpisode?.let(onSelectEpisode) },
                                onNextEpisode = { nextEpisode?.let(onSelectEpisode) },
                                onOpenEpisodesSheet = { activeDrawer = KizakuPlayerDrawerKind.EPISODES_POSTER },
                                onOpenSourcesSheet = { activeDrawer = KizakuPlayerDrawerKind.SOURCES_SERVERS },
                                onOpenAudioSubtitlesSheet = { activeDrawer = KizakuPlayerDrawerKind.SUBTITLES_ONLY },
                                onOpenColorShadersSheet = { showColorShadersDrawer = true },
                                hindiDubActive = hindiDubActive,
                                onOpenAiDubSheet = onOpenAiDubSheet,
                                onOpenSpeedSheet = onOpenSpeedSheet,
                                onCycleAspectRatio = onCycleAspectRatio,
                                onEnterPip = onEnterPip,
                                onInteract = onInteract
                            )
                        }

                        KizakuLandscapePlayerStyle.CAPSULE_DOCK_PRO,
                        KizakuLandscapePlayerStyle.THEATER_CLEAN_BAR -> {
                            KizakuUnifiedPlayerHud(
                                visible = controlsVisible && activeDrawer == KizakuPlayerDrawerKind.NONE && !showColorShadersDrawer,
                                isLocked = isControlsLocked,
                                hudStyle = uiStyle.landscapePlayerStyle,
                                session = session,
                                isPlaying = isPlaying,
                                isBuffering = isBuffering,
                                positionMs = positionMs,
                                durationMs = durationMs,
                                playbackSpeed = playbackSpeed,
                                aspectLabel = aspectLabel,
                                activeAudioLabel = activeAudioLabel,
                                activeSubtitleLabel = activeSubtitleLabel,
                                hasPreviousEpisode = previousEpisode != null,
                                hasNextEpisode = nextEpisode != null,
                                activeSkipSegment = activeSkipSegment,
                                onBack = onBack,
                                onSwitchToPortrait = { isLandscapeMode = false },
                                onToggleLock = onToggleLock,
                                onTogglePlayPause = onTogglePlayPause,
                                onSeekByMs = onSeekByMs,
                                onSeekToFraction = onSeekToFraction,
                                onSkipSegment = onSkipSegment,
                                onPreviousEpisode = { previousEpisode?.let(onSelectEpisode) },
                                onNextEpisode = { nextEpisode?.let(onSelectEpisode) },
                                onSelectEpisode = onSelectEpisode,
                                onSelectSource = onSelectSource,
                                onOpenColorShadersDrawer = { showColorShadersDrawer = true },
                                onOpenAudioOnly = {
                                    if (uiStyle.separateAudioAndSubtitleMenus) {
                                        activeDrawer = KizakuPlayerDrawerKind.AUDIO_ONLY
                                    } else {
                                        onOpenAudioSubtitlesSheet()
                                    }
                                },
                                onOpenSubtitlesOnly = {
                                    if (uiStyle.separateAudioAndSubtitleMenus) {
                                        activeDrawer = KizakuPlayerDrawerKind.SUBTITLES_ONLY
                                    } else {
                                        onOpenAudioSubtitlesSheet()
                                    }
                                },
                                onOpenEpisodesOnly = { activeDrawer = KizakuPlayerDrawerKind.EPISODES_POSTER },
                                onOpenSourcesOnly = { activeDrawer = KizakuPlayerDrawerKind.SOURCES_SERVERS },
                                onOpenSpeedSheet = onOpenSpeedSheet,
                                onCycleAspectRatio = onCycleAspectRatio,
                                onEnterPip = onEnterPip
                            )
                        }
                    }
                }
            } else {
                when (uiStyle.portraitPlayerStyle) {
                    KizakuPortraitPlayerStyle.STREAMHUB_PORTRAIT -> {
                        KizakuStreamHubPortraitPlayer(
                            session = session,
                            isPlaying = isPlaying,
                            isMuted = isMuted,
                            positionMs = positionMs,
                            durationMs = durationMs,
                            activeAudioLabel = activeAudioLabel,
                            activeSubtitleLabel = activeSubtitleLabel,
                            videoSurface = videoSurface,
                            onBack = onBack,
                            onEnterLandscape = { isLandscapeMode = true },
                            onTogglePlayPause = onTogglePlayPause,
                            onToggleMute = onToggleMute,
                            onSeekToFraction = onSeekToFraction,
                            onOpenAudioOnly = { activeDrawer = KizakuPlayerDrawerKind.AUDIO_ONLY },
                            onOpenSubtitlesOnly = { activeDrawer = KizakuPlayerDrawerKind.SUBTITLES_ONLY },
                            onOpenColorShaders = { showColorShadersDrawer = true },
                            onSelectSource = onSelectSource,
                            onSelectEpisode = onSelectEpisode
                        )
                    }

                    KizakuPortraitPlayerStyle.CLASSIC_PORTRAIT -> {
                        KestrelPortraitPlayerUi(
                            session = session,
                            isPlaying = isPlaying,
                            isBuffering = isBuffering,
                            isMuted = isMuted,
                            controlsVisible = controlsVisible,
                            positionMs = positionMs,
                            durationMs = durationMs,
                            playbackSpeed = playbackSpeed,
                            aspectLabel = aspectLabel,
                            activeAudioLabel = activeAudioLabel,
                            activeSubtitleLabel = activeSubtitleLabel,
                            nextEpisode = nextEpisode,
                            autoPlayNext = autoPlayNext,
                            videoSurface = videoSurface,
                            onToggleControls = onToggleControls,
                            onBack = onBack,
                            onEnterLandscape = { isLandscapeMode = true },
                            onTogglePlayPause = onTogglePlayPause,
                            onToggleMute = onToggleMute,
                            onSeekByMs = onSeekByMs,
                            onSeekToFraction = onSeekToFraction,
                            onOpenSourcesSheet = onOpenSourcesSheet,
                            onOpenAudioSubtitlesSheet = onOpenAudioSubtitlesSheet,
                            onOpenSpeedSheet = onOpenSpeedSheet,
                            onCycleAspectRatio = onCycleAspectRatio,
                            onToggleAutoPlayNext = onToggleAutoPlayNext,
                            onSelectEpisode = onSelectEpisode
                        )
                    }
                }
            }
        }

        // Dedicated Right-Edge Sheets (Audio Only | Subtitles Only | Postered Episodes | Sources)
        Box(modifier = Modifier.align(Alignment.CenterEnd)) {
            when (activeDrawer) {
                KizakuPlayerDrawerKind.AUDIO_ONLY -> {
                    KizakuSeparateAudioSheet(
                        audioTracks = audioTracks,
                        selectedAudio = activeAudioLabel,
                        onSelectAudio = {
                            onSelectAudioTrack(it)
                            activeDrawer = KizakuPlayerDrawerKind.NONE
                        },
                        onClose = { activeDrawer = KizakuPlayerDrawerKind.NONE },
                        internalEngineLabel = internalEngineLabel,
                        isBackupEngineActive = isBackupEngineActive,
                        onToggleInternalEngine = onToggleInternalEngine
                    )
                }

                KizakuPlayerDrawerKind.SUBTITLES_ONLY -> {
                    KizakuSeparateSubtitlesSheet(
                        sourceSubtitles = subtitleTracks,
                        selectedSubtitle = activeSubtitleLabel,
                        onSelectSubtitle = {
                            onSelectSubtitleTrack(it)
                            activeDrawer = KizakuPlayerDrawerKind.NONE
                        },
                        onClose = { activeDrawer = KizakuPlayerDrawerKind.NONE },
                        onlineContent = onlineSubtitleContent
                    )
                }

                KizakuPlayerDrawerKind.EPISODES_POSTER -> {
                    KizakuPosteredEpisodesSheet(
                        session = session,
                        onSelectEpisode = {
                            onSelectEpisode(it)
                            activeDrawer = KizakuPlayerDrawerKind.NONE
                        },
                        onClose = { activeDrawer = KizakuPlayerDrawerKind.NONE }
                    )
                }

                KizakuPlayerDrawerKind.SOURCES_SERVERS -> {
                    KizakuSourcesFilterSheet(
                        sources = (listOf(session.selectedSource) + session.links.streams).distinctBy { it.id },
                        activeSourceId = session.selectedSource.id,
                        onSelectSource = {
                            onSelectSource(it)
                            activeDrawer = KizakuPlayerDrawerKind.NONE
                        },
                        onClose = { activeDrawer = KizakuPlayerDrawerKind.NONE }
                    )
                }

                KizakuPlayerDrawerKind.NONE -> Unit
            }
        }

        // Horizontal Anime4K + Ghibli Bottom Dock & Fullscreen Split-Compare Overlay
        if (showColorShadersDrawer) {
            ColorAndShadersSheet(
                settings = upscaleSettings,
                previewArtworkUrl = session.details.backdropUrl ?: session.details.posterUrl,
                compareActive = compareBeforeAfter,
                compareSplitFraction = compareSplitFraction,
                onUpdateSettings = onUpdateUpscaleSettings,
                onToggleCompare = onToggleCompare,
                onUpdateCompareSplit = onUpdateCompareSplit,
                onReset = { onUpdateUpscaleSettings(VideoUpscaleSettings.DEFAULT) },
                onDismiss = { showColorShadersDrawer = false },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
