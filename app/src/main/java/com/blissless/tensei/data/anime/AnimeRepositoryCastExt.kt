package com.blissless.tensei.data.anime

import com.blissless.tensei.data.models.AllCharactersResponse
import com.blissless.tensei.data.models.AllStaffResponse
import com.blissless.tensei.data.models.CharacterData
import com.blissless.tensei.data.models.CharacterResponse
import com.blissless.tensei.data.models.DetailedAnimeStaffEdge
import com.blissless.tensei.data.models.StaffData
import com.blissless.tensei.data.models.StaffResponse

// Character and staff data (single entries and full cast/staff lists).

suspend fun AnimeRepository.fetchCharacter(characterId: Int): CharacterData? {
    val query = $$"""
        query ($id: Int!) {
            Character(id: $id) {
                id
                name { full native }
                image { large medium }
                description(asHtml: false)
                anime: media(perPage: 10, sort: POPULARITY_DESC) {
                    nodes {
                        id
                        title { romaji english }
                        coverImage { extraLarge }
                        format
                        episodes
                        averageScore
                    }
                }
            }
        }
    """.trimIndent()
    return publicGraphqlRequest(query, mapOf("id" to characterId))?.let { response ->
        try {
            val data = json.decodeFromString<CharacterResponse>(response)
            data.data.Character
        } catch (_: Exception) {
            null
        }
    }
}

suspend fun AnimeRepository.fetchStaff(staffId: Int): StaffData? {
    val query = $$"""
        query ($id: Int!) {
            Staff(id: $id) {
                id
                name { full native }
                image { large medium }
                description(asHtml: false)
                anime: staffMedia(perPage: 15, sort: POPULARITY_DESC) {
                    edges {
                        node {
                            id
                            title { romaji english }
                            coverImage { extraLarge }
                            format
                            episodes
                            averageScore
                        }
                        staffRole
                    }
                }
            }
        }
    """.trimIndent()
    val response = publicGraphqlRequest(query, mapOf("id" to staffId)) ?: return null
    return try {
        val data = json.decodeFromString<StaffResponse>(response)
        data.data.Staff
    } catch (_: Exception) {
        null
    }
}

suspend fun AnimeRepository.fetchAllCharacters(animeId: Int): List<CharacterData>? {
    val query = $$"""
        query ($id: Int!) {
            Media(id: $id, type: ANIME) {
                characters(perPage: 50) {
                    nodes {
                        id
                        name { full native }
                        image { large medium }
                    }
                }
            }
        }
    """.trimIndent()
    return publicGraphqlRequest(query, mapOf("id" to animeId))?.let { response ->
        try {
            val data = json.decodeFromString<AllCharactersResponse>(response)
            val characters = data.data.Media?.characters?.nodes
            characters?.distinctBy { it.id }
        } catch (_: Exception) {
            null
        }
    }
}
/**
 * Full staff list for one anime, one entry per person per job.
 *
 * This asks for `edges { role }` rather than `nodes { primaryOccupations }`:
 * `primaryOccupations` is a person's global occupation ("Story & Art"), not
 * their job on this anime, so the "All staff" grid could only ever show the
 * same generic job. Edges carry the per-title role, and the UI groups the
 * repeated nodes back into one card per person.
 */

suspend fun AnimeRepository.fetchAllStaff(animeId: Int): List<DetailedAnimeStaffEdge>? {
    val query = $$"""
        query ($id: Int!) {
            Media(id: $id, type: ANIME) {
                staff(perPage: 50) {
                    edges {
                        node {
                            id
                            name { full native }
                            image { large }
                        }
                        role
                    }
                }
            }
        }
    """.trimIndent()
    val response = publicGraphqlRequest(query, mapOf("id" to animeId))
    return response?.let { resp ->
        try {
            val data = json.decodeFromString<AllStaffResponse>(resp)
            val staff = data.data.Media?.staff?.edges
            staff
        } catch (_: Exception) {
            null
        }
    }
}
