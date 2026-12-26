// SPDX-License-Identifier: GPL-3.0-or-later
package com.lagradost.cloudstream3.network

import android.util.Log
import android.webkit.CookieManager
import com.hikari.app.net.Http
import com.kestrel.core.network.KestrelCookieJar
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Headers
import okhttp3.Headers.Companion.toHeaders
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/**
 * CloudStream `:app` CloudflareKiller interceptor matching upstream `recloudstream/cloudstream`
 * behavior: detects Cloudflare challenge responses (403/503/520), solves them once per host
 * via WebView (preserving existing logged-in session cookies rather than wiping CookieManager),
 * caches `cf_clearance` + matching WebView User-Agent, and retries on `app.baseClient` to avoid
 * OkHttp dispatcher deadlocks.
 */
class CloudflareKiller : Interceptor {
    companion object {
        const val TAG = "CloudflareKiller"
        private val ERROR_CODES = setOf(403, 503, 520)
        private val CLOUDFLARE_SERVERS = setOf("cloudflare-nginx", "cloudflare")
        private val hostLocks = ConcurrentHashMap<String, Mutex>()
        private val activeUrls = ThreadLocal.withInitial { HashSet<String>() }

        fun parseCookieMap(cookie: String): Map<String, String> {
            return cookie.split(";").associate {
                val split = it.split("=", limit = 2)
                (split.getOrNull(0)?.trim() ?: "") to (split.getOrNull(1)?.trim() ?: "")
            }.filter { it.key.isNotBlank() && it.value.isNotBlank() }
        }

        private fun resolveCloudStreamBaseClient(): OkHttpClient? = runCatching {
            val mainApiKt = Class.forName("com.lagradost.cloudstream3.MainAPIKt")
            val getApp = mainApiKt.methods.firstOrNull { it.name == "getApp" && it.parameterCount == 0 }
            val requestsObj = getApp?.invoke(null) ?: return@runCatching null
            val getBaseClient = requestsObj.javaClass.methods.firstOrNull {
                it.name == "getBaseClient" && it.parameterCount == 0
            }
            getBaseClient?.invoke(requestsObj) as? OkHttpClient
        }.getOrNull()
    }

    val savedCookies: MutableMap<String, Map<String, String>> = ConcurrentHashMap()

    fun getCookieHeaders(url: String): Headers {
        val host = runCatching { URI(url).host }.getOrNull().orEmpty()
        val headerMap = LinkedHashMap<String, String>()
        val solvedUa = KestrelCookieJar.getUserAgentForHost(url)
        if (!solvedUa.isNullOrBlank()) {
            headerMap["User-Agent"] = solvedUa
        }
        val cached = savedCookies[host].orEmpty().toMutableMap()
        runCatching {
            val raw = CookieManager.getInstance()?.getCookie(url)
            if (!raw.isNullOrBlank()) {
                cached.putAll(parseCookieMap(raw))
            }
        }
        if (cached.isNotEmpty()) {
            headerMap["Cookie"] = cached.entries.joinToString("; ") { "${it.key}=${it.value}" }
        }
        return headerMap.toHeaders()
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val urlKey = request.url.toString()
        val inFlight = activeUrls.get() ?: HashSet<String>().also { activeUrls.set(it) }
        if (!inFlight.add(urlKey)) {
            return chain.proceed(request)
        }
        return try {
            runBlocking {
                val host = request.url.host
                val cached = savedCookies[host]
                if (!cached.isNullOrEmpty()) {
                    val response = proceedWithCookies(chain, request, cached)
                    if (!isCloudflareChallenge(response)) {
                        return@runBlocking response
                    }
                    // Saved clearance expired — evict and re-solve once.
                    response.close()
                    savedCookies.remove(host)
                    bypassCloudflare(chain, request, forceWebView = true)?.let {
                        Log.d(TAG, "Refreshed cloudflare clearance for ${request.url}")
                        return@runBlocking it
                    }
                    return@runBlocking chain.proceed(request)
                }

                val response = chain.proceed(request)
                if (!isCloudflareChallenge(response)) {
                    return@runBlocking response
                }
                response.close()
                bypassCloudflare(chain, request, forceWebView = false)?.let {
                    Log.d(TAG, "Succeeded bypassing cloudflare: ${request.url}")
                    return@runBlocking it
                }
                Log.d(TAG, "Failed cloudflare at: ${request.url}")
                chain.proceed(request)
            }
        } finally {
            inFlight.remove(urlKey)
        }
    }

    private fun isCloudflareChallenge(response: Response): Boolean {
        if (response.code !in ERROR_CODES) return false
        val server = response.header("Server")?.lowercase().orEmpty()
        val cfMitigated = response.header("cf-mitigated")?.lowercase().orEmpty()
        if ("challenge" in cfMitigated) return true
        val peek = runCatching { response.peekBody(12_288L).string() }.getOrDefault("")
        if (server in CLOUDFLARE_SERVERS) {
            return peek.isBlank() || KestrelCookieJar.isCloudflareOrWafHtml(peek)
        }
        return KestrelCookieJar.isCloudflareOrWafHtml(peek)
    }

    private fun getWebViewCookie(url: String): String? = runCatching {
        CookieManager.getInstance()?.getCookie(url)
    }.getOrNull()

    private fun trySolveWithSavedCookies(request: Request): Boolean {
        val url = request.url.toString()
        val cookie = getWebViewCookie(url) ?: return false
        val solved = cookie.contains("cf_clearance")
        if (solved) {
            savedCookies[request.url.host] = parseCookieMap(cookie)
            KestrelCookieJar.syncFromWebView(url, KestrelCookieJar.getUserAgentForHost(url), cookie)
        }
        return solved
    }

    private fun proceedWithCookies(
        chain: Interceptor.Chain,
        request: Request,
        cookies: Map<String, String>
    ): Response {
        val reqUrl = request.url.toString()
        val mergedCookies = LinkedHashMap<String, String>()
        mergedCookies.putAll(cookies)
        request.header("Cookie")?.let { existing ->
            mergedCookies.putAll(parseCookieMap(existing))
        }
        val builder = request.newBuilder()
        KestrelCookieJar.getUserAgentForHost(reqUrl)?.let { ua ->
            builder.header("User-Agent", ua)
        }
        if (mergedCookies.isNotEmpty()) {
            builder.header("Cookie", mergedCookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
        }
        val rebuilt = builder.build()
        // Prefer app.baseClient to match upstream CloudStream and avoid dispatcher deadlocks
        // when multiple requests hit the same host simultaneously.
        val baseClient = resolveCloudStreamBaseClient()
        return if (baseClient != null && baseClient.interceptors.none { it === this }) {
            baseClient.newCall(rebuilt).execute()
        } else {
            chain.proceed(rebuilt)
        }
    }

    private suspend fun bypassCloudflare(
        chain: Interceptor.Chain,
        request: Request,
        forceWebView: Boolean
    ): Response? {
        val host = request.url.host
        val url = request.url.toString()
        val mutex = hostLocks.computeIfAbsent(host) { Mutex() }
        val cookies = mutex.withLock {
            if (!forceWebView) {
                savedCookies[host]?.takeIf { it.isNotEmpty() }?.let { return@withLock it }
                if (trySolveWithSavedCookies(request)) {
                    return@withLock savedCookies[host]
                }
            }
            Log.d(TAG, "Loading webview to solve cloudflare for $url")
            val rendered = runCatching {
                Http.renderPageForWaf(
                    url = url,
                    headers = emptyMap(),
                    timeoutMs = 20_000L
                )
            }.getOrNull()
            if (rendered != null) {
                val targetUrl = rendered.finalUrl.ifBlank { url }
                KestrelCookieJar.syncFromWebView(targetUrl, rendered.userAgent, rendered.cookies)
                if (targetUrl != url) {
                    KestrelCookieJar.syncFromWebView(url, rendered.userAgent, rendered.cookies)
                }
                val combinedCookie = rendered.cookies.ifBlank { getWebViewCookie(url).orEmpty() }
                val solvedChallenge = combinedCookie.contains("cf_clearance") ||
                    (rendered.html.isNotBlank() && !KestrelCookieJar.isCloudflareOrWafHtml(rendered.html))
                if (solvedChallenge && combinedCookie.isNotBlank()) {
                    val map = parseCookieMap(combinedCookie)
                    if (map.isNotEmpty()) {
                        savedCookies[host] = map
                    }
                }
            }
            savedCookies[host]
        } ?: return null
        return proceedWithCookies(chain, request, cookies)
    }
}
