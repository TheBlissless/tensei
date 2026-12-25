package com.blissless.tensei.network

import coil.annotation.ExperimentalCoilApi
import coil.disk.DiskCache
import coil.intercept.Interceptor
import coil.request.CachePolicy
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.ImageResult
import coil.request.SuccessResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Coil does not retry failed image requests. When the explore carousels start loading,
 * dozens of cover downloads hit the CDN at once; one transient timeout, connection reset,
 * or rate-limit reply leaves that cover blank (broken-image icon) until the user pulls to
 * refresh and the request happens to succeed the second time.
 *
 * This retries transient failures with caches disabled so a short-lived bad response
 * (e.g. an HTTP 200 error page or truncated body cached because respectCacheHeaders=false)
 * cannot keep serving the same broken image. The bad disk entry is evicted as well.
 */
class ImageRetryInterceptor(
    private val diskCache: DiskCache?,
    private val maxRetries: Int = 2,
) : Interceptor {

    @OptIn(ExperimentalCoilApi::class)
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        var lastResult: ImageResult? = null
        repeat(maxRetries + 1) { attempt ->
            val attemptRequest = if (attempt == 0) {
                request
            } else {
                ImageRequest.Builder(request)
                    .memoryCachePolicy(CachePolicy.DISABLED)
                    .diskCachePolicy(CachePolicy.DISABLED)
                    .build()
            }
            val result = try {
                chain.proceed(attemptRequest)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ErrorResult(null, attemptRequest, e)
            }
            lastResult = result
            if (result is SuccessResult) return result

            // Evict a possibly poisoned disk entry so the next composition doesn't hit it.
            val cacheKey = attemptRequest.diskCacheKey ?: (attemptRequest.data as? String)
            if (cacheKey != null) diskCache?.remove(cacheKey)

            if (attempt < maxRetries) delay(200L * (attempt + 1))
        }
        return lastResult!!
    }
}
