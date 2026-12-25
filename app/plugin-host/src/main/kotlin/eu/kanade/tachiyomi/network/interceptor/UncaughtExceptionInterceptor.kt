@file:Suppress("unused")

package eu.kanade.tachiyomi.network.interceptor

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * Catches non-IO exceptions and [LinkageError]s thrown further down the OkHttp chain (for example
 * by plugin interceptors or compression decoders) and wraps them in [IOException] so OkHttp
 * delivers clean network failures instead of crashing the app process from its dispatcher thread.
 * Must be present first in default client.
 */
class UncaughtExceptionInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        return try {
            chain.proceed(chain.request())
        } catch (e: IOException) {
            throw e
        } catch (e: LinkageError) {
            throw IOException(e)
        } catch (e: Exception) {
            throw IOException(e)
        }
    }
}
