// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.perf

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Process
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Keeps heavy background catalog scraping from fighting with the UI thread while ensuring
 * user-initiated server/stream resolution and playback HTTP requests NEVER get starved.
 *
 * Key polish fixes:
 * - Sweep interval raised from 1.2s to 8s to eliminate constant thread-name disk reads under /proc/self/task.
 * - [runWithElevatedPriority] temporarily promotes and protects the calling thread while
 *   resolving live stream links so extractors run at full CPU speed instead of nice 9.
 */
object BackgroundThreadPriority {

    const val BACKGROUND_NICE = 9
    private const val SWEEP_INTERVAL_MS = 8_000L

    private val lowerPrefixes = listOf(
        "Rx",
        "pool-"
    )

    private val installed = AtomicBoolean(false)
    private val startedActivities = AtomicInteger(0)
    private val protectedTids: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    private val interactiveResolutionsActive = AtomicInteger(0)

    /** Call from a thread (e.g. HTTP or IO pool) that must keep full responsive priority. */
    fun protectCurrentThread() {
        protectedTids.add(Process.myTid())
    }

    /** Lowers the calling thread for background-only work (e.g. catalog indexing). */
    fun lowerCurrentThread() {
        if (interactiveResolutionsActive.get() > 0) return
        runCatching { Process.setThreadPriority(BACKGROUND_NICE) }
    }

    /**
     * Runs an interactive, user-facing block (e.g. resolving live streams on tap) at
     * [Process.THREAD_PRIORITY_DEFAULT] and protects the thread from background demotion.
     */
    suspend fun <T> runWithElevatedPriority(block: suspend () -> T): T {
        val tid = Process.myTid()
        val prevPriority = runCatching { Process.getThreadPriority(tid) }.getOrDefault(Process.THREAD_PRIORITY_DEFAULT)
        val wasProtected = protectedTids.contains(tid)
        interactiveResolutionsActive.incrementAndGet()
        protectedTids.add(tid)
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT) }
        return try {
            block()
        } finally {
            interactiveResolutionsActive.decrementAndGet()
            if (!wasProtected) {
                protectedTids.remove(tid)
                runCatching { Process.setThreadPriority(prevPriority) }
            }
        }
    }

    fun install(application: Application) {
        if (!installed.compareAndSet(false, true)) return

        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                startedActivities.incrementAndGet()
            }

            override fun onActivityStopped(activity: Activity) {
                startedActivities.updateAndGet { if (it > 0) it - 1 else 0 }
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })

        Thread(
            {
                runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_LOWEST) }
                val handled = HashSet<Int>()
                while (true) {
                    if (startedActivities.get() > 0 && interactiveResolutionsActive.get() == 0) {
                        runCatching { sweep(handled) }
                    }
                    try {
                        Thread.sleep(SWEEP_INTERVAL_MS)
                    } catch (_: InterruptedException) {
                        break
                    }
                }
            },
            "kestrel-prio-guard"
        ).apply { isDaemon = true }.start()
    }

    private fun sweep(handled: MutableSet<Int>) {
        val taskDir = File("/proc/self/task")
        val names = taskDir.list() ?: return
        val alive = HashSet<Int>(names.size * 2)
        for (name in names) {
            val tid = name.toIntOrNull() ?: continue
            alive.add(tid)
            if (tid in handled || tid in protectedTids) continue
            val comm = runCatching { File(taskDir, "$name/comm").readText().trim() }.getOrNull() ?: continue
            handled.add(tid)
            if (lowerPrefixes.any { comm.startsWith(it) }) {
                runCatching { Process.setThreadPriority(tid, BACKGROUND_NICE) }
            }
        }
        handled.retainAll(alive)
        protectedTids.retainAll(alive)
    }
}
