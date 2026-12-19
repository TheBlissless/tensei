package com.blissless.tensei.player.proxy

import android.util.Log
import com.blissless.tensei.util.ErrorHandler
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request as OkRequest
import okhttp3.Response as OkResponse
import okhttp3.ResponseBody
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Local HTTP proxy server that rewrites m3u8 playlists and forwards
 * segment requests with the extension's headers/cookies.
 *
 * The server listens on the loopback address only, so that only this app can
 * reach it. Every link of a playlist is rewritten to point at the proxy, and
 * the upstream address of each link is remembered, so that segments, keys,
 * initialization segments and sub-playlists on other hosts are also loaded
 * with the extension's headers. Answers are streamed to the player in chunks
 * and a range request of the player is passed on, so a large file is never
 * held in memory and a seek does not load the file from the start.
 *
 * ## Thread-safety
 *
 * A **bounded** `ThreadPoolExecutor` handles the requests:
 *   - Core pool size: 4 threads (kept alive indefinitely).
 *   - Max pool size: 16 threads (hard cap to prevent OOM).
 *   - Work queue: `LinkedBlockingQueue` (requests queue up instead of
 *     spawning new threads beyond the cap).
 *   - Rejection policy: `CallerRunsPolicy` (if the queue is full, the
 *     calling thread runs the task itself — back-pressure instead of
 *     OOM).
 *
 * We also:
 *   - Track the accept-loop `Thread` reference and `interrupt()` it
 *     in `stop()` so it actually exits.
 *   - Shut down the executor in `stop()` and recreate it on the next `start()`.
 */
object LocalProxyServer {
    private const val TAG = "LocalProxyServer"
    const val PROXY_PORT = 41223

    /** Hard cap on concurrent proxy-handler threads. Prevents OOM. */
    private const val MAX_THREADS = 16
    /** Idle threads kept alive between bursts of requests. */
    private const val CORE_THREADS = 4
    /** How long an idle thread waits before being reaped (seconds). */
    private const val IDLE_THREAD_KEEPALIVE_SEC = 30L
    /** How long to wait for the executor to drain on stop (seconds). */
    private const val SHUTDOWN_TIMEOUT_SEC = 2L
    /** How many links of rewritten playlists are remembered at most. */
    private const val MAX_UPSTREAM_TARGETS = 20_000
    /** Longest answer that is treated as a playlist. */
    private const val MAX_PLAYLIST_BYTES = 4 * 1024 * 1024
    private const val COPY_BUFFER_BYTES = 64 * 1024

    /** Links to another host than the playlist's carry the host in their path. */
    private const val HOST_PREFIX = "/_host/"

    /** `URI="..."` in a tag such as `#EXT-X-KEY` or `#EXT-X-MAP`. */
    private val attributeUri = Regex("""URI="([^"]*)"""")

    private var serverSocket: ServerSocket? = null
    @Volatile private var running = false
    private var extensionClient: OkHttpClient? = null
    private var currentSource: AnimeHttpSource? = null
    private val pathToVideo = ConcurrentHashMap<String, Video>()
    /** Upstream address of every link a rewritten playlist pointed at, by proxy path and query. */
    private val upstreamTargets = LinkedHashMap<String, String>(256, 0.75f, true)
    /** The address of the playlist that was rewritten last; links that were not rewritten resolve against it. */
    @Volatile private var lastPlaylistUrl: String? = null
    /** Bounded thread pool — see class kdoc for why. */
    private var clientExecutor: ThreadPoolExecutor = newBoundedExecutor()
    /** Reference to the accept-loop thread so we can interrupt it on stop. */
    private var acceptThread: Thread? = null

    private fun newBoundedExecutor(): ThreadPoolExecutor = ThreadPoolExecutor(
        CORE_THREADS,
        MAX_THREADS,
        IDLE_THREAD_KEEPALIVE_SEC,
        TimeUnit.SECONDS,
        LinkedBlockingQueue(),
        // CallerRunsPolicy: if queue is full + max threads reached, run
        // the task on the caller's thread instead of throwing / spawning
        // beyond the cap. This is back-pressure, not OOM.
        ThreadPoolExecutor.CallerRunsPolicy(),
    )

    fun start(client: OkHttpClient?, source: AnimeCatalogueSource?) {
        synchronized(this) {
            if (serverSocket != null && running) {
                return
            }
            extensionClient = client ?: try { eu.kanade.tachiyomi.network.NetworkHelper.getInstance().client } catch (e: Exception) { ErrorHandler.report("LocalProxyServer", "operation failed, returning null", e); null }
            if (extensionClient == null) {
                Log.w(TAG, "No extension client available — proxy will return 502")
            }
            currentSource = source as? AnimeHttpSource

            try {
                // If a previous executor is shut down, recreate it.
                if (clientExecutor.isShutdown) {
                    clientExecutor = newBoundedExecutor()
                }
                serverSocket = ServerSocket()
                serverSocket!!.reuseAddress = true
                // The loopback address only: other devices on the network must not be able to
                // send requests through this app's extension headers.
                serverSocket!!.bind(InetSocketAddress("127.0.0.1", PROXY_PORT))
                running = true
                Log.i(TAG, "Proxy server started on 127.0.0.1:$PROXY_PORT (executor: core=${clientExecutor.corePoolSize} max=${clientExecutor.maximumPoolSize})")

                acceptThread = Thread {
                    while (running) {
                        try {
                            val clientSocket = serverSocket!!.accept()
                            try {
                                clientExecutor.execute { handleClient(clientSocket) }
                            } catch (rejected: java.util.concurrent.RejectedExecutionException) {
                                // Pool is shutting down — close the socket and stop accepting.
                                try { clientSocket.close() } catch (_: Exception) {}
                                if (running) Log.w(TAG, "Executor rejected task (shutting down?)")
                                break
                            }
                        } catch (e: Exception) {
                            if (running) Log.e(TAG, "Accept error", e)
                        }
                    }
                }.apply { isDaemon = true; name = "LocalProxyServer-accept" }
                acceptThread!!.start()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start proxy server", e)
            }
        }
    }

    fun registerVideo(video: Video) {
        try {
            val uri = URI(video.videoUrl)
            // CRITICAL: use path + query as the lookup key, not just path.
            //
            // All videos from sources like animex share the same path
            // (/playlist.m3u8) and differ only in the ?url=... query
            // parameter (each query encodes a different upstream URL).
            // If we keyed on path alone, every registerVideo() call would
            // overwrite the previous entry, and only the LAST registered
            // video would be findable — ExoPlayer's request for a different
            // video would get the wrong upstream URL → HTTP 500 → playback
            // fails ("keeps loading").
            val key = uri.path + (if (uri.query != null) "?${uri.query}" else "")
            pathToVideo[key] = video
        } catch (e: Exception) { ErrorHandler.ignore("LocalProxyServer", "best-effort operation failed", e) }
    }

    /**
     * Clear all registered videos WITHOUT stopping the proxy server.
     *
     * Call this at the start of each `playEpisodeWithExtension` call,
     * BEFORE registering new videos. Without this, stale entries from
     * a previous fetch (pointing to a now-dead source HTTP server on a
     * different port) remain in `pathToVideo` and the links of the previous
     * playlist would be resolved against the wrong server.
     */
    fun clearRegisteredVideos() {
        pathToVideo.clear()
        synchronized(upstreamTargets) { upstreamTargets.clear() }
        lastPlaylistUrl = null
    }

    fun stop() {
        synchronized(this) {
            running = false
            try { serverSocket?.close() } catch (e: Exception) { ErrorHandler.ignore("LocalProxyServer", "best-effort operation failed", e) }
            serverSocket = null
            // Interrupt the accept loop so it actually exits (otherwise
            // it's blocked in serverSocket!!.accept() and won't see
            // `running = false`).
            acceptThread?.interrupt()
            acceptThread = null
            // Drain pending tasks then shut down. Don't use
            // shutdownNow() because that cancels in-flight requests
            // mid-transfer (ExoPlayer would see truncated responses).
            clientExecutor.shutdown()
            try {
                if (!clientExecutor.awaitTermination(SHUTDOWN_TIMEOUT_SEC, TimeUnit.SECONDS)) {
                    Log.w(TAG, "stop: forcing shutdown, ${clientExecutor.shutdownNow().size} task(s) cancelled")
                }
            } catch (_: InterruptedException) {
                clientExecutor.shutdownNow()
            }
            // Mark for recreation on next start().
            clientExecutor = newBoundedExecutor()
            clearRegisteredVideos()
        }
    }

    private fun handleClient(clientSocket: Socket) {
        // Kept so that the download from the upstream server stops when the player goes away.
        var upstreamCall: Call? = null
        try {
            clientSocket.soTimeout = 30000
            val reader = BufferedReader(InputStreamReader(clientSocket.getInputStream(), Charsets.UTF_8))
            val requestLine = reader.readLine() ?: run {
                Log.w(TAG, "handleClient: empty request line, closing socket")
                return
            }
            val parts = requestLine.split(" ")
            if (parts.size < 2) {
                Log.w(TAG, "handleClient: malformed request line (parts=${parts.size}), closing socket")
                return
            }
            val method = parts[0]
            val uri = URI(parts[1])
            val requestPath = uri.path ?: "/"
            val query = uri.query

            // Header names are lowered, so that the lookup does not depend on the spelling.
            val headers = mutableMapOf<String, String>()
            var line = reader.readLine()
            var contentLength = 0
            while (line != null && line.isNotEmpty()) {
                val colonIdx = line.indexOf(":")
                if (colonIdx > 0) {
                    val key = line.substring(0, colonIdx).trim().lowercase()
                    val value = line.substring(colonIdx + 1).trim()
                    headers[key] = value
                    if (key == "content-length") {
                        contentLength = value.toIntOrNull() ?: 0
                    }
                }
                line = reader.readLine()
            }

            if (contentLength > 0) {
                reader.skip(contentLength.toLong())
            }

            // CRITICAL: look up by path + query (matches registerVideo's keying).
            // Keying by path alone would return the wrong video when multiple
            // videos share the same path (e.g. animex's /playlist.m3u8 with
            // different ?url=... queries).
            val lookupKey = requestPath + (if (query != null) "?$query" else "")
            val video = pathToVideo[lookupKey]
            val videoHeaders = video?.headers
            val sourceHeaders = currentSource?.headers

            val client = extensionClient
            if (client == null) {
                Log.e(TAG, "handleClient: extensionClient is null — cannot forward request")
                sendResponse(clientSocket, 502, "text/plain", "No extension client".toByteArray())
                return
            }

            val upstreamUrl = resolveUpstream(lookupKey, video)
            if (upstreamUrl == null) {
                Log.w(TAG, "Cannot determine upstream address for $requestPath")
                sendResponse(clientSocket, 502, "text/plain", "Unknown upstream host".toByteArray())
                return
            }

            val sourceBaseUrl = currentSource?.baseUrl
            val referer = videoHeaders?.let { h -> headerOf(h, "Referer") }
                ?: sourceHeaders?.let { h -> headerOf(h, "Referer") }
            val upstreamHost = when {
                referer != null -> try { URI(referer).let { "${it.scheme}://${it.host}" } } catch (e: Exception) { ErrorHandler.report("LocalProxyServer", "operation failed, returning null", e); null }
                sourceBaseUrl != null -> sourceBaseUrl
                else -> null
            }

            val reqBuilder = OkRequest.Builder().url(upstreamUrl)
            val effectiveHeaders = videoHeaders ?: sourceHeaders
            if (effectiveHeaders != null) {
                for (i in 0 until effectiveHeaders.size) {
                    val name = effectiveHeaders.name(i).lowercase()
                    // Host, length and encoding are set by OkHttp; a range of the extension is not the player's.
                    if (name != "host" && name != "content-length" && name != "connection" &&
                        name != "accept-encoding" && name != "range" && name != "if-range"
                    ) {
                        reqBuilder.header(effectiveHeaders.name(i), effectiveHeaders.value(i))
                    }
                }
            }
            // A range request of the player is passed on, so that a seek in a large file
            // loads only the requested part.
            headers["range"]?.let { reqBuilder.header("Range", it) }
            headers["if-range"]?.let { reqBuilder.header("If-Range", it) }
            if (method == "HEAD") reqBuilder.head()
            reqBuilder.header("Connection", "close")
            if (upstreamHost != null) reqBuilder.header("Origin", upstreamHost)

            val call = client.newCall(reqBuilder.build())
            upstreamCall = call
            val upstreamResponse: OkResponse = try {
                call.execute()
            } catch (e: Exception) {
                Log.e(TAG, "handleClient: upstream request failed: ${e.message}", e)
                sendResponse(clientSocket, 502, "text/plain", "Upstream error: ${e.message}".toByteArray())
                return
            }

            upstreamResponse.use {
                val contentType = it.header("Content-Type") ?: ""
                val looksLikePlaylist = contentType.contains("m3u8", ignoreCase = true) ||
                    contentType.contains("mpegurl", ignoreCase = true) ||
                    upstreamUrl.substringBefore('?').substringAfterLast('/').let { name ->
                        name.endsWith(".m3u8", ignoreCase = true) || name.endsWith(".m3u", ignoreCase = true)
                    }
                val playlist = if (looksLikePlaylist && method != "HEAD") readPlaylist(it.body) else null
                if (playlist != null) {
                    val rewritten = rewriteM3u8(playlist, upstreamUrl).toByteArray(Charsets.UTF_8)
                    sendResponse(clientSocket, it.code, "application/vnd.apple.mpegurl", rewritten)
                } else {
                    sendStream(clientSocket, it, method)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Proxy handler error", e)
        } finally {
            // After a complete answer this does nothing; when the player stopped reading, the
            // download from the upstream server ends here.
            try { upstreamCall?.cancel() } catch (_: Exception) {}
            try { clientSocket.close() } catch (e: Exception) { ErrorHandler.ignore("LocalProxyServer", "best-effort operation failed", e) }
        }
    }

    private fun headerOf(headers: okhttp3.Headers, name: String): String? {
        for (i in 0 until headers.size) {
            if (headers.name(i).equals(name, ignoreCase = true)) return headers.value(i)
        }
        return null
    }

    /**
     * The upstream address of a request. A registered video has its own address; a link of a
     * rewritten playlist was remembered when the playlist was rewritten; anything else is
     * resolved against the playlist that was rewritten last.
     */
    private fun resolveUpstream(lookupKey: String, video: Video?): String? {
        if (video != null) {
            val base = video.videoUrl
            return if (lookupKey.contains('?') && !base.contains("?")) "$base?${lookupKey.substringAfter('?')}" else base
        }
        synchronized(upstreamTargets) { upstreamTargets[lookupKey]?.let { return it } }

        val lastPlaylist = lastPlaylistUrl
        if (lastPlaylist != null) {
            try {
                return URI(lastPlaylist).resolve(URI(lookupKey)).toString()
            } catch (_: Exception) {
            }
        }

        // No playlist was rewritten yet: use the server of the first registered video.
        val firstVideo = pathToVideo.values.firstOrNull() ?: return null
        val videoUri = try { URI(firstVideo.videoUrl) } catch (e: Exception) { ErrorHandler.report("LocalProxyServer", "operation failed, returning null", e); null }
        val serverBase = if (videoUri != null) {
            val port = if (videoUri.port > 0) ":${videoUri.port}" else ""
            "${videoUri.scheme}://${videoUri.host}$port"
        } else {
            firstVideo.videoUrl.substringBeforeLast("/")
        }
        return "$serverBase$lookupKey"
    }

    /** The text of a playlist answer, or null when the answer is longer than [MAX_PLAYLIST_BYTES]. */
    private fun readPlaylist(body: ResponseBody?): String? {
        body ?: return ""
        val bytes = ByteArrayOutputStream()
        val input = body.byteStream()
        val buffer = ByteArray(COPY_BUFFER_BYTES)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (bytes.size() + read > MAX_PLAYLIST_BYTES) return null
            bytes.write(buffer, 0, read)
        }
        return bytes.toString("UTF-8")
    }

    /** Sends an answer as it arrives from the upstream server, with the upstream status code. */
    private fun sendStream(socket: Socket, response: OkResponse, method: String) {
        val out = socket.getOutputStream()
        val header = buildString {
            append("HTTP/1.1 ").append(response.code).append(' ').append(statusText(response.code)).append("\r\n")
            append("Content-Type: ").append(response.header("Content-Type") ?: "application/octet-stream").append("\r\n")
            response.header("Content-Length")?.let { append("Content-Length: ").append(it).append("\r\n") }
            response.header("Content-Range")?.let { append("Content-Range: ").append(it).append("\r\n") }
            response.header("Accept-Ranges")?.let { append("Accept-Ranges: ").append(it).append("\r\n") }
            append("Access-Control-Allow-Origin: *\r\n")
            append("Connection: close\r\n")
            append("\r\n")
        }
        out.write(header.toByteArray(Charsets.ISO_8859_1))
        if (method != "HEAD") {
            val body = response.body
            if (body != null) {
                val input = body.byteStream()
                val buffer = ByteArray(COPY_BUFFER_BYTES)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                }
            }
        }
        out.flush()
    }

    /**
     * Points every link of a playlist at the proxy and remembers the upstream address of
     * each. Links are resolved against [playlistUrl], also inside tags such as `#EXT-X-KEY`.
     */
    private fun rewriteM3u8(content: String, playlistUrl: String): String {
        val proxyBase = "http://127.0.0.1:$PROXY_PORT"
        val playlist = URI(playlistUrl)
        lastPlaylistUrl = playlistUrl
        return content.lines().joinToString("\n") { rawLine ->
            val line = rawLine.trim()
            when {
                line.startsWith("#") -> rewriteTag(line, playlist, proxyBase)
                line.isEmpty() -> rawLine
                else -> rewriteLink(line, playlist, proxyBase) ?: rawLine
            }
        }
    }

    private fun rewriteTag(line: String, playlist: URI, proxyBase: String): String {
        if (!line.contains("URI=\"")) return line
        return attributeUri.replace(line) { match ->
            val target = match.groupValues[1]
            rewriteLink(target, playlist, proxyBase)?.let { "URI=\"$it\"" } ?: match.value
        }
    }

    /** The proxy address for an upstream link, or null when the link is not an address. */
    private fun rewriteLink(link: String, playlist: URI, proxyBase: String): String? {
        if (link.startsWith("data:", ignoreCase = true)) return null
        val target = try {
            playlist.resolve(URI(link.trim()))
        } catch (_: Exception) {
            return null
        }
        if (target.host == null) return null

        val sameServer = playlist.host.equals(target.host, ignoreCase = true) &&
            effectivePort(playlist) == effectivePort(target)
        val pathAndQuery = target.rawPath.orEmpty().ifEmpty { "/" } + (target.rawQuery?.let { "?$it" } ?: "")
        val key = target.path.orEmpty().ifEmpty { "/" } + (target.query?.let { "?$it" } ?: "")
        if (!sameServer) {
            rememberTarget("$HOST_PREFIX${target.authority}$key", target.toString())
            return "$proxyBase$HOST_PREFIX${target.rawAuthority}$pathAndQuery"
        }
        rememberTarget(key, target.toString())
        return "$proxyBase$pathAndQuery"
    }

    private fun rememberTarget(key: String, target: String) {
        synchronized(upstreamTargets) {
            upstreamTargets[key] = target
            while (upstreamTargets.size > MAX_UPSTREAM_TARGETS) {
                val eldest = upstreamTargets.keys.firstOrNull() ?: break
                upstreamTargets.remove(eldest)
            }
        }
    }

    private fun effectivePort(uri: URI): Int =
        if (uri.port >= 0) uri.port else if (uri.scheme.equals("https", ignoreCase = true)) 443 else 80

    private fun statusText(code: Int): String = when (code) {
        200 -> "OK"
        206 -> "Partial Content"
        403 -> "Forbidden"
        404 -> "Not Found"
        416 -> "Range Not Satisfiable"
        500 -> "Internal Server Error"
        502 -> "Bad Gateway"
        else -> "Status"
    }

    private fun sendResponse(socket: Socket, statusCode: Int, contentType: String, body: ByteArray) {
        try {
            val writer = socket.getOutputStream()
            val header = "HTTP/1.1 $statusCode ${statusText(statusCode)}\r\n" +
                "Content-Type: $contentType\r\n" +
                "Content-Length: ${body.size}\r\n" +
                "Access-Control-Allow-Origin: *\r\n" +
                "Connection: close\r\n" +
                "\r\n"
            writer.write(header.toByteArray())
            writer.write(body)
            writer.flush()
        } catch (e: Exception) { ErrorHandler.ignore("LocalProxyServer", "best-effort operation failed", e) }
    }
}
