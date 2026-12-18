package com.blissless.tensei.ui.screens.search

import com.blissless.tensei.R
import com.blissless.tensei.data.models.ExploreAnime
import com.blissless.tensei.data.models.MangaExploreMedia

// Search constants, filter state and result item models.


val ALL_GENRES = listOf(
    "Action", "Adventure", "Comedy", "Drama", "Fantasy", "Horror",
    "Mystery", "Romance", "Sci-Fi", "Slice of Life", "Sports",
    "Thriller", "Supernatural", "Music", "Psychological",
    "Military", "Mecha", "School", "Seinen", "Shoujo", "Shounen"
)


val ALL_FORMATS = listOf("TV", "TV_SHORT", "MOVIE", "OVA", "ONA", "SPECIAL", "MUSIC")

val ALL_STATUSES = listOf("FINISHED", "RELEASING", "NOT_YET_RELEASED", "CANCELLED", "HIATUS")

/** Sort direction shown as a two-way toggle in the sort sheet. */
enum class SortDirection { ASC, DESC }

/**
 * A sort field plus its display label. The AniList sort enum is derived at
 * query time from this base key and the selected [SortDirection], so the UI
 * never has to know about `_DESC` suffixes.
 */
data class SortOption(val key: String, val labelRes: Int)

val ALL_SORT_OPTIONS = listOf(
    SortOption("POPULARITY", R.string.search_sort_popularity),
    SortOption("SCORE", R.string.search_sort_score),
    SortOption("TRENDING", R.string.search_sort_trending),
    SortOption("UPDATED_AT", R.string.search_sort_updated),
    SortOption("START_DATE", R.string.search_sort_release_date),
    SortOption("FAVOURITES", R.string.search_sort_favorites),
    SortOption("EPISODES", R.string.search_sort_episode_count),
    SortOption("TITLE_ROMAJI", R.string.search_sort_title),
)


data class SearchFilters(
    val query: String = "",
    val genres: Set<String> = emptySet(),
    val tags: List<String> = emptyList(),
    val format: String? = null,
    val status: String? = null,
    val seasonYear: String = "",
    /** Base AniList sort key, e.g. `POPULARITY` or `TITLE_ROMAJI` (no `_DESC`). */
    val sort: String = "POPULARITY",
    val sortDirection: SortDirection = SortDirection.DESC,
) {
    /** True for the untouched default: most popular first. */
    val isDefaultSort: Boolean
        get() = sort == "POPULARITY" && sortDirection == SortDirection.DESC

    /**
     * Resolve the base key + direction to the actual AniList `MediaSort` enum.
     * Title is special: its ascending enum is `TITLE_ROMAJI` rather than
     * `TITLE_ROMAJI_ASC`.
     */
    fun effectiveSort(): String = when (sort) {
        "TITLE_ROMAJI" -> if (sortDirection == SortDirection.DESC) "TITLE_ROMAJI_DESC" else "TITLE_ROMAJI"
        else -> if (sortDirection == SortDirection.DESC) "${sort}_DESC" else sort
    }
}


/**
 * Heterogeneous search result wrapper used when `searchType == "both"`.
 * Lets the unified grid render anime and manga side-by-side in a single,
 * evenly-spaced grid.
 */
sealed class UnifiedSearchItem {
    abstract val id: Int

    data class Anime(val item: ExploreAnime) : UnifiedSearchItem() {
        override val id: Int get() = item.id
    }

    data class Manga(val item: MangaExploreMedia) : UnifiedSearchItem() {
        override val id: Int get() = item.id
    }

    fun stableKey(): String = when (this) {
        is Anime -> "anime_$id"
        is Manga -> "manga_$id"
    }
}


/** Which filter bottom sheet is currently open. */
internal enum class SearchSheet { NONE, TYPE, SORT, FORMAT, STATUS, GENRE, TAG, YEAR }
