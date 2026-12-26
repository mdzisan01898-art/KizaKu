// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.app

import android.content.ComponentCallbacks2
import android.util.Log
import coil3.SingletonImageLoader
import com.lagradost.cloudstream3.CloudStreamApp
import com.hikari.app.HikariApp
import com.hikari.app.net.Http
import com.kestrel.core.designsystem.KestrelImageLoading
import com.kestrel.core.designsystem.PosterColorExtractor
import com.kestrel.core.download.HighSpeedDownloadManager
import com.kestrel.core.designsystem.TvDisplayPerformanceController
import com.kestrel.core.designsystem.isAndroidTvDevice
import com.kestrel.core.network.KestrelGlobalInterceptors
import com.kestrel.core.perf.BackgroundThreadPriority
import eu.kanade.tachiyomi.network.interceptor.CloudflareInterceptor
import com.kestrel.data.repository.TmdbExtendedDetailsClient
import com.kestrel.domain.playback.PlaybackSessionManager
import com.kestrel.domain.repository.AppUpdateRepository
import com.kestrel.domain.repository.CatalogRepository
import com.kestrel.domain.repository.ExtensionRepository
import com.kestrel.domain.repository.LibraryRepository
import com.kestrel.domain.repository.MangaRepository
import com.kestrel.domain.repository.SettingsRepository
import com.kestrel.domain.repository.SmartNotificationRepository
import com.kestrel.feature.manga.translate.MangaTranslatePrefs
import com.kestrel.feature.music.player.MusicPlaybackController
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import uy.kohesive.injekt.InjektRegistry
import javax.inject.Inject

@HiltAndroidApp
class KestrelApplication : HikariApp() {

    @Inject
    lateinit var okHttpClient: Lazy<OkHttpClient>

    @Inject
    lateinit var extensionRepository: Lazy<ExtensionRepository>

    @Inject
    lateinit var mangaRepository: Lazy<MangaRepository>

    @Inject
    lateinit var smartNotificationRepository: Lazy<SmartNotificationRepository>

    // The heavy singletons behind the first screen. They are created on background threads by
    // [warmUpStartupGraph], so the main thread does not have to build them while drawing.
    @Inject lateinit var catalogRepository: Lazy<CatalogRepository>
    @Inject lateinit var libraryRepository: Lazy<LibraryRepository>
    @Inject lateinit var settingsRepository: Lazy<SettingsRepository>
    @Inject lateinit var appUpdateRepository: Lazy<AppUpdateRepository>
    @Inject lateinit var playbackSessionManager: Lazy<PlaybackSessionManager>
    @Inject lateinit var downloadManager: Lazy<HighSpeedDownloadManager>
    @Inject lateinit var tmdbDetailsClient: Lazy<TmdbExtendedDetailsClient>
    @Inject lateinit var musicPlaybackController: Lazy<MusicPlaybackController>

    private val _startupReady = MutableStateFlow(false)

    /** True once the first screen's dependencies exist. Stays true for the life of the process. */
    val startupReady: StateFlow<Boolean> = _startupReady.asStateFlow()

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun warmUpStartupGraph() {
        appScope.launch {
            val factories: List<() -> Any> = listOf(
                { okHttpClient.get() },
                { settingsRepository.get() },
                { catalogRepository.get() },
                { extensionRepository.get() },
                { libraryRepository.get() },
                { playbackSessionManager.get() },
                { downloadManager.get() },
                { appUpdateRepository.get() },
                { musicPlaybackController.get() },
                { mangaRepository.get() },
                { tmdbDetailsClient.get() }
            )
            try {
                coroutineScope {
                    factories.forEach { create ->
                        launch {
                            // On failure the screen creates it again itself, as it did before.
                            runCatching { create() }
                                .onFailure { Log.w("KizakuStartup", "Warm-up failed", it) }
                        }
                    }
                }
            } finally {
                _startupReady.value = true
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        HikariApp.instance = this
        CloudStreamApp.bindContextOnly(this)

        // Defer OkHttpClient / SSLContext / TrustManagerFactory creation off the main thread
        // so cold startup reaches frame 0 instantaneously with zero main-thread freeze.
        KestrelImageLoading.install(this) { okHttpClient.get() }
        BackgroundThreadPriority.install(this)

        val isTv = isAndroidTvDevice(this)

        warmUpStartupGraph()

        // Do not change thread priority here: these threads belong to the shared coroutine pool,
        // and a lowered priority would stay on them for later image, disk and UI-state work.
        appScope.launch {
            runCatching {
                val cfInterceptor = CloudflareInterceptor(this@KestrelApplication)
                KestrelGlobalInterceptors.cloudflareDelegate = cfInterceptor
                KestrelGlobalInterceptors.cloudflareResetDelegate = { cfInterceptor.clearFailedHosts() }
            }
            val client = okHttpClient.get()
            runCatching { Http.init(this@KestrelApplication, client) }
            runCatching { CloudStreamApp.init(this@KestrelApplication) }
            runCatching { InjektRegistry.ensureInitialized(this@KestrelApplication, client) }

            if (!isTv) {
                MangaTranslatePrefs.configure(this@KestrelApplication)
            }

            delay(if (isTv) 4_500L else 2_400L)
            runCatching { extensionRepository.get().ensureDefaultRepositoriesSeeded() }

            if (!isTv) {
                delay(1_800L)
                runCatching {
                    mangaRepository.get().ensureDefaultMangaRepositoriesSeeded()
                }
            }

            delay(3_500L)
            runCatching { smartNotificationRepository.get().scheduleDailySync() }
            delay(1_500L)
            runCatching { smartNotificationRepository.get().runAutoCheckIfDue() }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        ) {
            runCatching { SingletonImageLoader.get(this).memoryCache?.clear() }
            runCatching { PosterColorExtractor.clearMemoryCache() }
        }
    }
}
