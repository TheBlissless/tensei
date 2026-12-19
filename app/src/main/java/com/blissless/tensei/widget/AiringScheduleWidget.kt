package com.blissless.tensei.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.components.CircleIconButton
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.blissless.tensei.MainActivity
import com.blissless.tensei.R
import com.blissless.tensei.data.anime.CLIENT_IDS
import com.blissless.tensei.data.anime.PUBLIC_QUERY_MAX_RATE_LIMIT_WAIT_MS
import com.blissless.tensei.data.anime.graphQLClient
import com.blissless.tensei.util.ErrorHandler
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileFilter
import java.io.FileOutputStream
import java.util.Calendar
import java.util.concurrent.TimeUnit
import com.blissless.tensei.security.getSecret

private const val PREFS_NAME = "airing_schedule_widget"
private const val ANILIST_PREFS = "anilist_prefs"
private const val KEY_DATA = "schedule_data"
private const val KEY_UPD = "last_update"
private const val KEY_REFRESH_TIME = "last_refresh_time"
private const val KEY_WAS_AUTH = "was_authed"
private const val WORK_PERIODIC = "airing_schedule_widget_periodic"
private const val WORK_NOW = "airing_schedule_widget_now"
private const val COOLDOWN_MS = 30_000L

@Serializable
data class WidgetAiringEntry(
    val id: Int,
    val title: String,
    val airingEpisode: Int,
    val airingAt: Long,
    val timeUntilAiring: Long? = null,
    val cover: String = "",
    val averageScore: Int? = null,
    val dayOfWeek: Int = 0,
    val userStatus: String? = null,
    val isAdult: Boolean = false,
    val titleEnglish: String? = null,
    val titleRomaji: String? = null,
    val genres: List<String> = emptyList()
)

@Serializable
data class WidgetScheduleData(
    val entries: List<WidgetAiringEntry>,
    val lastUpdateTime: Long = 0
)

private val statusColors = mapOf(
    "CURRENT" to Color(0xFF2196F3),
    "PLANNING" to Color(0xFF9C27B0),
    "COMPLETED" to Color(0xFF4CAF50),
    "PAUSED" to Color(0xFFFFC107),
    "DROPPED" to Color(0xFFF44336),
    "REPEATING" to Color(0xFF00BCD4)
)
@Composable
@Suppress("RestrictedApi")
private fun cp(color: Color): ColorProvider = ColorProvider(color)

object AiringScheduleWidget : GlanceAppWidget() {

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        var data = loadData(prefs)
        val token = context.getSharedPreferences(ANILIST_PREFS, Context.MODE_PRIVATE)
            .let { it.getSecret("auth_token") }
        val wasAuthed = prefs.getBoolean(KEY_WAS_AUTH, false)
        val isAuthed = token != null

        if (data.entries.isEmpty() || isAuthed != wasAuthed) {
            // Empty data with an UNCHANGED auth state can be served from the app's own
            // schedule cache (same data, same file) instead of a fresh AniList request.
            val fromAppCache = if (data.entries.isEmpty() && isAuthed == wasAuthed) {
                WidgetScheduleFetcher.readAppScheduleCache(context, token)
            } else null
            if (fromAppCache != null && fromAppCache.entries.isNotEmpty()) {
                saveWidgetData(context, fromAppCache, isAuthed)
                withContext(Dispatchers.IO) { cacheCovers(context, fromAppCache.entries) }
                data = fromAppCache
            } else {
                try {
                    val fresh = withContext(Dispatchers.IO) {
                        WidgetScheduleFetcher.quickFetch(token)
                    }
                    if (fresh.entries.isNotEmpty()) {
                        saveWidgetData(context, fresh, isAuthed)
                        withContext(Dispatchers.IO) { cacheCovers(context, fresh.entries) }
                        data = fresh
                    }
                } catch (_: Exception) {
                }
            }
        }

        val coverCache = withContext(Dispatchers.IO) {
            val cache = mutableMapOf<Int, Bitmap?>()
            data.entries.forEach { entry ->
                val file = File(context.cacheDir, "widget_cover_${entry.id}.jpg")
                if (file.exists() && file.length() > 100) {
                    try {
                        val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                        val bm = BitmapFactory.decodeFile(file.absolutePath, opts)
                        if (bm != null) cache[entry.id] = bm
                    } catch (e: Exception) { ErrorHandler.ignore("AiringScheduleWidget", "best-effort operation failed", e) }
                }
            }
            cache
        }

        val userPrefs = context.getSharedPreferences(ANILIST_PREFS, Context.MODE_PRIVATE)
        val preferEnglish = userPrefs.getBoolean("prefer_english_titles", true)
        val themeMode = userPrefs.getString("theme_mode", "system") ?: "system"
        val isDark = when (themeMode) {
            "light" -> false
            "oled", "dark" -> true
            else -> {
                val nightMode = context.resources.configuration.uiMode and
                        android.content.res.Configuration.UI_MODE_NIGHT_MASK
                nightMode == android.content.res.Configuration.UI_MODE_NIGHT_YES
            }
        }
        val isOled = themeMode == "oled"

        if (data.entries.isEmpty() || isStale(data.lastUpdateTime))
            triggerNow(context, bypassCooldown = true)
        schedulePeriodic(context)

        provideContent { WidgetContent(context, data, coverCache, preferEnglish, isDark, isOled) }
    }

    private fun loadData(prefs: android.content.SharedPreferences): WidgetScheduleData {
        val s = prefs.getString(KEY_DATA, null) ?: return WidgetScheduleData(emptyList())
        return try {
            json.decodeFromString<WidgetScheduleData>(s)
        } catch (_: Exception) {
            WidgetScheduleData(emptyList())
        }
    }

    /**
     * Widget data staleness threshold. This was 5 minutes, which meant every glance
     * composition (unlock, launcher revisit, app open) older than 5 minutes fired a full
     * unthrottled AniList refetch — up to 5 raw requests at once, colliding with the
     * app's own startup requests and drawing 429s. 15 minutes still shows today's
     * airing list freshly (air times don't move during the day) while cutting the
     * widget-induced request volume by ~3×.
     */
    private fun isStale(lastUpdate: Long) = lastUpdate == 0L || System.currentTimeMillis() - lastUpdate > 900_000

    fun triggerNow(context: Context, bypassCooldown: Boolean = false) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val last = prefs.getLong(KEY_REFRESH_TIME, 0)
        if (!bypassCooldown && last != 0L && now - last < COOLDOWN_MS) {
            return
        }
        prefs.edit { putLong(KEY_REFRESH_TIME, now) }
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_NOW, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<AiringScheduleWorker>().build()
        )
    }

    private fun schedulePeriodic(context: Context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<AiringScheduleWorker>(30, TimeUnit.MINUTES).build()
        )
    }

    @Composable
    fun WidgetContent(context: Context, data: WidgetScheduleData, coverCache: Map<Int, Bitmap?>, preferEnglish: Boolean = true, isDark: Boolean = true, isOled: Boolean = false) {
        val cal = Calendar.getInstance()
        val dow = cal.get(Calendar.DAY_OF_WEEK) - 1
        val dayNames = listOf(
            R.string.app_day_sunday, R.string.app_day_monday, R.string.app_day_tuesday,
            R.string.app_day_wednesday, R.string.app_day_thursday, R.string.app_day_friday,
            R.string.app_day_saturday
        )

        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val todayStart = cal.timeInMillis / 1000
        val todayEnd = todayStart + 86400

        val nowTs = System.currentTimeMillis() / 1000
        val items = data.entries
            .filter { it.dayOfWeek == dow && it.airingAt >= todayStart && it.airingAt < todayEnd }
            .sortedBy { it.airingAt }
        // How many of today's entries have already aired — the header tracks both
        // the day's total and what is left to watch.
        val airedCount = items.count { it.airingAt <= nowTs }

        val ago = if (data.lastUpdateTime > 0) {
            val d = System.currentTimeMillis() - data.lastUpdateTime
            when { d < 60_000 -> context.getString(R.string.app_just_now); d < 3_600_000 -> context.getString(R.string.app_time_minutes_ago, d / 60_000); else -> context.getString(R.string.app_time_hours_ago, d / 3_600_000) }
        } else context.getString(R.string.app_never)

        val bgColor = when {
            isOled -> Color(0xFF000000)
            isDark -> Color(0xFF0D0D0D)
            else -> Color(0xFFF5F5F5)
        }
        val itemBgColor = when {
            isOled -> Color(0xFF0A0A0A)
            isDark -> Color(0xFF1A1A1A)
            else -> Color(0xFFFFFFFF)
        }
        val titleColor = if (isDark) Color.White else Color(0xFF1A1A1A)
        val mutedColor = if (isDark) Color(0xFF9E9E9E) else Color(0xFF757575)
        val dimColor = if (isDark) Color(0xFF616161) else Color(0xFF9E9E9E)
        val faintColor = if (isDark) Color(0xFF424242) else Color(0xFFBDBDBD)

        Column(
            modifier = GlanceModifier.fillMaxSize()
                .background(cp(bgColor))
                .padding(start = 14.dp, top = 14.dp, end = 14.dp, bottom = 12.dp)
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(context.getString(dayNames[dow]), style = TextStyle(
                        color = cp(titleColor), fontSize = 16.sp, fontWeight = FontWeight.Bold
                    ))
                    val subtitle = when {
                        items.isEmpty() -> context.getString(R.string.app_no_anime_airing_today)
                        airedCount == 0 -> context.getString(R.string.app_airing_today_count, items.size)
                        else -> context.getString(R.string.app_airing_today_detailed, items.size, airedCount)
                    }
                    Text(subtitle, style = TextStyle(
                        color = cp(mutedColor), fontSize = 12.sp
                    ))
                }
                val refreshBg = cp(if (isDark) Color(0x33FFFFFF) else Color(0x33000000))
                val refreshIconTint = cp(if (isDark) Color.White else Color(0xFF616161))
                CircleIconButton(
                    imageProvider = ImageProvider(R.drawable.ic_refresh),
                    contentDescription = context.getString(R.string.app_refresh),
                    onClick = action("refresh") { triggerNow(context) },
                    modifier = GlanceModifier.size(32.dp),
                    backgroundColor = refreshBg,
                    contentColor = refreshIconTint
                )
            }
            Spacer(GlanceModifier.height(10.dp))

            LazyColumn(
                modifier = GlanceModifier.defaultWeight().fillMaxWidth()
            ) {
                if (items.isEmpty()) {
                    item {
                        Box(
                            modifier = GlanceModifier.fillMaxWidth().padding(vertical = 20.dp),
                            contentAlignment = Alignment.Center,
                            content = @Composable { Text(context.getString(R.string.app_no_anime_airing_today), style = TextStyle(
                                color = cp(dimColor), fontSize = 14.sp
                            ))}
                        )
                    }
                } else {
                    items(items) { e ->
                        Column {
                            Box(
                                modifier = GlanceModifier.fillMaxWidth()
                                    .padding(horizontal = 2.dp)
                                    .background(cp(itemBgColor)),
                                content = @Composable {
                                    AiringItem(e, coverCache[e.id], nowTs, context, preferEnglish, isDark)
                                }
                            )
                            Spacer(GlanceModifier.height(4.dp))
                        }
                    }
                }
            }

            Spacer(GlanceModifier.height(6.dp))
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(context.getString(R.string.app_updated_ago, ago), style = TextStyle(
                    color = cp(dimColor), fontSize = 10.sp
                ))
                Spacer(GlanceModifier.defaultWeight())
                Text("Tensei", style = TextStyle(
                    color = cp(faintColor), fontSize = 10.sp, fontWeight = FontWeight.Bold
                ))
            }
            Spacer(GlanceModifier.height(4.dp))
        }
    }

    @Composable
    private fun AiringItem(e: WidgetAiringEntry, coverBitmap: Bitmap?, nowTs: Long, context: Context, preferEnglish: Boolean = true, isDark: Boolean = true) {
        fun String?.valid(): String? = this?.takeIf { it.isNotBlank() && it != "null" }
        val displayTitle = if (preferEnglish) e.titleEnglish.valid() ?: e.titleRomaji.valid() ?: e.title
                           else e.titleRomaji.valid() ?: e.titleEnglish.valid() ?: e.title
        val isPast = e.airingAt <= nowTs
        val displayTime = if (isPast) {
            val ago = nowTs - e.airingAt
            val h = (ago / 3600).toInt()
            val m = ((ago % 3600) / 60).toInt()
            when {
                h > 0 && m > 0 -> context.getString(R.string.app_time_hours_minutes_ago, h, m)
                h > 0 -> context.getString(R.string.app_time_hours_ago, h)
                m > 0 -> context.getString(R.string.app_time_minutes_ago, m)
                else -> context.getString(R.string.app_just_now)
            }
        } else {
            val diff = e.timeUntilAiring ?: (e.airingAt - nowTs)
            val h = (diff / 3600).toInt()
            val m = ((diff % 3600) / 60).toInt()
            when {
                h > 0 && m > 0 -> context.getString(R.string.app_time_in_hours_minutes, h, m)
                h > 0 -> context.getString(R.string.app_time_in_hours, h)
                m > 0 -> context.getString(R.string.app_time_in_minutes, m)
                else -> context.getString(R.string.app_time_less_than_minute)
            }
        }

        val score = e.averageScore?.let { " \u00b7 \u2605${it / 10}.${it % 10}" } ?: ""
        val pastTitleColor = if (isDark) Color(0xFF757575) else Color(0xFFBDBDBD)
        val currentTitleColor = if (isDark) Color.White else Color(0xFF1A1A1A)
        val titleColor = if (isPast) pastTitleColor else currentTitleColor
        val pastInfoColor = if (isDark) Color(0xFF555555) else Color(0xFF9E9E9E)
        val currentInfoColor = if (isDark) Color(0xFF9E9E9E) else Color(0xFF757575)
        val infoColor = if (isPast) pastInfoColor else currentInfoColor

        val statusColor = e.userStatus?.let { statusColors[it] }

        Row(
            modifier = GlanceModifier.fillMaxWidth()
                .padding(end = 14.dp)
                .clickable(action("open_${e.id}") {
                    val intent = Intent(context, MainActivity::class.java).apply {
                        putExtra("widget_anime_id", e.id)
                        putExtra("widget_anime_title", e.title)
                        putExtra("widget_anime_cover", e.cover)
                        putExtra("widget_anime_score", e.averageScore ?: 0)
                        putExtra("widget_anime_episode", e.airingEpisode)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    context.startActivity(intent)
                }),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (statusColor != null) {
                Box(modifier = GlanceModifier.width(3.dp).height(80.dp).background(cp(statusColor)), content = {})
                Spacer(GlanceModifier.width(4.dp))
            }
            val coverBg = if (isDark) Color(0xFF242424) else Color(0xFFE0E0E0)
            val coverPlaceholderText = if (isDark) Color(0xFF616161) else Color(0xFF9E9E9E)
            Box(
                modifier = GlanceModifier.size(56.dp, 80.dp)
                    .background(cp(coverBg)),
                contentAlignment = Alignment.Center,
                content = @Composable {
                    if (coverBitmap != null) {
                        Image(
                            provider = ImageProvider(coverBitmap),
                            contentDescription = context.getString(R.string.app_cover),
                            modifier = GlanceModifier.fillMaxSize()
                        )
                    } else {
                        Text(displayTitle.take(1), style = TextStyle(
                            color = cp(coverPlaceholderText), fontSize = 18.sp
                        ))
                    }
                }
            )
            Spacer(GlanceModifier.width(10.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(displayTitle, style = TextStyle(
                    color = cp(titleColor), fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                ))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (statusColor != null) {
                    Text("\u25CF", style = TextStyle(
                        color = cp(statusColor), fontSize = 8.sp
                    ))
                    Spacer(GlanceModifier.width(4.dp))
                }
                Text(context.getString(R.string.app_episode_abbrev, e.airingEpisode), style = TextStyle(
                    color = cp(infoColor), fontSize = 11.sp
                ))
                if (score.isNotEmpty()) {
                    Text(score, style = TextStyle(
                        color = cp(infoColor), fontSize = 11.sp
                    ))
                }
            }
            }
            Spacer(GlanceModifier.width(6.dp))
            Text(displayTime, style = TextStyle(
                color = cp(if (isPast) Color(0xFFF44336) else Color(0xFF4CAF50)),
                fontSize = 11.sp, fontWeight = FontWeight.Medium
            ))
            Spacer(GlanceModifier.width(4.dp))
        }
    }
}

class AiringScheduleWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = AiringScheduleWidget
}

private fun saveWidgetData(context: Context, data: WidgetScheduleData, isAuthed: Boolean = false) {
    val j = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    val saved = j.encodeToString(data)
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit(commit = true) {
        putString(KEY_DATA, saved)
            .putLong(KEY_UPD, System.currentTimeMillis())
            .putBoolean(KEY_WAS_AUTH, isAuthed)
    }
}

private fun roundCorners(bitmap: Bitmap): Bitmap {
    val out = createBitmap(bitmap.width, bitmap.height)
    val canvas = android.graphics.Canvas(out)
    canvas.drawColor(0xFF242424.toInt())
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    canvas.drawRoundRect(RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat()), 8f, 8f, paint)
    paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
    canvas.drawBitmap(bitmap, 0f, 0f, paint)
    if (bitmap != out) bitmap.recycle()
    return out
}

private suspend fun updateWidget(context: Context) {
    try {
        val glanceManager = GlanceAppWidgetManager(context)
        val glanceIds = glanceManager.getGlanceIds(AiringScheduleWidget::class.java)
        if (glanceIds.isNotEmpty()) {
            glanceIds.forEach { id -> AiringScheduleWidget.update(context, id) }
            return
        }
    } catch (_: Exception) {
    }
    try { AiringScheduleWidget.updateAll(context) } catch (_: Exception) {
    }
}

// The widget shows a cover at most 168 x 240 pixels. AniList keeps a medium copy of every
// cover that is 230 pixels wide, which fills that; the large copy named in an address is
// only downloaded when the medium one cannot be loaded.
private fun mediumCoverUrl(cover: String): String? =
    cover.replace("/cover/large/", "/cover/medium/").takeIf { it != cover }

// Shares connections and threads with the app's image loading.
private val coverClient: OkHttpClient by lazy {
    NetworkHelper.getInstance().imageClient.newBuilder()
        .callTimeout(10, TimeUnit.SECONDS)
        .build()
}

private fun downloadCover(url: String): Bitmap? = try {
    coverClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
        if (response.isSuccessful) response.body.byteStream().use { BitmapFactory.decodeStream(it) } else null
    }
} catch (_: Exception) {
    null
}

private fun saveCover(file: File, bitmap: Bitmap) {
    val scale = minOf(168f / bitmap.width, 240f / bitmap.height)
    val scaled = bitmap.scale((bitmap.width * scale).toInt(), (bitmap.height * scale).toInt())
    if (scaled != bitmap) bitmap.recycle()
    val rounded = roundCorners(scaled)
    try {
        FileOutputStream(file).use { rounded.compress(Bitmap.CompressFormat.JPEG, 80, it) }
    } finally {
        rounded.recycle()
    }
}

/**
 * Downloads the covers of [entries] that are not saved yet and deletes the saved covers
 * of entries that are no longer in the list.
 */
private suspend fun cacheCovers(context: Context, entries: List<WidgetAiringEntry>) = coroutineScope {
    // A few downloads at a time, so that a long list does not open every connection at once.
    val downloads = Semaphore(4)
    entries.map { entry ->
        async {
            try {
                val file = File(context.cacheDir, "widget_cover_${entry.id}.jpg")
                if (entry.cover.isNotEmpty() && !(file.exists() && file.length() > 500)) {
                    downloads.withPermit {
                        val bitmap = mediumCoverUrl(entry.cover)?.let { downloadCover(it) } ?: downloadCover(entry.cover)
                        if (bitmap != null) saveCover(file, bitmap)
                    }
                }
            } catch (_: Exception) {
            }
        }
    }.awaitAll()
    val prefix = "widget_cover_"
    val shown = entries.map { it.id }.toSet()
    context.cacheDir.listFiles(FileFilter { file -> file.name.startsWith(prefix) })?.forEach { file ->
        val id = file.name.removePrefix(prefix).removeSuffix(".jpg").toIntOrNull()
        if (id == null || id !in shown) file.delete()
    }
}

class AiringScheduleWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            val token = applicationContext.getSharedPreferences(ANILIST_PREFS, Context.MODE_PRIVATE)
                .let { it.getSecret("auth_token") }
            val data = WidgetScheduleFetcher.fetch(applicationContext, token)
            withContext(Dispatchers.IO) { cacheCovers(applicationContext, data.entries) }
            saveWidgetData(applicationContext, data, token != null)
            updateWidget(applicationContext)
            Result.success()
        } catch (_: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }
}

object WidgetScheduleFetcher {

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    /** Entries per page of the schedule query below. */
    private const val PAGE_SIZE = 50

    /** The whole time allowed for a fetch that keeps the widget from being drawn. */
    private const val QUICK_FETCH_TIMEOUT_MS = 8_000L

    // One query for both fetch paths.
    private val query =
        $$"query($p:Int,$s:Int,$e:Int){Page(page:$p,perPage:50){airingSchedules(airingAt_greater:$s,airingAt_lesser:$e,sort:TIME){id airingAt episode timeUntilAiring mediaId media{id idMal title{romaji english}coverImage{extraLarge medium}episodes status averageScore genres seasonYear isAdult mediaListEntry{id status}}}}}"

    /** One page with the last and the next 24 hours, for a direct update of the widget. */
    suspend fun quickFetch(authToken: String? = null): WidgetScheduleData {
        val ct = System.currentTimeMillis() / 1000
        val parsed = withTimeoutOrNull(QUICK_FETCH_TIMEOUT_MS) {
            requestPage(query, authToken, 1, (ct - 86400).toInt(), (ct + 86400).toInt())?.let { parse(it) }
        }
        return WidgetScheduleData(parsed.orEmpty(), System.currentTimeMillis())
    }

    suspend fun fetch(context: Context, authToken: String? = null): WidgetScheduleData {
        // Prefer the app's own schedule cache when fresh. The widget and the schedule
        // screen consume the SAME AniList airing data; when the app is (or was recently)
        // in use, reusing its cache removes the widget's entire AniList round-trip —
        // previously up to 5 raw unthrottled requests every refresh cycle, fired
        // alongside the app's own startup requests.
        readAppScheduleCache(context, authToken)?.let { return it }

        // The widget ONLY renders today's airing list (see the today-filter in
        // WidgetContent), but this fetch used to pull the full 8-DAY window (up to 5
        // pages × 50 entries) to display one day. A ±24h window with at most 2 pages
        // covers everything the widget can show.
        val ct = System.currentTimeMillis() / 1000
        val windowStart = ct - 86400
        val windowEnd = ct + 86400
        val entries = mutableListOf<WidgetAiringEntry>()
        var page = 1
        while (page <= 2) {
            val parsed = requestPage(query, authToken, page, windowStart.toInt(), windowEnd.toInt())?.let { parse(it) } ?: break
            if (parsed.isEmpty()) break
            entries.addAll(parsed)
            if (parsed.size < PAGE_SIZE) break
            page++
        }

        val cached = loadCached(context)
        if (cached != null) {
            val newIds = entries.map { it.id }.toSet()
            val cachedPast = cached.entries.filter { cachedE ->
                cachedE.airingAt > (ct - 172800) &&
                cachedE.airingAt <= (ct + 86400) &&
                cachedE.dayOfWeek == Calendar.getInstance().apply { timeInMillis = ct * 1000L }.get(Calendar.DAY_OF_WEEK) - 1 &&
                cachedE.id !in newIds
            }
            if (cachedPast.isNotEmpty()) {
                entries.addAll(cachedPast)
            }
            entries.sortBy { it.airingAt }
        }

        if (entries.isEmpty()) {
            loadCached(context)?.let { return it }
        }
        return WidgetScheduleData(entries, System.currentTimeMillis())
    }

    /**
     * Read the app's saved airing-schedule cache (written by the schedule screen's refresh
     * into the app's data cache) when it is at most 30 minutes old, and map it to the
     * widget's entry model. Returns null when the cache is missing, stale or unreadable —
     * the caller then falls back to its own AniList fetch.
     */
    internal fun readAppScheduleCache(context: Context, authToken: String? = null): WidgetScheduleData? {
        return try {
            val saved = com.blissless.tensei.data.cache.readSavedAiringSchedule(context) ?: return null
            val (cache, savedAt) = saved
            if (System.currentTimeMillis() - savedAt > 30 * 60_000L) return null
            val entries = cache.airingAnimeList.map { a ->
                val cal = Calendar.getInstance().apply { timeInMillis = a.airingAt * 1000L }
                WidgetAiringEntry(
                    id = a.id,
                    title = a.title,
                    airingEpisode = a.airingEpisode,
                    airingAt = a.airingAt,
                    timeUntilAiring = a.timeUntilAiring,
                    cover = a.cover,
                    averageScore = a.averageScore,
                    dayOfWeek = cal.get(Calendar.DAY_OF_WEEK) - 1,
                    // No signed-in user → the cached list statuses are meaningless; strip them.
                    userStatus = if (authToken != null) a.userStatus else null,
                    isAdult = a.isAdult,
                    titleEnglish = a.titleEnglish,
                    titleRomaji = a.title,
                    genres = a.genres
                )
            }
            if (entries.isEmpty()) null else WidgetScheduleData(entries, savedAt)
        } catch (_: Exception) {
            null
        }
    }

    private fun loadCached(context: Context): WidgetScheduleData? {
        val cachedJson = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_DATA, null) ?: return null
        return try { json.decodeFromString<WidgetScheduleData>(cachedJson) }
        catch (e: Exception) { ErrorHandler.report("AiringScheduleWidget", "operation failed, returning null", e); null }
    }

    /**
     * Sends one schedule page through the app's shared GraphQL client, so the widget's
     * requests wait in the same queue and rate limiter as the app's own and are retried
     * the same way. Returns null when the request failed.
     */
    private suspend fun requestPage(query: String, authToken: String?, page: Int, windowStart: Int, windowEnd: Int): String? {
        val result = graphQLClient.execute(
            query = query,
            variables = mapOf("p" to page, "s" to windowStart, "e" to windowEnd),
            requiresAuth = authToken != null,
            authToken = authToken,
            clientIds = CLIENT_IDS,
            // The app's own saved schedule was checked first. The client's hour-long
            // response cache would make the widget older than its refresh interval.
            useCache = false,
            maxRateLimitWaitMs = PUBLIC_QUERY_MAX_RATE_LIMIT_WAIT_MS,
            parser = { it }
        )
        return result.data
    }

    private fun parse(json: String): List<WidgetAiringEntry> {
        val root = JSONObject(json)
        val schedules = root.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("airingSchedules") ?: return emptyList()
        val r = mutableListOf<WidgetAiringEntry>()
        for (i in 0 until schedules.length()) {
            try {
                val s = schedules.getJSONObject(i)
                val m = s.optJSONObject("media") ?: continue
                val t = m.optJSONObject("title") ?: continue
                val titleEn = t.optString("english", "").takeIf { it.isNotBlank() && it != "null" }
                val titleRo = t.optString("romaji", "").takeIf { it.isNotBlank() && it != "null" }
                val title = titleEn ?: titleRo ?: "Unknown"
                val coverObject = m.optJSONObject("coverImage")
                // The medium cover is large enough for the widget's pictures.
                val cover = coverObject?.let { c -> c.optString("medium", "").ifBlank { c.optString("extraLarge", "") } } ?: ""
                val score = if (m.has("averageScore") && !m.isNull("averageScore")) m.getInt("averageScore") else null
                val ta = if (s.has("timeUntilAiring") && !s.isNull("timeUntilAiring")) s.getLong("timeUntilAiring") else null
                val status = m.optJSONObject("mediaListEntry")?.optString("status")?.takeIf { it.isNotEmpty() }
                val genres = mutableListOf<String>()
                m.optJSONArray("genres")?.let { arr ->
                    for (j in 0 until arr.length()) { genres.add(arr.optString(j, "")) }
                }
                val adult = m.optBoolean("isAdult", false)
                val cal = Calendar.getInstance().apply { timeInMillis = s.getLong("airingAt") * 1000L }
                r.add(WidgetAiringEntry(m.getInt("id"), title, s.getInt("episode"), s.getLong("airingAt"), ta, cover, score, cal.get(Calendar.DAY_OF_WEEK) - 1, status, adult, titleEn, titleRo, genres))
            } catch (e: Exception) { ErrorHandler.ignore("AiringScheduleWidget", "best-effort operation failed", e) }
        }
        return r
    }
}


