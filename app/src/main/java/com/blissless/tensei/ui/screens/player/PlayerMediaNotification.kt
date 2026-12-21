package com.blissless.tensei.ui.screens.player

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.ui.PlayerNotificationManager
import com.blissless.tensei.MainActivity
import com.blissless.tensei.R

/**
 * Real Android playback notification (media style) for the in-app player.
 * Shows title/episode, play/pause and a seekable progress bar.
 */
internal class PlayerMediaNotification(
    private val context: Context,
) {
    private var notificationManager: PlayerNotificationManager? = null
    private var mediaSession: MediaSession? = null
    private var currentPlayer: Player? = null
    private var lastTitle: String? = null
    private var lastEpisode: Int? = null
    private var lastEpisodeTitle: String? = null

    fun show(player: Player, title: String, episode: Int, episodeTitle: String?) {
        createChannel()

        val metaChanged = lastTitle != title || lastEpisode != episode || lastEpisodeTitle != episodeTitle
        if (currentPlayer !== player || mediaSession == null) {
            hideInternal(releaseSession = true)
            mediaSession = MediaSession.Builder(context, player).build()
            currentPlayer = player
        } else if (metaChanged) {
            // Rebuild so the description adapter reflects new metadata.
            notificationManager?.setPlayer(null)
            notificationManager = null
        }

        if (notificationManager == null) {
            val descriptionAdapter = object : PlayerNotificationManager.MediaDescriptionAdapter {
                override fun getCurrentContentTitle(player: Player): CharSequence =
                    title.ifBlank { context.getString(R.string.app_name) }

                override fun createCurrentContentIntent(player: Player): PendingIntent? {
                    val intent = Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
                    return PendingIntent.getActivity(context, 0, intent, flags)
                }

                override fun getCurrentContentText(player: Player): CharSequence {
                    val ep = context.getString(R.string.player_episode_label, episode)
                    return if (!episodeTitle.isNullOrBlank()) "$ep · $episodeTitle" else ep
                }

                override fun getCurrentLargeIcon(
                    player: Player,
                    callback: PlayerNotificationManager.BitmapCallback,
                ): android.graphics.Bitmap? = null
            }

            notificationManager = PlayerNotificationManager.Builder(context, NOTIFICATION_ID, CHANNEL_ID)
                .setChannelNameResourceId(R.string.player_notification_channel_name)
                .setChannelDescriptionResourceId(R.string.player_notification_channel_description)
                .setSmallIconResourceId(R.drawable.ic_launcher_foreground)
                .setMediaDescriptionAdapter(descriptionAdapter)
                .setNotificationListener(object : PlayerNotificationManager.NotificationListener {})
                .build().apply {
                    setUseNextAction(false)
                    setUsePreviousAction(false)
                    setUseStopAction(false)
                    setUseFastForwardAction(false)
                    setUseRewindAction(false)
                    setUsePlayPauseActions(true)
                    // Enables lockscreen/notification seek integration.
                    mediaSession?.platformToken?.let { setMediaSessionToken(it) }
                    setPlayer(player)
                }
        } else {
            notificationManager?.setPlayer(player)
        }

        lastTitle = title
        lastEpisode = episode
        lastEpisodeTitle = episodeTitle
    }

    fun hide() {
        hideInternal(releaseSession = true)
    }

    private fun hideInternal(releaseSession: Boolean) {
        notificationManager?.setPlayer(null)
        notificationManager = null
        if (releaseSession) {
            mediaSession?.release()
            mediaSession = null
            currentPlayer = null
            lastTitle = null
            lastEpisode = null
            lastEpisodeTitle = null
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.player_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.player_notification_channel_description)
            setShowBadge(false)
            setSound(null, null)
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "tensei_playback"
        private const val NOTIFICATION_ID = 2201
    }
}
