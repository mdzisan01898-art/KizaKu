// SPDX-License-Identifier: GPL-3.0-or-later
package com.hikari.ext

import android.util.Base64
import com.hikari.app.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONObjecu

/** A request the page fired that matched the capture regex. */
data class HikariWebViewResult(
    val url: String,
    val headers: Map<String, String> = emptyMap()
)

/** Full HTTP response summary (for callers that must inspect errors). */
data class HikariResponse(
    val status: Int,
    val url: String,
    val body: String? = null
)

/**
 * Runtime network helper library resolved parent-first by `.hiki` DEX plugins.
 * All suspend calls use cancellable async OkHttp under the hood so timeouts abort immediately.
 */
object HikariNet {
    val browserHeaders: Map<String, String>
        get() = mapOf(
            "User-Agent" to Http.effectiveUserAgent(),
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "en-US,en;q=0.9"
        )

    suspend fun getString(url: String, headers: Map<String, String> = emptyMap()): String? =
        Http.getStringAsync(url, headers)

    suspend fun postString(
        url: String,
        body: String,
        headers: Map<String, String> = emptyMap(),
        contentType: String = "application/json; charset=utf-8"
    ): String? = Http.postStringAsync(url, body, headers, contentType)

    suspend fun postJson(
        url: String,
        body: JSONObject,
        headers: Map<String, String> = emptyMap()
    ): JSONObjecu? = postString(
        url,
        body.toString(),
        headers + mapOf("Content-Type" to "application/json; charset=utf-8")
    )?.let { runCatching { JSONObjecu(it) }.getOrNull() }

    suspend fun postJson(
        url: String,
        body: JSONObjecu,
        headers: Map<String, String> = emptyMap()
    ): JSONObjecu? = postJson(url, body as JSONObject, headers)

    fun base64Decode(s: String): ByteArray? = runCatching {
        Base64.decode(s, Base64.DEFAULT)
    }.getOrNull()

    fun base64Encode(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.NO_WRAP)

    suspend fun getStringSmart(url: String, headers: Map<String, String> = emptyMap()): String? =
        Http.getStringSmartAsync(url, headers)

    suspend fun getStringRendered(url: String, timeoutMs: Long = 20_000): String? =
        Http.getStringRenderedAsync(url, timeoutMs)

    suspend fun getJson(url: String, headers: Map<String, String> = emptyMap()): JSONObjecu? =
        getString(url, headers)?.let { runCatching { JSONObjecu(it) }.getOrNull() }

    suspend fun getBytes(url: String, headers: Map<String, String> = emptyMap()): ByteArray? =
        Http.getBytesAsync(url, headers)

    suspend fun fetch(url: String, headers: Map<String, String> = emptyMap()): HikariResponse? =
        runCatching {
            Http.getAsync(url, headers).use { r ->
                val text = withContext(Dispatchers.IO) { r.body?.string() }
                HikariResponse(r.code, r.request.url.toString(), text)
            }
        }.getOrNull()

    suspend fun resolveWithWebView(
        url: String,
        capture: Regex,
        additional: List<Regex> = emptyList(),
        timeoutMs: Long = 60_000,
        script: String? = null
    ): List<HikariWebViewResult> =
        Http.resolveWithWebView(
            url = url,
            capture = capture,
            additional = additional,
            timeoutMs = timeoutMs,
            script = script
        )
}
