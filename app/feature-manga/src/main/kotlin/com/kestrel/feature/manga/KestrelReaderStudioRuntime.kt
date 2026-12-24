// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.manga

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import com.kestrel.core.preferences.CanvasFlowMode
import com.kestrel.core.preferences.ImageResampleMode
import com.kestrel.core.preferences.KestrelStudioConfigStore
import com.kestrel.core.preferences.ProseThemePalette
import com.kestrel.core.preferences.ProseTypeface
import com.kestrel.core.preferences.ReadingAxisDirection
import com.kestrel.core.preferences.SpreadPairingMode
import com.kestrel.core.preferences.rememberReadingStudioConfig
import com.kestrel.domain.model.MangaDualPageMode
import com.kestrel.domain.model.MangaImageQuality
import com.kestrel.domain.model.MangaReadingDirection
import com.kestrel.domain.model.MangaReadingLayout
import com.kestrel.domain.model.NovelFontFamily
import com.kestrel.domain.model.NovelReaderTheme
import kotlin.math.roundToInt

/**
 * Non-intrusive Reading Studio runtime host around Kestrel's real [MangaReaderScreen].
 *
 * Uses revision-guarded one-way sync so edits made inside Reading Studio flow cleanly into
 * MangaReaderSettings ONCE, while edits made directly inside the reader persist permanently
 * and are NEVER overwritten the next time the reader opens.
 */
@Composable
fun KestrelStudioMangaReaderScreen(
    onBack: () -> Unit,
    viewModel: MangaReaderViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val store = remember(context) { KestrelStudioConfigStore.get(context) }
    val studioConfig = rememberReadingStudioConfig()

    LaunchedEffect(studioConfig.studioRevision) {
        val appliedRev = store.getAppliedMangaStudioRevision()
        if (studioConfig.studioRevision <= appliedRev) return@LaunchedEffect

        // First run with default untouched Studio config: adopt existing reader DataStore settings.
        if (appliedRev < 0L && studioConfig.studioRevision == 0L) {
            store.markMangaStudioRevisionApplied(0L)
            return@LaunchedEffect
        }

        val targetLayout = when (studioConfig.canvasFlow) {
            CanvasFlowMode.ENDLESS_ROLL -> MangaReadingLayout.CONTINUOUS
            CanvasFlowMode.FLIP_SHEET -> MangaReadingLayout.PAGED
        }
        val targetDirection = when (studioConfig.readingAxis) {
            ReadingAxisDirection.BOTTOM_TO_TOP -> MangaReadingDirection.UP
            ReadingAxisDirection.TOP_TO_BOTTOM -> MangaReadingDirection.DOWN
            ReadingAxisDirection.RIGHT_TO_LEFT -> MangaReadingDirection.LEFT
            ReadingAxisDirection.LEFT_TO_RIGHT -> MangaReadingDirection.RIGHT
        }
        val targetDual = when (studioConfig.spreadPairing) {
            SpreadPairingMode.SINGLE_FOLIO -> MangaDualPageMode.SINGLE
            SpreadPairingMode.SMART_TABLET_SPREAD -> MangaDualPageMode.DUAL
            SpreadPairingMode.ALWAYS_SPREAD -> MangaDualPageMode.DUAL
        }
        val targetQuality = when (studioConfig.resampleMode) {
            ImageResampleMode.PIXEL_CRISP -> MangaImageQuality.LOW
            ImageResampleMode.SMOOTH_FAST -> MangaImageQuality.LOW
            ImageResampleMode.BALANCED_CORE -> MangaImageQuality.MEDIUM
            ImageResampleMode.STUDIO_SHARP -> MangaImageQuality.HIGH
            ImageResampleMode.ULTRA_PRESCALE -> MangaImageQuality.ORIGINAL
        }
        viewModel.updateReaderSettings { cur ->
            cur.copy(
                layout = targetLayout,
                direction = targetDirection,
                dualPageMode = targetDual,
                autoWebtoonMode = studioConfig.smartStripDetection,
                fitToScreenWidth = studioConfig.fillViewportWidth,
                cropBorders = studioConfig.trimOuterMargins,
                spacedPages = studioConfig.sheetGapSpacing,
                alwaysShowChapterTransition = studioConfig.seamlessIssueDivider,
                persistentPageIndicator = studioConfig.alwaysShowPageCounter,
                keepScreenOn = studioConfig.comicKeepAwake,
                overscroll = studioConfig.edgePullIssueSwitch,
                longPressForPageActions = studioConfig.longPressSheetMenu,
                autoScroll = studioConfig.comicHandsFreeCruise,
                autoScrollSpeed = studioConfig.comicCruiseSpeed.coerceIn(0.4f, 3.0f),
                volumeKeysNavigation = studioConfig.comicRockerPageTurn,
                invertVolumeKeys = studioConfig.comicReverseRocker,
                imageFilterQuality = targetQuality
            )
        }
        store.markMangaStudioRevisionApplied(studioConfig.studioRevision)
    }

    MangaReaderScreen(
        onBack = onBack,
        viewModel = viewModel
    )
}

/**
 * Non-intrusive Reading Studio runtime host around Kestrel's real [NovelReaderScreen].
 *
 * Uses revision-guarded one-way sync so edits made inside Reading Studio apply ONCE, while
 * theme, font, font size, line height, spacing, margins, and keep-awake changes made inside
 * the Novel Reader persist permanently without being overridden on next open.
 */
@Composable
fun KestrelStudioNovelReaderScreen(
    onBack: () -> Unit,
    viewModel: NovelReaderViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val store = remember(context) { KestrelStudioConfigStore.get(context) }
    val studioConfig = rememberReadingStudioConfig()

    LaunchedEffect(studioConfig.studioRevision) {
        val appliedRev = store.getAppliedNovelStudioRevision()
        if (studioConfig.studioRevision <= appliedRev) return@LaunchedEffect

        // First run with default untouched Studio config: preserve existing reader DataStore settings.
        if (appliedRev < 0L && studioConfig.studioRevision == 0L) {
            store.markNovelStudioRevisionApplied(0L)
            return@LaunchedEffect
        }

        val mappedTheme = when (studioConfig.prosePalette) {
            ProseThemePalette.PAPER_DAY -> NovelReaderTheme.WARM_SEPIA
            ProseThemePalette.PARCHMENT_WARM -> NovelReaderTheme.ESPRESSO
            ProseThemePalette.OBSIDIAN_NIGHT -> NovelReaderTheme.CHARCOAL
            ProseThemePalette.FOLLOW_SYSTEM -> NovelReaderTheme.MIDNIGHT_PURPLE
        }
        val mappedFont = when (studioConfig.proseTypeface) {
            ProseTypeface.EDITORIAL_SERIF, ProseTypeface.INK_SCRIPT -> NovelFontFamily.SERIF
            ProseTypeface.STUDIO_MONO -> NovelFontFamily.MONO
            ProseTypeface.CLEAN_SANS, ProseTypeface.DEVICE_DEFAULT -> NovelFontFamily.SANS
        }
        viewModel.updateSettings { cur ->
            cur.copy(
                theme = mappedTheme,
                fontFamily = mappedFont,
                fontSizeSp = studioConfig.proseTypeScalePt.roundToInt().coerceIn(13, 30),
                lineHeightMultiplier = studioConfig.proseLineLeading.coerceIn(1.3f, 2.2f),
                paragraphSpacingDp = studioConfig.proseBlockGapPx.roundToInt().coerceIn(8, 36),
                keepScreenOn = studioConfig.proseKeepAwake
            )
        }
        store.markNovelStudioRevisionApplied(studioConfig.studioRevision)
    }

    NovelReaderScreen(
        onBack = onBack,
        viewModel = viewModel
    )
}
