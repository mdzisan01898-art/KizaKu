// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.manga

import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.compose.SubcomposeAsyncImage
import coil3.compose.SubcomposeAsyncImageContent
import com.kestrel.core.designsystem.KizakuDetailSkeleton
import com.kestrel.core.designsystem.GlassSearchField
import com.kestrel.core.designsystem.KestrelImageLoading
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.hikariPosterGlow
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.posterReveal
import com.kestrel.core.designsystem.rememberHikariPosterGlowColor
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.network.KestrelCookieJar
import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaSummary
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val NovelAccent: Color @Composable get() = rememberMangaThemeColors().accent
private val NovelAccentBright: Color @Composable get() = rememberMangaThemeColors().accent
private val NovelAccentSoft: Color @Composable get() = rememberMangaThemeColors().accent
private val NovelOnAccent: Color @Composable get() = rememberMangaThemeColors().onAccent

/**
 * Direct Novel Provider Selection Page.
 *
 * - Uses [rememberMangaThemeColors] so zero purple accents or gradients appear.
 * - Displays all installed Novel providers directly as selectable items using lazy rendering.
 * - Clicking any provider opens its dedicated [MangaProviderBrowseScreen].
 */
@Composable
fun NovelCatalogScreen(
    onOpenNovelSources: () -> Unit,
    onOpenNovel: (MangaSummary) -> Unit,
    onContinueChapter: (extensionId: String, sourceId: String, novelUrl: String, chapterUrl: String) -> Unit,
    onOpenProvider: (sourceId: String, sourceName: String) -> Unit = { _, _ -> },
    includeStatusBarPadding: Boolean = true,
    showTopHeader: Boolean = true,
    @Suppress("UNUSED_PARAMETER") providerPickerNonce: Int = 0,
    viewModel: NovelCatalogViewModel = hiltViewModel()
) {
    val colors = rememberMangaThemeColors()
    val posterDisplay = KestrelTheme.posterDisplay
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var filterQuery by rememberSaveable { mutableStateOf("") }
    var webViewSolverUrl by remember { mutableStateOf<String?>(null) }
    var activeTab by rememberSaveable { mutableStateOf(NovelHomeTab.SHELVES) }
    var sortMode by rememberSaveable { mutableStateOf(NovelLibrarySortMode.BY_MONTH) }

    val navClearance = kestrelNavClearance()
    val plugins = state.installedNovelPlugins
    val filteredPlugins = remember(plugins, filterQuery) {
        val q = filterQuery.trim().lowercase(Locale.US)
        if (q.isEmpty()) plugins
        else plugins.filter {
            it.name.lowercase(Locale.US).contains(q) ||
                it.lang.lowercase(Locale.US).contains(q) ||
                it.pluginKind.badge.lowercase(Locale.US).contains(q)
        }
    }
    val openProgressBook: (com.kestrel.domain.model.MangaProgressInfo) -> Unit = { entry ->
        onOpenNovel(
            MangaSummary(
                id = entry.mangaId,
                extensionId = entry.extensionId,
                sourceId = entry.sourceId,
                sourceName = entry.sourceName,
                title = entry.title,
                url = entry.url,
                coverUrl = entry.coverUrl
            )
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (includeStatusBarPadding) Modifier.statusBarsPadding() else Modifier)
        ) {
            if (showTopHeader) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Spacer(modifier = Modifier.size(36.dp))
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "My Favourite",
                                color = colors.textSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "BOOKS",
                                color = colors.textPrimary,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                                letterSpacing = 1.5.sp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceLow)
                                .border(1.dp, colors.borderSubtle, CircleShape)
                                .clickable(onClick = onOpenNovelSources),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Tune,
                                contentDescription = "Manage Sources",
                                tint = colors.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    // Shelves | Library | Sources segmented pill switcher
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                            .background(colors.surfaceLow)
                            .border(1.dp, colors.borderSubtle, CircleShape)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        NovelHomeTab.entries.forEach { tab ->
                            val selected = tab == activeTab
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .background(if (selected) colors.accent else Color.Transparent)
                                    .clickable { activeTab = tab }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tab.label,
                                    color = if (selected) colors.onAccent else colors.textSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            if (activeTab == NovelHomeTab.LIBRARY) {
                NovelLibraryShelfView(
                    books = state.continueReading,
                    sortMode = sortMode,
                    onSelectSortMode = { sortMode = it },
                    onOpenBook = openProgressBook,
                    onSearchClick = { activeTab = NovelHomeTab.SOURCES },
                    onAddClick = onOpenNovelSources,
                    bottomClearance = navClearance
                )
            } else if (plugins.isEmpty() && state.continueReading.isEmpty()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = navClearance + 24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(colors.surfaceLow)
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(20.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MenuBook,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "No Novel Providers Configured",
                        color = colors.textPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Add novel plugins in Extension Settings. Configured providers will appear directly here.",
                        color = colors.textSecondary,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.accent)
                            .clickable(onClick = onOpenNovelSources)
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = null,
                            tint = colors.onAccent,
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = "Manage Novel Sources in Settings",
                            color = colors.onAccent,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else {
                if (plugins.size > 3) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        GlassSearchField(
                            value = filterQuery,
                            onValueChange = { filterQuery = it },
                            placeholder = "Filter ${plugins.size} novel providers…",
                            onSearch = {},
                            onClear = { filterQuery = "" }
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    flingBehavior = rememberKestrelFling(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = navClearance + 24.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.continueReading.isNotEmpty() && filterQuery.isBlank() && activeTab == NovelHomeTab.SHELVES) {
                        val readingShelf = state.continueReading.take(12)
                        val favShelf = state.continueReading.filter { it.isFavorite }.take(12)
                        val bySource = state.continueReading
                            .groupBy { it.sourceName.ifBlank { "Novel Shelf" } }
                            .entries.take(2)
                        item(key = "novel_acrylic_continue") {
                            NovelAcrylicShelfRow(
                                title = "Continue Reading",
                                items = readingShelf,
                                shelfTint = NovelShelfAmber,
                                onOpenBook = openProgressBook
                            )
                        }
                        if (favShelf.isNotEmpty()) {
                            item(key = "novel_acrylic_favs") {
                                NovelAcrylicShelfRow(
                                    title = "Favourites",
                                    items = favShelf,
                                    shelfTint = NovelShelfSky,
                                    onOpenBook = openProgressBook
                                )
                            }
                        }
                        bySource.forEachIndexed { idx, (srcName, srcItems) ->
                            if (srcItems.size >= 2 && favShelf.size != srcItems.size) {
                                item(key = "novel_acrylic_src_$idx") {
                                    NovelAcrylicShelfRow(
                                        title = srcName,
                                        items = srcItems,
                                        shelfTint = if (idx % 2 == 0) NovelShelfSage else NovelShelfRose,
                                        onOpenBook = openProgressBook
                                    )
                                }
                            }
                        }
                        item(key = "novel_shelf_spacer") {
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                    }

                    item(key = "novel_providers_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Novel Providers",
                                color = colors.textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${filteredPlugins.size} shown",
                                color = colors.textMuted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    if (filteredPlugins.isEmpty()) {
                        item(key = "novel_filter_empty") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No novel providers match \"$filterQuery\"",
                                    color = colors.textSecondary,
                                    fontSize = 13.5.sp
                                )
                            }
                        }
                    } else {
                        items(filteredPlugins, key = { it.id }) { ext ->
                            val resolvedId = ext.sources.firstOrNull()?.id?.ifBlank { ext.id } ?: ext.id
                            val baseUrl = ext.sources.firstOrNull { it.baseUrl.startsWith("http", ignoreCase = true) }?.baseUrl
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(colors.surfaceLow)
                                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
                                    .clickable { onOpenProvider(resolvedId, ext.name) }
                                    .padding(horizontal = 14.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val novelLogo = remember(ext.iconUrl, baseUrl) {
                                    KestrelImageLoading.normalizeImageUrl(ext.iconUrl)
                                        ?: baseUrl?.let { raw ->
                                            runCatching { URI(raw).host }.getOrNull()
                                                ?.takeIf { it.isNotBlank() }
                                                ?.let { host -> "https://www.google.com/s2/favicons?sz=128&domain=$host" }
                                        }
                                }
                                val novelIconFallback: @Composable () -> Unit = {
                                    Icon(
                                        imageVector = Icons.Filled.MenuBook,
                                        contentDescription = null,
                                        tint = colors.accent,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(colors.surface)
                                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(11.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (novelLogo != null) {
                                        SubcomposeAsyncImage(
                                            model = novelLogo,
                                            contentDescription = ext.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                            loading = { novelIconFallback() },
                                            error = { novelIconFallback() },
                                            success = { SubcomposeAsyncImageContent() }
                                        )
                                    } else {
                                        novelIconFallback()
                                    }
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = ext.name,
                                            color = colors.textPrimary,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (ext.lang.isNotBlank()) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(colors.surfaceHigh)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = ext.lang.uppercase(Locale.US),
                                                    color = colors.textSecondary,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = ext.pluginKind.badge,
                                        color = colors.textSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1
                                    )
                                }

                                if (baseUrl != null) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(colors.surface)
                                            .border(1.dp, colors.borderSubtle, CircleShape)
                                            .clickable { webViewSolverUrl = baseUrl },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Public,
                                            contentDescription = "Open ${ext.name} in WebView",
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }

                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                    contentDescription = "Open ${ext.name}",
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

                // Floating "Add Books" pill at bottom on Shelves tab (matching reference image)
                if (activeTab == NovelHomeTab.SHELVES && (plugins.isNotEmpty() || state.continueReading.isNotEmpty())) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = navClearance + 14.dp)
                            .clip(CircleShape)
                            .background(if (colors.isLightTheme) Color(0xFF0E1015) else colors.accent)
                            .clickable(onClick = onOpenNovelSources)
                            .padding(horizontal = 24.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = "Add Books",
                            color = if (colors.isLightTheme) Color.White else colors.onAccent,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

        webViewSolverUrl?.let { targetUrl ->
            NovelWebViewSolverDialog(
                initialUrl = targetUrl,
                onDismiss = { webViewSolverUrl = null },
                onDoneAndReload = {
                    webViewSolverUrl = null
                }
            )
        }
    }
}

@Composable
private fun NovelWebViewSolverDialog(
    initialUrl: String,
    onDoneAndReload: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = rememberMangaThemeColors()
    var currentUrl by remember(initialUrl) { mutableStateOf(initialUrl) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun syncCookiesAndUa(view: WebView?, loadedUrl: String? = null) {
        val ua = runCatching { view?.settings?.userAgentString }.getOrNull()
        if (!ua.isNullOrBlank()) {
            KestrelCookieJar.defaultWebViewUserAgent = ua
        }
        val target = loadedUrl?.takeIf { it.startsWith("http", ignoreCase = true) } ?: currentUrl
        KestrelCookieJar.syncFromWebView(target, ua)
        if (target != initialUrl) {
            KestrelCookieJar.syncFromWebView(initialUrl, ua)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                syncCookiesAndUa(webViewRef)
                webViewRef?.stopLoading()
                webViewRef?.destroy()
                webViewRef = null
            }
        }
    }

    Dialog(
        onDismissRequest = {
            syncCookiesAndUa(webViewRef)
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas)
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceLow)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = {
                        syncCookiesAndUa(webViewRef)
                        onDismiss()
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close WebView",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Verify in WebView",
                        color = colors.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Text(
                        text = currentUrl,
                        color = colors.textSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = { webViewRef?.reload() },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Reload",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = "Done",
                    color = NovelOnAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(NovelAccentSoft)
                        .clickable {
                            syncCookiesAndUa(webViewRef)
                            onDoneAndReload()
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            HorizontalDivider(color = colors.borderSubtle, thickness = 0.8.dp)
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                factory = { ctx ->
                    val cm = runCatching { CookieManager.getInstance() }.getOrNull()
                    runCatching { cm?.setAcceptCookie(true) }
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.loadsImagesAutomatically = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        runCatching { cm?.setAcceptThirdPartyCookies(this, true) }
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                if (!url.isNullOrBlank()) {
                                    currentUrl = url
                                }
                                syncCookiesAndUa(view, url)
                            }
                        }
                        webViewRef = this
                        loadUrl(initialUrl)
                    }
                }
            )
        }
    }
}



@Composable
fun NovelDetailsScreen(
    onBack: () -> Unit,
    onReadChapter: (extensionId: String, sourceId: String, novelUrl: String, chapterUrl: String) -> Unit,
    viewModel: NovelDetailsViewModel = hiltViewModel()
) {
    val colors = rememberMangaDetailColors()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var synopsisExpanded by rememberSaveable { mutableStateOf(false) }
    var showUnreadOnly by rememberSaveable { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showContinueDropdown by remember { mutableStateOf(false) }
    var selectedDockTab by rememberSaveable { mutableIntStateOf(0) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
    ) {
        when {
            state.isLoading -> {
                KizakuDetailSkeleton()
            }
            state.details == null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = state.error ?: "Failed to load novel details",
                        color = colors.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.surfaceLow)
                                .border(1.dp, colors.borderSubtle, CircleShape)
                                .clickable(onClick = onBack)
                                .padding(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            Text("Back", color = colors.textPrimary, fontSize = 13.sp)
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(NovelAccent)
                                .clickable { viewModel.load() }
                                .padding(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            Text("Retry", color = NovelOnAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            else -> {
                val details = state.details!!
                val readIds = state.progress?.readChapterIds.orEmpty()
                val sortedChapters = remember(details.chapters, state.sortDescending) {
                    if (state.sortDescending) details.chapters.reversed() else details.chapters
                }
                val filteredChapters = remember(sortedChapters, showUnreadOnly, readIds) {
                    if (!showUnreadOnly) sortedChapters
                    else sortedChapters.filter { ch -> ch.id !in readIds && ch.url !in readIds }
                }
                val readCount = remember(details.chapters, readIds) {
                    details.chapters.count { it.id in readIds || it.url in readIds }
                }
                val totalChapters = details.chapters.size
                val overallProgressFraction = remember(readCount, totalChapters, state.progress) {
                    when {
                        totalChapters > 0 && readCount > 0 ->
                            (readCount.toFloat() / totalChapters.toFloat()).coerceIn(0f, 1f)
                        state.progress != null && state.progress!!.totalPages > 0 ->
                            ((state.progress!!.lastPageRead + 1).toFloat() / state.progress!!.totalPages.toFloat()).coerceIn(0f, 1f)
                        else -> 0f
                    }
                }
                val overallPercent = (overallProgressFraction * 100f).roundToInt()

                val resumeChapter = remember(details.chapters, state.progress) {
                    val lastId = state.progress?.lastChapterId
                    details.chapters.firstOrNull { it.id == lastId }
                        ?: details.chapters.firstOrNull { it.id !in readIds && it.url !in readIds }
                        ?: details.chapters.firstOrNull()
                }
                NovelBookDetailContent(
                    details = details,
                    progress = state.progress,
                    filteredChapters = filteredChapters,
                    readIds = readIds,
                    readCount = readCount,
                    totalChapters = totalChapters,
                    overallProgressFraction = overallProgressFraction,
                    overallPercent = overallPercent,
                    resumeChapter = resumeChapter,
                    synopsisExpanded = synopsisExpanded,
                    showUnreadOnly = showUnreadOnly,
                    onToggleSynopsis = { synopsisExpanded = !synopsisExpanded },
                    onToggleUnread = { showUnreadOnly = it },
                    onToggleSort = { viewModel.toggleChapterSort() },
                    onToggleFavorite = { viewModel.toggleFavorite() },
                    onBack = onBack,
                    onShare = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, details.summary.title)
                            putExtra(Intent.EXTRA_TEXT, "${details.summary.title}\n${details.summary.url}")
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share novel"))
                    },
                    onRefresh = { viewModel.load() },
                    onReadChapter = { ch ->
                        onReadChapter(
                            viewModel.extensionId,
                            viewModel.sourceId,
                            viewModel.novelUrl,
                            ch.url
                        )
                    }
                )
            }
        }
    }
}
