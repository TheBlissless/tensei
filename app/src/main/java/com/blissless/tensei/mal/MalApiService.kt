package com.blissless.tensei.mal

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Base64
import androidx.core.net.toUri
import com.blissless.tensei.BuildConfig
import com.blissless.tensei.network.Endpoints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.time.Duration.Companion.milliseconds

class MalApiService(context: Context) {

    companion object {
        private const val MAL_API_BASE = Endpoints.Mal.API_BASE
        private const val TIMEOUT_MS = 15000

        /** Shortest time between two writes to MAL. */
        private const val WRITE_INTERVAL_MS = 1_000L
    }

    /** Serialize refreshes so parallel syncs cannot rotate/invalidate each other's token. */
    private val tokenRefreshMutex = Mutex()

    /**
     * Lock and time of the last write. The one-way copy between the providers used to sleep for
     * a fixed second after every entry, also after the last one and after entries that were
     * never sent; the pause now sits in front of each write and is shared by all callers.
     */
    private val writeMutex = Mutex()

    @Volatile
    private var lastWriteAt = 0L

    /** Waits, when needed, until [WRITE_INTERVAL_MS] have passed since the last write. */
    private suspend fun paceNextWrite() {
        writeMutex.lock()
        try {
            val now = SystemClock.elapsedRealtime()
            val remaining = WRITE_INTERVAL_MS - (now - lastWriteAt)
            if (lastWriteAt != 0L && remaining > 0) delay(remaining)
            lastWriteAt = SystemClock.elapsedRealtime()
        } finally {
            writeMutex.unlock()
        }
    }

    /**
     * Perform a PUT with urlencoded [formParams], manually following redirects so the
     * Authorization / client-id headers are preserved. HttpURLConnection's built-in redirect
     * following strips Authorization on cross-host redirects, which breaks authenticated PUTs.
     * Returns the final HTTP status code (or -1 if too many redirects).
     */
    private fun execPutWithAuth(url: URL, formParams: String, authHeader: String): Int {
        var currentUrl: URL = url
        repeat(6) {
            val conn = currentUrl.openConnection() as HttpURLConnection
            conn.requestMethod = "PUT"
            conn.doOutput = true
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.setRequestProperty("Authorization", authHeader)
            conn.setRequestProperty("X-MAL-CLIENT-ID", BuildConfig.MAL_CLIENT_ID)
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            try {
                conn.outputStream.use { it.write(formParams.toByteArray(Charsets.UTF_8)) }
            } catch (_: Exception) {
                return@repeat
            }
            val responseCode = conn.responseCode
            if (responseCode in 300..399) {
                val location = conn.getHeaderField("Location")
                if (location.isNullOrBlank()) return responseCode
                currentUrl = URL(currentUrl, location)
            } else {
                if (responseCode !in 200..299) {
                    val err = conn.errorStream?.bufferedReader()?.use { it.readText().take(300) } ?: ""
                    android.util.Log.w("MalApi", "execPutWithAuth HTTP $responseCode for $currentUrl err=$err")
                }
                return responseCode
            }
        }
        return -1
    }

    private val authManager = MalAuthManager(context)

    fun getAuthUrl(clientId: String): Uri {
        val redirectUri = "animescraper://success"

        val codeVerifier = generateCodeVerifier()
        authManager.saveCodeVerifier(codeVerifier)

        // A new random value for every login. The answer of MAL has to carry it back (it is
        // checked where the answer arrives), so that a login started by another app or at
        // another time cannot be completed here. It used to be the same words every time.
        val state = generateCodeVerifier()
        authManager.saveOAuthState(state)

        val scope = "write:users+read:users+profile"

        val url = Endpoints.Mal.AUTH_URL +
                "?response_type=code" +
                "&client_id=$clientId" +
                "&redirect_uri=${URLEncoder.encode(redirectUri, "UTF-8")}" +
                "&state=${URLEncoder.encode(state, "UTF-8")}" +
                "&code_challenge_method=plain" +
                "&code_challenge=$codeVerifier" +
                "&scope=${URLEncoder.encode(scope, "UTF-8")}"

        return url.toUri()
    }

    private fun generateCodeVerifier(): String {
        // 43-128 characters - use alphanumeric only for maximum compatibility
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        return (1..64).map { chars.random() }.joinToString("")
    }

    suspend fun exchangeCodeForToken(code: String, clientId: String, clientSecret: String? = null): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val redirectUri = "animescraper://success"
                val codeVerifier = authManager.getCodeVerifier() ?: return@withContext false

                authManager.clearCodeVerifier()

                val url = URL(Endpoints.Mal.TOKEN_URL)

                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")

                val useClientSecret = !clientSecret.isNullOrBlank()
                if (useClientSecret) {
                    val authString = Base64.encodeToString(
                        "$clientId:$clientSecret".toByteArray(),
                        Base64.NO_WRAP
                    )
                    conn.setRequestProperty("Authorization", "Basic $authString")
                } else {
                    conn.setRequestProperty("X-MAL-CLIENT-ID", clientId)
                }
                conn.connectTimeout = TIMEOUT_MS
                conn.readTimeout = TIMEOUT_MS

                val postData = buildString {
                    append("client_id=$clientId")
                    if (useClientSecret && clientSecret.isNotBlank()) {
                        append("&client_secret=$clientSecret")
                    }
                    append("&grant_type=authorization_code")
                    append("&code=$code")
                    append("&redirect_uri=${URLEncoder.encode(redirectUri, "UTF-8")}")
                    append("&code_verifier=$codeVerifier")
                }

                conn.outputStream.use { it.write(postData.toByteArray()) }

                val responseCode = conn.responseCode

                if (responseCode == HttpURLConnection.HTTP_OK) {
                    val reader = BufferedReader(InputStreamReader(conn.inputStream))
                    val response = reader.readText()
                    reader.close()

                    parseAndSaveToken(response)
                    fetchUserInfo()
                    true
                } else {
                    val errorReader = BufferedReader(InputStreamReader(conn.errorStream))
                    errorReader.close()
                    false
                }
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }

    private fun parseAndSaveToken(response: String) {
        try {
            val root = JSONObject(response)
            val token = root.textOrNull("access_token")
            val tokenType = root.textOrNull("token_type") ?: "Bearer"
            val expiresIn = root.optInt("expires_in", 0)
            val refreshToken = root.textOrNull("refresh_token")

            if (token != null) {
                authManager.saveToken(token, tokenType, expiresIn, refreshToken)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * Exchange the stored refresh token for a fresh access token. MAL access tokens expire
     * (30 days by default) and the app previously never used the refresh token it saved, so
     * every write eventually started failing with HTTP 401 — e.g. syncing a single episode to
     * MAL while every other entry was already in sync.
     */
    suspend fun refreshAccessToken(): Boolean {
        // If another coroutine refreshed while we were waiting, our request was made with an
        // already-stale token; the current header is valid and the caller can simply retry.
        val tokenBefore = authManager.getAuthHeader()
        return tokenRefreshMutex.withLock {
            if (tokenBefore != null && authManager.getAuthHeader() != tokenBefore) {
                android.util.Log.i("MalAuth", "refreshAccessToken: another refresh already updated the token")
                true
            } else {
                withContext(Dispatchers.IO) {
                    val refreshToken = authManager.refreshToken
                    if (refreshToken.isNullOrBlank()) {
                        android.util.Log.w("MalAuth", "refreshAccessToken: no refresh token stored — user must sign in to MAL again")
                        return@withContext false
                    }
                    try {
                        val conn = URL(Endpoints.Mal.TOKEN_URL).openConnection() as HttpURLConnection
                        conn.requestMethod = "POST"
                        conn.doOutput = true
                        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                        conn.setRequestProperty("X-MAL-CLIENT-ID", BuildConfig.MAL_CLIENT_ID)
                        conn.connectTimeout = TIMEOUT_MS
                        conn.readTimeout = TIMEOUT_MS

                        val postData = buildString {
                            append("client_id=${URLEncoder.encode(BuildConfig.MAL_CLIENT_ID, "UTF-8")}")
                            append("&grant_type=refresh_token")
                            append("&refresh_token=${URLEncoder.encode(refreshToken, "UTF-8")}")
                        }
                        conn.outputStream.use { it.write(postData.toByteArray(Charsets.UTF_8)) }

                        val responseCode = conn.responseCode
                        if (responseCode == HttpURLConnection.HTTP_OK) {
                            parseAndSaveToken(conn.inputStream.bufferedReader().use { it.readText() })
                            android.util.Log.i("MalAuth", "refreshAccessToken: access token refreshed")
                            true
                        } else {
                            val err = conn.errorStream?.bufferedReader()?.use { it.readText().take(300) } ?: ""
                            android.util.Log.w("MalAuth", "refreshAccessToken FAILED code=$responseCode err=$err — user must sign in to MAL again")
                            false
                        }
                    } catch (e: Exception) {
                        android.util.Log.w("MalAuth", "refreshAccessToken failed: ${e.message}", e)
                        false
                    }
                }
            }
        }
    }

    /** Refresh proactively when the stored token is known to have expired, then return the header. */
    private suspend fun authHeader(): String? = withContext(Dispatchers.IO) {
        if (authManager.needsRefresh()) {
            android.util.Log.i("MalAuth", "authHeader: access token expired, refreshing before request")
            refreshAccessToken()
        }
        authManager.getAuthHeader()
    }

    /** Authenticated PUT with one forced refresh + retry when MAL answers 401. */
    private suspend fun authenticatedPut(url: URL, formParams: String): Int = withContext(Dispatchers.IO) {
        for (attempt in 0..1) {
            val header = authHeader() ?: return@withContext -3
            paceNextWrite()
            val code = execPutWithAuth(url, formParams, header)
            if (code == 401 && attempt == 0) {
                android.util.Log.w("MalApi", "authenticatedPut: 401 from MAL, refreshing token and retrying once")
                if (refreshAccessToken()) continue
            }
            return@withContext code
        }
        -3
    }

    /** Authenticated DELETE with the same refresh-and-retry behaviour as PUT. */
    private suspend fun authenticatedDelete(url: URL): Int = withContext(Dispatchers.IO) {
        for (attempt in 0..1) {
            val header = authHeader() ?: return@withContext -3
            paceNextWrite()
            try {
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "DELETE"
                conn.setRequestProperty("Authorization", header)
                conn.connectTimeout = TIMEOUT_MS
                conn.readTimeout = TIMEOUT_MS
                val code = conn.responseCode
                if (code == 401 && attempt == 0) {
                    android.util.Log.w("MalApi", "authenticatedDelete: 401 from MAL, refreshing token and retrying once")
                    if (refreshAccessToken()) continue
                }
                return@withContext code
            } catch (e: Exception) {
                android.util.Log.w("MalApi", "authenticatedDelete failed: ${e.message}")
                return@withContext -1
            }
        }
        -3
    }

    private suspend fun fetchUserInfo() {
        val response = makeGetRequest("$MAL_API_BASE/users/@me?fields=name,picture")
        if (response != null) {
            try {
                val user = JSONObject(response)
                val name = user.textOrNull("name")

                if (name != null) {
                    authManager.saveUserInfo(name, user.textOrNull("picture"))
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    suspend fun getAnimeList(status: String? = null): List<MalAnimeListEntry> =
        withContext(Dispatchers.IO) {
            val entries = mutableListOf<MalAnimeListEntry>()
            // Max page size for @me/animelist is 1000. A single large page avoids the known
            // offset-pagination skips (list re-sorts mid-fetch could shift entries across pages).
            val pageSize = 1000
            var offset = 0

            while (true) {
                val fields =
                    "list_status{status,score,num_episodes_watched,updated_at},title,main_picture,num_episodes,alternative_titles,genres"
                var url =
                    "$MAL_API_BASE/users/@me/animelist?fields=$fields&limit=$pageSize&offset=$offset&nsfw=true&sort=list_updated_at"
                if (status != null) {
                    url += "&status=$status"
                }

                var response = makeGetRequest(url)
                if (response == null) {
                    // A transient 429/5xx on one page previously truncated the whole list (the
                    // loop broke and silently returned a partial result). Retry once before giving up.
                    android.util.Log.w("MalList", "getAnimeList page offset=$offset failed (null response), retrying once")
                    delay(1500.milliseconds)
                    response = makeGetRequest(url)
                }
                if (response == null) {
                    android.util.Log.e("MalList", "getAnimeList page offset=$offset failed after retry — list truncated at ${entries.size} entries")
                    break
                }

                try {
                    val items = parseAnimeListResponse(response)
                    android.util.Log.i("MalList", "getAnimeList page offset=$offset returned ${items.size} items (total=${entries.size + items.size})")
                    if (items.isEmpty()) {
                        break
                    }
                    entries.addAll(items)
                    offset += pageSize
                    if (items.size < pageSize) {
                        break
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    break
                }
            }

            android.util.Log.i("MalList", "getAnimeList complete total=${entries.size}")
            entries
        }

    /**
     * Reads the answer of the user list endpoint from the JSON tree, so that a title
     * containing a double quote is kept whole. An entry without a list status is skipped.
     */
    private fun parseAnimeListResponse(jsonStr: String): List<MalAnimeListEntry> {
        val entries = mutableListOf<MalAnimeListEntry>()
        try {
            val data = JSONObject(jsonStr).optJSONArray("data") ?: return entries
            for (i in 0 until data.length()) {
                try {
                    val item = data.optJSONObject(i) ?: continue
                    val node = item.optJSONObject("node") ?: continue
                    val listStatus = item.optJSONObject("list_status") ?: continue
                    val status = listStatus.textOrNull("status") ?: continue
                    val picture = node.optJSONObject("main_picture")
                    entries.add(
                        MalAnimeListEntry(
                            node = MalAnimeNode(
                                id = node.optInt("id", 0),
                                title = node.textOrNull("title") ?: "Unknown",
                                main_picture = MalPicture(
                                    medium = picture?.textOrNull("medium"),
                                    large = picture?.textOrNull("large")
                                ),
                                num_episodes = node.optInt("num_episodes", 0),
                                alternative_titles = node.optJSONObject("alternative_titles")
                                    ?.textOrNull("en")?.let { MalAlternativeTitles(en = it) },
                                genres = genresOf(node)
                            ),
                            list_status = MalListStatus(
                                status = status,
                                score = listStatus.optInt("score", 0),
                                num_episodes_watched = listStatus.optInt("num_episodes_watched", 0),
                                updated_at = listStatus.textOrNull("updated_at")
                            )
                        )
                    )
                } catch (_: Exception) {
                    // skip malformed entries
                }
            }
        } catch (_: Exception) {
        }
        return entries
    }

    /** A text field of a JSON object, or null when it is missing, null or blank. */
    private fun JSONObject.textOrNull(key: String): String? =
        optString(key, "").takeIf { it.isNotBlank() }

    /** The names in the `genres` array of a list entry. */
    private fun genresOf(node: JSONObject): List<String> {
        val genres = node.optJSONArray("genres") ?: return emptyList()
        val names = mutableListOf<String>()
        for (i in 0 until genres.length()) {
            genres.optJSONObject(i)?.textOrNull("name")?.let(names::add)
        }
        return names
    }

    suspend fun getMangaList(status: String? = null): List<MalMangaListEntry> =
        withContext(Dispatchers.IO) {
            val entries = mutableListOf<MalMangaListEntry>()
            // Max page size for @me/mangalist is 1000 — single large page sidesteps offset shifts.
            val pageSize = 1000
            var offset = 0

            while (true) {
                val fields =
                    "list_status{status,score,num_chapters_read,num_volumes_read,updated_at},title,main_picture,num_chapters,num_volumes,alternative_titles,status,genres"
                var url =
                    "$MAL_API_BASE/users/@me/mangalist?fields=$fields&limit=$pageSize&offset=$offset&nsfw=true&sort=list_updated_at"
                if (status != null) {
                    url += "&status=$status"
                }

                var response = makeGetRequest(url)
                if (response == null) {
                    android.util.Log.w("MalList", "getMangaList page offset=$offset failed (null response), retrying once")
                    delay(1500.milliseconds)
                    response = makeGetRequest(url)
                }
                if (response == null) {
                    android.util.Log.e("MalList", "getMangaList page offset=$offset failed after retry — list truncated at ${entries.size} entries")
                    break
                }

                try {
                    val items = parseMangaListResponse(response)
                    android.util.Log.i("MalList", "getMangaList page offset=$offset returned ${items.size} items (total=${entries.size + items.size})")
                    if (items.isEmpty()) {
                        break
                    }
                    entries.addAll(items)
                    offset += pageSize
                    if (items.size < pageSize) {
                        break
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    break
                }
            }

            android.util.Log.i("MalList", "getMangaList complete total=${entries.size}")
            entries
        }

    // ─── MAL website list-loader (load.json) ──────────────────────────────────
    //
    // The myanimelist.net "list" screens expose a JSON array (one object per entry) whose shape
    // differs from the /v2 API: statuses are numeric and media ids are prefixed (anime_id/manga_id).
    // We reuse the typed models (MalAnimeListEntry/MalMangaListEntry) so the cross-provider sync can
    // consume the same data, mapping numeric status to the MAL string status used everywhere else.

    private fun getMalUsername(): String? =
        authManager.userInfo.value?.name?.takeIf { it.isNotBlank() }

    /**
     * GET against a myanimelist.net site URL. Unlike [makeGetRequest] (which targets the /v2 API),
     * the site's load.json does not take the X-MAL-CLIENT-ID header; we still send the bearer token
     * when available. Returns the raw body on HTTP 200, otherwise null.
     */
    private suspend fun makeWebGetRequest(path: String): String? {
        return try {
            val conn = URL(path).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.instanceFollowRedirects = true
            authHeader()?.let { conn.setRequestProperty("Authorization", it) }
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            val responseCode = conn.responseCode
            if (responseCode == HttpURLConnection.HTTP_OK) {
                BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            } else {
                null
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Fetch the full MAL anime list from the website load.json endpoint using the logged-in
     * username. Returns empty if we cannot determine the username or the request fails.
     */
    suspend fun getAnimeListFromWeb(): List<MalAnimeListEntry> = withContext(Dispatchers.IO) {
        val username = getMalUsername() ?: return@withContext emptyList()
        val entries = mutableListOf<MalAnimeListEntry>()
        var offset = 0
        val pageSize = 300
        var guard = 0
        while (guard < 100) {
            val url = "https://myanimelist.net/animelist/$username/load.json?status=7&offset=$offset&limit=$pageSize"
            val response = makeWebGetRequest(url) ?: break
            val page = parseMalWebAnimeList(response)
            if (page.isEmpty()) break
            entries.addAll(page)
            offset += pageSize
            guard++
        }
        entries
    }

    /**
     * Fetch the full MAL manga list from the website load.json endpoint (mangalist variant).
     */
    suspend fun getMangaListFromWeb(): List<MalMangaListEntry> = withContext(Dispatchers.IO) {
        val username = getMalUsername() ?: return@withContext emptyList()
        val entries = mutableListOf<MalMangaListEntry>()
        var offset = 0
        val pageSize = 300
        var guard = 0
        while (guard < 100) {
            val url = "https://myanimelist.net/mangalist/$username/load.json?status=7&offset=$offset&limit=$pageSize"
            val response = makeWebGetRequest(url) ?: break
            val page = parseMalWebMangaList(response)
            if (page.isEmpty()) break
            entries.addAll(page)
            offset += pageSize
            guard++
        }
        entries
    }

    /**
     * Fetch from the website load.json, falling back to the /v2 API whenever the site request
     * yields nothing (e.g. list not public or username unavailable).
     */
    suspend fun getAnimeListWithWeb(): List<MalAnimeListEntry> =
        getAnimeListFromWeb().ifEmpty { getAnimeList() }

    suspend fun getMangaListWithWeb(): List<MalMangaListEntry> =
        getMangaListFromWeb().ifEmpty { getMangaList() }

    private fun parseMalWebAnimeList(jsonStr: String): List<MalAnimeListEntry> {
        val entries = mutableListOf<MalAnimeListEntry>()
        try {
            val array = JSONArray(jsonStr)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optInt("anime_id", 0)
                if (id <= 0) continue
                val statusNum = obj.optInt("status", -1)
                val status = malAnimeStatusFromNum(statusNum)
                entries.add(
                    MalAnimeListEntry(
                        node = MalAnimeNode(
                            id = id,
                            title = obj.optString("anime_title", "Unknown"),
                            num_episodes = obj.optInt("anime_num_episodes", 0)
                        ),
                        list_status = MalListStatus(
                            status = status,
                            score = obj.optInt("score", 0),
                            num_episodes_watched = obj.optInt("num_watched_episodes", 0)
                        )
                    )
                )
            }
        } catch (_: Exception) {
        }
        return entries
    }

    private fun parseMalWebMangaList(jsonStr: String): List<MalMangaListEntry> {
        val entries = mutableListOf<MalMangaListEntry>()
        try {
            val array = JSONArray(jsonStr)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optInt("manga_id", 0)
                if (id <= 0) continue
                val statusNum = obj.optInt("status", -1)
                val status = malMangaStatusFromNum(statusNum)
                entries.add(
                    MalMangaListEntry(
                        node = MalMangaNode(
                            id = id,
                            title = obj.optString("manga_title", "Unknown"),
                            num_chapters = obj.optInt("manga_num_chapters", 0),
                            num_volumes = obj.optInt("manga_num_volumes", 0)
                        ),
                        list_status = MalMangaListStatus(
                            status = status,
                            score = obj.optInt("score", 0),
                            // MAL's website "load.json" manga list uses "num_read_chapters"
                            // (NOT the /v2 API name "num_chapters_read"). Reading the wrong
                            // field defaulted to 0, which made every reading entry look like
                            // 0 chapters and spuriously re-pushed progress on every sync.
                            num_chapters_read = obj.optInt("num_read_chapters", 0),
                            // The website list reports updated_at as Unix seconds.
                            updated_at = obj.opt("updated_at")?.toString()
                        )
                    )
                )
            }
        } catch (_: Exception) {
        }
        return entries
    }

    /** MAPS numeric MAL anime list status → MAL string status used by the /v2 API. */
    private fun malAnimeStatusFromNum(status: Int): String? = when (status) {
        1 -> "watching"
        2 -> "completed"
        3 -> "on_hold"
        4 -> "dropped"
        6 -> "plan_to_watch"
        else -> null
    }

    /** MAPS numeric MAL manga list status → MAL string status used by the /v2 API. */
    private fun malMangaStatusFromNum(status: Int): String? = when (status) {
        1 -> "reading"
        2 -> "completed"
        3 -> "on_hold"
        4 -> "dropped"
        6 -> "plan_to_read"
        else -> null
    }

    /** Reads the manga list the same way as [parseAnimeListResponse]. */
    private fun parseMangaListResponse(jsonStr: String): List<MalMangaListEntry> {
        val entries = mutableListOf<MalMangaListEntry>()
        try {
            val data = JSONObject(jsonStr).optJSONArray("data") ?: return entries
            for (i in 0 until data.length()) {
                try {
                    val item = data.optJSONObject(i) ?: continue
                    val node = item.optJSONObject("node") ?: continue
                    val listStatus = item.optJSONObject("list_status") ?: continue
                    val status = listStatus.textOrNull("status") ?: continue
                    val picture = node.optJSONObject("main_picture")
                    entries.add(
                        MalMangaListEntry(
                            node = MalMangaNode(
                                id = node.optInt("id", 0),
                                title = node.textOrNull("title") ?: "Unknown",
                                main_picture = MalPicture(
                                    medium = picture?.textOrNull("medium"),
                                    large = picture?.textOrNull("large")
                                ),
                                num_chapters = node.optInt("num_chapters", 0),
                                num_volumes = node.optInt("num_volumes", 0),
                                alternative_titles = node.optJSONObject("alternative_titles")
                                    ?.textOrNull("en")?.let { MalAlternativeTitles(en = it) },
                                // The publishing status, a field of the manga itself.
                                status = node.textOrNull("status"),
                                genres = genresOf(node)
                            ),
                            list_status = MalMangaListStatus(
                                status = status,
                                score = listStatus.optInt("score", 0),
                                num_chapters_read = listStatus.optInt("num_chapters_read", 0),
                                updated_at = listStatus.textOrNull("updated_at")
                            )
                        )
                    )
                } catch (_: Exception) {
                    // skip malformed entries
                }
            }
        } catch (_: Exception) {
        }
        return entries
    }

    suspend fun updateAnimeStatus(animeId: Int, status: String?, score: Int? = null, episodesWatched: Int? = null): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val url = URL("$MAL_API_BASE/anime/$animeId/my_list_status")

                val params = mutableListOf<String>()
                status?.let { params.add("status=$it") }
                score?.let { params.add("score=$it") }
                episodesWatched?.let { params.add("num_watched_episodes=$it") }

                if (params.isEmpty()) {
                    return@withContext false
                }

                val responseCode = authenticatedPut(url, params.joinToString("&"))

                if (responseCode != HttpURLConnection.HTTP_OK && responseCode != 201) {
                    android.util.Log.w("MalApi", "updateAnimeStatus FAILED animeId=$animeId code=$responseCode")
                } else {
                }

                responseCode == HttpURLConnection.HTTP_OK || responseCode == 201
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }

    suspend fun deleteAnimeFromList(animeId: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val url = URL("$MAL_API_BASE/anime/$animeId/my_list_status")
            val responseCode = authenticatedDelete(url)
            responseCode == HttpURLConnection.HTTP_OK || responseCode == HttpURLConnection.HTTP_NOT_FOUND
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    // ─── Manga (via MAL /manga/{id}/my_list_status) ────────────────────────────

    /**
     * Update a manga's status/score/chapter progress on MAL. Status is in MAL form
     * (reading, plan_to_read, completed, on_hold, dropped). Params use the manga
     * endpoint with num_chapters_read.
     */
    suspend fun updateMangaStatus(
        malMangaId: Int,
        status: String? = null,
        score: Int? = null,
        chaptersRead: Int? = null
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val url = URL("$MAL_API_BASE/manga/$malMangaId/my_list_status")

            val params = mutableListOf<String>()
            status?.let { params.add("status=$it") }
            score?.let { params.add("score=$it") }
            chaptersRead?.let { params.add("num_chapters_read=$it") }

            if (params.isEmpty()) {
                return@withContext false
            }

            val responseCode = authenticatedPut(url, params.joinToString("&"))

            if (responseCode != HttpURLConnection.HTTP_OK && responseCode != 201) {
                android.util.Log.w("MalApi", "updateMangaStatus FAILED mangaId=$malMangaId code=$responseCode")
            } else {
            }

            responseCode == HttpURLConnection.HTTP_OK || responseCode == 201
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun deleteMangaFromList(malMangaId: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val url = URL("$MAL_API_BASE/manga/$malMangaId/my_list_status")
            val responseCode = authenticatedDelete(url)
            responseCode == HttpURLConnection.HTTP_OK || responseCode == HttpURLConnection.HTTP_NOT_FOUND
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    private suspend fun makeGetRequest(path: String): String? = withContext(Dispatchers.IO) {
        for (attempt in 0..1) {
            val authHeader = authHeader() ?: return@withContext null
            try {
                val conn = URL(path).openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.setRequestProperty("Authorization", authHeader)
                conn.setRequestProperty("X-MAL-CLIENT-ID", BuildConfig.MAL_CLIENT_ID)
                conn.connectTimeout = TIMEOUT_MS
                conn.readTimeout = TIMEOUT_MS

                val responseCode = conn.responseCode
                if (responseCode == HttpURLConnection.HTTP_OK) {
                    return@withContext conn.inputStream.bufferedReader().use { it.readText() }
                }
                if (responseCode == 401 && attempt == 0) {
                    android.util.Log.w("MalList", "makeGetRequest: 401 from MAL, refreshing token and retrying once")
                    if (refreshAccessToken()) continue
                }
                val err = conn.errorStream?.bufferedReader()?.use { it.readText().take(200) } ?: ""
                android.util.Log.w("MalList", "makeGetRequest HTTP $responseCode for $path err=$err")
                return@withContext null
            } catch (e: Exception) {
                android.util.Log.w("MalList", "makeGetRequest failed: ${e.message}")
                return@withContext null
            }
        }
        null
    }

    /**
     * Search the official MAL API (v2 /anime?q=) for an anime by title. Returns the MAL id of
     * the best-scoring title match, or null when nothing matches. Uses only the X-MAL-CLIENT-ID
     * header (no user token), so it works for anonymous searches too.
     */
    suspend fun searchAnimeByTitle(title: String): Int? = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return@withContext null
        try {
            val encoded = URLEncoder.encode(cleanTitle, "UTF-8")
            val url = "$MAL_API_BASE/anime?q=$encoded&limit=5&fields=alternative_titles,start_date"
            val response = try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.setRequestProperty("X-MAL-CLIENT-ID", BuildConfig.MAL_CLIENT_ID)
                conn.connectTimeout = TIMEOUT_MS
                conn.readTimeout = TIMEOUT_MS
                val code = conn.responseCode
                if (code == HttpURLConnection.HTTP_OK) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    android.util.Log.i("MalSearch", "searchAnimeByTitle HTTP $code rawLen=${body.length} preview=${body.take(160)}")
                    body
                } else {
                    val err = conn.errorStream?.bufferedReader()?.use { it.readText().take(160) } ?: ""
                    android.util.Log.w("MalSearch", "searchAnimeByTitle HTTP $code err=$err")
                    null
                }
            } catch (e: Exception) {
                android.util.Log.w("MalSearch", "searchAnimeByTitle request failed: ${e.message}")
                null
            } ?: return@withContext null
            val root = JSONObject(response)
            val data = root.optJSONArray("data") ?: return@withContext null
            val normalized = cleanTitle.lowercase()
            var bestId: Int? = null
            var bestScore = -1
            for (i in 0 until data.length()) {
                val node = data.optJSONObject(i)?.optJSONObject("node") ?: continue
                val id = node.optInt("id", 0)
                if (id == 0) continue
                var score = 0
                val hitTitle = node.optString("title", "")
                if (hitTitle.isNotBlank()) {
                    val nt = hitTitle.lowercase()
                    if (nt == normalized) score = 100
                    else if (nt.contains(normalized) || normalized.contains(nt)) score = 50
                }
                val altTitles = node.optJSONObject("alternative_titles")
                if (altTitles != null) {
                    val candidates = mutableListOf<String>().apply {
                        altTitles.optString("en", "").takeIf { it.isNotBlank() }?.let { add(it) }
                        altTitles.optString("ja", "").takeIf { it.isNotBlank() }?.let { add(it) }
                        val synonyms = altTitles.optJSONArray("synonyms")
                        if (synonyms != null) {
                            for (s in 0 until synonyms.length()) add(synonyms.optString(s))
                        }
                    }
                    for (t in candidates) {
                        val nt = t.lowercase()
                        if (nt == normalized) score = maxOf(score, 100)
                        else if (nt.contains(normalized) || normalized.contains(nt)) score = maxOf(score, 50)
                    }
                }
                if (score > bestScore) { bestScore = score; bestId = id }
            }
            android.util.Log.i("MalSearch", "searchAnimeByTitle '$title' bestScore=$bestScore malId=$bestId (hits=${data.length()})")
            bestId
        } catch (e: Exception) {
            android.util.Log.w("MalSearch", "searchAnimeByTitle failed: ${e.message}")
            null
        }
    }

    fun getAuthManager() = authManager
}

