package com.blissless.tensei.viewmodel

import android.annotation.SuppressLint
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.blissless.tensei.R
import com.blissless.tensei.extensions.Extension
import com.blissless.tensei.extensions.ExtensionDetector
import com.blissless.tensei.extensions.repo.Repo
import com.blissless.tensei.extensions.repo.RepoExtension
import com.blissless.tensei.extensions.repo.RepoKind
import com.blissless.tensei.extensions.repo.RepoKindDetector
import com.blissless.tensei.extensions.repo.parseRepoJson
import com.blissless.tensei.extensions.repo.resolveApkUrl
import com.blissless.tensei.extensions.repo.resolveIconUrl
import com.blissless.tensei.util.ErrorHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds

data class ExtensionsUiState(
    val isLoading: Boolean = true,
    val extensions: List<Extension> = emptyList(),
    val error: String? = null,
    val repos: List<RepoState> = emptyList(),
    val refreshMessage: String? = null,
    val updatablePackageNames: Set<String> = emptySet(),
    val updatableNames: Set<String> = emptySet(),
    val isUpdatingAll: Boolean = false
)

data class RepoState(
    val url: String,
    val repo: Repo? = null,
    val isLoading: Boolean = false,
    val error: String? = null
)

class ExtensionsViewModel(application: Application) : AndroidViewModel(application) {

    private val detector = ExtensionDetector(application)
    private val httpClient = eu.kanade.tachiyomi.network.NetworkHelper.getInstance(application).newClientBuilder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val repoPrefs = application.getSharedPreferences("extension_repos", Context.MODE_PRIVATE)
    private val KEY_SAVED_REPOS = "saved_repos"

    private val notificationManager = getApplication<Application>().getSystemService(NotificationManager::class.java)
    private val extensionUpdateNotificationId = 1002

    private val _uiState = MutableStateFlow(ExtensionsUiState())
    val uiState: StateFlow<ExtensionsUiState> = _uiState.asStateFlow()

    /**
     * One-shot toast messages emitted from the ViewModel.
     * Collect in the Composable layer and show as a Toast.
     */
    private val _toastMessage = MutableSharedFlow<Pair<String, Int>>(extraBufferCapacity = 4)
    val toastMessage: SharedFlow<Pair<String, Int>> = _toastMessage.asSharedFlow()

    private var lastExtensionCount = 0

    // Tracks which (package, repo version) pairs have already had an update
    // attempt fired this session (auto-install dialog + notification), so a
    // cancelled or failed update isn't re-requested on every subsequent
    // checkForExtensionUpdates / loadExtensions cycle.
    private val attemptedExtensionUpdateKeys = mutableSetOf<String>()

    /** Session-scoped key identifying a specific extension+version update attempt. */
    private fun updateKey(repoExt: RepoExtension): String =
        "${repoExt.packageName.ifBlank { repoExt.name }}@${repoExt.code}"

    init {
        createExtensionUpdateChannel()
        loadExtensions()
        loadSavedRepos()
        // Match the Extensions screen startup behavior so manga repos are checked on app start too.
        val mangaManager = com.blissless.tensei.extensions.manga.MangaExtensionManager.get(application)
        viewModelScope.launch {
            mangaManager.reload()
            mangaManager.fetchAvailable()
        }
    }

    private fun createExtensionUpdateChannel() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    "extension_updates",
                    "Extension Updates",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Extension update notifications"
                }
                notificationManager.createNotificationChannel(channel)
            }
        } catch (e: Exception) { ErrorHandler.ignore("ExtensionsViewModel", "best-effort operation failed", e) }
    }

    fun loadExtensions(isManualRefresh: Boolean = false) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            try {
                val previousCount = lastExtensionCount
                val extensions = detector.detectInstalledExtensions()
                lastExtensionCount = extensions.size
                val diff = extensions.size - previousCount
                val message = when {
                    previousCount == 0 -> null
                    isManualRefresh -> when {
                        diff > 0 -> "Found $diff new extension(s)"
                        diff < 0 -> "${-diff} extension(s) removed"
                        else -> "No new extensions found"
                    }
                    diff > 0 -> "Found $diff new extension(s)"
                    else -> null
                }
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    extensions = extensions,
                    refreshMessage = message
                )
                checkForExtensionUpdates()
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    error = e.message ?: "Failed to load extensions"
                )
            }
        }
    }

    fun addRepo(url: String) {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return
        val currentRepos = _uiState.value.repos
        if (currentRepos.any { it.url == trimmed }) return

        _uiState.value = _uiState.value.copy(
            repos = currentRepos + RepoState(url = trimmed, isLoading = true)
        )
        persistRepos()

        viewModelScope.launch {
            try {
                val repo = fetchRepo(trimmed)
                updateRepoState(trimmed) {
                    copy(repo = repo, isLoading = false, error = null)
                }
            } catch (e: Exception) {
                updateRepoState(trimmed) {
                    copy(repo = null, isLoading = false, error = e.message ?: "Failed to load repo")
                }
            }
        }
    }

    /**
     * Work out whether a repository URL points at an anime or a manga repository, so the
     * "Add repository" dialog never has to ask the user to pick a type by hand.
     */
    suspend fun detectRepoKind(url: String): RepoKind = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw Exception("Server returned ${response.code} ${response.message}")
            }
            val raw = response.body.bytes()
            val bytes = if (raw.size >= 2 && raw[0] == 0x1f.toByte() && raw[1] == 0x8b.toByte()) {
                java.util.zip.GZIPInputStream(java.io.ByteArrayInputStream(raw)).use { it.readBytes() }
            } else {
                raw
            }
            RepoKindDetector.detect(url, bytes)
        }
    }

    fun removeRepo(url: String) {
        _uiState.value = _uiState.value.copy(
            repos = _uiState.value.repos.filter { it.url != url }
        )
        persistRepos()
    }

    fun clearRefreshMessage() {
        _uiState.value = _uiState.value.copy(refreshMessage = null)
    }

    @SuppressLint("RequestInstallPackagesPolicy")
    fun installExtension(repoExtension: RepoExtension) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            try {
                _toastMessage.tryEmit("Downloading ${repoExtension.name}..." to Toast.LENGTH_SHORT)
                val previousCount = _uiState.value.extensions.size
                val pkgName = repoExtension.packageName.ifBlank {
                    repoExtension.name.hashCode().toString(16)
                }
                val apkFile = downloadApk(repoExtension.apk, pkgName)
                val uri = FileProvider.getUriForFile(
                    ctx,
                    "${ctx.packageName}.fileprovider",
                    apkFile
                )
                @Suppress("DEPRECATION")
                val intent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                    data = uri
                    flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                    putExtra(Intent.EXTRA_RETURN_RESULT, true)
                }
                ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                attemptedExtensionUpdateKeys.add(updateKey(repoExtension))
                if (repoExtension.packageName.isNotBlank()) {
                    waitForInstallation(repoExtension.packageName, repoExtension.code)
                } else {
                    waitForNewExtensionDetected(previousCount, repoExtension.name)
                }
                loadExtensions()
                refreshUpdatableState(findUpdatableExtensions())
            } catch (e: Exception) {
                _toastMessage.tryEmit("Install failed: ${e.message}" to Toast.LENGTH_LONG)
            }
        }
    }

    private suspend fun waitForInstallation(packageName: String, targetVersionCode: Long = -1L): Boolean {
        val pm = getApplication<Application>().packageManager
        repeat(30) {
            try {
                val info = pm.getPackageInfo(packageName, 0)
                if (targetVersionCode < 0) return true
                val currentCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    info.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    info.versionCode.toLong()
                }
                if (currentCode >= targetVersionCode) return true
            } catch (e: PackageManager.NameNotFoundException) { ErrorHandler.ignore("ExtensionsViewModel", "best-effort operation failed", e) }
            kotlinx.coroutines.delay(1000.milliseconds)
        }
        return false
    }

    private suspend fun waitForNewExtensionDetected(previousCount: Int, expectedName: String): Boolean {
        val pm = getApplication<Application>().packageManager
        repeat(15) {
            kotlinx.coroutines.delay(1000.milliseconds)
            val extensions = detector.detectInstalledExtensions()
            if (extensions.size > previousCount) {
                _uiState.value = _uiState.value.copy(extensions = extensions)
                return true
            }
            if (extensions.any { it.name.equals(expectedName, ignoreCase = true) }) {
                _uiState.value = _uiState.value.copy(extensions = extensions)
                return true
            }
        }
        return false
    }

    private suspend fun fetchRepo(repoUrl: String): Repo = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(repoUrl)
            // Some hosts (Cloudflare-fronted mirrors) reject the default okhttp UA.
            .header("User-Agent", "Tensei/1.0 (Android; +https://github.com/TheBlissless/tensei)")
            .build()
        val response = httpClient.newCall(request).execute()
        if (!response.isSuccessful) {
            throw Exception("Server returned ${response.code} ${response.message}")
        }
        val raw = response.body.bytes()
        // Some mirrors force-gzip the index without advertising it via
        // Content-Encoding; detect the magic bytes and decompress manually.
        val body = if (raw.size >= 2 && raw[0] == 0x1f.toByte() && raw[1] == 0x8b.toByte()) {
            java.util.zip.GZIPInputStream(java.io.ByteArrayInputStream(raw)).use { it.readBytes() }.decodeToString()
        } else {
            raw.decodeToString()
        }
        val json = com.blissless.tensei.util.TenseiJson.default
        val element = json.parseToJsonElement(body)
        val repo = parseRepoJson(repoUrl, element)
        repo.copy(
            extensions = repo.extensions.map { ext ->
                val resolvedApk = resolveApkUrl(repoUrl, ext.apk)
                val resolvedIcon = when {
                    ext.icon.isNotBlank() -> resolveIconUrl(repoUrl, ext.icon)
                    // Mihon-style flat indexes (index.min.json) don't list icons; they keep
                    // them at icon/<pkg>.png (e.g. the yuzono anime repository).
                    ext.packageName.isNotBlank() -> resolveIconUrl(repoUrl, "icon/${ext.packageName}.png")
                    else -> ext.icon
                }
                ext.copy(apk = resolvedApk, icon = resolvedIcon)
            }
        )
    }

    private suspend fun downloadApk(url: String, packageName: String): File = withContext(Dispatchers.IO) {
        val ctx = getApplication<Application>()
        val cacheDir = File(ctx.cacheDir, "apks")
        cacheDir.mkdirs()
        val apkFile = File(cacheDir, "${packageName}.apk")

        val request = Request.Builder().url(url).build()
        val response = httpClient.newCall(request).execute()
        if (!response.isSuccessful) {
            throw Exception("Server returned ${response.code} ${response.message}")
        }
        val body = response.body

        apkFile.outputStream().use { output ->
            body.byteStream().use { input ->
                input.copyTo(output)
            }
        }
        apkFile
    }

    private fun loadSavedRepos() {
        viewModelScope.launch {
            val savedJson = repoPrefs.getString(KEY_SAVED_REPOS, null) ?: return@launch
            try {
                val urls = Json.decodeFromString<List<String>>(savedJson)
                val currentUrls = _uiState.value.repos.map { it.url }.toSet()
                for (url in urls) {
                    if (url in currentUrls) continue
                    _uiState.value = _uiState.value.copy(
                        repos = _uiState.value.repos + RepoState(url = url, isLoading = true)
                    )
                    try {
                        val repo = fetchRepo(url)
                        updateRepoState(url) { copy(repo = repo, isLoading = false, error = null) }
                    } catch (e: Exception) {
                        updateRepoState(url) { copy(repo = null, isLoading = false, error = e.message) }
                    }
                }
                // Wait for extensions to be detected before checking for updates
                delay(500)
                checkForExtensionUpdates()
            } catch (e: Exception) { ErrorHandler.ignore("ExtensionsViewModel", "best-effort operation failed", e) }
        }
    }

    private fun persistRepos() {
        val urls = _uiState.value.repos.map { it.url }
        val json = Json.encodeToString(urls)
        repoPrefs.edit {putString(KEY_SAVED_REPOS, json) }
    }

    private fun updateRepoState(url: String, transform: RepoState.() -> RepoState) {
        _uiState.value = _uiState.value.copy(
            repos = _uiState.value.repos.map {
                if (it.url == url) it.transform() else it
            }
        )
    }

    fun checkForExtensionUpdates() {
        viewModelScope.launch {
            val updatable = findUpdatableExtensions()
            refreshUpdatableState(updatable)
            val newUpdatable = updatable.filter { (_, repoExt) ->
                updateKey(repoExt) !in attemptedExtensionUpdateKeys
            }
            if (newUpdatable.isNotEmpty()) {
                val names = newUpdatable.map { it.second.name }
                Log.i("ExtensionsViewModel", "Found ${newUpdatable.size} updatable extension(s): $names")
                showUpdatesAvailableNotification(names)
                if (isAutoUpdateEnabled()) {
                    autoUpdateExtensions(newUpdatable)
                }
            }
        }
    }

    fun checkForUpdatesNow() {
        viewModelScope.launch {
            _toastMessage.tryEmit("Checking for updates..." to Toast.LENGTH_SHORT)
            val urls = _uiState.value.repos.map { it.url }
            for (url in urls) {
                updateRepoState(url) { copy(isLoading = true) }
                try {
                    val repo = fetchRepo(url)
                    updateRepoState(url) { copy(repo = repo, isLoading = false, error = null) }
                } catch (e: Exception) {
                    updateRepoState(url) { copy(isLoading = false) }
                }
            }
            val updatable = findUpdatableExtensions()
            refreshUpdatableState(updatable)
            val newUpdatable = updatable.filter { (_, repoExt) ->
                updateKey(repoExt) !in attemptedExtensionUpdateKeys
            }
            if (newUpdatable.isNotEmpty()) {
                val names = newUpdatable.map { it.second.name }
                Log.i("ExtensionsViewModel", "Found ${newUpdatable.size} updatable extension(s): $names")
                showUpdatesAvailableNotification(names)
            }
            if (updatable.isNotEmpty()) {
                _toastMessage.tryEmit("${updatable.size} update${if (updatable.size > 1) "s" else ""} available" to Toast.LENGTH_LONG)
            } else {
                _toastMessage.tryEmit("All extensions up to date" to Toast.LENGTH_LONG)
            }
        }
    }

    private fun findUpdatableExtensions(): List<Pair<Extension, RepoExtension>> {
        val installed = _uiState.value.extensions
        if (installed.isEmpty()) return emptyList()
        val allRepoExtensions = _uiState.value.repos
            .mapNotNull { it.repo }
            .flatMap { it.extensions }
        val repoExtensionsByPkg = allRepoExtensions.filter { it.packageName.isNotBlank() }.groupBy { it.packageName }
        val repoExtensionsByName = allRepoExtensions.filter { it.packageName.isBlank() }.associateBy { it.name }
        return installed.mapNotNull { ext ->
            val repoExt = repoExtensionsByPkg[ext.packageName]?.firstOrNull()
                ?: repoExtensionsByName[ext.name]
            val installedCode = ext.versionCode
            if (repoExt != null && repoExt.code > installedCode) {
                Log.i(
                    "ExtensionsViewModel",
                    "Update available for ${ext.name}: installed v${ext.versionName} (code $installedCode), " +
                        "repo v${repoExt.version} (code ${repoExt.code})"
                )
                ext to repoExt
            } else {
                null
            }
        }
    }

    private fun refreshUpdatableState(updatable: List<Pair<Extension, RepoExtension>>) {
        val pkgNames = updatable.map { it.first.packageName }.toSet()
        val names = updatable.map { it.second.name }.toSet()
        _uiState.value = _uiState.value.copy(updatablePackageNames = pkgNames, updatableNames = names)
    }

    private fun isAutoUpdateEnabled(): Boolean {
        return try {
            val prefs = getApplication<Application>().getSharedPreferences("anilist_prefs", Context.MODE_PRIVATE)
            prefs.getBoolean("auto_update_extensions", true)
        } catch (_: Exception) { false }
    }

    private suspend fun autoUpdateExtensions(updatable: List<Pair<Extension, RepoExtension>>) {
        val ctx = getApplication<Application>()
        val updatedNames = mutableListOf<String>()
        for ((_, repoExt) in updatable) {
            try {
                val apkFile = downloadApk(repoExt.apk, repoExt.packageName)
                val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", apkFile)
                @Suppress("DEPRECATION")
                val intent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                    data = uri
                    flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                    putExtra(Intent.EXTRA_RETURN_RESULT, true)
                }
                ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                attemptedExtensionUpdateKeys.add(updateKey(repoExt))
                if (waitForInstallation(repoExt.packageName, repoExt.code)) {
                    updatedNames.add(repoExt.name)
                }
            } catch (e: Exception) {
                Log.w("ExtensionsViewModel", "Failed to auto-update ${repoExt.name}", e)
            }
        }
        if (updatedNames.isNotEmpty()) {
            loadExtensions()
            showUpdatesSuccessNotification(updatedNames)
        }
        val remainingUpdatable = findUpdatableExtensions()
        refreshUpdatableState(remainingUpdatable)
    }

    fun updateExtension(packageName: String) {
        val repoExt = _uiState.value.repos
            .mapNotNull { it.repo }
            .flatMap { it.extensions }
            .firstOrNull { it.packageName == packageName } ?: return
        installExtension(repoExt)
    }

    /**
     * Install every pending extension update, one install prompt at a time.
     *
     * Reuses the sequential loop the automatic updater already runs, so the user
     * is not hit with a burst of overlapping install intents when they tap
     * "Update all".
     */
    fun updateAllExtensions() {
        if (_uiState.value.isUpdatingAll) return
        val pending = findUpdatableExtensions()
        if (pending.isEmpty()) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isUpdatingAll = true)
            try {
                autoUpdateExtensions(pending)
            } finally {
                _uiState.value = _uiState.value.copy(isUpdatingAll = false)
            }
        }
    }

    private fun showUpdatesAvailableNotification(extensionNames: List<String>) {
        val ctx = getApplication<Application>()
        if (ActivityCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        val intent = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_extensions", true)
        }
        val pendingIntent = intent?.let {
            android.app.PendingIntent.getActivity(
                ctx, 0, it,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
        }
        val notification = NotificationCompat.Builder(ctx, "extension_updates")
            .setSmallIcon(R.drawable.ic_notification_small)
            .setLargeIcon(BitmapFactory.decodeResource(ctx.resources, R.drawable.ic_notification_large))
            .setContentTitle("Extension Updates Available")
            .setContentText(extensionNames.joinToString(", "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(extensionNames.joinToString("\n")))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        notificationManager.notify(extensionUpdateNotificationId, notification)
    }

    private fun showUpdatesSuccessNotification(extensionNames: List<String>) {
        val ctx = getApplication<Application>()
        if (ActivityCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        val intent = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_extensions", true)
        }
        val pendingIntent = intent?.let {
            android.app.PendingIntent.getActivity(
                ctx, 0, it,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
        }
        val notification = NotificationCompat.Builder(ctx, "extension_updates")
            .setSmallIcon(R.drawable.ic_notification_small)
            .setLargeIcon(BitmapFactory.decodeResource(ctx.resources, R.drawable.ic_notification_large))
            .setContentTitle("Extensions Updated")
            .setContentText(extensionNames.joinToString(", "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(extensionNames.joinToString("\n")))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        notificationManager.notify(extensionUpdateNotificationId, notification)
    }

    override fun onCleared() {
        super.onCleared()
        httpClient.dispatcher.executorService.shutdown()
        httpClient.connectionPool.evictAll()
    }
}


