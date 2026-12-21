package com.blissless.tensei.network

import android.util.Log
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.Channel.Factory.UNLIMITED
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.HttpsURLConnection
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

/**
 * Result wrapper for GraphQL requests with metadata
 */
data class GraphQLResult<T>(
    val data: T?,
    val error: GraphQLError?,
    val fromCache: Boolean,
    val retryCount: Int
)

data class GraphQLError(
    val message: String,
    val code: Int? = null,
    val isRateLimit: Boolean = false,
    val retryAfter: Long? = null
)

/**
 * Configuration for the GraphQL client
 */
data class GraphQLConfig(
    val maxConcurrentRequests: Int = 5,
    val minRequestIntervalMs: Long = 150L,
    val defaultTimeout: Int = 30000,
    /**
     * Hard wall-clock budget PER REQUEST, rate-limit wait and retries included. Once it
     * expires the request resolves with a timeout error instead of leaving the calling
     * screen spinning forever. Generous enough to cover a 429 back-off plus one retry.
     */
    val requestDeadlineMs: Long = 60_000L,
    val maxRetries: Int = 3,
    val baseRetryDelayMs: Long = 1000L,
    val maxRetryDelayMs: Long = 30000L,
    val cacheDurationMs: Long = 5 * 60 * 1000L, // 5 minutes for public data
    val userDataCacheDurationMs: Long = 60 * 60 * 1000L, // 1 hour for user/authenticated data
    val maxCacheSize: Int = 200,
    /**
     * How long an expired response is kept in memory. Within this age it is returned when
     * a refresh fails because AniList cannot be reached; older ones are dropped.
     */
    val maxStaleAgeMs: Long = 24 * 60 * 60 * 1000L
)

/**
 * High-performance GraphQL client with:
 * - Request queue with limited concurrency
 * - PROACTIVE rate limiting driven by AniList's X-RateLimit-* response headers,
 *   backed by a local sliding-window limiter for when headers are unavailable
 * - Automatic rate limit handling (HTTP 429) with jittered release (no thundering herd)
 * - Fallback-token rotation: when the primary token gets rate limited (or dies),
 *   authenticated requests transparently switch to a secondary token
 * - Request deduplication
 * - In-memory caching with targeted user-data invalidation; an expired entry is returned
 *   when a refresh fails because AniList cannot be reached
 * - Exponential backoff retries for transient failures
 * - Cancelling the caller closes the connection and stops the retries
 *
 * AniList is currently degraded to 30 requests/minute (docs.anilist.co/guide/rate-limiting).
 * The limiter therefore paces outgoing requests to stay safely under that budget instead of
 * firing bursts, drawing 429s, and blocking every screen behind a back-off window.
 */
class GraphQLClient(
    private val endpoint: String = Endpoints.AniList.GRAPHQL,
    private val config: GraphQLConfig = GraphQLConfig()
) {
    companion object {
        private const val TAG = "GraphQLClient"

        /** AniList's current degraded rate limit (requests per minute). */
        internal const val DEFAULT_RATE_LIMIT = 30

        /** Local sliding-window budget: stay this far under the server limit. */
        private const val WINDOW_SAFETY = 5

        /** Sliding window length (must match AniList's 1-minute window). */
        private const val WINDOW_MS = 60_000L

        /**
         * When the server-reported remaining budget drops to/below this, stop sending and
         * wait for the window reset instead of burning the last requests into a 429.
         */
        private const val HEADER_RESERVE = 3

        /**
         * Same reserve for "priority" requests (the ones the user is waiting in front of,
         * like an anime detail page). They may dip into the safety margin that background
         * bulk queries (explore rows, schedule) leave unused, so a burst of those never
         * pushes a foreground screen onto the MAL fallback while AniList is healthy.
         */
        private const val PRIORITY_RESERVE = 2

        /** Fallback 429 block when the response carries neither Reset nor Retry-After. */
        private const val DEFAULT_429_BLOCK_MS = 60_000L

        /**
         * Process-wide shared rate-limit state. Multiple GraphQLClient instances (anime + manga)
         * share this so that when one gets a 429, the other also backs off. AniList rate-limits
         * per-IP, not per-client-id, so this is the correct behavior.
         */
        @Volatile
        private var sharedRateLimitState: AniListRateLimitState? = null

        internal fun getSharedRateLimitState(): AniListRateLimitState {
            return sharedRateLimitState ?: synchronized(this) {
                sharedRateLimitState ?: AniListRateLimitState().also { sharedRateLimitState = it }
            }
        }
    };

    // Request queue channel (unlimited buffer)
    private val requestChannel = Channel<QueuedRequest<*>>(UNLIMITED)

    // Concurrency limiter
    private val concurrencySemaphore = Semaphore(config.maxConcurrentRequests)

    // Rate limit state — shared across all GraphQLClient instances via the companion object
    // so that when anime gets a 429, manga also backs off (AniList rate-limits per-IP).
    private val rateLimitState: AniListRateLimitState get() = getSharedRateLimitState()

    // Response cache
    private val responseCache = ConcurrentHashMap<String, CacheEntry>()

    // Pending requests for deduplication
    private val pendingRequests = ConcurrentHashMap<String, DeferredHandle>()

    // Client ID rotation
    private val clientIdCounter = AtomicInteger(0)

    // Queue processing job
    private var queueProcessorJob: Job? = null

    // Scope for queue processing
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    init {
        startQueueProcessor()
    }

    fun getConfig() = config

    /**
     * True while the client believes AniList will answer 429 right now (recent 429 with an
     * unexpired block, or a server-reported exhausted budget). Cheap: sends nothing. Used
     * by reachability probes so they don't burn a semaphore slot waiting out a block.
     */
    fun isCurrentlyLimited(): Boolean {
        val now = System.currentTimeMillis()
        return synchronized(rateLimitState) {
            rateLimitState.hardLimitedUntilMs > now ||
                (rateLimitState.serverRemaining != null &&
                    rateLimitState.serverRemaining!! <= 0 &&
                    rateLimitState.serverResetAtMs > now)
        }
    }

    /**
     * Start the request queue processor.
     *
     * Each queued request is launched into its own coroutine; the concurrency semaphore
     * bounds how many actually run at once. The previous implementation consumed the
     * channel SERIALLY (one `for` loop calling `processRequest` in place), so every
     * AniList call in the app waited for all earlier ones — a single slow or rate-limited
     * request stalled every screen behind it ("loads forever" bug).
     */
    private fun startQueueProcessor() {
        queueProcessorJob = scope.launch {
            for (request in requestChannel) {
                scope.launch { processRequest(request) }
            }
        }
    }

    /**
     * Process a single request from the queue with a hard deadline, so that no request can
     * spin a screen forever. The concurrency permit is held only while the HTTP request is
     * open (see [executeHttpRequest]); waiting for a send slot and the retry pauses do not
     * occupy a permit.
     */
    private suspend fun <T> processRequest(request: QueuedRequest<T>) {
        var timedOut = false
        val result: GraphQLResult<T> = try {
            withTimeoutOrNull(config.requestDeadlineMs) {
                // The rate-limit wait and retry back-offs live INSIDE the deadline so the
                // total wait is bounded no matter what AniList does.
                executeRequestWithRetry(request)
            } ?: run {
                timedOut = true
                GraphQLResult(
                    data = null,
                    error = GraphQLError("Request timed out after ${config.requestDeadlineMs / 1000}s"),
                    fromCache = false,
                    retryCount = config.maxRetries
                )
            }
        } catch (e: Exception) {
            request.onRawResponse(null, false)
            GraphQLResult(
                data = null,
                error = GraphQLError(e.message ?: "Unknown error"),
                fromCache = false,
                retryCount = 0
            )
        }
        if (timedOut) request.onRawResponse(null, isCurrentlyLimited())
        request.continuation.resumeSafe(
            withStaleFallback(request.cacheKey, request.allowStale, request.parse, result)
        )
    }

    /**
     * The expired cached response of a request, used when AniList could not be reached
     * (network error, timeout, rate limit or server error). A client error such as 400 or
     * 401 says something about the request itself, so the error is passed on unchanged.
     */
    private fun <T> withStaleFallback(
        cacheKey: String,
        allowStale: Boolean,
        parser: (String) -> T?,
        result: GraphQLResult<T>
    ): GraphQLResult<T> {
        if (!allowStale || result.data != null) return result
        val code = result.error?.code
        val networkFailure = code == null || code == 429 || code >= 500
        if (!networkFailure) return result
        val entry = responseCache[cacheKey] ?: return result
        val parsed = parser(entry.response) ?: return result
        Log.w(TAG, "Request failed (${result.error?.message}); returning the cached response from " +
            "${(System.currentTimeMillis() - entry.timestamp) / 1000}s ago")
        return GraphQLResult(data = parsed, error = null, fromCache = true, retryCount = result.retryCount)
    }

    /**
     * Execute request with retry logic.
     *
     * Retries are reserved for TRANSIENT failures — rate limits (429), network errors
     * (no HTTP code) and 5xx server errors. Client errors (other 4xx) fail immediately:
     * the same request would just fail again. Two special cases:
     *  - 429 while a fallback token is available: the retry is IMMEDIATE on the other
     *    token (AniList's limiter may be token-scoped — only the used token is blocked).
     *  - 401 while a non-primary token was in use: that token is expired/bad; it is
     *    permanently retired and the request retries on the primary token.
     */
    private suspend fun <T> executeRequestWithRetry(request: QueuedRequest<T>): GraphQLResult<T> {
        var lastError: GraphQLError? = null
        var attempt = 0
        // Set when the previous attempt failed in a way that makes an IMMEDIATE retry
        // correct (token switch), or when pacing already covers the wait precisely
        // (429) — the generic exponential backoff is only for transient network errors.
        var skipBackoff = false

        while (true) {
            // The caller stopped waiting (screen closed): stop spending requests on it.
            if (request.cancelled) {
                request.onRawResponse(null, false)
                return GraphQLResult(
                    data = null,
                    error = GraphQLError("Request cancelled"),
                    fromCache = false,
                    retryCount = attempt
                )
            }
            if (attempt > 0 && !skipBackoff) {
                val backoff = calculateBackoffDelay(attempt - 1, lastError?.takeIf { !it.isRateLimit }?.retryAfter)
                delay(backoff.milliseconds)
            }
            skipBackoff = false

            // Pacing: waits here cover the 429 hard block, the header-reported window
            // budget and the local sliding window. maxRateLimitWaitMs lets callers that
            // have a MAL fallback fail fast instead of sitting out the whole block.
            if (!awaitSendSlot(request.maxRateLimitWaitMs, request.priority)) {
                request.onRawResponse(null, true)
                return GraphQLResult(
                    data = null,
                    error = GraphQLError(
                        message = "Rate limited — gave up waiting (fallback path should take over)",
                        isRateLimit = true
                    ),
                    fromCache = false,
                    retryCount = attempt
                )
            }

            val response = executeHttpRequest(request)
            // Whether a fallback token exists for this 429 — computed BEFORE recording the
            // headers: in that case the shared budget state must keep its LAST-KNOWN values
            // so the immediate retry on the other token is not blocked by this 429's
            // "remaining: 0" (which only reflects the limited token's bucket, if the
            // limiter turns out to be token-scoped).
            val otherTokenReady = response.isRateLimited && response.tokenUsed != null &&
                usableTokenOtherThan(request.authTokens, response.tokenUsed) != null
            recordRateLimitInfo(response, suppressSharedBudget = otherTokenReady)

            when {
                response.isRateLimited -> {
                    onRateLimited(response, otherTokenReady)
                    lastError = response.error
                    if (otherTokenReady) {
                        // Retry immediately on the other token WITHOUT burning a backoff
                        // cycle — this is the "second key while the first is limited" path.
                        // Do not count as a failed attempt when the switch is the point.
                        Log.w(TAG, "429 with a fallback token available; switching token and retrying immediately")
                        skipBackoff = true
                        continue
                    }
                    // No fallback token (or it drew a 429 too): awaitSendSlot waits out
                    // the exact window until the reset time, so skip the backoff here.
                    attempt++
                    skipBackoff = true
                }
                response.isSuccess -> {
                    // Hand the raw body to duplicate waiters before parsing (the parser also
                    // caches it for future calls).
                    request.onRawResponse(response.body, false)
                    val parsed = request.parser(response.body!!)
                    return GraphQLResult(
                        data = parsed,
                        error = null,
                        fromCache = false,
                        retryCount = attempt
                    )
                }
                else -> {
                    val code = response.error?.code
                    if (code == 401 && response.tokenUsed != null &&
                        response.tokenUsed != request.authTokens.firstOrNull()
                    ) {
                        // A fallback token was rejected (expired/revoked) — retire it and
                        // retry immediately on the primary token.
                        retireToken(response.tokenUsed)
                        if (usableTokenOtherThan(request.authTokens, response.tokenUsed) != null) {
                            skipBackoff = true
                            continue
                        }
                    }
                    if (code != null && code in 400..499) {
                        // Non-retriable client error
                        request.onRawResponse(null, false)
                        return GraphQLResult(
                            data = null,
                            error = response.error,
                            fromCache = false,
                            retryCount = attempt
                        )
                    }
                    // Transient failure (network error or 5xx) — retry with back-off.
                    lastError = response.error
                    attempt++
                }
            }

            if (attempt > config.maxRetries) break
        }

        request.onRawResponse(null, lastError?.isRateLimit == true)
        return GraphQLResult(
            data = null,
            error = lastError ?: GraphQLError("Max retries exceeded"),
            fromCache = false,
            retryCount = attempt
        )
    }

    /**
     * Execute the actual HTTP request.
     *
     * Keep-alive: the connection is left reusable (full body drained, no
     * `disconnect()` on the success path) so the JVM's internal keep-alive
     * pool can hand the next GraphQL request a warm TCP+TLS connection
     * instead of redoing the handshake on every call.
     */
    private suspend fun <T> executeHttpRequest(request: QueuedRequest<T>): HttpResponse {
        return withContext(Dispatchers.IO) {
            // The permit is held only while the connection is open. Waiting for a send
            // slot, the 429 block and the retry pauses happen outside, so one blocked
            // request cannot hold one of the few permits while doing nothing.
            concurrencySemaphore.withPermit { openConnection(request) }
        }
    }

    private fun <T> openConnection(request: QueuedRequest<T>): HttpResponse {
        if (request.cancelled) {
            return HttpResponse(error = GraphQLError("Request cancelled"))
        }
        val url = URL(endpoint)
        val connection = url.openConnection() as HttpsURLConnection
        // Published so that a cancelling caller can close it from its own thread.
        request.connection = connection
        val tokenUsed = if (request.requiresAuth) pickAuthToken(request.authTokens) else null

        return try {
            connection.requestMethod = "POST"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "application/json")
            // Explicit keep-alive lets the platform pool the socket for subsequent
            // requests instead of tearing it down after each call.
            connection.setRequestProperty("Connection", "keep-alive")

            // Add auth if required. The token is picked per attempt so a 429/expiry on
            // one token transparently rotates to the fallback token.
            if (request.requiresAuth && tokenUsed != null) {
                connection.setRequestProperty("Authorization", "Bearer $tokenUsed")
            }

            // Rotate client ID
            val clientIdIndex = request.clientIdIndex.getAndIncrement() % request.clientIds.size
            connection.setRequestProperty("X-Client-Id", request.clientIds[clientIdIndex])

            connection.connectTimeout = 10_000 // Fail fast on unreachable hosts; retries cover the rest.
            connection.readTimeout = config.defaultTimeout
            connection.doOutput = true

            // Build request body (fixed-length streaming keeps the connection reusable
            // — chunked mode would force connection close after the response)
            val bodyBytes = buildRequestBody(request.query, request.variables).toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(bodyBytes.size)
            connection.outputStream.use { it.write(bodyBytes) }

            val retryAfter = connection.getHeaderField("Retry-After")?.toLongOrNull()
            val rateLimit = connection.getHeaderField("X-RateLimit-Limit")?.toIntOrNull()
            val rateRemaining = connection.getHeaderField("X-RateLimit-Remaining")?.toIntOrNull()
            val rateReset = connection.getHeaderField("X-RateLimit-Reset")?.toLongOrNull()

            when (val responseCode = connection.responseCode) {
                429 -> {
                    // Drain the error body so the socket can be pooled for the retry.
                    val errBody = connection.errorStream?.bufferedReader()?.readText()
                    HttpResponse(
                        isRateLimited = true,
                        retryAfter = retryAfter,
                        rateLimit = rateLimit,
                        rateRemaining = rateRemaining,
                        rateResetAtSec = rateReset,
                        tokenUsed = tokenUsed,
                        error = GraphQLError(
                            message = "Rate limited${errBody?.take(120)?.let { ": $it" } ?: ""}",
                            code = 429,
                            isRateLimit = true,
                            retryAfter = retryAfter
                        )
                    )
                }
                200 -> {
                    val responseBody = connection.inputStream.bufferedReader().readText()
                    HttpResponse(
                        isSuccess = true,
                        body = responseBody,
                        rateLimit = rateLimit,
                        rateRemaining = rateRemaining,
                        rateResetAtSec = rateReset,
                        tokenUsed = tokenUsed
                    )
                }
                else -> {
                    val errorBody = connection.errorStream?.bufferedReader()?.readText()
                    HttpResponse(
                        rateLimit = rateLimit,
                        rateRemaining = rateRemaining,
                        rateResetAtSec = rateReset,
                        tokenUsed = tokenUsed,
                        error = GraphQLError(
                            message = "HTTP $responseCode: ${errorBody?.take(200)}",
                            code = responseCode
                        )
                    )
                }
            }
        } catch (e: Exception) {
            HttpResponse(
                tokenUsed = tokenUsed,
                error = GraphQLError(message = e.message ?: "Network error")
            )
        } finally {
            // Only disconnect when the connection is not reusable (an error code,
            // or no code at all — e.g. an exception before connecting). On success
            // the fully-drained connection returns to the JVM keep-alive pool for
            // the next request, so the next GraphQL call skips the TCP+TLS
            // handshake. Reading responseCode here is guarded so the finally
            // block can never mask the original exception.
            val code = runCatching { connection.responseCode }.getOrDefault(-1)
            if (code == -1 || code >= 400) {
                runCatching { connection.disconnect() }
            }
            request.connection = null
        }
    }

    // ============================================
    // Rate limiting (proactive + reactive)
    // ============================================

    /**
     * Wait until this client is allowed to send its next request.
     *
     * Three guards, all merged into a single wait:
     *  1. a recent 429 (hard block until the server-provided reset time),
     *  2. the server-reported X-RateLimit-Remaining budget (when it is nearly exhausted,
     *     wait for X-RateLimit-Reset instead of drawing a 429),
     *  3. a local 60s sliding window (backstop for responses without headers).
     *
     * The check-then-sleep runs in a loop under the state lock, so concurrent waiters
     * re-evaluate after waking and enter one by one (no thundering herd when the block
     * lifts). A small random jitter on each wait further staggers wake-ups.
     *
     * @param maxRateLimitWaitMs when set, a rate-limit wait LONGER than this gives up
     *   immediately (returns false) so callers with a MAL fallback can take over fast
     *   instead of showing a spinner for the whole block window.
     * @param priority true for a request the user is actively waiting for (a detail page,
     *   a search they just typed). It keeps a smaller reserve than background bulk
     *   queries ([PRIORITY_RESERVE] instead of [WINDOW_SAFETY] / [HEADER_RESERVE]), so
     *   the budget those queries leave unused is spent on the foreground first.
     */
    private suspend fun awaitSendSlot(maxRateLimitWaitMs: Long?, priority: Boolean = false): Boolean {
        while (true) {
            val now = System.currentTimeMillis()
            var rateWait = 0L
            var intervalWait = 0L
            var registered = false

            synchronized(rateLimitState) {
                pruneWindowLocked(now)

                // 1. Hard block after a 429.
                if (rateLimitState.hardLimitedUntilMs > now) {
                    rateWait = rateLimitState.hardLimitedUntilMs - now
                }

                // 2. Server-reported budget nearly exhausted → wait for the reset.
                val reserve = if (priority) PRIORITY_RESERVE else HEADER_RESERVE
                val remaining = rateLimitState.serverRemaining
                if (remaining != null && remaining <= reserve &&
                    rateLimitState.serverResetAtMs > now
                ) {
                    rateWait = maxOf(rateWait, rateLimitState.serverResetAtMs - now)
                }

                // 3. Local sliding window (header-less backstop).
                val safety = if (priority) PRIORITY_RESERVE else WINDOW_SAFETY
                val budget = maxOf((rateLimitState.serverLimit ?: DEFAULT_RATE_LIMIT) - safety, 1)
                if (rateLimitState.windowStartsMs.size >= budget) {
                    val oldest = rateLimitState.windowStartsMs.first()
                    rateWait = maxOf(rateWait, oldest + WINDOW_MS + 1 - now)
                }

                if (rateWait <= 0) {
                    // Reserve this slot: log the send and enforce the minimum interval
                    // between request starts.
                    rateLimitState.windowStartsMs.addLast(now)
                    val sinceLast = now - rateLimitState.lastStartMs
                    if (sinceLast < config.minRequestIntervalMs) {
                        intervalWait = config.minRequestIntervalMs - sinceLast
                    }
                    rateLimitState.lastStartMs = now
                    registered = true
                }
            }

            if (registered) {
                if (intervalWait > 0) delay(intervalWait)
                return true
            }

            if (maxRateLimitWaitMs != null && rateWait > maxRateLimitWaitMs) {
                return false
            }

            // Wake up slightly after the earliest allowed time, with jitter so parallel
            // waiters don't fire in lockstep.
            delay(rateWait + Random.nextLong(50, 400))
        }
    }

    /** Drop sliding-window entries older than 60s. Callers must hold the state lock. */
    private fun pruneWindowLocked(now: Long) {
        while (rateLimitState.windowStartsMs.isNotEmpty() &&
            now - rateLimitState.windowStartsMs.first() >= WINDOW_MS
        ) {
            rateLimitState.windowStartsMs.removeFirst()
        }
    }

    /**
     * Record AniList's X-RateLimit-* headers from every response. A success that still
     * carries remaining budget proves the IP block (if any) is over — clear it, so one
     * stale 429 can no longer freeze the whole app for a minute.
     *
     * @param suppressSharedBudget when a 429 is about to be retried on a fallback token
     *   (the limiter may be token-scoped), the shared remaining/reset values from THAT
     *   response are not recorded — they describe the blocked token's bucket and would
     *   block the very retry we want to send immediately.
     */
    private fun recordRateLimitInfo(response: HttpResponse, suppressSharedBudget: Boolean = false) {
        synchronized(rateLimitState) {
            response.rateLimit?.let { rateLimitState.serverLimit = it }
            if (!suppressSharedBudget) {
                response.rateRemaining?.let { rateLimitState.serverRemaining = it }
                response.rateResetAtSec?.takeIf { it > 0 }?.let {
                    rateLimitState.serverResetAtMs = it * 1000
                }
            }
            if (response.isSuccess) {
                val remaining = response.rateRemaining
                if (remaining == null || remaining > 0) {
                    // Server answered with budget to spare → the IP is not blocked.
                    rateLimitState.hardLimitedUntilMs = 0
                    response.tokenUsed?.let { rateLimitState.tokenLimitedUntilMs.remove(it) }
                }
            }
        }
    }

    /**
     * React to a 429.
     *
     * If another usable token exists, only the used TOKEN is blocked (the limiter may be
     * token-scoped) and the shared IP/window state is left untouched — the immediate
     * retry on the other token then has a chance to go through. If that retry also 429s
     * (or no fallback token exists), the IP hard block is set and everything waits out
     * the window until the server-provided reset time.
     */
    private fun onRateLimited(response: HttpResponse, otherTokenReady: Boolean) {
        val now = System.currentTimeMillis()
        val untilMs = when {
            response.rateResetAtSec != null && response.rateResetAtSec * 1000 > now ->
                response.rateResetAtSec * 1000
            response.retryAfter != null && response.retryAfter > 0 ->
                now + response.retryAfter * 1000
            else -> now + DEFAULT_429_BLOCK_MS
        }
        // Jitter so multiple waiters release staggered instead of as one burst.
        val jitter = Random.nextLong(150, 1200)
        synchronized(rateLimitState) {
            if (response.tokenUsed != null) {
                rateLimitState.tokenLimitedUntilMs[response.tokenUsed] = untilMs + jitter
            }
            if (!otherTokenReady) {
                rateLimitState.hardLimitedUntilMs = maxOf(rateLimitState.hardLimitedUntilMs, untilMs + jitter)
                rateLimitState.serverRemaining = 0
                rateLimitState.serverResetAtMs = maxOf(rateLimitState.serverResetAtMs, untilMs)
            }
        }
        Log.w(
            TAG,
            "429 from AniList (fallbackTokenReady=$otherTokenReady) — blocking until " +
                "${untilMs + jitter} (retryAfter=${response.retryAfter}, reset=${response.rateResetAtSec})"
        )
    }

    /** First token that is neither dead, blocked, nor [exclude]. */
    private fun usableTokenOtherThan(tokens: List<String>, exclude: String): String? {
        val now = System.currentTimeMillis()
        synchronized(rateLimitState) {
            return tokens.firstOrNull {
                it != exclude && it !in rateLimitState.deadTokens &&
                    (rateLimitState.tokenLimitedUntilMs[it] ?: 0L) <= now
            }
        }
    }

    /** Pick the token for the next attempt: first usable, else the one unblocking soonest. */
    private fun pickAuthToken(tokens: List<String>): String? {
        val now = System.currentTimeMillis()
        synchronized(rateLimitState) {
            tokens.firstOrNull {
                it !in rateLimitState.deadTokens &&
                    (rateLimitState.tokenLimitedUntilMs[it] ?: 0L) <= now
            }?.let { return it }
            // All blocked → the one that frees up soonest (awaitSendSlot waits it out).
            return tokens.filter { it !in rateLimitState.deadTokens }
                .minByOrNull { rateLimitState.tokenLimitedUntilMs[it] ?: 0L }
                ?: tokens.firstOrNull()
        }
    }

    /** Permanently retire a token (e.g. a fallback token that AniList rejected as expired). */
    private fun retireToken(token: String) {
        synchronized(rateLimitState) {
            rateLimitState.deadTokens.add(token)
            rateLimitState.tokenLimitedUntilMs.remove(token)
        }
        Log.w(TAG, "Retiring AniList token ending …${token.takeLast(6)} (rejected by server)")
    }

    /**
     * Calculate backoff delay with exponential increase
     */
    private fun calculateBackoffDelay(attempt: Int, retryAfter: Long?): Long {
        // Use Retry-After header if available
        if (retryAfter != null && retryAfter > 0) {
            return retryAfter * 1000
        }

        // Exponential backoff: baseDelay * 2^attempt with jitter
        val baseDelay = config.baseRetryDelayMs
        val exponentialDelay = baseDelay * (1 shl attempt)
        val jitter = (0..500).random().toLong()
        return minOf(exponentialDelay + jitter, config.maxRetryDelayMs)
    }

    /**
     * Build the JSON request body. The JSON library does the escaping; the previous
     * hand-made version left control characters and special values in variable strings
     * unescaped, which AniList rejects as malformed JSON.
     */
    private fun buildRequestBody(query: String, variables: Map<String, Any?>): String =
        buildJsonObject {
            put("query", JsonPrimitive(query))
            put("variables", variables.toJsonObject())
        }.toString()

    /** Variables as a JSON object. Keys are sorted so that two maps with the same entries
     * produce the same text, whatever their order. */
    private fun Map<*, *>.toJsonObject(): JsonObject = buildJsonObject {
        entries.sortedBy { it.key.toString() }.forEach { (key, value) ->
            put(key.toString(), value.toJsonElement())
        }
    }

    private fun Any?.toJsonElement(): JsonElement = when (this) {
        null -> JsonNull
        is JsonElement -> this
        is String -> JsonPrimitive(this)
        is Boolean -> JsonPrimitive(this)
        is Number -> JsonPrimitive(this)
        is Array<*> -> JsonArray(map { it.toJsonElement() })
        is Iterable<*> -> JsonArray(map { it.toJsonElement() })
        is Map<*, *> -> toJsonObject()
        else -> JsonPrimitive(toString())
    }

    /**
     * Cache key for a request: the SHA-256 sum of the canonical JSON body. The full
     * query text is part of it (a 32-bit hashCode risks collisions between queries), and
     * the digest keeps the key short now that expired entries stay in the map.
     */
    private fun generateCacheKey(query: String, variables: Map<String, Any?>): String {
        val canonical = buildRequestBody(query, variables)
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Get cached response if valid. An expired entry is kept: it is still the answer to
     * return when a refresh fails (see [withStaleFallback]).
     */
    private fun getCachedResponse(cacheKey: String, cacheDurationMs: Long = config.cacheDurationMs): String? {
        val entry = responseCache[cacheKey] ?: return null
        val now = System.currentTimeMillis()
        if (now - entry.timestamp < cacheDurationMs) {
            return entry.response
        }
        return null
    }

    /**
     * Cache response
     */
    private fun cacheResponse(cacheKey: String, response: String, isUserSpecific: Boolean) {
        val now = System.currentTimeMillis()
        responseCache[cacheKey] = CacheEntry(
            response = response,
            timestamp = now,
            isUserSpecific = isUserSpecific
        )

        // Drop entries that are too old to be shown as a stale answer, then prune to half
        // of the maximum size when the map has grown beyond it.
        responseCache.entries.removeIf { now - it.value.timestamp > config.maxStaleAgeMs }
        if (responseCache.size > config.maxCacheSize) {
            val sortedKeys = responseCache.entries
                .sortedBy { it.value.timestamp }
                .take(responseCache.size - config.maxCacheSize / 2)
                .map { it.key }
            sortedKeys.forEach { responseCache.remove(it) }
        }
    }

    /**
     * Drop ONLY the cached responses of authenticated (user-specific) queries.
     *
     * Mutations used to wipe the whole cache, which forced every screen to re-download
     * all public data (explore rows, detail pages, search results) after every progress
     * update — a huge share of the wasted request budget. Public data is unaffected by
     * the user's own list mutations, so it stays cached.
     */
    fun invalidateUserQueries() {
        responseCache.entries.removeIf { it.value.isUserSpecific }
    }

    /**
     * Execute a GraphQL query with full optimization
     *
     * @param authToken primary account token (null for public queries)
     * @param fallbackAuthToken optional second token for the SAME account, used when the
     *   primary token is rate limited (or rejected). AniList keeps previous login tokens
     *   valid for ~a year, so the previous login's token makes a natural fallback key.
     * @param maxRateLimitWaitMs when set and the current rate-limit wait exceeds this,
     *   the request fails fast with a rate-limit error so the caller can fall back to
     *   another source (e.g. MAL) instead of spinning for the whole block window.
     * @param priority foreground request (the user is waiting in front of it): it may
     *   spend the reserve budget that background bulk queries leave unused.
     */
    suspend fun <T> execute(
        query: String,
        variables: Map<String, Any?> = emptyMap(),
        requiresAuth: Boolean = false,
        authToken: String? = null,
        clientIds: List<String>,
        useCache: Boolean = true,
        cacheDurationMs: Long? = null, // Override cache duration
        fallbackAuthToken: String? = null,
        maxRateLimitWaitMs: Long? = null,
        priority: Boolean = false,
        parser: (String) -> T?
    ): GraphQLResult<T> {
        val cacheKey = generateCacheKey(query, variables)
        val effectiveCacheDuration = cacheDurationMs ?: if (requiresAuth) config.userDataCacheDurationMs else config.cacheDurationMs

        // Check cache first if enabled
        if (useCache) {
            getCachedResponse(cacheKey, effectiveCacheDuration)?.let { cached ->
                val parsed = parseResponse(cached, parser)
                if (parsed != null) {
                    return GraphQLResult(
                        data = parsed,
                        error = null,
                        fromCache = true,
                        retryCount = 0
                    )
                }
            }
        }

        // Join a request that is already waiting or in flight for the same query
        val existingPending = pendingRequests[cacheKey]
        if (existingPending != null) {
            val response = existingPending.deferred.await()
            if (response != null) {
                return GraphQLResult(
                    data = parseResponse(response, parser),
                    error = null,
                    fromCache = false,
                    retryCount = 0
                )
            }
            // The attempt this caller joined has failed or was superseded — when it failed
            // because of rate limiting, don't re-queue a doomed duplicate: fail fast so
            // the caller's fallback (e.g. MAL) takes over. A priority caller gets its own
            // attempt — it is willing to wait for a slot the background query gave up on.
            if (existingPending.rateLimited && !priority) {
                return withStaleFallback(
                    cacheKey, useCache, parser,
                    GraphQLResult(
                        data = null,
                        error = GraphQLError(
                            message = "Rate limited (joined in-flight request that gave up)",
                            isRateLimit = true
                        ),
                        fromCache = false,
                        retryCount = 0
                    )
                )
            }
        }

        return suspendCancellableCoroutine { continuation ->
            queueRequest(
                query, variables, requiresAuth, authToken, clientIds, parser,
                cacheKey, useCache, fallbackAuthToken, maxRateLimitWaitMs, priority, continuation
            )
        }
    }

    /**
     * Decode a response on the default dispatcher. The large list responses take tens of
     * milliseconds to parse, which used to run on the caller's dispatcher — the main
     * thread for a cache hit.
     */
    private suspend fun <T> parseResponse(response: String, parser: (String) -> T?): T? =
        withContext(Dispatchers.Default) { parser(response) }

    private fun <T> queueRequest(
        query: String,
        variables: Map<String, Any?>,
        requiresAuth: Boolean,
        authToken: String?,
        clientIds: List<String>,
        parser: (String) -> T?,
        cacheKey: String,
        allowStale: Boolean,
        fallbackAuthToken: String?,
        maxRateLimitWaitMs: Long?,
        priority: Boolean,
        continuation: CancellableContinuation<GraphQLResult<T>>
    ) {
        val handle = DeferredHandle()
        pendingRequests[cacheKey] = handle

        val request = QueuedRequest(
            query = query,
            variables = variables,
            requiresAuth = requiresAuth,
            authTokens = if (requiresAuth) {
                listOfNotNull(authToken, fallbackAuthToken).distinct()
            } else {
                emptyList()
            },
            clientIds = clientIds,
            clientIdIndex = clientIdCounter,
            priority = priority,
            maxRateLimitWaitMs = maxRateLimitWaitMs,
            cacheKey = cacheKey,
            allowStale = allowStale,
            parse = parser,
            parser = { response ->
                // Cache successful response
                cacheResponse(cacheKey, response, requiresAuth)
                parser(response)
            },
            onRawResponse = { raw, rateLimited ->
                // Complete duplicate waiters with the raw body (null = failed attempt),
                // then clear the pending slot so later calls re-queue normally.
                if (raw == null) handle.rateLimited = handle.rateLimited || rateLimited
                handle.deferred.complete(raw)
                pendingRequests.remove(cacheKey)
            },
            continuation = continuation
        )
        // When the caller stops waiting, close the open connection; the worker then
        // returns before the next step instead of finishing a request nobody reads.
        continuation.invokeOnCancellation { request.cancel() }

        // Queue the request
        requestChannel.trySend(request).isSuccess.let { sent ->
            if (!sent) {
                pendingRequests.remove(cacheKey)
                handle.deferred.complete(null)
                continuation.resumeSafe(
                    GraphQLResult(
                        data = null,
                        error = GraphQLError("Request queue full"),
                        fromCache = false,
                        retryCount = 0
                    )
                )
            }
        }
    }

    /**
     * Clear all caches
     */
    fun clearCache() {
        responseCache.clear()
        pendingRequests.clear()
    }

    /**
     * Resume a continuation with [result], tolerating a continuation that was already
     * resumed or cancelled (caller navigated away / deadline raced a late in-flight
     * result). A raw `resume` would throw IllegalStateException and kill the queue's
     * worker coroutine.
     */
    private fun <T> CancellableContinuation<GraphQLResult<T>>.resumeSafe(result: GraphQLResult<T>) {
        try {
            resume(result) { _, _, _ -> }
        } catch (_: IllegalStateException) {
            // Already resumed/cancelled — nothing to do.
        }
    }

}

// ============================================
// Internal data classes
// ============================================

/**
 * Process-wide AniList rate-limit state. All mutable fields are guarded by
 * `synchronized(theStateInstance)`; headers/429s update it and every request paces
 * itself against it before sending.
 */
internal class AniListRateLimitState {
    /** X-RateLimit-Limit as last seen (e.g. 30 while AniList is degraded). */
    var serverLimit: Int? = null

    /** X-RateLimit-Remaining as last seen. */
    var serverRemaining: Int? = null

    /** X-RateLimit-Reset (epoch seconds → ms) as last seen. */
    var serverResetAtMs: Long = 0L

    /** Hard "send nothing" deadline after a 429 (IP-scoped worst case). */
    var hardLimitedUntilMs: Long = 0L

    /** Per-token block deadlines (only the token that drew the 429 / died). */
    val tokenLimitedUntilMs = ConcurrentHashMap<String, Long>()

    /** Tokens permanently rejected by the server (expired/revoked fallback tokens). */
    val deadTokens: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Start times (ms) of the requests sent in the last 60s — header-less backstop. */
    val windowStartsMs = ArrayDeque<Long>()

    /** Last request start time, for the minimum-interval guard. */
    var lastStartMs: Long = 0L
}

/** Bookkeeping for one in-flight dedup-able request. */
private class DeferredHandle {
    val deferred: CompletableDeferred<String?> = CompletableDeferred()

    /** Set when the attempt failed while the client considered itself rate limited, so
     *  joined duplicates fail fast instead of re-queuing into the same block. */
    @Volatile
    var rateLimited: Boolean = false
}

private class QueuedRequest<T>(
    val query: String,
    val variables: Map<String, Any?>,
    val requiresAuth: Boolean,
    /** Primary token first, then fallback token(s); empty when the request is public. */
    val authTokens: List<String>,
    val clientIds: List<String>,
    val clientIdIndex: AtomicInteger,
    val maxRateLimitWaitMs: Long?,
    /** Foreground request — may use the reserve budget (see awaitSendSlot). */
    val priority: Boolean = false,
    val cacheKey: String,
    /** Whether an expired cached response may be returned when the request fails. */
    val allowStale: Boolean,
    /** The caller's parser without the caching wrapper. */
    val parse: (String) -> T?,
    val parser: (String) -> T?,
    val onRawResponse: (String?, Boolean) -> Unit = { _, _ -> },
    val continuation: CancellableContinuation<GraphQLResult<T>>
) {
    /** Set from the caller's thread when it stops waiting; the worker checks it between steps. */
    @Volatile
    var cancelled: Boolean = false
        private set

    /** The open connection, closed as soon as the caller cancels. */
    @Volatile
    var connection: HttpsURLConnection? = null

    fun cancel() {
        cancelled = true
        try {
            connection?.disconnect()
        } catch (_: Exception) {
            // The connection was already closed.
        }
    }
}

private data class CacheEntry(
    val response: String,
    val timestamp: Long,
    /** True for authenticated (user-specific) queries — see invalidateUserQueries(). */
    val isUserSpecific: Boolean = false
)

private data class HttpResponse(
    val isSuccess: Boolean = false,
    val isRateLimited: Boolean = false,
    val body: String? = null,
    val error: GraphQLError? = null,
    val retryAfter: Long? = null,
    val rateLimit: Int? = null,
    val rateRemaining: Int? = null,
    val rateResetAtSec: Long? = null,
    val tokenUsed: String? = null
)
