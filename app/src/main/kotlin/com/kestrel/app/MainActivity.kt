// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.app

import androidx.compose.runtime.setValue
import android.Manifest
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import com.hikari.app.HikariApp
import com.kestrel.app.navigation.KestrelAppShell
import com.kestrel.app.ui.FirstLaunchDisclaimerDialog
import com.kestrel.app.ui.JoinTelegramDialog
import com.kestrel.app.ui.KIZAKU_TELEGRAM_URL
import com.kestrel.core.designsystem.KestrelImageLoading
import com.kestrel.core.designsystem.KestrelPosterDisplayPrefs
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.KizakuHomeSkeleton
import com.kestrel.core.designsystem.TvDisplayPerformanceController
import com.kestrel.core.designsystem.kestrelColorTokensFor
import com.kestrel.core.designsystem.kestrelTypographyFor
import com.kestrel.core.designsystem.liquidGlassTokensFor
import com.kestrel.core.designsystem.rememberIsTvLayout
import com.kestrel.core.network.KestrelNetShieldRuntime
import com.kestrel.core.preferences.KestrelAtelierStore
import com.kestrel.core.preferences.KestrelPlayerPipRuntime
import com.kestrel.core.preferences.KestrelStudioConfigStore
import com.kestrel.core.preferences.KestrelSystemDeckStore
import com.kestrel.core.preferences.KestrelVolumeKeyDispatcher
import com.kestrel.core.ui.KestrelLiveEffectsOverlay
import com.kestrel.core.ui.resolveKestrelChromaTokens
import com.kestrel.data.notifications.KestrelNotificationHelper
import com.kestrel.data.preferences.AppPreferences
import com.kestrel.domain.model.KestrelPlugState
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.repository.ExtensionRepository
import com.kestrel.domain.repository.IntegrationRepository
import com.kestrel.domain.repository.MangaRepository
import com.kestrel.domain.repository.SmartNotificationRepository
import com.lagradost.cloudstream3.CommonActivity
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.net.URLDecoder
import java.util.Locale
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : com.hikari.app.MainActivity() {

    @Inject
    lateinit var appPreferences: AppPreferences

    @Inject
    lateinit var smartNotificationRepository: Lazy<SmartNotificationRepository>

    @Inject
    lateinit var integrationRepository: Lazy<IntegrationRepository>

    @Inject
    lateinit var extensionRepository: Lazy<ExtensionRepository>

    @Inject
    lateinit var mangaRepository: Lazy<MangaRepository>

    private var deepLinkTargetState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CommonActivity.setActivityInstance(this)
        HikariApp.mainActivity = this

        // Hydrate System & Surface Studio config immediately, sync NetShield runtime off the main thread.
        KestrelSystemDeckStore.initialize(applicationContext)
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { KestrelNetShieldRuntime.syncFromStore() }
        }

        // Unlock native 120Hz / 144Hz / 160Hz display mode unless user explicitly locked a Panel Cadence mode.
        if (KestrelSystemDeckStore.current.telemetry.panelCadenceModeId == 0) {
            TvDisplayPerformanceController.applyHighRefreshRate(this)
        }
        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME &&
                    KestrelSystemDeckStore.current.telemetry.panelCadenceModeId == 0
                ) {
                    TvDisplayPerformanceController.applyHighRefreshRate(this)
                }
            }
        )

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        val initialAppearance = appPreferences.getCachedAppearanceSettings()
        val initialCustomize = appPreferences.getCachedCustomizeSettings()
        deepLinkTargetState.value = intent?.getStringExtra(KestrelNotificationHelper.EXTRA_NAV_TARGET)
        handleAuthDeepLink(intent)
        handleInstallDeepLink(intent)

        val app = application as KestrelApplication

        setContent {
            val startupReady by app.startupReady.collectAsState()
            val appearance by appPreferences.appAppearanceSettings.collectAsState(
                initial = initialAppearance
            )
            val customize by appPreferences.appCustomizeSettings.collectAsState(
                initial = initialCustomize
            )
            val plugState by appPreferences.kestrelPlugState.collectAsState(
                initial = KestrelPlugState()
            )
            val systemDeck by KestrelSystemDeckStore.state.collectAsState()
            val systemDark = isSystemInDarkTheme()
            val isTvLayout = rememberIsTvLayout(customize.appDeviceMode)
            val liquidGlass = remember(plugState, isTvLayout) {
                liquidGlassTokensFor(plugState = plugState, isTv = isTvLayout)
            }
            val phonePlugState = remember(plugState, isTvLayout) {
                if (isTvLayout) KestrelPlugState() else plugState
            }
            val baseThemeColors = remember(appearance, systemDark) {
                kestrelColorTokensFor(appearance, systemInDarkTheme = systemDark)
            }
            val themeColors = remember(baseThemeColors, systemDeck.chroma, systemDark) {
                resolveKestrelChromaTokens(
                    baseTokens = baseThemeColors,
                    chroma = systemDeck.chroma,
                    systemDark = systemDark,
                    context = this@MainActivity
                )
            }
            val themeTypography = remember(appearance.tvAppFont) {
                kestrelTypographyFor(appearance.tvAppFont)
            }

            LaunchedEffect(themeColors.isLightTheme) {
                if (themeColors.isLightTheme) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
                    )
                }
            }

            val notificationPermLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) {}
            LaunchedEffect(customize.tvRgb565ImageDecoding) {
                KestrelImageLoading.rgb565DecodingEnabled = customize.tvRgb565ImageDecoding
            }
            LaunchedEffect(customize.anisuRedesign.playback.downloadsWifiOnly) {
                val wifiOnly = customize.anisuRedesign.playback.downloadsWifiOnly
                KestrelStudioConfigStore.get(this@MainActivity).setDownloadsWifiOnly(wifiOnly)
            }
            LaunchedEffect(customize.anisuRedesign.playback.pictureInPictureEnabled) {
                KestrelPlayerPipRuntime.isPipEnabledByUser =
                    customize.anisuRedesign.playback.pictureInPictureEnabled
            }

            LaunchedEffect(appearance.tvAppLanguage) {
                val targetTag = appearance.tvAppLanguage.languageTag
                val currentTags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
                if (targetTag != currentTags) {
                    val locales = if (targetTag.isBlank()) {
                        LocaleListCompat.getEmptyLocaleList()
                    } else {
                        LocaleListCompat.forLanguageTags(targetTag)
                    }
                    runCatching { AppCompatDelegate.setApplicationLocales(locales) }
                }
            }

            val atelierState by KestrelAtelierStore.state.collectAsState()
            val posterDisplayPrefs = remember(customize.showPosterTitles, customize.hikariPosterGlow, atelierState.posterShowcase) {
                KestrelPosterDisplayPrefs(
                    showTitles = customize.showPosterTitles && atelierState.posterShowcase.showPosterTitles,
                    hikariGlow = customize.hikariPosterGlow || atelierState.posterShowcase.hikariPosterGlow
                )
            }
            val baseDensity = LocalDensity.current
            val effectiveUiScale = appearance.appUiScale.coerceIn(0.85f, 1.20f)
            val scaledDensity = remember(baseDensity, effectiveUiScale) {
                Density(
                    density = baseDensity.density * effectiveUiScale,
                    fontScale = baseDensity.fontScale
                )
            }

            KestrelTheme(
                colors = themeColors,
                typography = themeTypography,
                liquidGlass = liquidGlass,
                plugState = phonePlugState,
                posterDisplay = posterDisplayPrefs
            ) {
                CompositionLocalProvider(LocalDensity provides scaledDensity) {
                    val disclaimerAccepted by appPreferences.disclaimerAccepted.collectAsState(initial = true)
                    val telegramDontShow by appPreferences.telegramPopupDontShowAgain.collectAsState(initial = true)
                    val telegramLastShownVersion by appPreferences.telegramPopupLastShownVersion.collectAsState(
                        initial = BuildConfig.VERSION_CODE
                    )
                    var telegramDismissedThisSession by remember { mutableStateOf(false) }
                    val scope = rememberCoroutineScope()

                    LaunchedEffect(disclaimerAccepted, isTvLayout) {
                        if (disclaimerAccepted && !isTvLayout && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val granted = ContextCompat.checkSelfPermission(
                                this@MainActivity,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) == PackageManager.PERMISSION_GRANTED
                            if (!granted && !appPreferences.hasPromptedNotificationPermission()) {
                                appPreferences.markNotificationPermissionPermissionPromptedSafe()
                                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    }
                    KestrelLiveEffectsOverlay {
                        Box(modifier = Modifier.fillMaxSize()) {
                            val pendingTarget by deepLinkTargetState
                            // Draw the skeleton at once on a cold start. The shell is mounted when its
                            // dependencies are ready, so building them never blocks the first frame.
                            if (startupReady) {
                                KestrelAppShell(
                                    initialCustomize = initialCustomize,
                                    pendingNavTarget = pendingTarget,
                                    onConsumeNavTarget = { deepLinkTargetState.value = null }
                                )
                            } else {
                                KizakuHomeSkeleton()
                            }
                            if (!disclaimerAccepted) {
                                FirstLaunchDisclaimerDialog(
                                    onAccept = {
                                        scope.launch { appPreferences.acceptDisclaimer() }
                                    }
                                )
                            } else if (
                                startupReady &&
                                !telegramDismissedThisSession &&
                                !telegramDontShow &&
                                telegramLastShownVersion != BuildConfig.VERSION_CODE
                            ) {
                                JoinTelegramDialog(
                                    onJoinTelegram = { dontShowAgain ->
                                        telegramDismissedThisSession = true
                                        scope.launch {
                                            appPreferences.markTelegramPopupShown(
                                                versionCode = BuildConfig.VERSION_CODE,
                                                dontShowAgain = dontShowAgain
                                            )
                                        }
                                        runCatching {
                                            startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(KIZAKU_TELEGRAM_URL))
                                            )
                                        }.onFailure {
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Could not open Telegram link",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    onDismiss = { dontShowAgain ->
                                        telegramDismissedThisSession = true
                                        scope.launch {
                                            appPreferences.markTelegramPopupShown(
                                                versionCode = BuildConfig.VERSION_CODE,
                                                dontShowAgain = dontShowAgain
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun AppPreferences.markNotificationPermissionPermissionPromptedSafe() {
        markNotificationPermissionPrompted()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(KestrelNotificationHelper.EXTRA_NAV_TARGET)?.let { target ->
            deepLinkTargetState.value = target
        }
        handleAuthDeepLink(intent)
        handleInstallDeepLink(intent)
    }

    private fun handleAuthDeepLink(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme.equals("kestrel", ignoreCase = true) && data.host.equals("auth", ignoreCase = true)) {
            lifecycleScope.launch(Dispatchers.IO) {
                val res = integrationRepository.get().handleOAuthCallback(data.toString())
                launch(Dispatchers.Main) {
                    res.onSuccess { acc ->
                        val label = acc.username.takeIf { it.isNotBlank() }?.let { " as $it" }.orEmpty()
                        Toast.makeText(
                            this@MainActivity,
                            "${acc.service.displayName} authenticated$label",
                            Toast.LENGTH_LONG
                        ).show()
                    }.onFailure { err ->
                        Toast.makeText(
                            this@MainActivity,
                            err.message ?: "OAuth sign-in failed",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
    }

    private fun handleInstallDeepLink(intent: Intent?) {
        val data = intent?.data ?: return
        val scheme = data.scheme?.lowercase(Locale.US) ?: return
        if (scheme == "kestrel" && data.host.equals("auth", ignoreCase = true)) return

        val isKnownScheme = scheme in setOf(
            "stremio", "cloudstreamrepo", "cloudstream", "nuvio",
            "tachiyomi", "mihon", "aniyomi", "mangayomi",
            "lnreader", "ireader", "legado", "yuedu", "kizaku", "kestrel"
        )
        val isManifestHttpLink = (scheme == "http" || scheme == "https") && (
            data.host.equals("web.stremio.com", ignoreCase = true) ||
                data.host.equals("web.strem.io", ignoreCase = true) ||
                data.toString().contains("manifest.json", ignoreCase = true) ||
                data.toString().contains("repo.json", ignoreCase = true) ||
                data.toString().contains("booksource.json", ignoreCase = true)
            )
        if (!isKnownScheme && !isManifestHttpLink) return

        val isMangaScheme = scheme in setOf(
            "tachiyomi", "mihon", "aniyomi", "mangayomi", "lnreader", "ireader", "legado", "yuedu"
        ) ||
            ((scheme == "kizaku" || scheme == "kestrel") &&
                (data.host.equals("manga", ignoreCase = true) || data.host.equals("novel", ignoreCase = true))) ||
            data.toString().contains("booksource.json", ignoreCase = true)
        val isStremioScheme = scheme == "stremio" ||
            data.host.equals("web.stremio.com", ignoreCase = true) ||
            data.host.equals("web.strem.io", ignoreCase = true) ||
            data.toString().contains("manifest.json", ignoreCase = true) ||
            ((scheme == "kizaku" || scheme == "kestrel") &&
                (data.host.equals("stremio", ignoreCase = true) || data.host.equals("addon", ignoreCase = true)))

        val installUrl = extractInstallTargetUrl(data) ?: return

        // Clear intent data so rotation/recreation doesn't re-install the link.
        intent.data = null

        lifecycleScope.launch(Dispatchers.IO) {
            if (isMangaScheme) {
                val res = mangaRepository.get().addRepository(installUrl)
                launch(Dispatchers.Main) {
                    res.onSuccess { repo ->
                        Toast.makeText(this@MainActivity, "Added ${repo.name}", Toast.LENGTH_SHORT).show()
                        deepLinkTargetState.value = "manga_novel_hub"
                    }.onFailure { err ->
                        Toast.makeText(this@MainActivity, err.message ?: "Failed to add manga/novel repo", Toast.LENGTH_LONG).show()
                        deepLinkTargetState.value = "manga_novel_hub"
                    }
                }
            } else {
                val res = extensionRepository.get().addRepository(installUrl)
                launch(Dispatchers.Main) {
                    res.onSuccess { repo ->
                        Toast.makeText(this@MainActivity, "Installed ${repo.name}", Toast.LENGTH_SHORT).show()
                        deepLinkTargetState.value = when {
                            repo.type == RepoType.STREMIO || isStremioScheme -> "stremio_addons"
                            else -> "repo_detail:${repo.id}"
                        }
                    }.onFailure { err ->
                        Toast.makeText(this@MainActivity, err.message ?: "Failed to install link", Toast.LENGTH_LONG).show()
                        deepLinkTargetState.value = if (isStremioScheme) "stremio_addons" else "plugins"
                    }
                }
            }
        }
    }

    private fun extractInstallTargetUrl(uri: Uri): String? {
        val raw = uri.toString().trim()
        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()

        listOf("url", "addon", "manifest", "repo", "src").forEach { key ->
            val v = uri.getQueryParameter(key)?.trim()
            if (!v.isNullOrBlank()) {
                return normalizeSchemeToHttps(decodeIfNeeded(v))
            }
        }

        val fragment = uri.encodedFragment.orEmpty()
        if (fragment.contains("addon=", ignoreCase = true)) {
            val encoded = fragment.substringAfter("addon=").substringBefore('&')
            val decoded = decodeIfNeeded(encoded)
            if (decoded.isNotBlank()) return normalizeSchemeToHttps(decoded)
        }

        if (scheme !in setOf("http", "https")) {
            val remainder = raw.substringAfter("://", "").trimStart('/')
            if (remainder.isNotBlank()) {
                return normalizeSchemeToHttps(decodeIfNeeded(remainder))
            }
            return null
        }

        return raw
    }

    private fun normalizeSchemeToHttps(value: String): String {
        val clean = value.trim()
        return when {
            clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true) -> clean
            clean.startsWith("stremio://", ignoreCase = true) ->
                normalizeSchemeToHttps(clean.substring("stremio://".length).trimStart('/'))
            else -> "https://$clean"
        }
    }

    private fun decodeIfNeeded(value: String): String {
        return if (value.contains("%3A", ignoreCase = true) || value.contains("%2F", ignoreCase = true)) {
            runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
        } else {
            value
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && KestrelSystemDeckStore.current.telemetry.panelCadenceModeId == 0) {
            TvDisplayPerformanceController.applyHighRefreshRate(this)
        }
    }

    override fun onResume() {
        super.onResume()
        CommonActivity.setActivityInstance(this)
        HikariApp.mainActivity = this
        if (KestrelSystemDeckStore.current.telemetry.panelCadenceModeId == 0) {
            TvDisplayPerformanceController.applyHighRefreshRate(this)
        }
        lifecycleScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(6_000L)
            runCatching { smartNotificationRepository.get().runAutoCheckIfDue() }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    if (KestrelVolumeKeyDispatcher.dispatch(isVolumeUp = true)) return true
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    if (KestrelVolumeKeyDispatcher.dispatch(isVolumeUp = false)) return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            KestrelPlayerPipRuntime.isPipEnabledByUser &&
            KestrelPlayerPipRuntime.isVideoPlaying
        ) {
            runCatching {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            }
        }
    }

    override fun onDestroy() {
        if (CommonActivity.activity === this) {
            CommonActivity.setActivityInstance(null)
        }
        if (HikariApp.mainActivity === this) {
            HikariApp.mainActivity = null
        }
        super.onDestroy()
    }
}
