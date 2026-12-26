// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.di

import android.os.Process
import com.kestrel.core.network.DisguisedHlsMediaInterceptor
import com.kestrel.core.network.KestrelCookieJar
import com.kestrel.core.network.KestrelDohDns
import com.kestrel.core.network.KestrelGlobalInterceptors
import com.kestrel.core.network.KestrelNetShieldRuntime
import com.kestrel.core.perf.BackgroundThreadPriority
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.serialization.json.Json
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.util.concurrent.ExecutorService
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DefaultDispatcher

@Module
@InstallIn(SingletonComponent::class)
object CoreModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = KestrelNetShieldRuntime.applyNetShield(
        OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .connectionPool(ConnectionPool(32, 5, TimeUnit.MINUTES))
            .dispatcher(
                Dispatcher(interactiveHttpExecutor()).apply {
                    maxRequests = 192
                    maxRequestsPerHost = 24
                }
            )
            .dns(KestrelDohDns)
            .cookieJar(KestrelCookieJar)
            .addInterceptor(KestrelGlobalInterceptors.acceptEncodingSanitizer)
            .addInterceptor(DisguisedHlsMediaInterceptor)
            .addInterceptor(KestrelGlobalInterceptors.cloudflareBypass)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
    ).build()

    @Provides
    @Singleton
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher {
        val counter = AtomicInteger(0)
        val factory = ThreadFactory { task ->
            Thread(
                {
                    BackgroundThreadPriority.protectCurrentThread()
                    runCatching {
                        Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT)
                    }
                    task.run()
                },
                "kestrel-io-${counter.incrementAndGet()}"
            ).apply { isDaemon = true }
        }
        val executor = ThreadPoolExecutor(
            64, 64, 30L, TimeUnit.SECONDS, LinkedBlockingQueue(), factory
        ).apply { allowCoreThreadTimeOut(true) }
        return executor.asCoroutineDispatcher()
    }

    @Provides
    @Singleton
    @DefaultDispatcher
    fun provideDefaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

    private fun interactiveHttpExecutor(): ExecutorService {
        val counter = AtomicInteger(0)
        return ThreadPoolExecutor(
            4, Int.MAX_VALUE, 60L, TimeUnit.SECONDS, SynchronousQueue(),
            ThreadFactory { task ->
                Thread(
                    {
                        BackgroundThreadPriority.protectCurrentThread()
                        runCatching {
                            Process.setThreadPriority(Process.THREAD_PRIORITY_MORE_FAVORABLE)
                        }
                        task.run()
                    },
                    "kestrel-http-${counter.incrementAndGet()}"
                ).apply { isDaemon = true }
            }
        )
    }
}
