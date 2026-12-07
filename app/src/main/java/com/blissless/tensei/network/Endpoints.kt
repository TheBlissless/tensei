package com.blissless.tensei.network

/**
 * Centralized registry of all external API endpoints and service URLs used
 * across the app.
 *
 * Extracted from hardcoded strings scattered throughout the codebase.
 * Benefits:
 *   - One place to update when an endpoint changes
 *   - Easier to spot drift between environments (prod/staging)
 *   - Removes magic strings from business logic
 *
 * Usage:
 *   URL(Endpoints.Tmdb.searchTv(encodedTitle))
 *   URL(Endpoints.AniList.GRAPHQL)
 *
 * Note: Some URLs are constructed dynamically (e.g. with path parameters).
 * For these, a helper function is provided that returns the full URL string.
 */
object Endpoints {

    /**
     * AniList GraphQL API and web app.
     * Used for: anime metadata, user lists, favorites, activity feed.
     */
    object AniList {
        /** GraphQL endpoint for all AniList queries and mutations. */
        const val GRAPHQL = "https://graphql.anilist.co"

        /** OAuth authorization URL (client-side token flow). */
        fun authUrl(clientId: String): String =
            "https://anilist.co/api/v2/oauth/authorize?client_id=$clientId&response_type=token"

        /** Public web URL for an anime page (used in share/copy dialogs). */
        fun animePageUrl(id: Int): String = "https://anilist.co/anime/$id"

        /** Public web URL for a character page. */
        fun characterPageUrl(id: Int): String = "https://anilist.co/character/$id"

        /** Public web URL for a staff member page. */
        fun staffPageUrl(id: Int): String = "https://anilist.co/staff/$id"

        /** Favicon used on the login button (loaded by Coil). */
        const val FAVICON = "https://anilist.co/img/icons/favicon-32x32.png"
    }

    /**
     * MyAnimeList (MAL) REST API and OAuth endpoints.
     * Used for: alternate anime tracker, user lists, favorites.
     */
    object Mal {
        /** REST API base for all MAL v2 endpoints. */
        const val API_BASE = "https://api.myanimelist.net/v2"

        /** OAuth 2.0 authorization URL (PKCE flow). */
        const val AUTH_URL = "https://myanimelist.net/v1/oauth2/authorize"

        /** OAuth 2.0 token exchange URL. */
        const val TOKEN_URL = "https://myanimelist.net/v1/oauth2/token"

        /** Favicon used on the login button (loaded by Coil). */
        const val FAVICON = "https://cdn.myanimelist.net/images/favicon.ico"

        /** Anime search fallback used when the AniList API is unavailable. */
        fun searchAnimeUrl(query: String, limit: Int, offset: Int, fields: String): String {
            val encodedQuery = java.net.URLEncoder.encode(query, "UTF-8")
            val encodedFields = java.net.URLEncoder.encode(fields, "UTF-8")
            return "$API_BASE/anime?q=$encodedQuery&limit=$limit&offset=$offset&fields=$encodedFields"
        }

        /** Manga search fallback used when the AniList API is unavailable. */
        fun searchMangaUrl(query: String, limit: Int, offset: Int, fields: String): String {
            val encodedQuery = java.net.URLEncoder.encode(query, "UTF-8")
            val encodedFields = java.net.URLEncoder.encode(fields, "UTF-8")
            return "$API_BASE/manga?q=$encodedQuery&limit=$limit&offset=$offset&fields=$encodedFields"
        }

        /** Top-anime ranking fallback used for the search screen's default result set
         *  (blank query) when the AniList API is unavailable. */
        fun rankingAnimeUrl(rankingType: String = "all", limit: Int, offset: Int, fields: String): String {
            val encodedFields = java.net.URLEncoder.encode(fields, "UTF-8")
            return "$API_BASE/anime/ranking?ranking_type=$rankingType&limit=$limit&offset=$offset&fields=$encodedFields"
        }

        /** Top-manga ranking fallback used for the manga explore screen when AniList is down. */
        fun rankingMangaUrl(rankingType: String, limit: Int, offset: Int, fields: String): String {
            val encodedFields = java.net.URLEncoder.encode(fields, "UTF-8")
            return "$API_BASE/manga/ranking?ranking_type=$rankingType&limit=$limit&offset=$offset&fields=$encodedFields"
        }

        /** Full anime detail fallback (single title) when AniList is unavailable. */
        fun detailAnimeUrl(id: Int, fields: String): String {
            val encodedFields = java.net.URLEncoder.encode(fields, "UTF-8")
            return "$API_BASE/anime/$id?fields=$encodedFields"
        }

        /** Full manga detail fallback (single title) when AniList is unavailable. */
        fun detailMangaUrl(id: Int, fields: String): String {
            val encodedFields = java.net.URLEncoder.encode(fields, "UTF-8")
            return "$API_BASE/manga/$id?fields=$encodedFields"
        }
    }

    /**
     * Kitsu API - public anime/manga discovery metadata.
     * Used for explore screens to avoid AniList rate limiting.
     */
    object Kitsu {
        const val API_BASE = "https://kitsu.app/api/edge"
    }

    /**
     * AnimeSchedule.net API — weekly airing timetable service.
     * Used for: airing-schedule fallback when the AniList API is unavailable.
     */
    object AnimeSchedule {
        const val API_BASE = "https://animeschedule.net/api/v3"

        /** Prefix for the relative `imageVersionRoute` URLs returned by the API. */
        const val IMAGE_BASE_URL = "https://img.animeschedule.net/production/assets/public/img"

        /**
         * One full week of the timetable. `airType` is `all`, `raw`, `sub` or `dub`;
         * `raw` returns a single canonical (Japanese) entry per anime. `tz` is an
         * IANA zone id like "Europe/Vienna" and selects which week is "now".
         */
        fun timetableUrl(year: Int, week: Int, airType: String, tz: String): String =
            "$API_BASE/timetables/$airType?year=$year&week=$week&tz=$tz"
    }

    /**
     * TheMovieDB (TMDB) REST API.
     * Used for: episode titles, descriptions, and images for anime.
     * Requires a Bearer token (see [com.blissless.tensei.BuildConfig.TMDB_API_KEY]).
     */
    object Tmdb {
        const val API_BASE = "https://api.themoviedb.org/3"

        /** Image CDN base for posters, stills, and backdrops. */
        const val IMAGE_BASE = "https://image.tmdb.org/t/p/w500"

        /**
         * Search for a TV show by title. Anime is frequently marked adult on TMDB, so adult
         * titles must always be included or legitimate series return zero results.
         */
        fun searchTv(query: String): String = "$API_BASE/search/tv?query=$query&include_adult=true"

        /** Search for a movie by title (adult-inclusive for the same reason as [searchTv]). */
        fun searchMovie(query: String): String = "$API_BASE/search/movie?query=$query&include_adult=true"

        /** TV show details (seasons, episode count, genres). */
        fun tvDetails(tvId: Int): String = "$API_BASE/tv/$tvId?language=en-US"

        /** Season details (episode list with titles and descriptions). */
        fun season(tvId: Int, seasonNumber: Int): String =
            "$API_BASE/tv/$tvId/season/$seasonNumber?language=en-US"

        /** Full URL for a poster/still path returned by TMDB. */
        fun imageUrl(path: String): String = "$IMAGE_BASE$path"
    }

    /**
     * Aniwatch (HiAnime) API — unofficial anime streaming metadata.
     * Used for: episode offset detection when TMDB title matching is ambiguous.
     */
    object Aniwatch {
        private const val API_BASE = "https://aniwatch-cxjn.vercel.app/api/v2/hianime"

        /** Search for an anime by title. */
        fun search(query: String, page: Int = 1): String =
            "$API_BASE/search?q=$query&page=$page"

        /** Fetch episode list for a specific anime. */
        fun episodes(aniwatchId: String): String =
            "$API_BASE/anime/$aniwatchId/episodes"
    }

    /**
     * AnimeThemes API — anime opening/ending themes database.
     * Used for: theme song metadata.
     */
    object AnimeThemes {
        const val API_BASE = "https://api.animethemes.moe"
    }

    /**
     * AnimeSkip API — skip times for OP/ED in anime episodes.
     * Used for: auto-skip opening/ending during playback.
     */
    object AnimeSkip {
        const val API_URL = "https://api.aniskip.com/v2/skip-times"
    }

    /**
     * GitHub API and web URLs.
     * Used for: app update checks and the About screen.
     */
    object GitHub {
        /** GitHub API: latest release for a repo. */
        fun latestRelease(owner: String, repo: String): String =
            "https://api.github.com/repos/$owner/$repo/releases/latest"

        /** GitHub web URL for the Tensei repo. */
        const val TENSEI_REPO = "https://github.com/TheBlissless/tensei"

        /** Latest release URL for the Tensei repo specifically. */
        const val TENSEI_LATEST_RELEASE =
            "https://api.github.com/repos/TheBlissless/tensei/releases/latest"
    }

    /**
     * YouTube URLs — used when external streaming links point to YouTube.
     */
    object YouTube {
        fun watchUrl(videoId: String): String = "https://www.youtube.com/watch?v=$videoId"
        fun thumbnailUrl(videoId: String): String =
            "https://img.youtube.com/vi/$videoId/maxresdefault.jpg"
    }

    /**
     * Dailymotion URLs — used when external streaming links point to Dailymotion.
     */
    object Dailymotion {
        fun watchUrl(videoId: String): String = "https://www.dailymotion.com/video/$videoId"
    }

    /**
     * Default referer for streaming. Used as the initial value for the
     * player's referer state when no extension-specific referer is set.
     */
    const val DEFAULT_REFERER = "https://megacloud.tv/"
}
