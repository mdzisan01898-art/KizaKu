@file:Suppress("unused")

package eu.kanade.tachiyomi.network.interceptor

import android.annotation.SuppressLint
import android.content.Context
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.hikari.app.HikariApp
import com.kestrel.core.network.KestrelCookieJar
import com.lagradost.cloudstream3.CommonActivity
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.GZIPInputStream

class CloudflareInterceptor(
    private val context: Context,
    private val defaultUserAgentProvider: () -> String = { KestrelCookieJar.getEffectiveUserAgent() },
) : Interceptor {

    private data class SolveResult(
        val cookies: String,
        val userAgent: String,
        val renderedHtml: String,
        val finalUrl: String,
        val fetchedPayload: WebFetchResult? = null
    )

    private data class WebFetchResult(
        val status: Int,
        val contentType: String,
        val body: String
    )

    private val handler = Handler(Looper.getMainLooper())
    private val webViewSemaphore = Semaphore(1)
    private val webViewWaiters = AtomicInteger(0)
    private val failedHosts = ConcurrentHashMap<String, Long>()
    private val inFlightUrls = ThreadLocal.withInitial { HashSet<String>() }

    fun clearFailedHosts() {
        failedHosts.clear()
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        val urlString = request.url.toString()
        val host = request.url.host.lowercase()

        // Never run Cloudflare WebView interception on infrastructure/DoH/metadata hosts or recursive retries.
        if (host in SKIP_HOSTS) {
            return chain.proceed(request)
        }
        val active = inFlightUrls.get() ?: HashSet<String>().also { inFlightUrls.set(it) }
        if (!active.add(urlString)) {
            return chain.proceed(request)
        }
        try {

        // Reuse existing solved host User-Agent so cf_clearance always matches its Chromium UA.
        val solvedUa = KestrelCookieJar.getUserAgentForHost(urlString)
        val reqBuilder = request.newBuilder()
        var modified = false
        if (!solvedUa.isNullOrBlank()) {
            val currentUa = request.header("User-Agent")
            if (currentUa.isNullOrBlank() || currentUa != solvedUa) {
                reqBuilder.header("User-Agent", solvedUa)
                modified = true
            }
        }
        // Merge cookies from both Android WebView CookieManager and KestrelCookieJar.
        val storedCookie = readCombinedCookies(urlString)
        if (!storedCookie.isNullOrBlank()) {
            reqBuilder.header("Cookie", mergeCookies(request.header("Cookie"), storedCookie))
            modified = true
        }
        if (modified) {
            request = reqBuilder.build()
        }

        val response = chain.proceed(request)

        val challengeInfo = inspectChallenge(response, urlString)
        if (!challengeInfo.isChallenge) {
            return response
        }

        // Do not run WebView solver on the Main Thread (avoids deadlock).
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return response
        }

        // Fast-skip direct static image/media files, byte-range streaming requests, and internal
        // DisguisedHlsMediaInterceptor header probes unless Cloudflare explicitly issued a challenge header.
        val isMediaProbe = com.kestrel.core.network.KestrelGlobalInterceptors.isMediaHeaderProbe.get() == true
        if ((isMediaProbe || isStaticMediaUrl(urlString) || request.header("Range") != null) &&
            !challengeInfo.explicitCfMitigated
        ) {
            return response
        }

        val now = System.currentTimeMillis()
        val failedUntil = failedHosts[host]
        if (failedUntil != null && now < failedUntil) {
            response.close()
            throw IOException("Cloudflare protection recently blocked $host (HTTP ${response.code})")
        }

        val isGet = request.method.equals("GET", ignoreCase = true)
        val isAjaxLike = isAjaxOrJsonRequest(request, urlString)
        val originUrl = "${request.url.scheme}://${request.url.host}/"
        val solveTargetUrl = when {
            !challengeInfo.gatekeeperUrl.isNullOrBlank() -> challengeInfo.gatekeeperUrl
            isAjaxLike || !isGet -> originUrl
            else -> urlString
        }

        val statusBeforeClose = response.code
        val responseContentType = response.header("Content-Type").orEmpty()
        response.close()

        // Fast path: reuse freshly solved clearance cookies before consuming a queue slot.
        val preQueueCookies = readCombinedCookies(urlString)
        val preQueueUa = KestrelCookieJar.getUserAgentForHost(urlString)
        if (preQueueCookies.contains("cf_clearance") && !preQueueUa.isNullOrBlank() &&
            preQueueCookies != storedCookie
        ) {
            val quickRetry = request.newBuilder()
                .header("User-Agent", preQueueUa)
                .header("Cookie", mergeCookies(request.header("Cookie"), preQueueCookies))
                .build()
            val quickResp = runCatching { chain.proceed(quickRetry) }.getOrNull()
            if (quickResp != null &&
                !inspectChallenge(quickResp, urlString).isChallenge &&
                quickResp.code != 403 &&
                quickResp.code != 503
            ) {
                return quickResp
            }
            quickResp?.close()
        }

        if (webViewWaiters.incrementAndGet() > MAX_WEBVIEW_WAITERS) {
            webViewWaiters.decrementAndGet()
            throw IOException("Cloudflare challenge queue busy for $host")
        }
        var acquired = false
        try {
            val waitDeadlineNs = System.nanoTime() + TimeUnit.SECONDS.toNanos(WEBVIEW_WAIT_SECONDS)
            while (System.nanoTime() < waitDeadlineNs) {
                if (chain.call().isCanceled()) {
                    throw IOException("Canceled while waiting for Cloudflare solver")
                }
                if (webViewSemaphore.tryAcquire(1L, TimeUnit.SECONDS)) {
                    acquired = true
                    break
                }
            }
        } finally {
            webViewWaiters.decrementAndGet()
        }
        if (!acquired) {
            throw IOException("Cloudflare challenge queue busy for $host")
        }

        val solved = try {
            if (chain.call().isCanceled()) {
                throw IOException("Canceled before solving Cloudflare for $host")
            }
            // Re-check if another concurrent request solved Cloudflare for this host while we waited.
            val freshCookies = readCombinedCookies(urlString)
            val freshUa = KestrelCookieJar.getUserAgentForHost(urlString)
            if (freshCookies.contains("cf_clearance") && !freshUa.isNullOrBlank() &&
                freshCookies != storedCookie
            ) {
                val quickRetry = request.newBuilder()
                    .header("User-Agent", freshUa)
                    .header("Cookie", mergeCookies(request.header("Cookie"), freshCookies))
                    .build()
                val quickResp = runCatching { chain.proceed(quickRetry) }.getOrNull()
                if (quickResp != null &&
                    !inspectChallenge(quickResp, urlString).isChallenge &&
                    quickResp.code != 403 &&
                    quickResp.code != 503
                ) {
                    return quickResp
                }
                quickResp?.close()
            }
            solveWithWebView(
                targetUrl = solveTargetUrl,
                originalUrl = urlString,
                originUrl = originUrl,
                requestHeaders = extractSafeHeaders(request),
                fetchTargetAfterSolve = isGet && isAjaxLike,
                isCanceled = { chain.call().isCanceled() }
            )
        } finally {
            webViewSemaphore.release()
        }

        if (solved == null) {
            failedHosts[host] = System.currentTimeMillis() + FAILED_HOST_COOLDOWN_MS
            throw IOException("Cloudflare protection blocked $host (HTTP $statusBeforeClose)")
        }
        failedHosts.remove(host)

        // Persist solved cookies and genuine Chromium User-Agent across the whole app.
        KestrelCookieJar.syncFromWebView(urlString, solved.userAgent, solved.cookies)
        if (solved.finalUrl.isNotBlank() && solved.finalUrl != urlString) {
            KestrelCookieJar.syncFromWebView(solved.finalUrl, solved.userAgent, solved.cookies)
        }
        if (originUrl != urlString) {
            KestrelCookieJar.syncFromWebView(originUrl, solved.userAgent, solved.cookies)
        }

        val retryRequest = request.newBuilder()
            .header("User-Agent", solved.userAgent.ifBlank { defaultUserAgentProvider() })
            .header("Cookie", mergeCookies(request.header("Cookie"), solved.cookies))
            .build()

        val retryResponse = runCatching { chain.proceed(retryRequest) }.getOrNull()
        if (retryResponse != null) {
            val retryCheck = inspectChallenge(retryResponse, urlString)
            if (retryResponse.isSuccessful && !retryCheck.isChallenge) {
                return retryResponse
            }
            // If OkHttp retry still gets blocked (e.g. JA3/JA4 TLS fingerprint block on MangaFire),
            // serve the genuine Chromium WebView response directly so the extension succeeds cleanly.
            val canSynthesize = isGet && (
                (solved.fetchedPayload != null &&
                    solved.fetchedPayload.status in 200..299 &&
                    solved.fetchedPayload.body.isNotBlank()) ||
                    (!isAjaxLike &&
                        solved.renderedHtml.isNotBlank() &&
                        !KestrelCookieJar.isCloudflareOrWafHtml(solved.renderedHtml))
                )
            if (!canSynthesize) {
                if (retryCheck.isChallenge || retryResponse.code in listOf(403, 503)) {
                    val retryCode = retryResponse.code
                    retryResponse.close()
                    throw IOException("Cloudflare protection persisted for $host (HTTP $retryCode)")
                }
                return retryResponse
            }
            retryResponse.close()
        }

        // Synthesize genuine HTTP 200 Response from the solved WebView result
        if (solved.fetchedPayload != null &&
            solved.fetchedPayload.status in 200..299 &&
            solved.fetchedPayload.body.isNotBlank()
        ) {
            val mediaType = solved.fetchedPayload.contentType
                .ifBlank { responseContentType }
                .ifBlank { "application/json; charset=utf-8" }
                .toMediaTypeOrNull()
            return Response.Builder()
                .request(retryRequest)
                .protocol(Protocol.HTTP_1_1)
                .code(solved.fetchedPayload.status)
                .message("OK")
                .header("Content-Type", mediaType?.toString() ?: "text/plain; charset=utf-8")
                .body(solved.fetchedPayload.body.toResponseBody(mediaType))
                .build()
        }

        if (isGet && !isAjaxLike && solved.renderedHtml.isNotBlank() &&
            !KestrelCookieJar.isCloudflareOrWafHtml(solved.renderedHtml)
        ) {
            val htmlMediaType = "text/html; charset=utf-8".toMediaTypeOrNull()
            return Response.Builder()
                .request(retryRequest)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("Content-Type", "text/html; charset=utf-8")
                .body(solved.renderedHtml.toResponseBody(htmlMediaType))
                .build()
        }

        throw IOException("Cloudflare protection blocked $host")
        } finally {
            active.remove(urlString)
        }
    }

    private data class ChallengeInfo(
        val isChallenge: Boolean,
        val explicitCfMitigated: Boolean = false,
        val gatekeeperUrl: String? = null
    )

    private fun inspectChallenge(response: Response, requestUrl: String): ChallengeInfo {
        val code = response.code
        val cfMitigated = response.header("cf-mitigated").equals("challenge", ignoreCase = true)
        if (cfMitigated) {
            return ChallengeInfo(isChallenge = true, explicitCfMitigated = true)
        }

        val contentType = response.header("Content-Type").orEmpty().lowercase()
        val server = response.header("Server").orEmpty().lowercase()
        val hasCfHeader = server.contains("cloudflare") || !response.header("cf-ray").isNullOrBlank()
        // Never run WebView challenge solving for binary media/stream responses unless explicitly mitigated.
        if (contentType.startsWith("video/") ||
            contentType.startsWith("audio/") ||
            contentType.contains("mpegurl") ||
            contentType.contains("dash+xml")
        ) {
            return ChallengeInfo(false)
        }
        val isTextLike = contentType.isBlank() ||
            "text/html" in contentType ||
            "application/json" in contentType ||
            "text/plain" in contentType ||
            "xhtml" in contentType

        // Check HTTP 200 JS/WAF interstitials strictly for HTML responses
        if (code in 200..299) {
            if (!("text/html" in contentType || "xhtml" in contentType)) {
                return ChallengeInfo(false)
            }
            val htmlSnippet = peekDecodedText(response, 16_384L)
            if (htmlSnippet.isNotBlank() && KestrelCookieJar.isCloudflareOrWafHtml(htmlSnippet)) {
                return ChallengeInfo(isChallenge = true)
            }
            return ChallengeInfo(false)
        }

        if (code != 403 && code != 503 && code != 429) {
            return ChallengeInfo(false)
        }

        val encoding = response.header("Content-Encoding").orEmpty().lowercase()
        val snippet = peekDecodedText(response, 32_768L)

        // Fast-skip signed API JSON token/key/captcha errors (e.g. MangaFire /api/v2/ returning
        // {"code":"missing_token"|"key_retired"|"invalid_token"} or {"error":"captcha_required"}).
        // WebView Cloudflare polling cannot solve these and only wastes 20+ seconds before returning 403.
        if ("application/json" in contentType && snippet.isNotBlank()) {
            val lowerJson = snippet.lowercase()
            if ("\"missing_token\"" in lowerJson ||
                "\"key_retired\"" in lowerJson ||
                "\"invalid_token\"" in lowerJson ||
                "\"captcha_required\"" in lowerJson
            ) {
                return ChallengeInfo(isChallenge = false)
            }
        }

        // Gatekeeper JSON challenge (e.g. {"challenge_url":"/__gatekeeper_challenge/start?...","error":"challenge_required"})
        if ("challenge_url" in snippet && "challenge_required" in snippet) {
            val resolved = extractGatekeeperUrl(snippet, requestUrl)
            return ChallengeInfo(isChallenge = true, gatekeeperUrl = resolved)
        }

        if (snippet.isNotBlank() &&
            (KestrelCookieJar.isCloudflareOrWafHtml(snippet) ||
                CHALLENGE_MARKERS.any { marker -> snippet.contains(marker, ignoreCase = true) })
        ) {
            return ChallengeInfo(isChallenge = true)
        }

        // If Cloudflare returned 403/503 with compressed (br/zstd) or empty body on a text/HTML endpoint,
        // treat it as a challenge rather than silently dropping through to HTTP error 403.
        if (hasCfHeader && isTextLike && (code == 403 || code == 503)) {
            if (snippet.isBlank() || "br" in encoding || "zstd" in encoding) {
                return ChallengeInfo(isChallenge = true)
            }
            // Many CF Bot Fight / Managed Challenge 403 pages return plain short HTML under CF proxy.
            if ("text/html" in contentType && snippet.length < 24_576) {
                return ChallengeInfo(isChallenge = true)
            }
        }

        // Non-Cloudflare WAF 403/503 HTML challenge pages (e.g. DDoS-Guard, CMI2, nginx anti-bot)
        if ((code == 403 || code == 503) && "text/html" in contentType && snippet.isNotBlank()) {
            val lower = snippet.lowercase()
            if ("just a moment" in lower || "checking your browser" in lower ||
                "verify you are human" in lower || "captcha" in lower ||
                "turnstile" in lower || "ddos-guard" in lower ||
                "请求被禁止访问" in snippet || "安全验证" in snippet || "人机验证" in snippet
            ) {
                return ChallengeInfo(isChallenge = true)
            }
        }

        return ChallengeInfo(false)
    }

    private fun peekDecodedText(response: Response, maxBytes: Long): String {
        return runCatching {
            val raw = response.peekBody(maxBytes).bytes()
            if (raw.isEmpty()) return ""
            val enc = response.header("Content-Encoding").orEmpty().lowercase()
            val decoded = if ("gzip" in enc || (raw.size >= 2 && raw[0] == 0x1f.toByte() && raw[1] == 0x8b.toByte())) {
                runCatching {
                    GZIPInputStream(ByteArrayInputStream(raw)).use { it.readBytes() }
                }.getOrDefault(raw)
            } else {
                raw
            }
            String(decoded, Charsets.UTF_8)
        }.getOrDefault("")
    }

    private fun extractGatekeeperUrl(jsonSnippet: String, baseUrl: String): String? = runCatching {
        val obj = JSONObject(jsonSnippet)
        val raw = obj.optString("challenge_url").trim()
        if (raw.isBlank()) return@runCatching null
        if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
            raw
        } else {
            URI(baseUrl).resolve(raw).toString()
        }
    }.getOrNull()

    private fun resolveWebViewContext(): Context {
        val activity = CommonActivity.activity ?: HikariApp.mainActivity
        if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
            return activity
        }
        return context.applicationContext
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun solveWithWebView(
        targetUrl: String,
        originalUrl: String,
        originUrl: String,
        requestHeaders: Map<String, String>,
        fetchTargetAfterSolve: Boolean,
        isCanceled: () -> Boolean
    ): SolveResult? {
        val latch = CountDownLatch(1)
        val finished = AtomicBoolean(false)
        val resultRef = AtomicReference<SolveResult?>(null)
        var webView: WebView? = null
        var pollRunnable: Runnable? = null

        fun complete(res: SolveResult?) {
            if (finished.compareAndSet(false, true)) {
                resultRef.set(res)
                latch.countDown()
            }
        }

        fun collectCookies(cm: CookieManager, loadedUrl: String?): String {
            runCatching { cm.flush() }
            val parts = listOfNotNull(
                loadedUrl?.takeIf { it.isNotBlank() }?.let { cm.getCookie(it) },
                cm.getCookie(targetUrl),
                cm.getCookie(originalUrl),
                cm.getCookie(originUrl)
            ).filter { it.isNotBlank() }
            return parts.fold("") { acc, next -> mergeCookies(acc.ifBlank { null }, next) }
        }

        fun runOriginFetchThenFinish(
            wv: WebView,
            cm: CookieManager,
            ua: String,
            html: String,
            loadedUrl: String
        ) {
            val cookies = collectCookies(cm, loadedUrl)
            if (!fetchTargetAfterSolve) {
                complete(SolveResult(cookies = cookies, userAgent = ua, renderedHtml = html, finalUrl = loadedUrl))
                return
            }
            val headersJson = JSONObject().apply {
                requestHeaders.forEach { (k, v) ->
                    val lk = k.lowercase()
                    if (lk != "user-agent" && lk != "cookie" && lk != "host" && lk != "content-length") {
                        put(k, v)
                    }
                }
            }.toString()
            val js = """
                (function() {
                  window.__kestrelFetchDone = false;
                  window.__kestrelFetchOut = null;
                  fetch(${JSONObject.quote(originalUrl)}, {
                    method: 'GET',
                    credentials: 'include',
                    headers: $headersJson
                  }).then(function(r) {
                    var ct = r.headers.get('content-type') || '';
                    return r.text().then(function(body) {
                      window.__kestrelFetchOut = JSON.stringify({ status: r.status, contentType: ct, body: body });
                      window.__kestrelFetchDone = true;
                    });
                  }).catch(function(e) {
                    window.__kestrelFetchOut = JSON.stringify({ status: 0, contentType: '', body: '' });
                    window.__kestrelFetchDone = true;
                  });
                })();
            """.trimIndent()
            runCatching { wv.evaluateJavascript(js, null) }.onFailure {
                complete(SolveResult(cookies = cookies, userAgent = ua, renderedHtml = html, finalUrl = loadedUrl))
                return
            }
            fun pollFetch(attemptsLeft: Int) {
                if (finished.get()) return
                runCatching {
                    wv.evaluateJavascript("(function(){return window.__kestrelFetchDone ? window.__kestrelFetchOut : '';})();") { raw ->
                        if (finished.get()) return@evaluateJavascript
                        val decoded = decodeJsString(raw).orEmpty()
                        if (decoded.isNotBlank()) {
                            val fetched = runCatching {
                                val obj = JSONObject(decoded)
                                WebFetchResult(
                                    status = obj.optInt("status", 0),
                                    contentType = obj.optString("contentType", ""),
                                    body = obj.optString("body", "")
                                )
                            }.getOrNull()
                            complete(
                                SolveResult(
                                    cookies = collectCookies(cm, loadedUrl),
                                    userAgent = ua,
                                    renderedHtml = html,
                                    finalUrl = loadedUrl,
                                    fetchedPayload = fetched
                                )
                            )
                        } else if (attemptsLeft > 0) {
                            handler.postDelayed({ pollFetch(attemptsLeft - 1) }, 300L)
                        } else {
                            complete(SolveResult(cookies = collectCookies(cm, loadedUrl), userAgent = ua, renderedHtml = html, finalUrl = loadedUrl))
                        }
                    }
                }.onFailure {
                    complete(SolveResult(cookies = cookies, userAgent = ua, renderedHtml = html, finalUrl = loadedUrl))
                }
            }
            handler.postDelayed({ pollFetch(20) }, 300L)
        }

        handler.post {
            runCatching {
                val cm = CookieManager.getInstance()
                cm.setAcceptCookie(true)
                val wv = WebView(resolveWebViewContext())
                webView = wv
                cm.setAcceptThirdPartyCookies(wv, true)
                wv.settings.apply {
                    javaScriptEnabled = true
                    javaScriptCanOpenWindowsAutomatically = false
                    domStorageEnabled = true
                    databaseEnabled = true
                    loadsImagesAutomatically = true
                    blockNetworkImage = false
                    useWideViewPort = true
                    loadWithOverviewMode = true
                    cacheMode = WebSettings.LOAD_DEFAULT
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    // Keep Chromium's genuine native User-Agent so Sec-CH-UA matches perfectly.
                }
                val realUa = runCatching { wv.settings.userAgentString }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: runCatching { WebSettings.getDefaultUserAgent(context.applicationContext) }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: defaultUserAgentProvider()
                KestrelCookieJar.defaultWebViewUserAgent = realUa

                var pageFinishedOnce = false
                fun checkPageCleared(view: WebView) {
                    if (finished.get()) return
                    val currentUrl = runCatching { view.url }.getOrNull()?.takeIf { it.isNotBlank() } ?: targetUrl
                    val cookies = collectCookies(cm, currentUrl)
                    val hasClearance = cookies.contains("cf_clearance")
                    runCatching {
                        view.evaluateJavascript(
                            "(function(){return document.documentElement ? document.documentElement.outerHTML : '';})();"
                        ) { raw ->
                            if (finished.get()) return@evaluateJavascript
                            val html = decodeJsString(raw).orEmpty()
                            val isWaf = html.isBlank() || KestrelCookieJar.isCloudflareOrWafHtml(html)
                            // Complete when clearance cookie is present AND page isn't still an interstitial,
                            // OR when page finished loading real non-WAF content (supports non-CF WAFs too).
                            if (!isWaf && (hasClearance || (pageFinishedOnce && html.length > 200))) {
                                runOriginFetchThenFinish(view, cm, realUa, html, currentUrl)
                            }
                        }
                    }
                }

                wv.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                        pageFinishedOnce = true
                        if (view != null && !finished.get()) {
                            handler.postDelayed({ checkPageCleared(view) }, 350L)
                        }
                    }

                    override fun onReceivedSslError(
                        view: WebView?,
                        sslHandler: SslErrorHandler?,
                        error: SslError?
                    ) {
                        sslHandler?.cancel()
                        complete(null)
                    }
                }

                val poller = object : Runnable {
                    override fun run() {
                        if (finished.get()) return
                        val view = webView ?: return
                        checkPageCleared(view)
                        if (!finished.get()) {
                            handler.postDelayed(this, COOKIE_POLL_MS)
                        }
                    }
                }
                pollRunnable = poller
                handler.postDelayed(poller, COOKIE_POLL_MS)

                val loadHeaders = buildMap {
                    requestHeaders.forEach { (k, v) ->
                        val lk = k.lowercase()
                        if (lk == "referer" || lk == "accept-language") {
                            put(k, v)
                        }
                    }
                    if (keys.none { it.equals("Referer", ignoreCase = true) }) {
                        put("Referer", originUrl)
                    }
                }
                wv.loadUrl(targetUrl, loadHeaders)
            }.onFailure {
                complete(null)
            }
        }

        val challengeDeadlineNs = System.nanoTime() + TimeUnit.SECONDS.toNanos(CHALLENGE_TIMEOUT_SECONDS)
        while (!finished.get() && System.nanoTime() < challengeDeadlineNs) {
            if (isCanceled()) {
                complete(null)
                break
            }
            latch.await(1L, TimeUnit.SECONDS)
        }

        handler.post {
            runCatching {
                pollRunnable?.let { handler.removeCallbacks(it) }
                val cm = CookieManager.getInstance()
                val existing = resultRef.get()
                if (existing == null) {
                    val lastCookies = collectCookies(cm, webView?.url ?: targetUrl)
                    if (lastCookies.contains("cf_clearance")) {
                        val realUa = runCatching { webView?.settings?.userAgentString }
                            .getOrNull()
                            ?.takeIf { it.isNotBlank() }
                            ?: defaultUserAgentProvider()
                        resultRef.set(
                            SolveResult(
                                cookies = lastCookies,
                                userAgent = realUa,
                                renderedHtml = "",
                                finalUrl = webView?.url ?: targetUrl
                            )
                        )
                    }
                } else {
                    cm.flush()
                }
                webView?.stopLoading()
                webView?.destroy()
            }
        }
        return resultRef.get()
    }

    private fun readCombinedCookies(url: String): String {
        val cmCookie = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull().orEmpty()
        val jarCookies = runCatching {
            val uri = URI(url)
            val httpUrl = HttpUrl.Builder()
                .scheme(uri.scheme ?: "https")
                .host(uri.host ?: return@runCatching "")
                .build()
            KestrelCookieJar.loadForRequest(httpUrl).joinToString("; ") { "${it.name}=${it.value}" }
        }.getOrDefault("")
        return mergeCookies(jarCookies.ifBlank { null }, cmCookie)
    }

    private fun extractSafeHeaders(request: Request): Map<String, String> = buildMap {
        for (i in 0 until request.headers.size) {
            put(request.headers.name(i), request.headers.value(i))
        }
    }

    private fun isAjaxOrJsonRequest(request: Request, url: String): Boolean {
        val lower = url.lowercase()
        val xrw = request.header("X-Requested-With").orEmpty()
        val accept = request.header("Accept").orEmpty().lowercase()
        return xrw.equals("XMLHttpRequest", ignoreCase = true) ||
            "/ajax/" in lower ||
            "/api/" in lower ||
            lower.endsWith(".json") ||
            ".json?" in lower ||
            accept.startsWith("application/json")
    }

    private fun isStaticMediaUrl(url: String): Boolean {
        val lower = url.lowercase().substringBefore('?').substringBefore('#')
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
            lower.endsWith(".png") || lower.endsWith(".webp") ||
            lower.endsWith(".avif") || lower.endsWith(".gif") ||
            lower.endsWith(".svg") || lower.endsWith(".ico") ||
            lower.endsWith(".mp4") || lower.endsWith(".mkv") ||
            lower.endsWith(".webm") || lower.endsWith(".m3u8") ||
            lower.endsWith(".mpd") || lower.endsWith(".m4s") ||
            lower.endsWith(".aac") || lower.endsWith(".ts") ||
            lower.endsWith(".woff2") || lower.endsWith(".woff") ||
            lower.endsWith(".ttf") || lower.endsWith(".otf") ||
            lower.endsWith(".css") || lower.endsWith(".js") ||
            lower.endsWith(".mjs") || lower.endsWith(".map")
    }

    private fun decodeJsString(raw: String?): String? {
        if (raw.isNullOrBlank() || raw == "null") return null
        return runCatching {
            JSONTokener(raw).nextValue() as? String
        }.getOrNull() ?: raw.trim('"')
    }

    private fun mergeCookies(existing: String?, solved: String): String {
        val map = linkedMapOf<String, String>()
        listOfNotNull(existing, solved).forEach { header ->
            header.split(';').forEach { pair ->
                val trimmed = pair.trim()
                val eq = trimmed.indexOf('=')
                if (eq > 0) {
                    map[trimmed.substring(0, eq).trim()] = trimmed.substring(eq + 1).trim()
                }
            }
        }
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    companion object {
        private val SKIP_HOSTS = setOf(
            "dns.google",
            "1.1.1.1",
            "cloudflare-dns.com",
            "dns.quad9.net",
            "dns.adguard-dns.com",
            "dns.nextdns.io",
            "api.themoviedb.org",
            "image.tmdb.org",
            "graphql.anilist.co",
            "s4.anilist.co",
            "api.jikan.moe",
            "api.aniskip.com",
            "api.introdb.app"
        )
        private const val WEBVIEW_WAIT_SECONDS = 20L
        private const val MAX_WEBVIEW_WAITERS = 12
        private const val CHALLENGE_TIMEOUT_SECONDS = 18L
        private const val COOKIE_POLL_MS = 450L
        private const val FAILED_HOST_COOLDOWN_MS = 30_000L
        private val CHALLENGE_MARKERS = listOf(
            "cf-browser-verification",
            "cf_chl_opt",
            "__cf_chl_tk",
            "cf-turnstile",
            "challenge-platform",
            "Just a moment",
            "Checking your browser",
            "Enable JavaScript and cookies",
            "Attention Required! | Cloudflare",
            "__gatekeeper_challenge",
            "challenge_required",
            "ddos-guard",
            "请求被禁止访问",
            "安全验证",
            "人机验证"
        )
    }
}
