// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.app

import android.content.ComponentCallbacks2
import android.os.Process
import coil3.SingletonImageLoader
import com.lagradost.cloudstream3.CloudStreamApp
import com.hikari.app.HikariApp
import com.hikari.app.net.Http
import com.kestrel.core.designsystem.KestrelImageLoading
import com.kestrel.core.designsystem.TvDisplayPerformanceController
import com.kestrel.core.designsystem.isAndroidTvDevice
import com.kestrel.core.perf.BackgroundThreadPriority
import com.kestrel.domain.repository.ExtensionRepository
import com.kestrel.domain.repository.MangaRepository
import com.kestrel.domain.repository.SmartNotificationRepository
import com.kestrel.feature.manga.translate.MangaTranslatePrefs
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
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

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        HikariApp.instance = this
        CloudStreamApp.bindContextOnly(this)

        // Defer OkHttpClient / SSLContext / TrustManagerFactory creation off the main thread
        // so cold startup reaches frame 0 instantaneously with zero main-thread freeze.
        KestrelImageLoading.install(this) { okHttpClient.get() }
        BackgroundThreadPriority.install(this)

        val isTv = isAndroidTvDevice(this)

        appScope.launch {
            runCatching {
                Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT)
            }
            val client = okHttpClient.get()
            runCatching { Http.init(this@KestrelApplication, client) }
            runCatching { CloudStreamApp.init(this@KestrelApplication) }
            runCatching { InjektRegistry.ensureInitialized(this@KestrelApplication, client) }

            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
            if (!isTv) {
                MangaTranslatePrefs.configure(this@KestrelApplication)
            }

            delay(if (isTv) 4_500L else 2_400L)
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_LOWEST) }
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
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW &&
            TvDisplayPerformanceController.isLowRamTv(this)
        ) {
            runCatching { SingletonImageLoader.get(this).memoryCache?.clear() }
        }
    }
}
