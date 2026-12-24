// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.manga

import android.app.Activity
import android.content.Context
import android.os.BatteryManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kestrel.core.designsystem.KizakuTextSkeleton
import com.kestrel.core.preferences.KestrelStudioConfigStore
import com.kestrel.core.preferences.KestrelVolumeKeyDispatcher
import com.kestrel.core.preferences.ProseThemePalette
import com.kestrel.core.preferences.ProseTypeface
import com.kestrel.core.preferences.ReadingChromeSkin
import com.kestrel.core.preferences.TouchGridAxis
import com.kestrel.core.preferences.TouchGridMode
import com.kestrel.core.preferences.TouchZoneCommand
import com.kestrel.core.preferences.rememberReadingStudioConfig
import com.kestrel.domain.model.NovelFontFamily
import com.kestrel.domain.model.NovelReaderSettings
import com.kestrel.domain.model.NovelReaderTheme
import com.kestrel.feature.manga.translate.LocalGgufRuntime
import com.kestrel.feature.manga.translate.MangaTranslatePrefs
import com.kestrel.feature.manga.translate.MangaTranslateRuntime
import com.kestrel.feature.manga.translate.MangaTranslateSheet
import com.kestrel.feature.manga.translate.NovelTranslateRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, FlowPreview::class)
@Composable
fun NovelReaderScreen(
    onBack: () -> Unit,
    viewModel: NovelReaderViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = state.readerSettings
    val theme = settings.theme

    val context = LocalContext.current
    val studioStore = remember(context) { KestrelStudioConfigStore.get(context) }
    val studioConfig = rememberReadingStudioConfig()
    val isFrostGlass = studioConfig.chromeSkin == ReadingChromeSkin.FROST_GLASS

    val kestrelMangaColors = rememberMangaThemeColors()
    val backdropAlpha = studioConfig.canvasBackdropOpacity.coerceIn(0.6f, 1.0f)
    val baseBgColor = Color(theme.bgHex)
    val bgColor = baseBgColor.copy(alpha = backdropAlpha)
    val textColor = Color(theme.textHex)
    val accentColor = if (theme == NovelReaderTheme.MIDNIGHT_PURPLE) {
        kestrelMangaColors.accent
    } else {
        Color(theme.accentHex)
    }
    val panelColor = Color(theme.panelHex).copy(alpha = if (isFrostGlass) 0.88f else 0.98f)
    val secondaryText = textColor.copy(alpha = 0.68f)

    // Sync reader edits to DataStore AND silently mirror into Reading Studio without bumping
    // studioRevision, so in-reader edits are NEVER overridden when reopening the reader.
    val updateNovelSettingsSynced: ((NovelReaderSettings) -> NovelReaderSettings) -> Unit = { transform ->
        val next = transform(state.readerSettings)
        viewModel.updateSettings { next }
        val mappedPalette = when (next.theme) {
            NovelReaderTheme.WARM_SEPIA -> ProseThemePalette.PAPER_DAY
            NovelReaderTheme.ESPRESSO -> ProseThemePalette.PARCHMENT_WARM
            NovelReaderTheme.CHARCOAL, NovelReaderTheme.FOREST_DARK -> ProseThemePalette.OBSIDIAN_NIGHT
            NovelReaderTheme.MIDNIGHT_PURPLE -> ProseThemePalette.FOLLOW_SYSTEM
        }
        val mappedTypeface = when (next.fontFamily) {
            NovelFontFamily.SERIF -> ProseTypeface.EDITORIAL_SERIF
            NovelFontFamily.MONO -> ProseTypeface.STUDIO_MONO
            NovelFontFamily.SANS -> ProseTypeface.CLEAN_SANS
        }
        studioStore.updateReadingSilently { cur ->
            cur.copy(
                prosePalette = mappedPalette,
                proseTypeface = mappedTypeface,
                proseTypeScalePt = next.fontSizeSp.toFloat(),
                proseLineLeading = next.lineHeightMultiplier,
                proseBlockGapPx = next.paragraphSpacingDp.toFloat(),
                proseKeepAwake = next.keepScreenOn
            )
        }
    }

    // Virtualized LazyListState: renders ONLY visible paragraphs
    val listState = rememberLazyListState()
    val smoothFling = ScrollableDefaults.flingBehavior()
    val scope = rememberCoroutineScope()
    val isUserDragging by listState.interactionSource.collectIsDraggedAsState()
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    var showOverlay by remember { mutableStateOf(true) }
    var showTocSheet by remember { mutableStateOf(false) }
    var showTypographySheet by remember { mutableStateOf(false) }
    var showTranslateSheet by remember { mutableStateOf(false) }
    var translateNonce by remember { mutableIntStateOf(0) }
    var showOriginalNovelText by remember { mutableStateOf(false) }
    var horizontalSwipeAccumPx by remember { mutableFloatStateOf(0f) }

    val novelSeriesKey = remember(state.novelTitle, state.currentChapter?.id) {
        "novel_" + state.novelTitle.ifBlank { state.currentChapter?.id ?: "global" }
    }
    var translateSettings by remember(novelSeriesKey) {
        mutableStateOf(MangaTranslatePrefs.loadForSeries(context, novelSeriesKey))
    }
    var translatedParagraphs by remember { mutableStateOf<List<String>?>(null) }
    var pendingTranslatedParagraphs by remember { mutableStateOf<List<String>?>(null) }
    var isTranslatingChapter by remember { mutableStateOf(false) }

    // Live clock & battery reading for Reading Studio's showClockAndBattery strip
    var clockLabel by remember { mutableStateOf("") }
    var batteryPct by remember { mutableIntStateOf(-1) }
    LaunchedEffect(studioConfig.showClockAndBattery) {
        if (!studioConfig.showClockAndBattery) return@LaunchedEffect
        val fmt = SimpleDateFormat("HH:mm", Locale.US)
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        while (true) {
            clockLabel = fmt.format(Date())
            batteryPct = runCatching {
                bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            }.getOrDefault(-1)
            delay(30_000L)
        }
    }

    // Active paragraphs for display & TTS narration
    val activeParagraphs = remember(
        state.chapterContent?.paragraphs,
        translatedParagraphs,
        translateSettings.enabled,
        showOriginalNovelText
    ) {
        val raw = state.chapterContent?.paragraphs.orEmpty()
        if (translateSettings.enabled && !showOriginalNovelText && !translatedParagraphs.isNullOrEmpty()) {
            translatedParagraphs!!
        } else {
            raw
        }
    }
    val latestParagraphs by rememberUpdatedState(activeParagraphs)

    // Real on-device TextToSpeech voice narration engine wired to Reading Studio settings
    var ttsReady by remember { mutableStateOf(false) }
    var isTtsSpeaking by remember { mutableStateOf(false) }
    var ttsParagraphIndex by remember { mutableIntStateOf(-1) }
    val ttsEngine = remember(context) {
        var engineRef: TextToSpeech? = null
        engineRef = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                runCatching { engineRef?.language = Locale.getDefault() }
                ttsReady = true
            }
        }
        engineRef
    }
    val latestIsTtsSpeaking by rememberUpdatedState(isTtsSpeaking)

    fun stopTts() {
        runCatching { ttsEngine.stop() }
        isTtsSpeaking = false
        ttsParagraphIndex = -1
    }

    fun speakFromParagraph(startIdx: Int) {
        val paras = latestParagraphs
        if (!ttsReady || paras.isEmpty()) return
        val safeIdx = startIdx.coerceIn(0, paras.lastIndex)
        ttsParagraphIndex = safeIdx
        isTtsSpeaking = true
        runCatching {
            ttsEngine.setSpeechRate(studioConfig.voiceNarrationPace.coerceIn(0.5f, 2.2f))
            ttsEngine.setPitch(studioConfig.voiceNarrationPitch.coerceIn(0.6f, 1.6f))
            ttsEngine.speak(
                paras[safeIdx],
                TextToSpeech.QUEUE_FLUSH,
                null,
                "kestrel_novel_p_$safeIdx"
            )
        }
    }

    LaunchedEffect(ttsEngine, ttsReady) {
        if (!ttsReady) return@LaunchedEffect
        ttsEngine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                val idx = utteranceId?.removePrefix("kestrel_novel_p_")?.toIntOrNull() ?: return
                scope.launch {
                    if (!latestIsTtsSpeaking) return@launch
                    val nextIdx = idx + 1
                    val paras = latestParagraphs
                    if (nextIdx < paras.size) {
                        speakFromParagraph(nextIdx)
                        runCatching { listState.animateScrollToItem(nextIdx + 1) }
                    } else {
                        isTtsSpeaking = false
                        ttsParagraphIndex = -1
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                scope.launch {
                    isTtsSpeaking = false
                    ttsParagraphIndex = -1
                }
            }
        })
    }

    LaunchedEffect(studioConfig.voiceNarrationPace, studioConfig.voiceNarrationPitch, ttsReady) {
        if (ttsReady) {
            runCatching {
                ttsEngine.setSpeechRate(studioConfig.voiceNarrationPace.coerceIn(0.5f, 2.2f))
                ttsEngine.setPitch(studioConfig.voiceNarrationPitch.coerceIn(0.6f, 1.6f))
            }
        }
    }

    LaunchedEffect(studioConfig.voiceNarrationEnabled) {
        if (!studioConfig.voiceNarrationEnabled && isTtsSpeaking) {
            stopTts()
        }
    }

    LaunchedEffect(state.currentChapter?.id) {
        if (isTtsSpeaking) stopTts()
    }

    DisposableEffect(ttsEngine) {
        onDispose {
            runCatching {
                ttsEngine.stop()
                ttsEngine.shutdown()
            }
        }
    }

    LaunchedEffect(pendingTranslatedParagraphs) {
        if (pendingTranslatedParagraphs == null) return@LaunchedEffect
        do {
            snapshotFlow { listState.isScrollInProgress }.first { !it }
            delay(350L)
        } while (listState.isScrollInProgress)
        val latest = pendingTranslatedParagraphs ?: return@LaunchedEffect
        translatedParagraphs = latest
        pendingTranslatedParagraphs = null
    }

    LaunchedEffect(translateSettings.enabled) {
        if (translateSettings.enabled) {
            withContext(Dispatchers.IO) {
                MangaTranslatePrefs.configure(context)
                NovelTranslateRuntime.configure(context)
                LocalGgufRuntime.configure(context)
            }
        }
    }

    LaunchedEffect(state.currentChapter?.id, state.chapterContent, translateSettings, translateNonce) {
        val rawParas = state.chapterContent?.paragraphs.orEmpty()
        if (!translateSettings.enabled || rawParas.isEmpty()) {
            translatedParagraphs = null
            pendingTranslatedParagraphs = null
            isTranslatingChapter = false
            return@LaunchedEffect
        }
        val chapterKey = "${state.novelTitle}|${state.currentChapter?.id ?: state.currentChapterIndex}"
        NovelTranslateRuntime.peekCachedChapter(chapterKey, translateSettings)
            ?.takeIf { it.size == rawParas.size }
            ?.let { hit ->
                translatedParagraphs = hit
                isTranslatingChapter = false
                return@LaunchedEffect
            }
        isTranslatingChapter = true
        val finalResult = NovelTranslateRuntime.translateChapter(
            pageKey = chapterKey,
            paras = rawParas,
            st = translateSettings,
            onPartialResult = { partial ->
                pendingTranslatedParagraphs = partial
            }
        )
        if (finalResult != null) {
            pendingTranslatedParagraphs = finalResult
        }
        isTranslatingChapter = false
    }

    DisposableEffect(settings.keepScreenOn) {
        val window = (context as? Activity)?.window
        if (settings.keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Hardware Volume Rocker Scroll from Reading Studio
    DisposableEffect(studioConfig.proseRockerScroll, viewportSize.height) {
        if (!studioConfig.proseRockerScroll) {
            return@DisposableEffect onDispose { }
        }
        val stepPx = (viewportSize.height.takeIf { it > 200 } ?: 1100) * 0.82f
        val unregister = KestrelVolumeKeyDispatcher.register { isVolumeUp ->
            scope.launch {
                listState.animateScrollBy(if (isVolumeUp) -stepPx else stepPx)
            }
            true
        }
        onDispose { unregister() }
    }

    // Guarded scroll reset: ONLY resets scroll when switching to a genuinely NEW non-blank chapter
    var lastResetChapterId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state.currentChapter?.id) {
        val cid = state.currentChapter?.id?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        if (lastResetChapterId != null && lastResetChapterId != cid) {
            listState.scrollToItem(0)
        }
        lastResetChapterId = cid
    }

    // Finger-aware Hands-Free Prose Glide from Reading Studio (automatically yields to user scroll)
    LaunchedEffect(studioConfig.proseHandsFreeGlide, studioConfig.proseGlideSpeed, state.currentChapter?.id) {
        val speed = studioConfig.proseGlideSpeed.coerceIn(0.4f, 3.0f)
        while (studioConfig.proseHandsFreeGlide) {
            if (isUserDragging) {
                delay(140L)
                continue
            }
            delay(16L)
            if (!isUserDragging) {
                listState.dispatchRawDelta(2.4f * speed)
            }
        }
    }

    // Debounced read progress persistence via snapshotFlow
    LaunchedEffect(state.currentChapter?.id, state.chapterContent) {
        snapshotFlow {
            val total = listState.layoutInfo.totalItemsCount
            if (total <= 1) 0f
            else (listState.firstVisibleItemIndex.toFloat() / (total - 1).toFloat()).coerceIn(0f, 1f)
        }
            .distinctUntilChanged()
            .debounce(700L)
            .collectLatest { progress ->
                if (state.chapterContent != null) {
                    viewModel.saveReadProgress(progress)
                }
            }
    }

    val activeFontFamily = remember(settings.fontFamily, studioConfig.proseTypeface) {
        when (settings.fontFamily) {
            NovelFontFamily.SERIF -> FontFamily.Serif
            NovelFontFamily.SANS -> FontFamily.SansSerif
            NovelFontFamily.MONO -> FontFamily.Monospace
        }
    }

    val bodyTextColor = remember(textColor) { textColor.copy(alpha = 0.92f) }
    val bodyFontSize = settings.fontSizeSp.sp
    val bodyLineHeight = (settings.fontSizeSp * settings.lineHeightMultiplier).sp
    val bodyLetterSpacing = studioConfig.proseCharTracking.coerceIn(-0.5f, 3.0f).sp

    fun runTouchZoneCommand(command: TouchZoneCommand) {
        val stepPx = (viewportSize.height.takeIf { it > 200 } ?: 1100) *
            if (studioConfig.paginatedFolioMode) 0.94f else 0.72f
        when (command) {
            TouchZoneCommand.TOGGLE_CHROME -> showOverlay = !showOverlay
            TouchZoneCommand.PREV_FOLIO, TouchZoneCommand.GLIDE_UP -> {
                scope.launch { listState.animateScrollBy(-stepPx) }
            }
            TouchZoneCommand.NEXT_FOLIO, TouchZoneCommand.GLIDE_DOWN -> {
                scope.launch { listState.animateScrollBy(stepPx) }
            }
            TouchZoneCommand.PREV_ISSUE -> {
                if (state.currentChapterIndex > 0) viewModel.previousChapter()
            }
            TouchZoneCommand.NEXT_ISSUE -> {
                if (state.currentChapterIndex < state.chapters.lastIndex) viewModel.nextChapter()
            }
            TouchZoneCommand.NO_ACTION -> Unit
        }
    }

    val nonBlockingTapToggle = Modifier.pointerInput(
        studioConfig.touchGridEnabled,
        studioConfig.activeGridAxis,
        studioConfig.touchGridMap,
        studioConfig.edgeTapScroll,
        studioConfig.paginatedFolioMode,
        state.currentChapterIndex,
        state.chapters.size
    ) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            if (down.isConsumed) return@awaitEachGesture
            val startPos = down.position
            val startTime = System.currentTimeMillis()
            var movedTooFar = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.isConsumed) movedTooFar = true
                if ((change.position - startPos).getDistance() > viewConfiguration.touchSlop) {
                    movedTooFar = true
                }
                if (!change.pressed) {
                    val elapsed = System.currentTimeMillis() - startTime
                    if (!movedTooFar && !change.isConsumed && elapsed < 350L) {
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val fraction = if (studioConfig.activeGridAxis == TouchGridAxis.HORIZONTAL_SPLIT) {
                            (startPos.x / w).coerceIn(0f, 1f)
                        } else {
                            (startPos.y / h).coerceIn(0f, 1f)
                        }
                        when {
                            studioConfig.touchGridEnabled -> {
                                val zones = studioConfig.zonesFor(
                                    mode = if (studioConfig.paginatedFolioMode) TouchGridMode.FLIP_SHEET else TouchGridMode.SCROLL_STRIP,
                                    axis = studioConfig.activeGridAxis
                                )
                                val zoneIdx = when {
                                    fraction < 0.30f -> 0
                                    fraction > 0.70f -> 2
                                    else -> 1
                                }
                                runTouchZoneCommand(zones.getOrElse(zoneIdx) { TouchZoneCommand.TOGGLE_CHROME })
                            }
                            studioConfig.edgeTapScroll -> {
                                val xFrac = (startPos.x / w).coerceIn(0f, 1f)
                                when {
                                    xFrac < 0.24f -> runTouchZoneCommand(TouchZoneCommand.GLIDE_UP)
                                    xFrac > 0.76f -> runTouchZoneCommand(TouchZoneCommand.GLIDE_DOWN)
                                    else -> showOverlay = !showOverlay
                                }
                            }
                            else -> showOverlay = !showOverlay
                        }
                    }
                    break
                }
            }
        }
    }

    val horizontalIssueSwipeModifier = if (studioConfig.horizontalIssueSwipe) {
        Modifier.pointerInput(state.currentChapterIndex, state.chapters.size) {
            detectHorizontalDragGestures(
                onDragStart = { horizontalSwipeAccumPx = 0f },
                onDragCancel = { horizontalSwipeAccumPx = 0f },
                onHorizontalDrag = { _, dragAmount ->
                    horizontalSwipeAccumPx += dragAmount
                },
                onDragEnd = {
                    val threshold = size.width * 0.22f
                    if (abs(horizontalSwipeAccumPx) >= threshold) {
                        if (horizontalSwipeAccumPx < 0f && state.currentChapterIndex < state.chapters.lastIndex) {
                            viewModel.nextChapter()
                        } else if (horizontalSwipeAccumPx > 0f && state.currentChapterIndex > 0) {
                            viewModel.previousChapter()
                        }
                    }
                    horizontalSwipeAccumPx = 0f
                }
            )
        }
    } else {
        Modifier
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .onSizeChanged { viewportSize = it }
            .then(horizontalIssueSwipeModifier)
    ) {
        when {
            state.isLoading -> {
                KizakuTextSkeleton(color = textColor)
            }
            state.error != null && state.chapterContent == null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = state.error ?: "Unable to load chapter",
                        color = textColor,
                        fontSize = 15.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Back",
                            color = textColor,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(panelColor)
                                .clickable(onClick = onBack)
                                .padding(horizontal = 18.dp, vertical = 10.dp)
                        )
                        Text(
                            text = "Retry",
                            color = Color.White,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(accentColor)
                                .clickable { viewModel.reload() }
                                .padding(horizontal = 18.dp, vertical = 10.dp)
                        )
                    }
                }
            }
            else -> {
                val content = state.chapterContent
                val chapterNumLabel = content?.chapterNumberLabel?.takeIf { it.isNotBlank() }
                    ?: "Chapter ${state.currentChapterIndex + 1}"
                val chapterTitle = content?.chapterTitle?.takeIf { it.isNotBlank() }
                    ?: state.currentChapter?.name
                    ?: state.novelTitle
                val wordSepExtra = studioConfig.proseWordSeparation.roundToInt().coerceIn(0, 6)

                LazyColumn(
                    state = listState,
                    flingBehavior = smoothFling,
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .then(nonBlockingTapToggle),
                    contentPadding = PaddingValues(
                        start = settings.horizontalPaddingDp.dp,
                        end = (settings.horizontalPaddingDp + 10).dp,
                        top = if (studioConfig.showClockAndBattery) 42.dp else 34.dp,
                        bottom = 240.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(settings.paragraphSpacingDp.dp)
                ) {
                    // Chapter header
                    item(key = "novel_chapter_header", contentType = "header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(0.76f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(1.dp)
                                        .background(textColor.copy(alpha = 0.14f))
                                )
                                Text(
                                    text = chapterNumLabel,
                                    color = accentColor,
                                    fontFamily = activeFontFamily,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(1.dp)
                                        .background(textColor.copy(alpha = 0.14f))
                                )
                            }

                            Text(
                                text = chapterTitle,
                                color = textColor,
                                fontFamily = FontFamily.Serif,
                                fontSize = (settings.fontSizeSp + 10).sp,
                                lineHeight = (settings.fontSizeSp + 16).sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(0.45f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(1.dp)
                                        .background(textColor.copy(alpha = 0.14f))
                                )
                                Icon(
                                    imageVector = Icons.Filled.Star,
                                    contentDescription = null,
                                    tint = secondaryText.copy(alpha = 0.65f),
                                    modifier = Modifier.size(11.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(1.dp)
                                        .background(textColor.copy(alpha = 0.14f))
                                )
                            }
                        }
                    }

                    if (translateSettings.enabled) {
                        item(key = "novel_translate_banner", contentType = "banner") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(panelColor)
                                    .border(1.dp, textColor.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (isTranslatingChapter) {
                                        CircularProgressIndicator(
                                            color = accentColor,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Outlined.Translate,
                                            contentDescription = null,
                                            tint = accentColor,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                    Text(
                                        text = when {
                                            isTranslatingChapter -> "Translating to ${translateSettings.target.label}..."
                                            showOriginalNovelText -> "Showing original text"
                                            else -> "Translated to ${translateSettings.target.label} (${translateSettings.engine.title})"
                                        },
                                        color = secondaryText,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = if (showOriginalNovelText) "Translated" else "Original",
                                    color = accentColor,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clickable { showOriginalNovelText = !showOriginalNovelText }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    // Virtualized body paragraphs
                    itemsIndexed(
                        items = activeParagraphs,
                        key = { idx, _ -> "p_${state.currentChapter?.id}_$idx" },
                        contentType = { _, _ -> "novel_paragraph" }
                    ) { idx, paragraph ->
                        val isSpoken = isTtsSpeaking && idx == ttsParagraphIndex
                        val renderedText = remember(paragraph, wordSepExtra) {
                            if (wordSepExtra <= 0) paragraph
                            else paragraph.replace(" ", " " + "\u2009".repeat(wordSepExtra))
                        }
                        Text(
                            text = renderedText,
                            color = if (isSpoken) textColor else bodyTextColor,
                            fontFamily = activeFontFamily,
                            fontSize = bodyFontSize,
                            lineHeight = bodyLineHeight,
                            letterSpacing = bodyLetterSpacing,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (isSpoken) {
                                        Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(accentColor.copy(alpha = 0.14f))
                                            .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable(enabled = studioConfig.voiceNarrationEnabled) {
                                    speakFromParagraph(idx)
                                }
                        )
                    }

                    // End-of-chapter quick navigation buttons
                    item(key = "novel_footer_nav", contentType = "footer") {
                        Column {
                            Spacer(Modifier.height(18.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (state.currentChapterIndex > 0) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(panelColor)
                                            .border(1.dp, textColor.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                                            .clickable { viewModel.previousChapter() }
                                            .padding(vertical = 14.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "Previous Chapter",
                                            color = textColor,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                                if (state.currentChapterIndex < state.chapters.lastIndex) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(accentColor)
                                            .clickable { viewModel.nextChapter() }
                                            .padding(vertical = 14.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "Next Chapter",
                                            color = Color.White,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Right-edge completion rail controlled by Reading Studio showCompletionMeter
                if (studioConfig.showCompletionMeter) {
                    NovelProgressRail(
                        listState = listState,
                        textColor = textColor,
                        accentColor = accentColor,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 9.dp)
                            .width(16.dp)
                            .height(210.dp)
                    )
                }

                // Ambient bottom status strip (clock, battery, completion %) when chrome is hidden
                if (!showOverlay && (studioConfig.showClockAndBattery || studioConfig.showCompletionMeter)) {
                    NovelAmbientStatusStrip(
                        listState = listState,
                        showClockAndBattery = studioConfig.showClockAndBattery,
                        showCompletionMeter = studioConfig.showCompletionMeter,
                        paginatedFolioMode = studioConfig.paginatedFolioMode,
                        clockLabel = clockLabel,
                        batteryPct = batteryPct,
                        textColor = secondaryText,
                        panelColor = panelColor.copy(alpha = 0.72f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 10.dp)
                    )
                }
            }
        }

        // Top floating minimal back bar when overlay is visible
        AnimatedVisibility(
            visible = showOverlay,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (isFrostGlass) panelColor else bgColor.copy(alpha = 0.94f))
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = textColor
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.novelTitle.ifBlank { "Novel Reader" },
                        color = textColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = buildList {
                        state.currentChapter?.name?.takeIf { it.isNotBlank() }?.let { add(it) }
                        if (studioConfig.showClockAndBattery && clockLabel.isNotBlank()) {
                            add(if (batteryPct in 0..100) "$clockLabel · $batteryPct%" else clockLabel)
                        }
                    }.joinToString("  •  ")
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            color = secondaryText,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (studioConfig.voiceNarrationEnabled) {
                    IconButton(
                        onClick = {
                            if (isTtsSpeaking) {
                                stopTts()
                            } else {
                                val startIdx = (listState.firstVisibleItemIndex - 1).coerceAtLeast(0)
                                speakFromParagraph(startIdx)
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (isTtsSpeaking) Icons.Filled.Pause else Icons.Filled.RecordVoiceOver,
                            contentDescription = if (isTtsSpeaking) "Pause Narration" else "Start Narration",
                            tint = if (isTtsSpeaking) accentColor else textColor
                        )
                    }
                }
                IconButton(onClick = { showTranslateSheet = true }) {
                    Icon(
                        imageVector = Icons.Outlined.Translate,
                        contentDescription = "Translate novel",
                        tint = if (translateSettings.enabled) accentColor else textColor
                    )
                }
                if (state.currentChapterIndex > 0) {
                    IconButton(onClick = { viewModel.previousChapter() }) {
                        Icon(
                            imageVector = Icons.Filled.SkipPrevious,
                            contentDescription = "Previous Chapter",
                            tint = textColor
                        )
                    }
                }
            }
        }

        // Floating Moon Quick Theme Toggle + Bottom Control Card
        AnimatedVisibility(
            visible = showOverlay,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 16.dp, bottom = 12.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(panelColor)
                            .border(1.dp, textColor.copy(alpha = 0.14f), CircleShape)
                            .clickable {
                                val nextTheme = if (theme == NovelReaderTheme.WARM_SEPIA) {
                                    NovelReaderTheme.MIDNIGHT_PURPLE
                                } else {
                                    NovelReaderTheme.WARM_SEPIA
                                }
                                updateNovelSettingsSynced { it.copy(theme = nextTheme) }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (theme == NovelReaderTheme.WARM_SEPIA) {
                                Icons.Filled.DarkMode
                            } else {
                                Icons.Filled.LightMode
                            },
                            contentDescription = "Quick Night Mode",
                            tint = textColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Floating Rounded Control Panel
                val cardShape = if (isFrostGlass) {
                    RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
                } else {
                    RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(panelColor)
                        .border(
                            width = 1.dp,
                            color = textColor.copy(alpha = if (isFrostGlass) 0.18f else 0.10f),
                            shape = cardShape
                        )
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(textColor.copy(alpha = 0.16f))
                    )

                    // Row 1: ToC icon + Reading Progress Slider + %
                    NovelProgressSliderRow(
                        listState = listState,
                        accentColor = accentColor,
                        textColor = textColor,
                        secondaryText = secondaryText,
                        showPercentage = studioConfig.showCompletionMeter,
                        onOpenToc = { showTocSheet = true },
                        onSeekFraction = { fraction ->
                            val total = listState.layoutInfo.totalItemsCount
                            if (total > 1) {
                                val targetIdx = ((total - 1) * fraction).roundToInt().coerceIn(0, total - 1)
                                scope.launch { listState.scrollToItem(targetIdx) }
                            }
                        }
                    )

                    // Row 2: A- | 18 | A+ Font Size Control Bar
                    val subSurface = bgColor.copy(alpha = 0.58f)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .clip(RoundedCornerShape(if (isFrostGlass) 25.dp else 14.dp))
                            .background(subSurface)
                            .border(
                                1.dp,
                                textColor.copy(alpha = 0.08f),
                                RoundedCornerShape(if (isFrostGlass) 25.dp else 14.dp)
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable {
                                    updateNovelSettingsSynced {
                                        it.copy(fontSizeSp = (it.fontSizeSp - 1).coerceAtLeast(13))
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "A-",
                                color = textColor,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Text(
                            text = "${settings.fontSizeSp}",
                            color = textColor,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 24.dp)
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable {
                                    updateNovelSettingsSynced {
                                        it.copy(fontSizeSp = (it.fontSizeSp + 1).coerceAtMost(30))
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "A+",
                                color = textColor,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    // Row 3: 5 Circular Theme Swatches + More Typography (...) button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        NovelReaderTheme.entries.forEach { swatch ->
                            val isSelected = swatch == theme
                            val swatchBg = Color(swatch.bgHex)
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .then(
                                        if (isSelected) {
                                            Modifier.border(2.dp, accentColor, CircleShape)
                                        } else {
                                            Modifier.border(1.dp, textColor.copy(alpha = 0.14f), CircleShape)
                                        }
                                    )
                                    .padding(4.dp)
                                    .clip(CircleShape)
                                    .background(swatchBg)
                                    .clickable {
                                        updateNovelSettingsSynced { it.copy(theme = swatch) }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = swatch.label,
                                        tint = accentColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(subSurface)
                                .border(1.dp, textColor.copy(alpha = 0.12f), CircleShape)
                                .clickable { showTypographySheet = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreHoriz,
                                contentDescription = "More Reading Settings",
                                tint = textColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Row 4: Settings | ToC | Next Chapter action buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ReaderBottomActionPill(
                            icon = Icons.Filled.Settings,
                            label = "Settings",
                            tint = textColor,
                            bg = subSurface,
                            border = textColor.copy(alpha = 0.08f),
                            isCapsule = isFrostGlass,
                            onClick = { showTypographySheet = true },
                            modifier = Modifier.weight(1f)
                        )
                        ReaderBottomActionPill(
                            icon = Icons.AutoMirrored.Filled.List,
                            label = "ToC",
                            tint = textColor,
                            bg = subSurface,
                            border = textColor.copy(alpha = 0.08f),
                            isCapsule = isFrostGlass,
                            onClick = { showTocSheet = true },
                            modifier = Modifier.weight(0.86f)
                        )
                        val hasNext = state.currentChapterIndex < state.chapters.lastIndex
                        ReaderBottomActionPill(
                            icon = Icons.Filled.SkipNext,
                            label = "Next Chapter",
                            tint = if (hasNext) accentColor else secondaryText.copy(alpha = 0.45f),
                            bg = if (hasNext) accentColor.copy(alpha = 0.14f) else subSurface,
                            border = if (hasNext) accentColor.copy(alpha = 0.35f) else textColor.copy(alpha = 0.08f),
                            isCapsule = isFrostGlass,
                            onClick = { if (hasNext) viewModel.nextChapter() },
                            modifier = Modifier.weight(1.28f)
                        )
                    }
                }
            }
        }
    }

    // Table of Contents Modal Sheet
    if (showTocSheet) {
        val tocListState = rememberLazyListState(
            initialFirstVisibleItemIndex = state.currentChapterIndex.coerceAtLeast(0)
        )
        ModalBottomSheet(
            onDismissRequest = { showTocSheet = false },
            containerColor = panelColor,
            contentColor = textColor
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "Table of Contents (${state.chapters.size})",
                    color = textColor,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                HorizontalDivider(color = textColor.copy(alpha = 0.1f))
                LazyColumn(
                    state = tocListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    itemsIndexed(state.chapters, key = { idx, ch -> "${idx}_${ch.id}" }) { index, ch ->
                        val isCurrent = index == state.currentChapterIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isCurrent) accentColor.copy(alpha = 0.16f) else Color.Transparent)
                                .clickable {
                                    showTocSheet = false
                                    viewModel.selectChapter(index)
                                }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = ch.name,
                                color = if (isCurrent) accentColor else textColor,
                                fontSize = 14.sp,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (isCurrent) {
                                Text(
                                    text = "Reading",
                                    color = accentColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTranslateSheet) {
        MangaTranslateSheet(
            settings = translateSettings,
            isNovel = true,
            onUpdateSettings = { updated ->
                translateSettings = updated
                MangaTranslatePrefs.saveForSeries(context, novelSeriesKey, updated)
                showOriginalNovelText = false
                translateNonce++
            },
            onClearCache = {
                NovelTranslateRuntime.clearCache()
                MangaTranslateRuntime.clearCache()
                translateNonce++
            },
            onDismiss = { showTranslateSheet = false }
        )
    }

    if (showTypographySheet) {
        ModalBottomSheet(
            onDismissRequest = { showTypographySheet = false },
            containerColor = panelColor,
            contentColor = textColor
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .padding(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Reading Typography",
                    color = textColor,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = "Font Family", color = secondaryText, fontSize = 12.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NovelFontFamily.entries.forEach { family ->
                            val active = settings.fontFamily == family
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (active) accentColor.copy(alpha = 0.2f) else bgColor.copy(alpha = 0.5f))
                                    .border(
                                        1.dp,
                                        if (active) accentColor else textColor.copy(alpha = 0.12f),
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        updateNovelSettingsSynced { it.copy(fontFamily = family) }
                                    }
                                    .padding(vertical = 11.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = family.label.substringAfter(" "),
                                    color = if (active) accentColor else textColor,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Line Height", color = secondaryText, fontSize = 12.5.sp)
                        Text(
                            text = String.format(Locale.US, "%.2fx", settings.lineHeightMultiplier),
                            color = accentColor,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Slider(
                        value = settings.lineHeightMultiplier,
                        onValueChange = { v ->
                            updateNovelSettingsSynced { it.copy(lineHeightMultiplier = v) }
                        },
                        valueRange = 1.3f..2.2f,
                        colors = SliderDefaults.colors(
                            thumbColor = accentColor,
                            activeTrackColor = accentColor
                        )
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Paragraph Spacing", color = secondaryText, fontSize = 12.5.sp)
                        Text(
                            text = "${settings.paragraphSpacingDp} dp",
                            color = accentColor,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Slider(
                        value = settings.paragraphSpacingDp.toFloat(),
                        onValueChange = { v ->
                            updateNovelSettingsSynced { it.copy(paragraphSpacingDp = v.roundToInt()) }
                        },
                        valueRange = 8f..36f,
                        colors = SliderDefaults.colors(
                            thumbColor = accentColor,
                            activeTrackColor = accentColor
                        )
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Side Margins", color = secondaryText, fontSize = 12.5.sp)
                        Text(
                            text = "${settings.horizontalPaddingDp} dp",
                            color = accentColor,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Slider(
                        value = settings.horizontalPaddingDp.toFloat(),
                        onValueChange = { v ->
                            updateNovelSettingsSynced { it.copy(horizontalPaddingDp = v.roundToInt()) }
                        },
                        valueRange = 12f..40f,
                        colors = SliderDefaults.colors(
                            thumbColor = accentColor,
                            activeTrackColor = accentColor
                        )
                    )
                }

                HorizontalDivider(color = textColor.copy(alpha = 0.08f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Keep Screen On", color = textColor, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(text = "Prevent display timeout while reading", color = secondaryText, fontSize = 12.sp)
                    }
                    Switch(
                        checked = settings.keepScreenOn,
                        onCheckedChange = { checked ->
                            updateNovelSettingsSynced { it.copy(keepScreenOn = checked) }
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Auto-Glide Scroll", color = textColor, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(text = "Smooth hands-free scrolling (pauses on touch)", color = secondaryText, fontSize = 12.sp)
                    }
                    Switch(
                        checked = studioConfig.proseHandsFreeGlide,
                        onCheckedChange = { checked ->
                            studioStore.updateReadingSilently { it.copy(proseHandsFreeGlide = checked) }
                        }
                    )
                }

                if (studioConfig.proseHandsFreeGlide) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = "Glide Speed", color = secondaryText, fontSize = 12.5.sp)
                            Text(
                                text = String.format(Locale.US, "%.1fx", studioConfig.proseGlideSpeed),
                                color = accentColor,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Slider(
                            value = studioConfig.proseGlideSpeed,
                            onValueChange = { v ->
                                studioStore.updateReadingSilently { it.copy(proseGlideSpeed = v) }
                            },
                            valueRange = 0.4f..3.0f,
                            colors = SliderDefaults.colors(
                                thumbColor = accentColor,
                                activeTrackColor = accentColor
                            )
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Voice Narration (TTS)", color = textColor, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(text = "Tap any paragraph or play button to read aloud", color = secondaryText, fontSize = 12.sp)
                    }
                    Switch(
                        checked = studioConfig.voiceNarrationEnabled,
                        onCheckedChange = { checked ->
                            studioStore.updateReadingSilently { it.copy(voiceNarrationEnabled = checked) }
                            if (!checked && isTtsSpeaking) stopTts()
                        }
                    )
                }

                if (studioConfig.voiceNarrationEnabled) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(accentColor.copy(alpha = 0.14f))
                            .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                            .clickable {
                                if (isTtsSpeaking) {
                                    stopTts()
                                } else {
                                    val startIdx = (listState.firstVisibleItemIndex - 1).coerceAtLeast(0)
                                    speakFromParagraph(startIdx)
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (isTtsSpeaking) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isTtsSpeaking) "Pause Narration (Paragraph ${ttsParagraphIndex + 1})" else "Start Reading Aloud",
                            color = accentColor,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NovelAmbientStatusStrip(
    listState: LazyListState,
    showClockAndBattery: Boolean,
    showCompletionMeter: Boolean,
    paginatedFolioMode: Boolean,
    clockLabel: String,
    batteryPct: Int,
    textColor: Color,
    panelColor: Color,
    modifier: Modifier = Modifier
) {
    val progress by remember(listState) {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            if (total <= 1) 0f
            else (listState.firstVisibleItemIndex.toFloat() / (total - 1).toFloat()).coerceIn(0f, 1f)
        }
    }
    val label = buildList {
        if (showClockAndBattery && clockLabel.isNotBlank()) add(clockLabel)
        if (showClockAndBattery && batteryPct in 0..100) add("$batteryPct%")
        if (showCompletionMeter) {
            if (paginatedFolioMode) {
                val total = listState.layoutInfo.totalItemsCount.coerceAtLeast(1)
                add("Folio ${(listState.firstVisibleItemIndex + 1).coerceAtMost(total)}/$total")
            } else {
                add("${(progress * 100).roundToInt()}%")
            }
        }
    }.joinToString("  ·  ")
    if (label.isBlank()) return
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(panelColor)
            .border(1.dp, textColor.copy(alpha = 0.14f), CircleShape)
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun NovelProgressRail(
    listState: LazyListState,
    textColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val progressState = remember(listState) {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            if (total <= 1) 0f
            else (listState.firstVisibleItemIndex.toFloat() / (total - 1).toFloat()).coerceIn(0f, 1f)
        }
    }
    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            drawLine(
                color = textColor.copy(alpha = 0.16f),
                start = Offset(cx, 8f),
                end = Offset(cx, size.height - 8f),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
            val dotY = 8f + (size.height - 16f) * progressState.value
            drawCircle(
                color = accentColor,
                radius = 5.5.dp.toPx(),
                center = Offset(cx, dotY)
            )
        }
    }
}

@Composable
private fun NovelProgressSliderRow(
    listState: LazyListState,
    accentColor: Color,
    textColor: Color,
    secondaryText: Color,
    showPercentage: Boolean,
    onOpenToc: () -> Unit,
    onSeekFraction: (Float) -> Unit
) {
    val readProgress by remember(listState) {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            if (total <= 1) 0f
            else (listState.firstVisibleItemIndex.toFloat() / (total - 1).toFloat()).coerceIn(0f, 1f)
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        IconButton(
            onClick = onOpenToc,
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.List,
                contentDescription = "Table of Contents",
                tint = secondaryText,
                modifier = Modifier.size(21.dp)
            )
        }
        Slider(
            value = readProgress,
            onValueChange = onSeekFraction,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = textColor.copy(alpha = 0.15f)
            ),
            modifier = Modifier.weight(1f)
        )
        if (showPercentage) {
            Text(
                text = "${(readProgress * 100).roundToInt()}%",
                color = secondaryText,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.width(38.dp),
                textAlign = TextAlign.End
            )
        }
    }
}

@Composable
private fun ReaderBottomActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    bg: Color,
    border: Color,
    isCapsule: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(if (isCapsule) 23.dp else 13.dp)
    Row(
        modifier = modifier
            .height(46.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
