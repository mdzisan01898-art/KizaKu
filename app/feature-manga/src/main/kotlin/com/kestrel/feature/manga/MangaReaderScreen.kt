// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.manga

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.MediaStore
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.SuccessResult
import com.kestrel.core.designsystem.KizakuReaderPageSkeleton
import com.kestrel.core.designsystem.EmptyStateView
import com.kestrel.core.designsystem.KestrelColorTokens
import com.kestrel.core.designsystem.buildKestrelMangaPageImageRequest
import com.kestrel.core.designsystem.rememberKestrelMangaPageImageRequest
import com.kestrel.core.preferences.CanvasFlowMode
import com.kestrel.core.preferences.KestrelStudioConfigStore
import com.kestrel.core.preferences.KestrelVolumeKeyDispatcher
import com.kestrel.core.preferences.ReadingAxisDirection
import com.kestrel.core.preferences.ReadingChromeSkin
import com.kestrel.core.preferences.SpreadPairingMode
import com.kestrel.core.preferences.TouchGridAxis
import com.kestrel.core.preferences.TouchGridMode
import com.kestrel.core.preferences.TouchZoneCommand
import com.kestrel.core.preferences.rememberReadingStudioConfig
import com.kestrel.domain.model.MangaChapter
import com.kestrel.domain.model.MangaControlTheme
import com.kestrel.domain.model.MangaDualPageMode
import com.kestrel.domain.model.MangaPage
import com.kestrel.domain.model.MangaReaderBackground
import com.kestrel.domain.model.MangaReaderSettings
import com.kestrel.domain.model.MangaReadingDirection
import com.kestrel.domain.model.MangaReadingLayout
import com.kestrel.feature.manga.translate.LocalGgufRuntime
import com.kestrel.feature.manga.translate.MangaOverlayLayoutEngine
import com.kestrel.feature.manga.translate.MangaTranslatePrefs
import com.kestrel.feature.manga.translate.MangaTranslateRuntime
import com.kestrel.feature.manga.translate.MangaTranslateSettings
import com.kestrel.feature.manga.translate.MangaTranslateSheet
import com.kestrel.feature.manga.translate.PreparedBubbleDraw
import com.kestrel.feature.manga.translate.TranslateHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

private enum class PageSliceHalf { FULL, LEFT_HALF, RIGHT_HALF }

private data class RenderSlot(
    val primaryPage: MangaPage,
    val primaryIndex: Int,
    val secondaryPage: MangaPage? = null,
    val secondaryIndex: Int? = null,
    val sliceHalf: PageSliceHalf = PageSliceHalf.FULL,
    val isTransition: Boolean = false
)

private data class MangaChromePalette(
    val barBg: Color,
    val barBorder: Color,
    val accent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val isFrostGlass: Boolean
)

@OptIn(FlowPreview::class, ExperimentalMaterial3Api::class)
@Composable
fun MangaReaderScreen(
    onBack: () -> Unit,
    viewModel: MangaReaderViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = state.readerSettings
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val activity = remember(context) { context.findMangaHostActivity() }
    val studioStore = remember(context) { KestrelStudioConfigStore.get(context) }
    val studioConfig = rememberReadingStudioConfig()
    val configuration = LocalConfiguration.current

    var controlsVisible by remember { mutableStateOf(true) }
    var showChaptersSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showTranslateSheet by remember { mutableStateOf(false) }
    var translateNonce by remember { mutableIntStateOf(0) }
    var longPressedPage by remember { mutableStateOf<MangaPage?>(null) }
    var pageActionRetryNonceMap by remember(state.currentChapter?.id) {
        mutableStateOf<Map<Int, Int>>(emptyMap())
    }
    var autoWebtoonTriggered by remember(state.currentChapter?.id) { mutableStateOf(false) }
    var showEInkFlash by remember { mutableStateOf(false) }
    var overscrollMessage by remember { mutableStateOf<String?>(null) }

    val seriesTranslateKey = remember(state.mangaTitle, state.currentChapter?.id) {
        state.mangaTitle.ifBlank { state.currentChapter?.id ?: "global_manga" }
    }
    var translateSettings by remember(seriesTranslateKey) {
        mutableStateOf(
            MangaTranslatePrefs.loadForSeries(context, seriesTranslateKey)
        )
    }

    LaunchedEffect(translateSettings) {
        MangaTranslateRuntime.settings = translateSettings
    }

    // Configure translate cache dir lazily off the main thread ONLY when needed
    LaunchedEffect(translateSettings.enabled) {
        if (translateSettings.enabled) {
            withContext(Dispatchers.IO) {
                MangaTranslatePrefs.configure(context)
                MangaTranslateRuntime.configure(context)
                LocalGgufRuntime.configure(context)
            }
        }
    }

    // 1. Keep screen awake according to MangaReaderSettings (persisted directly by reader)
    DisposableEffect(activity, settings.keepScreenOn) {
        val window = activity?.window
        if (settings.keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // 2. Custom screen brightness override (restores system brightness cleanly on exit)
    DisposableEffect(activity, settings.customBrightness, settings.brightnessLevel) {
        val window = activity?.window
        if (window != null) {
            val lp = window.attributes
            lp.screenBrightness = if (settings.customBrightness) {
                settings.brightnessLevel.coerceIn(0.05f, 1.0f)
            } else {
                WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
            window.attributes = lp
        }
        onDispose {
            if (window != null) {
                val lp = window.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = lp
            }
        }
    }

    // Effective layout respects Auto Webtoon Mode when tall strips are detected
    val effectiveLayout = if (autoWebtoonTriggered && settings.autoWebtoonMode) {
        MangaReadingLayout.CONTINUOUS
    } else {
        settings.layout
    }

    val effectiveDualMode = remember(settings.dualPageMode, studioConfig.spreadPairing, configuration.screenWidthDp) {
        when {
            settings.dualPageMode != MangaDualPageMode.SINGLE -> settings.dualPageMode
            studioConfig.spreadPairing == SpreadPairingMode.ALWAYS_SPREAD -> MangaDualPageMode.DUAL
            studioConfig.spreadPairing == SpreadPairingMode.SMART_TABLET_SPREAD && configuration.screenWidthDp >= 600 ->
                MangaDualPageMode.DUAL
            else -> MangaDualPageMode.SINGLE
        }
    }

    val isRtl = settings.direction == MangaReadingDirection.LEFT
    val isVerticalPaged = effectiveLayout == MangaReadingLayout.PAGED &&
        (settings.direction == MangaReadingDirection.UP || settings.direction == MangaReadingDirection.DOWN)
    val isReverseLayout = settings.direction == MangaReadingDirection.UP || settings.direction == MangaReadingDirection.LEFT

    // Non-snapshot caches prevent measuring one page's aspect ratio from recomposing sibling pages
    val aspectRatioCache = remember(state.currentChapter?.id) {
        ConcurrentHashMap<String, Float>()
    }
    val chapterSeedRatio = remember(state.currentChapter?.id) {
        AtomicReference(0.70f)
    }
    val pageDimsCache = remember(state.currentChapter?.id) {
        ConcurrentHashMap<String, Pair<Int, Int>>()
    }

    // Compute render slots for Single / Dual / Split + Chapter Transition page
    val renderSlots = remember(
        state.pages,
        effectiveDualMode,
        effectiveLayout,
        settings.alwaysShowChapterTransition,
        state.currentChapterIndex,
        state.chapters.size
    ) {
        val pages = state.pages
        if (pages.isEmpty()) return@remember emptyList()
        val list = mutableListOf<RenderSlot>()
        when {
            effectiveLayout == MangaReadingLayout.CONTINUOUS -> {
                pages.forEachIndexed { idx, p ->
                    list.add(RenderSlot(primaryPage = p, primaryIndex = idx))
                }
            }
            effectiveDualMode == MangaDualPageMode.DUAL -> {
                var i = 0
                while (i < pages.size) {
                    val first = pages[i]
                    val second = pages.getOrNull(i + 1)
                    list.add(
                        RenderSlot(
                            primaryPage = first,
                            primaryIndex = i,
                            secondaryPage = second,
                            secondaryIndex = if (second != null) i + 1 else null
                        )
                    )
                    i += 2
                }
            }
            effectiveDualMode == MangaDualPageMode.SPLIT -> {
                pages.forEachIndexed { idx, p ->
                    val ratio = aspectRatioCache[p.imageUrl] ?: 0.7f
                    if (ratio > 1.05f) {
                        val firstHalf = if (isRtl) PageSliceHalf.RIGHT_HALF else PageSliceHalf.LEFT_HALF
                        val secondHalf = if (isRtl) PageSliceHalf.LEFT_HALF else PageSliceHalf.RIGHT_HALF
                        list.add(RenderSlot(primaryPage = p, primaryIndex = idx, sliceHalf = firstHalf))
                        list.add(RenderSlot(primaryPage = p, primaryIndex = idx, sliceHalf = secondHalf))
                    } else {
                        list.add(RenderSlot(primaryPage = p, primaryIndex = idx, sliceHalf = PageSliceHalf.FULL))
                    }
                }
            }
            else -> {
                pages.forEachIndexed { idx, p ->
                    list.add(RenderSlot(primaryPage = p, primaryIndex = idx))
                }
            }
        }
        if (settings.alwaysShowChapterTransition && state.chapters.isNotEmpty()) {
            list.add(
                RenderSlot(
                    primaryPage = pages.last(),
                    primaryIndex = pages.lastIndex,
                    isTransition = true
                )
            )
        }
        list
    }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var autoScrolling by remember { mutableStateOf(settings.autoScroll) }
    val listState = rememberLazyListState()
    val pagerState = rememberPagerState(pageCount = { maxOf(1, renderSlots.size) })
    val nativeFling = ScrollableDefaults.flingBehavior()
    val isUserDraggingList by listState.interactionSource.collectIsDraggedAsState()
    val isUserDraggingPager by pagerState.interactionSource.collectIsDraggedAsState()

    val currentLogicalPage by remember(effectiveLayout, renderSlots) {
        derivedStateOf {
            if (effectiveLayout == MangaReadingLayout.CONTINUOUS) {
                val idx = listState.firstVisibleItemIndex.coerceIn(0, maxOf(0, renderSlots.lastIndex))
                renderSlots.getOrNull(idx)?.primaryIndex ?: 0
            } else {
                val idx = pagerState.currentPage.coerceIn(0, maxOf(0, renderSlots.lastIndex))
                renderSlots.getOrNull(idx)?.primaryIndex ?: 0
            }
        }
    }

    // Track whether the user is actively scrolling/flinging so layout & OCR never stall scroll frames
    val isScrollingState = remember(effectiveLayout, listState, pagerState) {
        derivedStateOf {
            if (effectiveLayout == MangaReadingLayout.CONTINUOUS) {
                listState.isScrollInProgress
            } else {
                pagerState.isScrollInProgress
            }
        }
    }

    LaunchedEffect(settings.autoScroll) {
        autoScrolling = settings.autoScroll
    }

    // Navigate-by-number aware chapter stepping helpers
    fun findPrevChapterIndex(): Int? {
        val chapters = state.chapters
        val cur = state.currentChapter ?: return null
        if (!settings.navigateByNumber || cur.chapterNumber <= 0f) {
            return (state.currentChapterIndex - 1).takeIf { it >= 0 }
        }
        val lower = chapters.mapIndexedNotNull { idx, ch ->
            if (ch.chapterNumber > 0f && ch.chapterNumber < cur.chapterNumber) idx to ch.chapterNumber else null
        }.maxByOrNull { it.second }?.first
        return lower ?: (state.currentChapterIndex - 1).takeIf { it >= 0 }
    }

    fun findNextChapterIndex(): Int? {
        val chapters = state.chapters
        val cur = state.currentChapter ?: return null
        if (!settings.navigateByNumber || cur.chapterNumber <= 0f) {
            return (state.currentChapterIndex + 1).takeIf { it < chapters.size }
        }
        val higher = chapters.mapIndexedNotNull { idx, ch ->
            if (ch.chapterNumber > cur.chapterNumber) idx to ch.chapterNumber else null
        }.minByOrNull { it.second }?.first
        return higher ?: (state.currentChapterIndex + 1).takeIf { it < chapters.size }
    }

    val prevChapterIndex = remember(state.chapters, state.currentChapterIndex, settings.navigateByNumber) {
        findPrevChapterIndex()
    }
    val nextChapterIndex = remember(state.chapters, state.currentChapterIndex, settings.navigateByNumber) {
        findNextChapterIndex()
    }

    fun goPrevChapter() {
        val idx = findPrevChapterIndex() ?: return
        viewModel.selectChapter(idx)
    }

    fun goNextChapter() {
        val idx = findNextChapterIndex() ?: return
        viewModel.selectChapter(idx)
    }

    // Persist reader-side edits to DataStore AND mirror silently to Reading Studio (no override bump!)
    val updateReaderSettingsSynced: ((MangaReaderSettings) -> MangaReaderSettings) -> Unit = { transform ->
        val next = transform(settings)
        viewModel.updateReaderSettings(transform)
        studioStore.updateReadingSilently { s ->
            s.copy(
                canvasFlow = when (next.layout) {
                    MangaReadingLayout.CONTINUOUS -> CanvasFlowMode.ENDLESS_ROLL
                    MangaReadingLayout.PAGED -> CanvasFlowMode.FLIP_SHEET
                },
                readingAxis = when (next.direction) {
                    MangaReadingDirection.UP -> ReadingAxisDirection.BOTTOM_TO_TOP
                    MangaReadingDirection.DOWN -> ReadingAxisDirection.TOP_TO_BOTTOM
                    MangaReadingDirection.LEFT -> ReadingAxisDirection.RIGHT_TO_LEFT
                    MangaReadingDirection.RIGHT -> ReadingAxisDirection.LEFT_TO_RIGHT
                },
                fillViewportWidth = next.fitToScreenWidth,
                trimOuterMargins = next.cropBorders,
                sheetGapSpacing = next.spacedPages,
                smartStripDetection = next.autoWebtoonMode,
                seamlessIssueDivider = next.alwaysShowChapterTransition,
                alwaysShowPageCounter = next.persistentPageIndicator,
                comicKeepAwake = next.keepScreenOn,
                edgePullIssueSwitch = next.overscroll,
                longPressSheetMenu = next.longPressForPageActions,
                comicHandsFreeCruise = next.autoScroll,
                comicCruiseSpeed = next.autoScrollSpeed,
                comicRockerPageTurn = next.volumeKeysNavigation,
                comicReverseRocker = next.invertVolumeKeys
            )
        }
    }

    // Guarded chapter reset: ONLY resets scroll when switching to a genuinely NEW non-blank chapter
    var lastResetChapterId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state.currentChapter?.id) {
        val cid = state.currentChapter?.id?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        if (lastResetChapterId != null && lastResetChapterId != cid) {
            listState.scrollToItem(0)
            if (pagerState.currentPage != 0) {
                pagerState.scrollToPage(0)
            }
        }
        lastResetChapterId = cid
    }

    // Jump to the page where the reader stopped last time.
    LaunchedEffect(state.currentChapter?.id, state.pages.size) {
        val target = state.initialPage
        if (target <= 0 || target >= state.pages.size) return@LaunchedEffect
        if (effectiveLayout == MangaReadingLayout.CONTINUOUS) {
            listState.scrollToItem(target.coerceIn(0, maxOf(0, renderSlots.lastIndex)))
        } else {
            val slotIdx = renderSlots.indexOfFirst { it.primaryIndex == target || it.secondaryIndex == target }
                .takeIf { it >= 0 } ?: target
            pagerState.scrollToPage(slotIdx.coerceIn(0, maxOf(0, renderSlots.lastIndex)))
        }
    }

    val baseThemeColors = rememberMangaThemeColors()
    val chromePalette = remember(settings.controlTheme, studioConfig.chromeSkin, baseThemeColors) {
        val isFrost = studioConfig.chromeSkin == ReadingChromeSkin.FROST_GLASS
        when (settings.controlTheme) {
            MangaControlTheme.DEFAULT -> MangaChromePalette(
                barBg = baseThemeColors.surfaceLow.copy(alpha = if (isFrost) 0.72f else 0.94f),
                barBorder = Color.White.copy(alpha = if (isFrost) 0.22f else 0.12f),
                accent = baseThemeColors.accent,
                textPrimary = Color.White,
                textSecondary = baseThemeColors.textSecondary,
                isFrostGlass = isFrost
            )
            MangaControlTheme.LAVENDER -> MangaChromePalette(
                barBg = Color(0xFF1D1730).copy(alpha = if (isFrost) 0.72f else 0.94f),
                barBorder = Color(0xFFC4B5FD).copy(alpha = if (isFrost) 0.34f else 0.22f),
                accent = Color(0xFFC084FC),
                textPrimary = Color(0xFFF5F3FF),
                textSecondary = Color(0xFFDDD6FE).copy(alpha = 0.75f),
                isFrostGlass = isFrost
            )
            MangaControlTheme.CRIMSON -> MangaChromePalette(
                barBg = Color(0xFF231116).copy(alpha = if (isFrost) 0.74f else 0.95f),
                barBorder = Color(0xFFFB7185).copy(alpha = if (isFrost) 0.36f else 0.24f),
                accent = Color(0xFFF43F5E),
                textPrimary = Color(0xFFFFF1F2),
                textSecondary = Color(0xFFFECDD3).copy(alpha = 0.78f),
                isFrostGlass = isFrost
            )
            MangaControlTheme.OLED_MINIMAL -> MangaChromePalette(
                barBg = Color(0xFF000000).copy(alpha = if (isFrost) 0.64f else 0.88f),
                barBorder = Color.White.copy(alpha = if (isFrost) 0.16f else 0.08f),
                accent = Color.White,
                textPrimary = Color.White,
                textSecondary = Color(0xFFA1A1AA),
                isFrostGlass = isFrost
            )
        }
    }

    val density = LocalDensity.current
    val screenWidthPx = with(density) {
        configuration.screenWidthDp.dp.roundToPx().coerceIn(720, 1280)
    }
    val screenHeightPx = with(density) {
        configuration.screenHeightDp.dp.roundToPx().coerceAtLeast(800)
    }

    // Helper for turning pages / scrolling programmatically (used by Volume keys, Touch Grid, etc.)
    fun stepPage(delta: Int) {
        scope.launch {
            if (effectiveLayout == MangaReadingLayout.CONTINUOUS) {
                listState.animateScrollBy(delta * screenHeightPx * 0.78f)
            } else {
                val target = pagerState.currentPage + delta
                when {
                    target < 0 -> {
                        if (settings.overscroll && prevChapterIndex != null) {
                            goPrevChapter()
                        }
                    }
                    target > renderSlots.lastIndex -> {
                        if (settings.overscroll && nextChapterIndex != null) {
                            goNextChapter()
                        }
                    }
                    else -> pagerState.animateScrollToPage(target)
                }
            }
        }
    }

    val latestStepPage by rememberUpdatedState(::stepPage)
    val latestVolumeNav by rememberUpdatedState(settings.volumeKeysNavigation)
    val latestInvertVolume by rememberUpdatedState(settings.invertVolumeKeys)

    // 3. Hardware Volume Key Page Turning
    DisposableEffect(Unit) {
        val unregister = KestrelVolumeKeyDispatcher.register { isVolumeUp ->
            if (!latestVolumeNav) return@register false
            val rawDelta = if (isVolumeUp) -1 else 1
            val finalDelta = if (latestInvertVolume) -rawDelta else rawDelta
            latestStepPage(finalDelta)
            true
        }
        onDispose { unregister() }
    }

    // 4. E-Ink ghosting refresh flash on page turn
    var lastFlashedPage by remember(state.currentChapter?.id) { mutableIntStateOf(-1) }
    LaunchedEffect(currentLogicalPage, settings.eInkDisplayRefresh) {
        if (!settings.eInkDisplayRefresh) return@LaunchedEffect
        if (lastFlashedPage >= 0 && lastFlashedPage != currentLogicalPage) {
            showEInkFlash = true
            delay(85L)
            showEInkFlash = false
        }
        lastFlashedPage = currentLogicalPage
    }

    // 5. Overscroll chapter switch detection at chapter boundary
    LaunchedEffect(
        settings.overscroll,
        effectiveLayout,
        state.currentChapter?.id,
        state.pages.size,
        isUserDraggingPager,
        isUserDraggingList
    ) {
        if (!settings.overscroll || state.pages.isEmpty()) return@LaunchedEffect
        var boundaryPullCount = 0
        snapshotFlow {
            if (effectiveLayout == MangaReadingLayout.CONTINUOUS) {
                val atTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
                val atBottom = !listState.canScrollForward && listState.layoutInfo.totalItemsCount > 0
                Triple(isUserDraggingList, atTop, atBottom)
            } else {
                val atTop = pagerState.currentPage == 0 && pagerState.currentPageOffsetFraction <= -0.02f
                val atBottom = pagerState.currentPage == pagerState.pageCount - 1 && pagerState.currentPageOffsetFraction >= 0.02f
                Triple(isUserDraggingPager, atTop, atBottom)
            }
        }.collect { (dragging, atTop, atBottom) ->
            if (dragging && atBottom && nextChapterIndex != null) {
                boundaryPullCount++
                overscrollMessage = "Release / keep pulling for Next Chapter"
                if (boundaryPullCount >= 6) {
                    boundaryPullCount = 0
                    overscrollMessage = null
                    goNextChapter()
                }
            } else if (dragging && atTop && prevChapterIndex != null) {
                boundaryPullCount++
                overscrollMessage = "Release / keep pulling for Previous Chapter"
                if (boundaryPullCount >= 6) {
                    boundaryPullCount = 0
                    overscrollMessage = null
                    goPrevChapter()
                }
            } else if (!dragging) {
                boundaryPullCount = 0
                overscrollMessage = null
            }
        }
    }

    // Debounced Room progress persistence via snapshotFlow -> zero top-level recompositions on scroll
    LaunchedEffect(effectiveLayout, state.pages.size, state.currentChapter?.id) {
        if (state.pages.isEmpty() || state.currentChapter == null) return@LaunchedEffect
        snapshotFlow { currentLogicalPage }
            .distinctUntilChanged()
            .debounce(800L)
            .collectLatest { pageIdx ->
                viewModel.onPageChanged(pageIdx)
            }
    }

    // Coil 3 lookahead prefetcher honoring settings.preloadPages + quality + superResolution
    LaunchedEffect(
        effectiveLayout,
        state.pages,
        screenWidthPx,
        settings.preloadPages,
        settings.imageFilterQuality,
        settings.superResolution
    ) {
        val pages = state.pages
        if (pages.isEmpty()) return@LaunchedEffect
        val loader = SingletonImageLoader.get(context)
        val fetchScope = this
        val gate = Semaphore(3)
        val requested = ConcurrentHashMap.newKeySet<Int>()
        val windowLo = java.util.concurrent.atomic.AtomicInteger(0)
        val windowHi = java.util.concurrent.atomic.AtomicInteger(0)
        val preloadCount = settings.preloadPages.coerceIn(1, 10)
        val learnedRatios = mutableListOf<Float>()

        fun prefetch(idx: Int) {
            if (idx < 0 || idx > pages.lastIndex || !requested.add(idx)) return
            fetchScope.launch(Dispatchers.IO) {
                gate.withPermit {
                    if (idx < windowLo.get() || idx > windowHi.get()) {
                        requested.remove(idx)
                        return@withPermit
                    }
                    val p = pages[idx]
                    val req = buildKestrelMangaPageImageRequest(
                        context = context,
                        url = p.imageUrl,
                        headers = p.headers,
                        targetWidthPx = screenWidthPx,
                        qualityTier = settings.imageFilterQuality.name,
                        superResolution = settings.superResolution
                    )
                    if (req == null) return@withPermit
                    val result = runCatching { loader.execute(req) }.getOrNull()
                    if (result is SuccessResult) {
                        val w = result.image.width
                        val h = result.image.height
                        if (w > 1 && h > 1) {
                            val ratio = (w.toFloat() / h.toFloat()).coerceIn(0.14f, 2.5f)
                            if (aspectRatioCache.size < 4) chapterSeedRatio.set(ratio)
                            aspectRatioCache.putIfAbsent(p.imageUrl, ratio)
                            if (settings.autoWebtoonMode && !autoWebtoonTriggered) {
                                synchronized(learnedRatios) {
                                    if (learnedRatios.size < 5) learnedRatios.add(ratio)
                                    val tallCount = learnedRatios.count { it < 0.52f }
                                    if (tallCount >= 2) {
                                        autoWebtoonTriggered = true
                                    }
                                }
                            }
                        }
                    } else {
                        requested.remove(idx)
                    }
                }
            }
        }

        snapshotFlow { currentLogicalPage }
            .distinctUntilChanged()
            .debounce(60L)
            .collect { currentIdx ->
                windowLo.set(maxOf(0, currentIdx - 1))
                windowHi.set(minOf(pages.lastIndex, currentIdx + preloadCount))
                for (idx in currentIdx..windowHi.get()) prefetch(idx)
                prefetch(currentIdx - 1)
            }
    }

    // Scroll-settled background translation lookahead
    LaunchedEffect(effectiveLayout, state.pages, state.currentChapter?.id, translateSettings, translateNonce) {
        if (!translateSettings.enabled || state.pages.isEmpty()) return@LaunchedEffect
        snapshotFlow { currentLogicalPage to isScrollingState.value }
            .distinctUntilChanged()
            .debounce(900L)
            .collectLatest { (currentIdx, scrolling) ->
                if (scrolling) return@collectLatest
                withContext(Dispatchers.IO) {
                    val nextIdx = currentIdx + 1
                    val nextPage = state.pages.getOrNull(nextIdx) ?: return@withContext
                    val pageKey = "${state.currentChapter?.id ?: "ch"}_${nextIdx}_${nextPage.imageUrl}"
                    if (MangaTranslateRuntime.peekCachedPage(pageKey, translateSettings) != null) return@withContext
                    val cachedFile = TranslateHttp.fetchPageFile(context, nextPage.imageUrl, nextPage.headers)
                        ?: return@withContext
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(cachedFile.absolutePath, bounds)
                    if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                        pageDimsCache[nextPage.imageUrl] = bounds.outWidth to bounds.outHeight
                        MangaTranslateRuntime.translatePage(
                            pageKey = pageKey,
                            file = cachedFile,
                            imgW = bounds.outWidth,
                            imgH = bounds.outHeight,
                            st = translateSettings
                        )
                    }
                }
            }
    }

    // Finger-aware auto-scroll
    LaunchedEffect(autoScrolling, effectiveLayout, settings.autoScrollSpeed) {
        val speed = settings.autoScrollSpeed.coerceIn(0.4f, 3.0f)
        while (autoScrolling) {
            if (isUserDraggingList || isUserDraggingPager) {
                delay(120L)
                continue
            }
            if (effectiveLayout == MangaReadingLayout.CONTINUOUS) {
                delay(16L)
                if (!isUserDraggingList) {
                    listState.dispatchRawDelta(3.2f * speed)
                }
            } else {
                val intervalMs = (2400f / speed).toLong().coerceAtLeast(650L)
                delay(intervalMs)
                if (!isUserDraggingPager) {
                    if (pagerState.currentPage + 1 < renderSlots.size) {
                        pagerState.animateScrollToPage(pagerState.currentPage + 1)
                    } else {
                        autoScrolling = false
                        updateReaderSettingsSynced { it.copy(autoScroll = false) }
                    }
                }
            }
        }
    }

    val canvasColor = when (settings.background) {
        MangaReaderBackground.BLACK -> Color.Black
        MangaReaderBackground.DARK_GRAY -> Color(0xFF1D1E24)
        MangaReaderBackground.WHITE -> Color.White
        MangaReaderBackground.SEPIA -> Color(0xFF2B2219)
    }

    // Combined ColorMatrix: Grayscale + Enhance Colors + Super Resolution Crisp Boost + Invert
    val colorFilter = remember(
        settings.grayscale,
        settings.invertColors,
        settings.enhanceColors,
        settings.superResolution
    ) {
        if (!settings.grayscale && !settings.invertColors && !settings.enhanceColors && !settings.superResolution) {
            null
        } else {
            val matrix = ColorMatrix()
            if (settings.grayscale) {
                matrix.setToSaturation(0f)
            } else {
                val sat = when {
                    settings.enhanceColors && settings.superResolution -> 1.28f
                    settings.enhanceColors -> 1.22f
                    settings.superResolution -> 1.12f
                    else -> 1.0f
                }
                if (abs(sat - 1.0f) > 0.01f) matrix.setToSaturation(sat)
            }
            if (settings.superResolution) {
                val c = 1.10f
                val t = (-0.5f * c + 0.5f) * 255f
                matrix.timesAssign(
                    ColorMatrix(
                        floatArrayOf(
                            c, 0f, 0f, 0f, t,
                            0f, c, 0f, 0f, t,
                            0f, 0f, c, 0f, t,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            if (settings.invertColors) {
                matrix.timesAssign(
                    ColorMatrix(
                        floatArrayOf(
                            -1f, 0f, 0f, 0f, 255f,
                            0f, -1f, 0f, 0f, 255f,
                            0f, 0f, -1f, 0f, 255f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            ColorFilter.colorMatrix(matrix)
        }
    }

    val zoomModifier = if (abs(zoomScale - 1f) > 0.01f) {
        Modifier.graphicsLayer {
            scaleX = zoomScale
            scaleY = zoomScale
        }
    } else {
        Modifier
    }

    val activeTouchGridMode = if (effectiveLayout == MangaReadingLayout.CONTINUOUS) {
        TouchGridMode.SCROLL_STRIP
    } else {
        TouchGridMode.FLIP_SHEET
    }
    val activeZones = remember(studioConfig, activeTouchGridMode) {
        studioConfig.zonesFor(activeTouchGridMode, studioConfig.activeGridAxis)
    }

    fun executeTouchZone(command: TouchZoneCommand) {
        when (command) {
            TouchZoneCommand.NEXT_FOLIO -> stepPage(1)
            TouchZoneCommand.PREV_FOLIO -> stepPage(-1)
            TouchZoneCommand.TOGGLE_CHROME -> controlsVisible = !controlsVisible
            TouchZoneCommand.GLIDE_UP -> scope.launch { listState.animateScrollBy(-screenHeightPx * 0.72f) }
            TouchZoneCommand.GLIDE_DOWN -> scope.launch { listState.animateScrollBy(screenHeightPx * 0.72f) }
            TouchZoneCommand.NEXT_ISSUE -> goNextChapter()
            TouchZoneCommand.PREV_ISSUE -> goPrevChapter()
            TouchZoneCommand.NO_ACTION -> Unit
        }
    }

    val latestLongPressEnabled by rememberUpdatedState(settings.longPressForPageActions)
    val latestTouchGridEnabled by rememberUpdatedState(studioConfig.touchGridEnabled)
    val latestTouchGridAxis by rememberUpdatedState(studioConfig.activeGridAxis)
    val latestZones by rememberUpdatedState(activeZones)

    // Non-blocking tap + Touch Grid + Long-Press detector
    val nonBlockingTouchHandler = Modifier.pointerInput(state.currentChapter?.id) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            if (down.isConsumed) return@awaitEachGesture
            val startPos = down.position
            val startTime = System.currentTimeMillis()
            var movedTooFar = false
            var longPressFired = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.isConsumed) movedTooFar = true
                if ((change.position - startPos).getDistance() > viewConfiguration.touchSlop) {
                    movedTooFar = true
                }
                val elapsed = System.currentTimeMillis() - startTime
                if (!movedTooFar && !longPressFired && latestLongPressEnabled && elapsed >= 520L && change.pressed) {
                    longPressFired = true
                    state.pages.getOrNull(currentLogicalPage)?.let { p ->
                        longPressedPage = p
                    }
                }
                if (!change.pressed) {
                    if (!movedTooFar && !change.isConsumed && !longPressFired && elapsed < 380L) {
                        if (!latestTouchGridEnabled) {
                            controlsVisible = !controlsVisible
                        } else {
                            val ratio = if (latestTouchGridAxis == TouchGridAxis.HORIZONTAL_SPLIT) {
                                (startPos.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                            } else {
                                (startPos.y / size.height.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                            }
                            val regionIdx = when {
                                ratio < 0.33f -> 0
                                ratio > 0.67f -> 2
                                else -> 1
                            }
                            executeTouchZone(latestZones.getOrElse(regionIdx) { TouchZoneCommand.TOGGLE_CHROME })
                        }
                    }
                    break
                }
            }
        }
    }

    val nextChapterName = nextChapterIndex?.let { state.chapters.getOrNull(it)?.name }
    val currentChapterName = state.currentChapter?.name ?: state.mangaTitle.ifBlank { "Chapter" }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(canvasColor)
    ) {
        when {
            state.isLoadingPages -> {
                KizakuReaderPageSkeleton(color = chromePalette.accent)
            }
            state.pagesError != null || state.pages.isEmpty() -> {
                EmptyStateView(
                    icon = Icons.Outlined.ErrorOutline,
                    title = "Failed to load pages",
                    description = state.pagesError ?: "No manga pages were returned by this source.",
                    actionLabel = "Retry",
                    onAction = viewModel::reloadCurrentChapter
                )
            }
            effectiveLayout == MangaReadingLayout.CONTINUOUS -> {
                LazyColumn(
                    state = listState,
                    reverseLayout = settings.direction == MangaReadingDirection.UP,
                    flingBehavior = nativeFling,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(zoomModifier)
                        .then(nonBlockingTouchHandler),
                    verticalArrangement = Arrangement.spacedBy(if (settings.spacedPages) 14.dp else 0.dp)
                ) {
                    itemsIndexed(
                        items = renderSlots,
                        key = { idx, slot ->
                            if (slot.isTransition) "transition_${state.currentChapter?.id}"
                            else "${state.currentChapter?.id}_${idx}_${slot.primaryPage.imageUrl.hashCode()}"
                        },
                        contentType = { _, slot -> if (slot.isTransition) "chapter_transition" else "manga_page" }
                    ) { _, slot ->
                        if (slot.isTransition) {
                            ChapterTransitionCard(
                                currentChapterName = currentChapterName,
                                nextChapterName = nextChapterName,
                                canvasColor = canvasColor,
                                palette = chromePalette,
                                onNextChapter = ::goNextChapter,
                                onBack = onBack
                            )
                        } else {
                            MangaReaderPageItem(
                                page = slot.primaryPage,
                                pageIndex = slot.primaryIndex,
                                chapterId = state.currentChapter?.id.orEmpty(),
                                isContinuous = true,
                                fitToWidth = settings.fitToScreenWidth,
                                cropBorders = settings.cropBorders,
                                sliceHalf = slot.sliceHalf,
                                qualityTier = settings.imageFilterQuality.name,
                                superResolution = settings.superResolution,
                                externalRetryNonce = pageActionRetryNonceMap[slot.primaryIndex] ?: 0,
                                screenWidthPx = screenWidthPx,
                                aspectRatioCache = aspectRatioCache,
                                chapterSeedRatio = chapterSeedRatio,
                                pageDimsCache = pageDimsCache,
                                isScrollingState = isScrollingState,
                                canvasColor = canvasColor,
                                colorFilter = colorFilter,
                                themeColors = baseThemeColors,
                                translateSettings = translateSettings,
                                translateNonce = translateNonce
                            )
                        }
                    }
                }
            }
            isVerticalPaged -> {
                VerticalPager(
                    state = pagerState,
                    reverseLayout = settings.direction == MangaReadingDirection.UP,
                    beyondViewportPageCount = 1,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(zoomModifier)
                        .then(nonBlockingTouchHandler)
                ) { slotIdx ->
                    val slot = renderSlots.getOrNull(slotIdx) ?: return@VerticalPager
                    RenderMangaSlot(
                        slot = slot,
                        chapterId = state.currentChapter?.id.orEmpty(),
                        currentChapterName = currentChapterName,
                        nextChapterName = nextChapterName,
                        isRtl = isRtl,
                        settings = settings,
                        pageActionRetryNonceMap = pageActionRetryNonceMap,
                        screenWidthPx = screenWidthPx,
                        aspectRatioCache = aspectRatioCache,
                        chapterSeedRatio = chapterSeedRatio,
                        pageDimsCache = pageDimsCache,
                        isScrollingState = isScrollingState,
                        canvasColor = canvasColor,
                        colorFilter = colorFilter,
                        themeColors = baseThemeColors,
                        chromePalette = chromePalette,
                        translateSettings = translateSettings,
                        translateNonce = translateNonce,
                        onNextChapter = ::goNextChapter,
                        onBack = onBack
                    )
                }
            }
            else -> {
                HorizontalPager(
                    state = pagerState,
                    reverseLayout = settings.direction == MangaReadingDirection.LEFT,
                    beyondViewportPageCount = 1,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(zoomModifier)
                        .then(nonBlockingTouchHandler)
                ) { slotIdx ->
                    val slot = renderSlots.getOrNull(slotIdx) ?: return@HorizontalPager
                    RenderMangaSlot(
                        slot = slot,
                        chapterId = state.currentChapter?.id.orEmpty(),
                        currentChapterName = currentChapterName,
                        nextChapterName = nextChapterName,
                        isRtl = isRtl,
                        settings = settings,
                        pageActionRetryNonceMap = pageActionRetryNonceMap,
                        screenWidthPx = screenWidthPx,
                        aspectRatioCache = aspectRatioCache,
                        chapterSeedRatio = chapterSeedRatio,
                        pageDimsCache = pageDimsCache,
                        isScrollingState = isScrollingState,
                        canvasColor = canvasColor,
                        colorFilter = colorFilter,
                        themeColors = baseThemeColors,
                        chromePalette = chromePalette,
                        translateSettings = translateSettings,
                        translateNonce = translateNonce,
                        onNextChapter = ::goNextChapter,
                        onBack = onBack
                    )
                }
            }
        }

        // Color filter tint overlay (non-blocking)
        if (settings.colorFilterEnabled) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(settings.colorFilterArgb))
            )
        }

        // E-Ink ghosting refresh flash
        if (showEInkFlash) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (settings.background == MangaReaderBackground.WHITE) Color.Black else Color.White)
            )
        }

        // Persistent corner page indicator (shown when controls are hidden)
        if (!controlsVisible && (settings.persistentPageIndicator || studioConfig.alwaysShowPageCounter) && state.pages.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 14.dp, bottom = 14.dp)
                    .clip(RoundedCornerShape(if (chromePalette.isFrostGlass) 50 else 10))
                    .background(chromePalette.barBg)
                    .border(1.dp, chromePalette.barBorder, RoundedCornerShape(if (chromePalette.isFrostGlass) 50 else 10))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "${minOf(currentLogicalPage + 1, state.pages.size)} / ${state.pages.size}",
                    color = chromePalette.textPrimary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Overscroll boundary indicator pill
        AnimatedVisibility(
            visible = overscrollMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 86.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(chromePalette.barBg)
                    .border(1.dp, chromePalette.accent.copy(alpha = 0.5f), CircleShape)
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(
                    text = overscrollMessage.orEmpty(),
                    color = chromePalette.textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Top Floating Controls
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            MangaReaderTopOverlay(
                currentPage = currentLogicalPage,
                totalPages = state.pages.size,
                chapterName = currentChapterName,
                chapterIndex = state.currentChapterIndex,
                totalChapters = state.chapters.size,
                autoScrolling = autoScrolling,
                autoWebtoonActive = autoWebtoonTriggered && settings.autoWebtoonMode,
                translateEnabled = translateSettings.enabled,
                palette = chromePalette,
                onBack = onBack,
                onOpenChapters = { showChaptersSheet = true },
                onOpenTranslate = { showTranslateSheet = true },
                onOpenSettings = { showSettingsSheet = true }
            )
        }

        // Bottom Floating Scrubber
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            MangaReaderBottomOverlay(
                currentPage = currentLogicalPage,
                totalPages = state.pages.size,
                canGoPrev = prevChapterIndex != null,
                canGoNext = nextChapterIndex != null,
                palette = chromePalette,
                onPrevChapter = ::goPrevChapter,
                onNextChapter = ::goNextChapter,
                onSeekPage = { pageIdx ->
                    scope.launch {
                        if (effectiveLayout == MangaReadingLayout.CONTINUOUS) {
                            listState.scrollToItem(pageIdx.coerceIn(0, maxOf(0, renderSlots.lastIndex)))
                        } else {
                            val slotIdx = renderSlots.indexOfFirst { it.primaryIndex == pageIdx || it.secondaryIndex == pageIdx }
                                .takeIf { it >= 0 } ?: pageIdx
                            pagerState.scrollToPage(slotIdx.coerceIn(0, maxOf(0, renderSlots.lastIndex)))
                        }
                    }
                }
            )
        }
    }

    if (showChaptersSheet) {
        MangaChaptersBottomSheet(
            chapters = state.chapters,
            currentChapterIndex = state.currentChapterIndex,
            onSelectChapter = { idx ->
                viewModel.selectChapter(idx)
                showChaptersSheet = false
            },
            onDismiss = { showChaptersSheet = false }
        )
    }

    if (showSettingsSheet) {
        MangaReaderSettingsSheet(
            settings = settings,
            pages = state.pages,
            isAutoScrolling = autoScrolling,
            zoomScale = zoomScale,
            translateEnabled = translateSettings.enabled,
            translateSummary = if (translateSettings.enabled) {
                "${translateSettings.orig.label} -> ${translateSettings.target.label} · ${translateSettings.engine.title}"
            } else {
                "Off · Tap to translate pages"
            },
            onOpenTranslate = {
                showSettingsSheet = false
                showTranslateSheet = true
            },
            onToggleAutoScroll = { next ->
                autoScrolling = next
                updateReaderSettingsSynced { it.copy(autoScroll = next) }
            },
            onZoomScaleChange = { scale ->
                zoomScale = scale.coerceIn(0.75f, 2.2f)
            },
            onUpdateSettings = updateReaderSettingsSynced,
            onDismiss = { showSettingsSheet = false }
        )
    }

    if (showTranslateSheet) {
        MangaTranslateSheet(
            settings = translateSettings,
            isNovel = false,
            onUpdateSettings = { updated ->
                translateSettings = updated
                MangaTranslateRuntime.settings = updated
                MangaTranslatePrefs.saveForSeries(context, seriesTranslateKey, updated)
                translateNonce++
            },
            onClearCache = {
                MangaTranslateRuntime.clearCache()
                translateNonce++
            },
            onDismiss = { showTranslateSheet = false }
        )
    }

    // Long-press page actions bottom sheet
    longPressedPage?.let { activePage ->
        ModalBottomSheet(
            onDismissRequest = { longPressedPage = null },
            containerColor = chromePalette.barBg,
            contentColor = chromePalette.textPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Page ${activePage.index + 1} Actions",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = chromePalette.textPrimary,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
                PageActionItem(
                    icon = Icons.Outlined.Download,
                    label = "Save Page to Gallery",
                    palette = chromePalette,
                    onClick = {
                        longPressedPage = null
                        scope.launch {
                            val ok = savePageToGallery(context, activePage)
                            Toast.makeText(
                                context,
                                if (ok) "Page saved to Pictures/Kizaku" else "Could not save image",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                )
                PageActionItem(
                    icon = Icons.Outlined.Share,
                    label = "Share Page URL",
                    palette = chromePalette,
                    onClick = {
                        longPressedPage = null
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, activePage.imageUrl)
                        }
                        runCatching {
                            context.startActivity(Intent.createChooser(shareIntent, "Share page"))
                        }
                    }
                )
                PageActionItem(
                    icon = Icons.Outlined.ContentCopy,
                    label = "Copy Image URL",
                    palette = chromePalette,
                    onClick = {
                        longPressedPage = null
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("Manga Page URL", activePage.imageUrl))
                        Toast.makeText(context, "Page URL copied", Toast.LENGTH_SHORT).show()
                    }
                )
                PageActionItem(
                    icon = Icons.Outlined.Refresh,
                    label = "Reload Page Image",
                    palette = chromePalette,
                    onClick = {
                        longPressedPage = null
                        val cur = pageActionRetryNonceMap[activePage.index] ?: 0
                        pageActionRetryNonceMap = pageActionRetryNonceMap + (activePage.index to (cur + 1))
                    }
                )
            }
        }
    }
}

@Composable
private fun PageActionItem(
    icon: ImageVector,
    label: String,
    palette: MangaChromePalette,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
        Text(label, color = palette.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun RenderMangaSlot(
    slot: RenderSlot,
    chapterId: String,
    currentChapterName: String,
    nextChapterName: String?,
    isRtl: Boolean,
    settings: MangaReaderSettings,
    pageActionRetryNonceMap: Map<Int, Int>,
    screenWidthPx: Int,
    aspectRatioCache: ConcurrentHashMap<String, Float>,
    chapterSeedRatio: AtomicReference<Float>,
    pageDimsCache: ConcurrentHashMap<String, Pair<Int, Int>>,
    isScrollingState: State<Boolean>,
    canvasColor: Color,
    colorFilter: ColorFilter?,
    themeColors: KestrelColorTokens,
    chromePalette: MangaChromePalette,
    translateSettings: MangaTranslateSettings,
    translateNonce: Int,
    onNextChapter: () -> Unit,
    onBack: () -> Unit
) {
    if (slot.isTransition) {
        ChapterTransitionCard(
            currentChapterName = currentChapterName,
            nextChapterName = nextChapterName,
            canvasColor = canvasColor,
            palette = chromePalette,
            onNextChapter = onNextChapter,
            onBack = onBack
        )
        return
    }
    if (slot.secondaryPage != null && slot.secondaryIndex != null) {
        val leftPage = if (isRtl) slot.secondaryPage to slot.secondaryIndex else slot.primaryPage to slot.primaryIndex
        val rightPage = if (isRtl) slot.primaryPage to slot.primaryIndex else slot.secondaryPage to slot.secondaryIndex
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(canvasColor),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                MangaReaderPageItem(
                    page = leftPage.first,
                    pageIndex = leftPage.second,
                    chapterId = chapterId,
                    isContinuous = false,
                    fitToWidth = settings.fitToScreenWidth,
                    cropBorders = settings.cropBorders,
                    sliceHalf = PageSliceHalf.FULL,
                    qualityTier = settings.imageFilterQuality.name,
                    superResolution = settings.superResolution,
                    externalRetryNonce = pageActionRetryNonceMap[leftPage.second] ?: 0,
                    screenWidthPx = (screenWidthPx / 2).coerceAtLeast(480),
                    aspectRatioCache = aspectRatioCache,
                    chapterSeedRatio = chapterSeedRatio,
                    pageDimsCache = pageDimsCache,
                    isScrollingState = isScrollingState,
                    canvasColor = canvasColor,
                    colorFilter = colorFilter,
                    themeColors = themeColors,
                    translateSettings = translateSettings,
                    translateNonce = translateNonce
                )
            }
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                MangaReaderPageItem(
                    page = rightPage.first,
                    pageIndex = rightPage.second,
                    chapterId = chapterId,
                    isContinuous = false,
                    fitToWidth = settings.fitToScreenWidth,
                    cropBorders = settings.cropBorders,
                    sliceHalf = PageSliceHalf.FULL,
                    qualityTier = settings.imageFilterQuality.name,
                    superResolution = settings.superResolution,
                    externalRetryNonce = pageActionRetryNonceMap[rightPage.second] ?: 0,
                    screenWidthPx = (screenWidthPx / 2).coerceAtLeast(480),
                    aspectRatioCache = aspectRatioCache,
                    chapterSeedRatio = chapterSeedRatio,
                    pageDimsCache = pageDimsCache,
                    isScrollingState = isScrollingState,
                    canvasColor = canvasColor,
                    colorFilter = colorFilter,
                    themeColors = themeColors,
                    translateSettings = translateSettings,
                    translateNonce = translateNonce
                )
            }
        }
    } else {
        MangaReaderPageItem(
            page = slot.primaryPage,
            pageIndex = slot.primaryIndex,
            chapterId = chapterId,
            isContinuous = false,
            fitToWidth = settings.fitToScreenWidth,
            cropBorders = settings.cropBorders,
            sliceHalf = slot.sliceHalf,
            qualityTier = settings.imageFilterQuality.name,
            superResolution = settings.superResolution,
            externalRetryNonce = pageActionRetryNonceMap[slot.primaryIndex] ?: 0,
            screenWidthPx = screenWidthPx,
            aspectRatioCache = aspectRatioCache,
            chapterSeedRatio = chapterSeedRatio,
            pageDimsCache = pageDimsCache,
            isScrollingState = isScrollingState,
            canvasColor = canvasColor,
            colorFilter = colorFilter,
            themeColors = themeColors,
            translateSettings = translateSettings,
            translateNonce = translateNonce
        )
    }
}

@Composable
private fun ChapterTransitionCard(
    currentChapterName: String,
    nextChapterName: String?,
    canvasColor: Color,
    palette: MangaChromePalette,
    onNextChapter: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(340.dp)
            .background(canvasColor)
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Outlined.AutoStories,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(34.dp)
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = "Finished",
            color = palette.textSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = currentChapterName,
            color = palette.textPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(20.dp))
        if (!nextChapterName.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.accent)
                    .clickable(onClick = onNextChapter)
                    .padding(horizontal = 22.dp, vertical = 12.dp)
            ) {
                Text(
                    text = "Next: $nextChapterName",
                    color = if (palette.accent == Color.White) Color.Black else Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.barBg)
                    .border(1.dp, palette.barBorder, RoundedCornerShape(16.dp))
                    .clickable(onClick = onBack)
                    .padding(horizontal = 22.dp, vertical = 12.dp)
            ) {
                Text(
                    text = "All Caught Up · Back",
                    color = palette.textPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun MangaReaderTopOverlay(
    currentPage: Int,
    totalPages: Int,
    chapterName: String,
    chapterIndex: Int,
    totalChapters: Int,
    autoScrolling: Boolean,
    autoWebtoonActive: Boolean,
    translateEnabled: Boolean,
    palette: MangaChromePalette,
    onBack: () -> Unit,
    onOpenChapters: () -> Unit,
    onOpenTranslate: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val barShape = RoundedCornerShape(if (palette.isFrostGlass) 32.dp else 24.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(palette.barBg)
                    .border(1.dp, palette.barBorder, CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                    contentDescription = "Back",
                    tint = palette.textPrimary
                )
            }

            val progressFraction = if (totalPages > 0) {
                (currentPage + 1).toFloat() / totalPages.toFloat()
            } else 0f

            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(barShape)
                    .background(palette.barBg)
                    .border(1.dp, palette.barBorder, barShape)
                    .clickable(onClick = onOpenChapters)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Canvas(modifier = Modifier.size(22.dp)) {
                    drawArc(
                        color = palette.textPrimary.copy(alpha = 0.18f),
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = palette.accent,
                        startAngle = -90f,
                        sweepAngle = 360f * progressFraction.coerceIn(0f, 1f),
                        useCenter = false,
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = chapterName,
                        color = palette.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Chapter ${chapterIndex + 1} of ${maxOf(1, totalChapters)}",
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = "Select chapter",
                    tint = palette.textSecondary
                )
            }

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(palette.barBg)
                    .border(
                        width = if (translateEnabled) 1.5.dp else 1.dp,
                        color = if (translateEnabled) palette.accent else palette.barBorder,
                        shape = CircleShape
                    )
                    .clickable(onClick = onOpenTranslate),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Translate,
                    contentDescription = "Translate manga",
                    tint = if (translateEnabled) palette.accent else palette.textPrimary
                )
            }

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        if (autoScrolling) palette.accent.copy(alpha = 0.24f) else palette.barBg
                    )
                    .border(
                        width = 1.dp,
                        color = if (autoScrolling) palette.accent else palette.barBorder,
                        shape = CircleShape
                    )
                    .clickable(onClick = onOpenSettings),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = "Reader settings",
                    tint = if (autoScrolling) palette.accent else palette.textPrimary
                )
            }
        }

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(if (palette.isFrostGlass) 50 else 16))
                .background(palette.barBg)
                .border(1.dp, palette.barBorder, RoundedCornerShape(if (palette.isFrostGlass) 50 else 16))
                .padding(horizontal = 14.dp, vertical = 5.dp)
        ) {
            val pageIndicatorText = buildString {
                append("Page ${minOf(currentPage + 1, maxOf(1, totalPages))} of ${maxOf(1, totalPages)}")
                if (autoScrolling) append("  •  Auto-Scrolling")
                if (autoWebtoonActive) append("  •  Webtoon")
            }
            Text(
                text = pageIndicatorText,
                color = palette.textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun MangaReaderBottomOverlay(
    currentPage: Int,
    totalPages: Int,
    canGoPrev: Boolean,
    canGoNext: Boolean,
    palette: MangaChromePalette,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onSeekPage: (Int) -> Unit
) {
    val barShape = RoundedCornerShape(if (palette.isFrostGlass) 32.dp else 22.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(barShape)
            .background(palette.barBg)
            .border(1.dp, palette.barBorder, barShape)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        IconButton(onClick = onPrevChapter, enabled = canGoPrev) {
            Icon(
                Icons.Outlined.SkipPrevious,
                contentDescription = "Previous chapter",
                tint = if (canGoPrev) palette.textPrimary else palette.textSecondary.copy(alpha = 0.4f)
            )
        }

        val maxIdx = maxOf(1, totalPages - 1)
        Slider(
            value = currentPage.toFloat().coerceIn(0f, maxIdx.toFloat()),
            onValueChange = { target -> onSeekPage(target.toInt().coerceIn(0, maxIdx)) },
            valueRange = 0f..maxIdx.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = palette.accent,
                activeTrackColor = palette.accent,
                inactiveTrackColor = palette.textPrimary.copy(alpha = 0.22f)
            ),
            modifier = Modifier.weight(1f)
        )

        IconButton(onClick = onNextChapter, enabled = canGoNext) {
            Icon(
                Icons.Outlined.SkipNext,
                contentDescription = "Next chapter",
                tint = if (canGoNext) palette.textPrimary else palette.textSecondary.copy(alpha = 0.4f)
            )
        }
    }
}

@Composable
private fun MangaReaderPageItem(
    page: MangaPage,
    pageIndex: Int,
    chapterId: String,
    isContinuous: Boolean,
    fitToWidth: Boolean,
    cropBorders: Boolean,
    sliceHalf: PageSliceHalf,
    qualityTier: String,
    superResolution: Boolean,
    externalRetryNonce: Int,
    screenWidthPx: Int,
    aspectRatioCache: ConcurrentHashMap<String, Float>,
    chapterSeedRatio: AtomicReference<Float>,
    pageDimsCache: ConcurrentHashMap<String, Pair<Int, Int>>,
    isScrollingState: State<Boolean>,
    canvasColor: Color,
    colorFilter: ColorFilter?,
    themeColors: KestrelColorTokens,
    translateSettings: MangaTranslateSettings,
    translateNonce: Int
) {
    val context = LocalContext.current
    var localRetryNonce by remember(page.imageUrl) { mutableIntStateOf(0) }
    val retryNonce = localRetryNonce + externalRetryNonce
    var loadState by remember(page.imageUrl, retryNonce) { mutableIntStateOf(0) }

    var localRatio by remember(page.imageUrl) {
        mutableFloatStateOf(aspectRatioCache[page.imageUrl] ?: chapterSeedRatio.get())
    }
    var pendingRatio by remember(page.imageUrl) { mutableStateOf<Float?>(null) }

    LaunchedEffect(pendingRatio) {
        val target = pendingRatio ?: return@LaunchedEffect
        snapshotFlow { isScrollingState.value }.first { !it }
        if (abs(localRatio - target) > 0.015f) {
            localRatio = target
        }
        pendingRatio = null
    }

    val imageRequest = rememberKestrelMangaPageImageRequest(
        url = page.imageUrl,
        headers = page.headers,
        targetWidthPx = screenWidthPx,
        retryNonce = retryNonce,
        qualityTier = qualityTier,
        superResolution = superResolution
    )

    val pageKey = remember(chapterId, pageIndex, page.imageUrl) {
        "${chapterId}_${pageIndex}_${page.imageUrl}"
    }

    var translatedPage by remember(pageKey, translateSettings, translateNonce) {
        mutableStateOf(
            if (translateSettings.enabled) {
                MangaTranslateRuntime.peekCachedPage(pageKey, translateSettings)
            } else null
        )
    }
    var pageDims by remember(page.imageUrl) {
        mutableStateOf(pageDimsCache[page.imageUrl] ?: (0 to 0))
    }
    var isTranslating by remember(pageKey, translateSettings, translateNonce) {
        mutableStateOf(false)
    }

    LaunchedEffect(pageKey, loadState, translateSettings, translateNonce) {
        if (!translateSettings.enabled) {
            translatedPage = null
            isTranslating = false
            return@LaunchedEffect
        }
        if (loadState != 1) return@LaunchedEffect

        val memHit = MangaTranslateRuntime.peekCachedPage(pageKey, translateSettings)
        if (memHit != null && pageDims.first > 0 && pageDims.second > 0) {
            translatedPage = memHit
            isTranslating = false
            return@LaunchedEffect
        }

        do {
            snapshotFlow { isScrollingState.value }.first { !it }
            delay(280L)
        } while (isScrollingState.value)

        isTranslating = true
        val outcome = withContext(Dispatchers.IO) {
            val file = TranslateHttp.fetchPageFile(context, page.imageUrl, page.headers)
                ?: return@withContext null
            val cachedDims = pageDimsCache[page.imageUrl]
            val (w, h) = if (cachedDims != null && cachedDims.first > 0 && cachedDims.second > 0) {
                cachedDims
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
                (bounds.outWidth to bounds.outHeight).also { pageDimsCache[page.imageUrl] = it }
            }
            val tl = MangaTranslateRuntime.translatePage(
                pageKey = pageKey,
                file = file,
                imgW = w,
                imgH = h,
                st = translateSettings
            )
            Triple(w, h, tl)
        }
        if (outcome != null) {
            pageDims = outcome.first to outcome.second
            translatedPage = outcome.third
        }
        isTranslating = false
    }

    val effectiveRatio = localRatio.coerceIn(0.14f, 2.5f)
    val containerModifier = if (isContinuous) {
        Modifier
            .fillMaxWidth()
            .aspectRatio(effectiveRatio)
            .clipToBounds()
            .background(canvasColor)
    } else {
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .background(canvasColor)
    }

    // Apply border trimming (cropBorders) & double-page split zoom cleanly via graphicsLayer
    val imageTransformModifier = Modifier.graphicsLayer {
        val trimScale = if (cropBorders) 1.08f else 1.0f
        when (sliceHalf) {
            PageSliceHalf.FULL -> {
                scaleX = trimScale
                scaleY = trimScale
            }
            PageSliceHalf.LEFT_HALF -> {
                transformOrigin = TransformOrigin(0f, 0.5f)
                scaleX = 2.0f * trimScale
                scaleY = 1.0f * trimScale
            }
            PageSliceHalf.RIGHT_HALF -> {
                transformOrigin = TransformOrigin(1f, 0.5f)
                scaleX = 2.0f * trimScale
                scaleY = 1.0f * trimScale
            }
        }
    }

    Box(modifier = containerModifier) {
        AsyncImage(
            model = imageRequest,
            contentDescription = "Page ${pageIndex + 1}",
            contentScale = if (isContinuous && fitToWidth) ContentScale.FillWidth else ContentScale.Fit,
            colorFilter = colorFilter,
            onState = { st ->
                when (st) {
                    is AsyncImagePainter.State.Success -> {
                        if (loadState != 1) loadState = 1
                        val sz = st.painter.intrinsicSize
                        if (sz.width > 1f && sz.height > 1f && sz.width.isFinite() && sz.height.isFinite()) {
                            val ratio = (sz.width / sz.height).coerceIn(0.14f, 2.5f)
                            if (aspectRatioCache.size < 4) chapterSeedRatio.set(ratio)
                            aspectRatioCache[page.imageUrl] = ratio
                            if (abs(localRatio - ratio) > 0.015f) {
                                if (!isScrollingState.value) localRatio = ratio
                                else pendingRatio = ratio
                            }
                        }
                    }
                    is AsyncImagePainter.State.Error -> {
                        if (loadState != 2) loadState = 2
                    }
                    else -> {
                        if (loadState != 1 && loadState != 0) loadState = 0
                    }
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .then(imageTransformModifier)
        )

        if (loadState == 0) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        color = themeColors.accent,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(26.dp)
                    )
                    Text(
                        text = "Loading page ${pageIndex + 1}...",
                        color = themeColors.textSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        } else if (loadState == 2) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(themeColors.surfaceLow)
                    .clickable { localRetryNonce++ },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Retry page",
                        tint = themeColors.accent,
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        text = "Page ${pageIndex + 1} failed · Tap to retry",
                        color = themeColors.textSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }

        val tl = translatedPage
        val (imgW, imgH) = pageDims
        if (loadState == 1 && translateSettings.enabled && tl != null && tl.boxes.isNotEmpty() && imgW > 0 && imgH > 0) {
            MangaTranslationCanvasOverlay(
                boxes = tl.boxes,
                imgW = imgW,
                imgH = imgH,
                fillWidth = isContinuous && fitToWidth,
                settings = translateSettings,
                modifier = Modifier.matchParentSize()
            )
        }

        if (translateSettings.enabled && isTranslating) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xE813161E))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CircularProgressIndicator(
                        color = themeColors.accent,
                        strokeWidth = 1.8.dp,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "Translating...",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun MangaTranslationCanvasOverlay(
    boxes: List<com.kestrel.feature.manga.translate.TLBox>,
    imgW: Int,
    imgH: Int,
    fillWidth: Boolean,
    settings: MangaTranslateSettings,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier) {
        val density = LocalDensity.current
        val viewW = with(density) { maxWidth.toPx() }
        val viewH = with(density) { maxHeight.toPx() }
        var prepared by remember(boxes, imgW, imgH, fillWidth, settings) {
            mutableStateOf<List<PreparedBubbleDraw>>(emptyList())
        }

        LaunchedEffect(boxes, imgW, imgH, viewW.toInt(), viewH.toInt(), fillWidth, settings) {
            if (viewW <= 4f || viewH <= 4f) return@LaunchedEffect
            prepared = withContext(Dispatchers.Default) {
                MangaOverlayLayoutEngine.prepare(
                    boxes = boxes,
                    imgW = imgW,
                    imgH = imgH,
                    viewW = viewW,
                    viewH = viewH,
                    fillWidth = fillWidth,
                    settings = settings
                )
            }
        }

        if (prepared.isNotEmpty()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawIntoCanvas { canvas ->
                    MangaOverlayLayoutEngine.drawPrepared(canvas.nativeCanvas, prepared)
                }
            }
        }
    }
}

private suspend fun savePageToGallery(context: Context, page: MangaPage): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val file = TranslateHttp.fetchPageFile(context, page.imageUrl, page.headers) ?: return@withContext false
        val name = "Kizaku_Page_${page.index + 1}_${System.currentTimeMillis()}.jpg"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Kizaku")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext false
        resolver.openOutputStream(uri)?.use { out ->
            file.inputStream().use { input -> input.copyTo(out) }
        } ?: return@withContext false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        true
    }.getOrDefault(false)
}

private fun Context.findMangaHostActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
