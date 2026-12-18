package com.blissless.tensei.ui.screens.profile

// Extension functions on MainViewModel (defined in com.blissless.tensei.viewmodel)

// Profile data models and constants.


data class ProfileFavorite(
    val id: Int,
    val malId: Int,
    val title: String,
    val titleEnglish: String?,
    val cover: String,
    val year: Int?,
    val episodes: Int?,
    val averageScore: Int?,
    val format: String?,
    val status: String?,
    val userScore: Int?
)


data class HistoryEntry(
    val malId: Int,
    val aniListId: Int?,
    val title: String,
    val titleEnglish: String?,
    val cover: String,
    val date: String?
)


data class HistoryData(val entries: List<HistoryEntry>, val statuses: List<String>, val progressList: List<String>)


enum class UserProfileSection {
    ABOUT_ME, FAVORITES, HISTORY
}


/** Minimum time a profile skeleton stays up, so cache hits don't flash. */
internal const val ProfileSkeletonMinDurationMs = 450L
