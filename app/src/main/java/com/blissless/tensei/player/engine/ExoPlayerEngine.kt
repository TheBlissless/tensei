package com.blissless.tensei.player.engine

import android.content.Context
import android.util.Log
import android.view.View
import android.widget.FrameLayout
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView

/** Time that stays loaded behind the play position, so that a short rewind does not load again. */
private const val BACK_BUFFER_MS = 30_000

class ExoPlayerEngine(
    private val context: Context,
    private val bufferAheadSeconds: Int,
    private val onGetCacheDataSourceFactory: ((referer: String) -> Any?)? = null,
) : PlayerEngine {

    private var listener: PlayerEngine.Listener? = null
    private var exoPlayer: ExoPlayer? = null

    private var _isPlaying = false
    private var _currentPosition = 0L
    private var _duration = 0L
    private var _bufferedPosition = 0L
    private var _playbackState = PlayerEngine.STATE_IDLE
    private var _currentSubtitleTracks = emptyList<EmbeddedSubtitleTrack>()

    private val playerView: PlayerView by lazy {
        PlayerView(context).apply {
            useController = false
            setShowNextButton(false)
            setShowPreviousButton(false)
            setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
            controllerShowTimeoutMs = 3000
            controllerAutoShow = false
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
    }

    /** The stream that is loaded now; kept to be able to load it again (see [retryWithoutCertificateCheck]). */
    private var currentLoad: StreamLoad? = null
    private var retriedWithoutCertificateCheck = false

    private class StreamLoad(
        val url: String,
        val mimeType: String?,
        val subtitleConfigs: List<SubtitleConfig>,
        val headers: Map<String, String>,
        val referer: String,
        /** True when the app's own media client loads the stream (no extension client). */
        val usesAppClient: Boolean,
    )

    override val view: View get() = playerView

    override val isPlaying: Boolean get() = _isPlaying
    override val currentPosition: Long get() = exoPlayer?.currentPosition ?: _currentPosition
    override val duration: Long get() = exoPlayer?.duration ?: _duration
    override val bufferedPosition: Long get() = exoPlayer?.bufferedPosition ?: _bufferedPosition
    override val playbackState: Int get() = _playbackState
    override val currentSubtitleTracks: List<EmbeddedSubtitleTrack> get() = _currentSubtitleTracks

    override val isHls: Boolean get() = _isHls
    private var _isHls = false

    /** True for a stream that this device serves itself, such as the file of a torrent; the local proxy is not one, because it loads from the network. */
    internal fun isServedByDevice(url: String): Boolean {
        val host = try { java.net.URI(url).host } catch (_: Exception) { null } ?: return false
        val loopback = host == "127.0.0.1" || host.equals("localhost", ignoreCase = true) ||
            host == "[::1]" || host == "::1"
        return loopback && !url.contains(":${com.blissless.tensei.player.proxy.LocalProxyServer.PROXY_PORT}")
    }

    fun getExoPlayer(): ExoPlayer? = exoPlayer

    override fun loadMedia(
        url: String,
        mimeType: String?,
        startPositionMs: Long,
        subtitleConfigs: List<SubtitleConfig>,
        headers: Map<String, String>,
        referer: String,
        httpClient: Any?,
    ) {
        load(url, mimeType, startPositionMs, subtitleConfigs, headers, referer, httpClient, insecureTls = false)
    }

    private fun load(
        url: String,
        mimeType: String?,
        startPositionMs: Long,
        subtitleConfigs: List<SubtitleConfig>,
        headers: Map<String, String>,
        referer: String,
        httpClient: Any?,
        insecureTls: Boolean,
    ) {
        val bufferAheadMs = bufferAheadSeconds * 1000
        val maxBufferMs = maxOf(bufferAheadMs + 60000, 180000)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(bufferAheadMs, maxBufferMs, 1500, 3000)
            // The last half minute stays loaded, so a short rewind does not load it again.
            .setBackBuffer(BACK_BUFFER_MS, false)
            .build()

        currentLoad = StreamLoad(url, mimeType, subtitleConfigs, headers, referer, httpClient !is okhttp3.OkHttpClient)
        if (!insecureTls) retriedWithoutCertificateCheck = false

        // The cache data source is bound to the certificate-checking client, so a stream
        // loaded without certificate checks plays straight from the network instead.
        // A stream that this device serves itself (the torrent stream server) is already
        // on disk and is not written into the video cache a second time.
        @Suppress("UNCHECKED_CAST")
        val cacheFactory = if (insecureTls || isServedByDevice(url)) null
            else onGetCacheDataSourceFactory?.invoke(referer) as? androidx.media3.datasource.DataSource.Factory

        // A stream of an extension is loaded with the extension's own client. Everything
        // else uses the app's media client, which checks the server's certificate the same
        // way a browser does.
        val networkHelper = try { eu.kanade.tachiyomi.network.NetworkHelper.getInstance() } catch (_: Exception) { null }
        val appClient = if (insecureTls) networkHelper?.trustAllClient else networkHelper?.mediaClient
        val requestHeaders = if (headers.isNotEmpty()) headers else mapOf("Referer" to referer)
        val upstreamFactory = if (httpClient is okhttp3.OkHttpClient) {
            androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(httpClient)
                .setDefaultRequestProperties(requestHeaders)
        } else if (appClient != null) {
            androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(appClient)
                .setDefaultRequestProperties(requestHeaders)
        } else {
            DefaultHttpDataSource.Factory()
                .setConnectTimeoutMs(20000)
                .setReadTimeoutMs(20000)
                .setDefaultRequestProperties(requestHeaders)
        }

        val dataSourceFactory = cacheFactory ?: upstreamFactory

        _isHls = url.contains(".m3u8") || url.contains("/m3u8")

        val resolvedMimeType = mimeType ?: when {
            _isHls -> MimeTypes.APPLICATION_M3U8
            url.contains(".mp4") -> MimeTypes.VIDEO_MP4
            url.contains(".webm") -> MimeTypes.VIDEO_WEBM
            url.contains(".mkv") -> "video/x-matroska"
            url.contains(".avi") -> "video/x-msvideo"
            url.contains(".mov") -> "video/quicktime"
            else -> MimeTypes.VIDEO_MP4
        }

        // Release previous ExoPlayer if any (e.g. server/quality change)
        exoPlayer?.removeListener(playerListener)
        exoPlayer?.release()

        exoPlayer = ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(dataSourceFactory))
            .setLoadControl(loadControl)
            .build()
            .apply {
                addListener(playerListener)
                playerView.player = this
            }

        val mediaSubtitleConfigs = subtitleConfigs.map { config ->
            MediaItem.SubtitleConfiguration.Builder(config.url.toUri())
                .setMimeType(config.mimeType)
                .setLanguage(config.language)
                .setSelectionFlags(if (config.selected) C.SELECTION_FLAG_DEFAULT else 0)
                .build()
        }

        val mediaItem = MediaItem.Builder()
            .setUri(url)
            .setMimeType(resolvedMimeType)
            .setSubtitleConfigurations(mediaSubtitleConfigs)
            .build()

        if (startPositionMs > 0) {
            exoPlayer?.setMediaItem(mediaItem, startPositionMs)
        } else {
            exoPlayer?.setMediaItem(mediaItem)
        }
    }

    override fun prepare() {
        exoPlayer?.prepare()
    }

    override fun stop() {
        exoPlayer?.stop()
    }

    override fun clearMediaItems() {
        exoPlayer?.clearMediaItems()
    }

    override fun release() {
        exoPlayer?.removeListener(playerListener)
        exoPlayer?.release()
        exoPlayer = null
    }

    override fun play() {
        exoPlayer?.playWhenReady = true
    }

    override fun pause() {
        exoPlayer?.pause()
    }

    override fun togglePlayPause() {
        val player = exoPlayer ?: return
        player.playWhenReady = !player.playWhenReady
    }

    override fun seekTo(positionMs: Long) {
        exoPlayer?.seekTo(positionMs)
    }

    override fun seekOutsideBuffer(positionMs: Long) {
        val player = exoPlayer ?: return
        val item = player.currentMediaItem
        val isHls = item?.localConfiguration?.mimeType == MimeTypes.APPLICATION_M3U8
        if (isHls) {
            player.seekTo(positionMs)
        } else if (positionMs > player.bufferedPosition) {
            val wasPlaying = player.playWhenReady
            if (item != null) {
                val clippedItem = item.buildUpon()
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(positionMs)
                            .build()
                    )
                    .build()
                player.setMediaItem(clippedItem)
                player.prepare()
                player.playWhenReady = wasPlaying
            } else {
                player.seekTo(positionMs)
            }
        } else {
            player.seekTo(positionMs)
        }
    }

    override fun setPlaybackSpeed(speed: Float) {
        exoPlayer?.setPlaybackSpeed(speed)
    }

    override fun setVolume(volume: Float) {
        exoPlayer?.volume = volume
    }

    override var playWhenReady: Boolean
        get() = exoPlayer?.playWhenReady ?: false
        set(value) { exoPlayer?.playWhenReady = value }

    override fun disableSubtitles() {
        val player = exoPlayer ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
    }

    override fun rebuildWithSubtitles(
        url: String,
        subtitleConfigs: List<SubtitleConfig>,
        startPositionMs: Long,
        playWhenReady: Boolean,
    ) {
        val player = exoPlayer ?: return
        val mediaSubtitleConfigs = subtitleConfigs.map { config ->
            MediaItem.SubtitleConfiguration.Builder(config.url.toUri())
                .setMimeType(config.mimeType)
                .setLanguage(config.language)
                .setSelectionFlags(if (config.selected) C.SELECTION_FLAG_DEFAULT else 0)
                .build()
        }
        val currentItem = player.currentMediaItem
        if (currentItem == null) {
            return
        }
        val newItem = currentItem.buildUpon()
            .setSubtitleConfigurations(mediaSubtitleConfigs)
            .build()
        player.stop()
        player.setMediaItem(newItem, startPositionMs)
        player.prepare()
        player.playWhenReady = playWhenReady
        // Ensure text tracks are not disabled after rebuilding (the Off flow disables them).
        if (subtitleConfigs.isNotEmpty() && player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)) {
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .build()
        }
    }

    override fun setResizeMode(mode: Int) {
        // PlayerScreen passes the official media3 AspectRatioFrameLayout constants directly:
        //   RESIZE_MODE_FIT (0)  -> 16:9 / Fit (letterbox)
        //   RESIZE_MODE_FILL (3) -> Stretch (fills the whole view, ignoring the aspect ratio)
        // Forwarding the constant lets PlayerView handle both natively.
        playerView.resizeMode = mode
    }

    override fun selectSubtitleTrack(index: Int) {
        val player = exoPlayer ?: return
        val textTracks = _currentSubtitleTracks
        if (index in textTracks.indices) {
            val track = textTracks[index]
            overrideSubtitleTrack(track.trackIndex, 0)
        }
    }

    override fun overrideSubtitleTrack(trackIndex: Int, groupIndex: Int) {
        val player = exoPlayer ?: return
        val tracks = player.currentTracks
        for (i in 0 until tracks.groups.size) {
            val group = tracks.groups[i]
            if (group.type == C.TRACK_TYPE_TEXT) {
                val override = TrackSelectionOverride(group.mediaTrackGroup, listOf(trackIndex))
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setOverrideForType(override)
                    .build()
                return
            }
        }
    }

    fun setPlayerViewResizeMode(mode: Int) {
        setResizeMode(mode)
    }

    override fun setListener(listener: PlayerEngine.Listener) {
        this.listener = listener
    }

    fun updatePosition(position: Long, duration: Long, buffered: Long) {
        _currentPosition = position
        _duration = duration
        _bufferedPosition = buffered
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
            _isPlaying = playing
            listener?.onIsPlayingChanged(playing)
        }

        override fun onPlaybackSuppressionReasonChanged(reason: Int) {
            // Buffering state managed externally
        }

        override fun onTracksChanged(tracks: Tracks) {
            val discovered = mutableListOf<EmbeddedSubtitleTrack>()
            for (groupIndex in 0 until tracks.groups.size) {
                val group = tracks.groups[groupIndex]
                if (group.type == C.TRACK_TYPE_TEXT) {
                    for (trackIndex in 0 until group.length) {
                        val format = group.getTrackFormat(trackIndex)
                        val label = format.label
                            ?: format.language
                            ?: "Track ${discovered.size + 1}"
                        discovered.add(
                            EmbeddedSubtitleTrack(
                                trackIndex = trackIndex,
                                label = label,
                            )
                        )
                    }
                }
            }
            _currentSubtitleTracks = discovered
            listener?.onTracksChanged(discovered)
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.e("ExoPlayerEngine", "onPlayerError: code=${error.errorCode}")
            if (retryWithoutCertificateCheck(error)) return
            listener?.onError(error.message ?: "Playback error")
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _playbackState = when (playbackState) {
                Player.STATE_IDLE -> PlayerEngine.STATE_IDLE
                Player.STATE_BUFFERING -> PlayerEngine.STATE_BUFFERING
                Player.STATE_READY -> PlayerEngine.STATE_READY
                Player.STATE_ENDED -> PlayerEngine.STATE_ENDED
                else -> PlayerEngine.STATE_IDLE
            }
            listener?.onPlaybackStateChanged(_playbackState)
        }
    }

    /**
     * When the device rejects the certificate of a stream that the app's own client
     * loads, load the same stream once more without certificate checks. Some video hosts
     * use expired or self-signed certificates; the alternative is an error the user can
     * do nothing about. Streams of extensions keep the certificate handling of the
     * extension and are not retried.
     *
     * @return true when the stream is being loaded again
     */
    private fun retryWithoutCertificateCheck(error: PlaybackException): Boolean {
        val load = currentLoad ?: return false
        if (retriedWithoutCertificateCheck || !load.usesAppClient || !isCertificateError(error)) return false
        retriedWithoutCertificateCheck = true
        Log.w("ExoPlayerEngine", "The server's certificate was rejected; loading this stream again without certificate checks")
        val resumePlaying = playWhenReady
        load(
            url = load.url,
            mimeType = load.mimeType,
            startPositionMs = _currentPosition,
            subtitleConfigs = load.subtitleConfigs,
            headers = load.headers,
            referer = load.referer,
            httpClient = null,
            insecureTls = true,
        )
        prepare()
        playWhenReady = resumePlaying
        return true
    }

    /** True when the error was caused by a rejected server certificate. */
    private fun isCertificateError(error: Throwable): Boolean {
        var cause: Throwable? = error
        var depth = 0
        while (cause != null && depth < 10) {
            if (cause is java.security.cert.CertificateException ||
                cause is java.security.cert.CertPathValidatorException ||
                cause is javax.net.ssl.SSLPeerUnverifiedException
            ) {
                return true
            }
            cause = cause.cause
            depth++
        }
        return false
    }
}
