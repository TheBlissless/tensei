package com.blissless.tensei.viewmodel

// Extension functions on MainViewModel (defined in com.blissless.tensei.viewmodel)
// Extension functions on AnimeRepository (defined in com.blissless.tensei.data)
import android.content.Intent
import androidx.core.net.toUri
import androidx.lifecycle.viewModelScope
import com.blissless.tensei.BuildConfig
import com.blissless.tensei.R
import com.blissless.tensei.data.prefs.clearAllUserData
import com.blissless.tensei.data.prefs.clearMalFavorites
import com.blissless.tensei.mal.LoginProvider
import kotlinx.coroutines.launch

// Authentication: MAL and AniList login/logout flows, OAuth redirect
// handling and MAL user bootstrap.

fun MainViewModel.loadMalUserData() {
    val malAuth = malApiService.getAuthManager()
    val userInfo = malAuth.userInfo.value
    if (userInfo != null) {
        _userName.value = userInfo.name
        _userAvatar.value = userInfo.picture
        malUsername = userInfo.name
        _malUsername.value = userInfo.name
        _malAvatar.value = userInfo.picture
    }
}

fun MainViewModel.loginWithMal() {
    if (BuildConfig.MAL_CLIENT_ID.isBlank()) {
        return
    }
    val uri = malApiService.getAuthUrl(BuildConfig.MAL_CLIENT_ID)
    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
    context.startActivity(intent)
}

fun MainViewModel.handleMalAuthAuthCode(uriString: String) {
    if (uriString.isEmpty()) {
        return
    }
    if (!uriString.startsWith("animescraper://success?code=") && !uriString.startsWith("animescraper://success")) {
        return
    }
    val code = uriString.substringAfter("code=").substringBefore("&")
    if (code.isEmpty()) {
        viewModelScope.launch { _toastMessage.emit(context.getString(R.string.runtime_mal_login_no_auth_code)) }
        return
    }
    // The answer has to carry back the random value of this login request. One that carries
    // another value was not an answer to this app and is dropped.
    val returnedState = runCatching {
        android.net.Uri.parse(uriString).getQueryParameter("state")
    }.getOrNull()
    if (returnedState == null || returnedState != malApiService.getAuthManager().getOAuthState()) {
        android.util.Log.w("MalAuth", "handleMalAuthAuthCode: answer with an unknown state")
        viewModelScope.launch { _toastMessage.emit(context.getString(R.string.runtime_mal_login_token_error)) }
        return
    }
    viewModelScope.launch {
        _toastMessage.emit(context.getString(R.string.runtime_mal_login_in_progress))
        val success = malApiService.exchangeCodeForToken(code, BuildConfig.MAL_CLIENT_ID, null)
        if (success) {
            val anilistStillLoggedIn = userPreferences.authToken.value != null
            // Do NOT clear the AniList token — we support simultaneous login.
            _loginProvider.value = if (anilistStillLoggedIn) LoginProvider.BOTH else LoginProvider.MAL
            loadMalUserData()
            // AniList is the primary home list provider whenever it's logged in — never let
            // the MAL list overwrite the AniList home lists on login. Only fetch MAL as the
            // list source when MAL is the sole provider.
            if (!anilistStillLoggedIn) {
                fetchMalList()
                fetchMalMangaList()
            }
            // prefetchOfflineWatchingStreams() // Disabled for now
            _toastMessage.emit(context.getString(R.string.runtime_mal_login_success))
            // If the user is now on both providers, offer the one-time copy + ongoing sync.
            if (anilistStillLoggedIn) {
                viewModelScope.launch { offerCrossProviderSync() }
            }
        } else {
            _toastMessage.emit(context.getString(R.string.runtime_mal_login_token_error))
        }
    }
}

fun MainViewModel.loginWithAniList() {
    // Do NOT clear MAL data — we support simultaneous login. If MAL is already logged in,
    // the provider becomes BOTH once the token comes back.
    val url = com.blissless.tensei.network.Endpoints.AniList.authUrl(MainViewModel.CLIENT_ID)
    context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
}

fun MainViewModel.handleAuthRedirect(intent: Intent?) {
    intent?.dataString?.takeIf { it.startsWith("animescraper://success") }?.let { uri ->
        uri.replace("#", "?").toUri().getQueryParameter("access_token")?.let { token ->
            // Pass the account name the OUTGOING token belongs to: saveToken demotes the
            // old token to a "secondary" fallback key (same account, still valid ~1 year)
            // that the GraphQL client rotates to when the new primary gets rate limited.
            userPreferences.saveToken(token, previousAccountName = _userName.value)
            val malStillLoggedIn = malApiService.getAuthManager().isLoggedIn
            _loginProvider.value = if (malStillLoggedIn) LoginProvider.BOTH else LoginProvider.ANILIST
            invalidateProfileCache()
            viewModelScope.launch {
                _isLoadingHome.value = true
                fetchUser()
                // AniList is always the preferred home list source when it's freshly logged
                // in, even if MAL was already active — AniList stays the primary provider.
                fetchLists()
                fetchMangaLists()
                _isLoadingHome.value = false
                fetchAiringSchedule(force = true)
                fetchMangaExplore(force = true)
                fetchMangaUserProfile()
                // prefetchContinueWatchingStreams() // Disabled for now
                // If the user is now on both providers, offer the one-time copy + ongoing sync.
                if (malStillLoggedIn) {
                    offerCrossProviderSync()
                }
            }
        }
    }
}

fun MainViewModel.logout() {
    when (_loginProvider.value) {
        LoginProvider.ANILIST, LoginProvider.BOTH -> {
            userPreferences.clearAllUserData()
            userPreferences.clearToken()
            clearMangaUserData()
        }
        LoginProvider.MAL -> {
            malApiService.getAuthManager().clearToken()
            userPreferences.clearMalFavorites()
            userPreferences.clearMalMangaFavorites()
            _malFavorites.value = emptyList()
            malUsername = null
            _malUsername.value = null
            _malAvatar.value = null
        }
        LoginProvider.NONE -> {}
    }
    // In BOTH mode, clear MAL data too (drop: the user is fully logging out).
    if (_loginProvider.value == LoginProvider.BOTH) {
        malApiService.getAuthManager().clearToken()
        userPreferences.clearMalFavorites()
        userPreferences.clearMalMangaFavorites()
        _malFavorites.value = emptyList()
        malUsername = null
        _malUsername.value = null
        _malAvatar.value = null
    }
    clearPendingSyncs()
    cacheManager.clearAllCaches()
    clearPersonalization()
    invalidateProfileCache()
    _loginProvider.value = LoginProvider.NONE
    _userId.value = null; _userName.value = null; _userAvatar.value = null
    _userBanner.value = null; _userBio.value = null; _userSiteUrl.value = null; _userCreatedAt.value = null
    _currentlyWatching.value = emptyList(); _planningToWatch.value = emptyList(); _completed.value = emptyList(); _onHold.value = emptyList(); _dropped.value = emptyList()
    _aniListFavorites.value = emptyList()
    _isLoadingHome.value = false
    viewModelScope.launch {
        _logoutEvent.emit(Unit)
    }
}
/**
 * Log out a single provider (used for per-provider logout buttons in Settings when both
 * are logged in). The other provider stays signed in and _loginProvider is recomputed.
 */

fun MainViewModel.logoutProvider(target: LoginProvider) {
    // Unsent changes belong to the account that is left.
    clearPendingSyncs()
    when (target) {
        LoginProvider.ANILIST -> {
            userPreferences.clearAllUserData()
            userPreferences.clearToken()
            clearMangaUserData()
            cacheManager.clearAllCaches()
            clearPersonalization()
            invalidateProfileCache()
            _userId.value = null; _userName.value = null; _userAvatar.value = null
            _userBanner.value = null; _userBio.value = null; _userSiteUrl.value = null; _userCreatedAt.value = null
            _currentlyWatching.value = emptyList(); _planningToWatch.value = emptyList()
            _completed.value = emptyList(); _onHold.value = emptyList(); _dropped.value = emptyList()
            _aniListFavorites.value = emptyList()
            _isLoadingHome.value = false
            val malStillLoggedIn = malApiService.getAuthManager().isLoggedIn
            _loginProvider.value = if (malStillLoggedIn) LoginProvider.MAL else LoginProvider.NONE
            if (malStillLoggedIn) {
                // Restore MAL profile into the shared fields so the UI reflects it.
                _userName.value = _malUsername.value
                _userAvatar.value = _malAvatar.value
            }
        }
        LoginProvider.MAL -> {
            malApiService.getAuthManager().clearToken()
            userPreferences.clearMalFavorites()
            userPreferences.clearMalMangaFavorites()
            _malFavorites.value = emptyList()
            malUsername = null
            _malUsername.value = null
            _malAvatar.value = null
            val anilistStillLoggedIn = userPreferences.authToken.value != null
            if (!anilistStillLoggedIn) clearPersonalization()
            _loginProvider.value = if (anilistStillLoggedIn) LoginProvider.ANILIST else LoginProvider.NONE
        }
        LoginProvider.BOTH, LoginProvider.NONE -> {}
    }
}
