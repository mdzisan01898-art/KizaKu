// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.network

import okhttp3.Interceptor
import okhttp3.OkHttpClient

/**
 * Thread-safe bounded registry of per-stream OkHttp [Interceptor] instances supplied by
 * CloudStream plugins (via `MainAPI.getVideoInterceptor(extractorLink)` or
 * `ExtractorApi.getVideoInterceptor(extractorLink)`), e.g. Gotaku's encrypted manifest &
 * AES segment decryption interceptor (`GotakuInterceptor`).
 *
 * Kept out of the `@Serializable` `StreamSource` model so serialization, navigation, and
 * persistence remain unchanged.
 */
object VideoInterceptorRegistry {
    private const val MAX_ENTRIES = 512

    private val lock = Any()
    private val bySourceId = object : LinkedHashMap<String, Interceptor>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Interceptor>?): Boolean =
            size > MAX_ENTRIES
    }
    private val byUrl = object : LinkedHashMap<String, Interceptor>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Interceptor>?): Boolean =
            size > MAX_ENTRIES
    }

    fun register(sourceId: String?, url: String?, interceptor: Interceptor) {
        synchronized(lock) {
            sourceId?.trim()?.takeIf { it.isNotEmpty() }?.let { bySourceId[it] = interceptor }
            url?.trim()?.takeIf { it.isNotEmpty() }?.let { byUrl[it] = interceptor }
        }
    }

    fun find(sourceId: String?, url: String?): Interceptor? = synchronized(lock) {
        sourceId?.trim()?.takeIf { it.isNotEmpty() }?.let { bySourceId[it] }
            ?: url?.trim()?.takeIf { it.isNotEmpty() }?.let { byUrl[it] }
    }

    fun hasInterceptor(sourceId: String?, url: String?): Boolean = find(sourceId, url) != null

    /**
     * Returns [baseClient] untouched when no plugin video interceptor is registered, or a
     * lightweight derived client (sharing the same `ConnectionPool` and `Dispatcher`) with
     * the plugin's interceptor installed at index 0 so it runs BEFORE header probing,
     * disguised-media sniffing, and Cloudflare bypass.
     */
    fun clientFor(baseClient: OkHttpClient, sourceId: String?, url: String?): OkHttpClient {
        val interceptor = find(sourceId, url) ?: return baseClient
        return baseClient.newBuilder().apply {
            val list = interceptors()
            list.removeAll { it === interceptor }
            list.add(0, interceptor)
        }.build()
    }

    fun clear() {
        synchronized(lock) {
            bySourceId.clear()
            byUrl.clear()
        }
    }
}
