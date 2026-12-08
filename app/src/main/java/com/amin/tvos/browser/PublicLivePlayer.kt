package com.amin.tvos.browser

import android.content.Context
import android.graphics.Matrix
import android.os.Handler
import android.os.Looper
import android.view.TextureView
import android.webkit.WebSettings
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource

/**
 * One native player for the curated public HLS channels. No provider cookies or headers.
 * Media3 handles what the legacy platform player could not: timed ID3 metadata,
 * fMP4 segments, cross-protocol redirects and a single failed segment.
 */
@OptIn(UnstableApi::class)
internal class PublicLivePlayer(
    context: Context,
    private val url: String,
    private val onFrame: () -> Unit,
    private val onFailure: (definitive: Boolean) -> Unit
) : FrameLayout(context) {
    private val handler = Handler(Looper.getMainLooper())
    private val texture = TextureView(context).also {
        it.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitVideo() }
        addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }
    // Identify like the app's own WebView; some public CDNs refuse unknown player agents.
    private val userAgent: String =
        runCatching { WebSettings.getDefaultUserAgent(context) }.getOrDefault("Mozilla/5.0 (Linux; Android)")
    private var player: ExoPlayer? = null
    private var foreground = true
    private var closed = false
    private var rendered = false
    private var announced = false
    private var recoveries = 0
    private var videoWidth = 0
    private var videoHeight = 0
    private val startupTimeout = Runnable { if (!closed && !rendered && foreground) fail(false) }
    private val resetRecoveries = Runnable { recoveries = 0 }

    init {
        startPlayer()
    }

    private fun startPlayer() {
        if (closed) return
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(userAgent)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)
        val source = HlsMediaSource.Factory(http)
            .setAllowChunklessPreparation(true)
            .createMediaSource(MediaItem.fromUri(url))
        val exo = ExoPlayer.Builder(context).build().also { player = it }
        exo.setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            true
        )
        exo.setVideoTextureView(texture)
        exo.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() {
                if (player !== exo || closed) return
                rendered = true
                handler.removeCallbacks(startupTimeout)
                handler.removeCallbacks(resetRecoveries)
                handler.postDelayed(resetRecoveries, 20_000L)
                if (!announced) {
                    announced = true
                    onFrame()
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (player !== exo || videoSize.width <= 0 || videoSize.height <= 0) return
                videoWidth = (videoSize.width * videoSize.pixelWidthHeightRatio).toInt()
                videoHeight = videoSize.height
                fitVideo()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                // A live stream never ends; treat it like a dropped connection.
                if (player === exo && playbackState == Player.STATE_ENDED && !closed && !recover()) fail(false)
            }

            override fun onPlayerError(error: PlaybackException) {
                if (player !== exo || closed) return
                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    exo.seekToDefaultPosition()
                    exo.prepare()
                    return
                }
                val definitive = isDefinitive(error)
                if (definitive || !recover()) fail(definitive)
            }
        })
        exo.setMediaSource(source)
        exo.playWhenReady = foreground
        exo.prepare()
        armTimeout()
    }

    /** Only a removed stream or an undecodable format proves that the route is gone. */
    private fun isDefinitive(error: PlaybackException): Boolean {
        val status = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        return status == 404 || status == 410 ||
            error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
    }

    /** Reopen the stream a few times before reporting failure, also during playback. */
    private fun recover(): Boolean {
        if (recoveries >= MAX_RECOVERIES) return false
        recoveries += 1
        releasePlayer()
        handler.postDelayed({ if (!closed && player == null) startPlayer() }, 1_200L * recoveries)
        return true
    }

    fun setForeground(visible: Boolean) {
        if (closed || foreground == visible) return
        foreground = visible
        if (visible) armTimeout() else handler.removeCallbacks(startupTimeout)
        player?.playWhenReady = visible
    }

    fun release() {
        closed = true
        handler.removeCallbacksAndMessages(null)
        releasePlayer()
    }

    private fun releasePlayer() {
        handler.removeCallbacks(startupTimeout)
        handler.removeCallbacks(resetRecoveries)
        player?.let {
            it.clearVideoTextureView(texture)
            it.release()
        }
        player = null
        rendered = false
    }

    private fun armTimeout() {
        handler.removeCallbacks(startupTimeout)
        if (foreground && !rendered) handler.postDelayed(startupTimeout, 18_000L)
    }

    private fun fail(definitive: Boolean) {
        if (closed) return
        release()
        onFailure(definitive)
    }

    private fun fitVideo() {
        val w = texture.width
        val h = texture.height
        if (w == 0 || h == 0 || videoWidth <= 0 || videoHeight <= 0) return
        val containerRatio = w.toFloat() / h
        val videoRatio = videoWidth.toFloat() / videoHeight
        texture.setTransform(Matrix().apply {
            setScale(minOf(1f, videoRatio / containerRatio), minOf(1f, containerRatio / videoRatio), w / 2f, h / 2f)
        })
    }

    private companion object {
        const val MAX_RECOVERIES = 3
    }
}
