package com.blissless.tensei.data.anime

import com.blissless.tensei.data.cache.invalidateUserCache
import com.blissless.tensei.data.models.MangaActivityNode
import com.blissless.tensei.data.models.ProfileActivityBundleResponse
import com.blissless.tensei.data.models.ProfileBundleResponse
import com.blissless.tensei.data.models.SimpleActivityEntry
import com.blissless.tensei.data.models.SimpleActivityResponse
import com.blissless.tensei.data.models.UserActivity
import com.blissless.tensei.data.models.UserFavoritesResponse
import com.blissless.tensei.util.ErrorHandler

// AniList mutations (progress/status/score/delete) and user activity +

suspend fun AnimeRepository.updateProgress(mediaId: Int, progress: Int): Boolean {
    val query = $$"""
        mutation ($mediaId: Int, $progress: Int) {
            SaveMediaListEntry(mediaId: $mediaId, progress: $progress) {
                id
                progress
            }
        }
    """.trimIndent()
    val ok = graphqlMutation(query, mapOf("mediaId" to mediaId, "progress" to progress)) != null
    if (ok) invalidateUserSideCaches()
    return ok
}

suspend fun AnimeRepository.updateStatus(mediaId: Int, status: String, progress: Int? = null, score: Int? = null): Boolean {
    val query = $$"""
        mutation ($mediaId: Int, $status: MediaListStatus$${if (progress != null) $$", $progress: Int" else ""}$${if (score != null) $$", $score: Float" else ""}) {
            SaveMediaListEntry(mediaId: $mediaId, status: $status$${if (progress != null) $$", progress: $progress" else ""}$${if (score != null) $$", score: $score" else ""}) {
                id
                status
                score
            }
        }
    """.trimIndent()
    val variables = mutableMapOf<String, Any?>("mediaId" to mediaId, "status" to status)
    if (progress != null) variables["progress"] = progress
    if (score != null) variables["score"] = score
    val ok = graphqlMutation(query, variables) != null
    if (ok) invalidateUserSideCaches()
    return ok
}

suspend fun AnimeRepository.deleteListEntry(entryId: Int): Boolean {
    val query = $$"""
        mutation ($id: Int) {
            DeleteMediaListEntry(id: $id) {
                deleted
            }
        }
    """.trimIndent()
    val ok = graphqlMutation(query, mapOf("id" to entryId)) != null
    if (ok) invalidateUserSideCaches()
    return ok
}

suspend fun AnimeRepository.updateScore(mediaId: Int, score: Int): Boolean {
    val query = $$"""
        mutation ($mediaId: Int, $score: Float) {
            SaveMediaListEntry(mediaId: $mediaId, score: $score) {
                id
                score
            }
        }
    """.trimIndent()
    val ok = graphqlMutation(query, mapOf("mediaId" to mediaId, "score" to score)) != null
    if (ok) invalidateUserSideCaches()
    return ok
}

/**
 * After a successful list/favorite mutation, only the USER-specific caches are stale.
 * The old behavior wiped the whole GraphQL client cache, which also threw away every
 * cached PUBLIC response (explore rows, detail pages, search results) and forced the
 * app to re-download them — a large share of the wasted AniList request budget that
 * caused rate limiting. Public data is unaffected by the user's own mutations.
 */
private fun AnimeRepository.invalidateUserSideCaches() {
    cacheManager.invalidateUserCache()
    graphQLClient.invalidateUserQueries()
}
// ============================================
// Stream Operations
// ============================================
// ============================================
// TMDB Operations
// ============================================
// TMDB episode fetching logic — implementations live in AnimeRepositoryTmdbExt.kt
// (suspend fun fetchTmdbEpisodes, searchTmdb, fetchTvDetails, fetchSeason,
//  buildEpisodesFromPool, calculateEpisodeOffset, calculateRecursiveOffset,
//  getPrequelEpisodesSum, fetchEpisodeOffsetFromAniwatch,
//  findTmdbEpisodeOffsetByTitle, wordOverlapScore, findBestMatch,
//  normalizeTitle, detectFormatFromTitle, extractBaseTitle)

suspend fun AnimeRepository.fetchUserActivity(userId: Int, perPage: Int = 50): List<UserActivity>? {
    val query = $$"""
        query ($userId: Int) {
            Page(page: 1, perPage: $$perPage) {
                activities(userId: $userId, type: ANIME_LIST, sort: ID_DESC) {
                    ... on ListActivity {
                        createdAt
                        status
                        progress
                        media {
                            id
                            idMal
                            title { romaji english }
                            coverImage { extraLarge }
                        }
                    }
                }
            }
        }
    """.trimIndent()
    return graphqlRequest(query, mapOf("userId" to userId))?.let {
        try {
            val data = json.decodeFromString<SimpleActivityResponse>(it)
            mapSimpleActivities(data.data.Page.activities)
        } catch (e: Exception) { ErrorHandler.report("AnimeRepository", "operation failed, returning null", e); null }
    }
}

private fun mapSimpleActivities(activities: List<SimpleActivityEntry>): List<UserActivity> =
    activities.mapIndexedNotNull { index, activity ->
        if (activity.media != null) {
            UserActivity(
                id = index,
                type = "ANIME_LIST",
                status = activity.status ?: "",
                progress = activity.progress,
                createdAt = activity.createdAt,
                mediaId = activity.media.id,
                mediaIdMal = activity.media.idMal,
                mediaTitle = activity.media.title.romaji ?: activity.media.title.english
                ?: "Unknown",
                mediaTitleEnglish = activity.media.title.english,
                mediaCover = activity.media.coverImage?.extraLarge ?: "",
                episodes = null,
                averageScore = null,
                year = null
            )
        } else null
    }

data class ProfileActivityBundle(
    val anime: List<UserActivity>,
    val manga: List<MangaActivityNode>,
)

/**
 * Fetches Viewer profile, anime & manga stats, and anime & manga favorites in a
 * single GraphQL request (replacing 5 separate AniList calls).
 */
suspend fun AnimeRepository.fetchUserProfileBundle(): ProfileBundleResponse? {
    val query = """
        query {
            Viewer {
                id
                name
                about
                avatar { medium large }
                bannerImage
                siteUrl
                createdAt
                statistics {
                    anime {
                        count
                        episodesWatched
                        minutesWatched
                        meanScore
                    }
                    manga {
                        count
                        chaptersRead
                        volumesRead
                        meanScore
                    }
                }
                favourites {
                    anime(page: 1, perPage: 30) {
                        nodes {
                            id
                            idMal
                            title { romaji english }
                            coverImage { extraLarge }
                            episodes
                            averageScore
                            genres
                            seasonYear
                            format
                            status
                        }
                    }
                    manga(page: 1, perPage: 30) {
                        nodes {
                            id
                            idMal
                            title { romaji english }
                            coverImage { extraLarge large }
                            format
                            status
                            startDate { year }
                            chapters
                            averageScore
                            siteUrl
                        }
                    }
                }
            }
        }
    """.trimIndent()
    val token = userPreferences.authToken.value ?: return null
    val raw = graphQLClient.execute(
        query = query,
        variables = emptyMap(),
        requiresAuth = true,
        authToken = token,
        fallbackAuthToken = userPreferences.secondaryAuthToken.value,
        clientIds = CLIENT_IDS,
        useCache = true,
        cacheDurationMs = 5 * 60_000L,
        parser = { it }
    ).data ?: return null
    return try {
        json.decodeFromString<ProfileBundleResponse>(raw)
    } catch (e: Exception) {
        ErrorHandler.report("AnimeRepository", "profile bundle parse failed", e)
        null
    }
}

/**
 * Fetches both anime and manga activity feeds in a single GraphQL request via
 * aliases (replacing 2 separate AniList calls).
 */
suspend fun AnimeRepository.fetchUserActivityBundle(userId: Int, perPage: Int = 50): ProfileActivityBundle? {
    val query = $$"""
        query ($userId: Int) {
            animeActivity: Page(page: 1, perPage: $$perPage) {
                activities(userId: $userId, type: ANIME_LIST, sort: ID_DESC) {
                    ... on ListActivity {
                        createdAt
                        status
                        progress
                        media {
                            id
                            idMal
                            title { romaji english }
                            coverImage { extraLarge }
                        }
                    }
                }
            }
            mangaActivity: Page(page: 1, perPage: $$perPage) {
                activities(userId: $userId, type: MANGA_LIST, sort: ID_DESC) {
                    ... on ListActivity {
                        id
                        createdAt
                        status
                        progress
                        media {
                            id
                            idMal
                            title { romaji english }
                            coverImage { large }
                            chapters
                            siteUrl
                        }
                    }
                }
            }
        }
    """.trimIndent()
    val token = userPreferences.authToken.value ?: return null
    val raw = graphQLClient.execute(
        query = query,
        variables = mapOf("userId" to userId),
        requiresAuth = true,
        authToken = token,
        fallbackAuthToken = userPreferences.secondaryAuthToken.value,
        clientIds = CLIENT_IDS,
        useCache = true,
        cacheDurationMs = 5 * 60_000L,
        parser = { it }
    ).data ?: return null
    return try {
        val data = json.decodeFromString<ProfileActivityBundleResponse>(raw).data
        ProfileActivityBundle(
            anime = mapSimpleActivities(data.animeActivity?.activities.orEmpty()),
            manga = data.mangaActivity?.activities.orEmpty(),
        )
    } catch (e: Exception) {
        ErrorHandler.report("AnimeRepository", "activity bundle parse failed", e)
        null
    }
}

suspend fun AnimeRepository.fetchUserFavorites(userId: Int): UserFavoritesResponse? {
    val query = $$"""
        query ($userId: Int) {
            User(id: $userId) {
                favourites {
                    anime(page: 1, perPage: 30) {
                        nodes {
                            id
                            idMal
                            title { romaji english }
                            coverImage { extraLarge }
                            episodes
                            averageScore
                            genres
                            seasonYear
                            format
                            status
                        }
                    }
                }
            }
        }
    """.trimIndent()
    // Favourites are per-user mutable state, but "never cache" made EVERY app open hit
    // AniList for them. A 5-minute TTL is safe now: favorite mutations invalidate the
    // user-query cache (see invalidateUserSideCaches), so in-app toggles are always
    // reflected immediately — the TTL only skips the redundant refetch when the app is
    // re-opened within 5 minutes. Changes made outside the app appear within 5 minutes.
    val token = userPreferences.authToken.value ?: return null
    val raw = graphQLClient.execute(
        query = query,
        variables = mapOf("userId" to userId),
        requiresAuth = true,
        authToken = token,
        fallbackAuthToken = userPreferences.secondaryAuthToken.value,
        clientIds = CLIENT_IDS,
        useCache = true,
        cacheDurationMs = 5 * 60_000L, // short TTL — see comment above
        parser = { it }
    ).data ?: return null
    return try {
        json.decodeFromString<UserFavoritesResponse>(raw)
    } catch (_: Exception) {
        null
    }
}

suspend fun AnimeRepository.toggleAniListFavorite(mediaId: Int): Boolean {
    val mutation = $$"""
        mutation ($mediaId: Int) {
            ToggleFavourite(animeId: $mediaId) {
                anime { nodes { id } }
            }
        }
    """.trimIndent()
    val success = graphqlMutation(mutation, mapOf("mediaId" to mediaId)) != null
    if (success) invalidateUserSideCaches()
    return success
}

suspend fun AnimeRepository.addAniListFavorite(mediaId: Int): Boolean {
    val mutation = $$"""
        mutation ($mediaId: Int) {
            ToggleFavourite(animeId: $mediaId) {
                anime { nodes { id } }
            }
        }
    """.trimIndent()
    // Check if already favorited first. CRITICAL: this check must NOT use the cached
    // graphqlRequest path (which caches user data for 1 hour). A cached isFavourite:false
    // from a previous check would make the early return fire and skip the mutation — so
    // a user who favorited then immediately unfavorited would have the un-favorite silently
    // dropped (the cached response still said isFavourite:false from before the first toggle).
    // The check is the same authed query but with useCache = false to always hit AniList.
    val checkQuery = $$"""
        query ($mediaId: Int) {
            Media(id: $mediaId) {
                id
                isFavourite
            }
        }
    """.trimIndent()
    val token = userPreferences.authToken.value
    val checkResult = if (token != null) {
        graphQLClient.execute(
            query = checkQuery,
            variables = mapOf("mediaId" to mediaId),
            requiresAuth = true,
            authToken = token,
            fallbackAuthToken = userPreferences.secondaryAuthToken.value,
            clientIds = CLIENT_IDS,
            useCache = false, // Bypass cache — isFavourite is per-user state that changes
            parser = { it }
        ).data
    } else null
    if (checkResult?.contains("\"isFavourite\":true") == true || checkResult?.contains("\"isFavourite\": true") == true) {
        return true // Already favorited
    }
    val success = graphqlMutation(mutation, mapOf("mediaId" to mediaId)) != null
    if (success) invalidateUserSideCaches()
    return success
}

suspend fun AnimeRepository.removeAniListFavorite(mediaId: Int): Boolean {
    val mutation = $$"""
        mutation ($mediaId: Int) {
            ToggleFavourite(animeId: $mediaId) {
                anime { nodes { id } }
            }
        }
    """.trimIndent()
    // Check if not favorited first. CRITICAL: this check must NOT use the cached
    // graphqlRequest path (which caches user data for 1 hour). A cached isFavourite:false
    // from a previous check would make the early return fire and skip the mutation — so
    // a user who favorited then immediately unfavorited would have the un-favorite silently
    // dropped (the cached response still said isFavourite:false from before the first toggle,
    // so the code would think "already not favorited" and skip the actual removeAniListFavorite
    // mutation, leaving the favorite stuck on the user's AniList account).
    // The check is the same authed query but with useCache = false to always hit AniList.
    val checkQuery = $$"""
        query ($mediaId: Int) {
            Media(id: $mediaId) {
                id
                isFavourite
            }
        }
    """.trimIndent()
    val token = userPreferences.authToken.value
    val checkResult = if (token != null) {
        graphQLClient.execute(
            query = checkQuery,
            variables = mapOf("mediaId" to mediaId),
            requiresAuth = true,
            authToken = token,
            fallbackAuthToken = userPreferences.secondaryAuthToken.value,
            clientIds = CLIENT_IDS,
            useCache = false, // Bypass cache — isFavourite is per-user state that changes
            parser = { it }
        ).data
    } else null
    if (checkResult?.contains("\"isFavourite\":false") == true || checkResult?.contains("\"isFavourite\": false") == true) {
        return true // Already not favorited
    }
    val success = graphqlMutation(mutation, mapOf("mediaId" to mediaId)) != null
    if (success) invalidateUserSideCaches()
    return success
}

suspend fun AnimeRepository.toggleAniListFavorite(mediaId: Int, addFavorite: Boolean): Boolean {
    if (addFavorite) {
        // Check if already favorited. CRITICAL: bypass the cache (same bug as
        // addAniListFavorite / removeAniListFavorite — the isFavourite field is per-user
        // state that changes, so the cached graphqlRequest path can return a stale
        // isFavourite:false from before a previous toggle, making the early return fire
        // and skip the mutation entirely).
        val checkQuery = $$"""
            query ($mediaId: Int) {
                Media(id: $mediaId) {
                    id
                    isFavourite
                }
            }
        """.trimIndent()
        val token = userPreferences.authToken.value
        val checkResult = if (token != null) {
            graphQLClient.execute(
                query = checkQuery,
                variables = mapOf("mediaId" to mediaId),
                requiresAuth = true,
                authToken = token,
                fallbackAuthToken = userPreferences.secondaryAuthToken.value,
                clientIds = CLIENT_IDS,
                useCache = false, // Bypass cache — isFavourite is per-user state that changes
                parser = { it }
            ).data
        } else null
        if (checkResult?.contains("\"isFavourite\":true") == true || checkResult?.contains("\"isFavourite\": true") == true) {
            return true // Already favorited
        }
    }
    val mutation = $$"""
        mutation ($mediaId: Int) {
            ToggleFavourite(animeId: $mediaId) {
                anime { nodes { id } }
            }
        }
    """.trimIndent()
    val success = graphqlMutation(mutation, mapOf("mediaId" to mediaId)) != null
    if (success) invalidateUserSideCaches()
    return success
}
