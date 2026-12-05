package com.amin.tvos.browser

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import android.widget.FrameLayout

/** One native player for selected public HLS channels. No provider cookies or headers. */
internal class PublicLivePlayer(
    context: Context,
    private val url: String,
    private val onFrame: () -> Unit,
    private val onFailure: (definitive: Boolean) -> Unit
) : FrameLayout(context), TextureView.SurfaceTextureListener {
    private val timeoutHandler = Handler(Looper.getMainLooper())
    private val texture = TextureView(context).also {
        it.surfaceTextureListener = this
        addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }
    private var surface: Surface? = null
    private var media: MediaPlayer? = null
    private var prepared = false
    private var foreground = true
    private var closed = false
    private var rendered = false
    private var videoWidth = 0
    private var videoHeight = 0
    private val startupTimeout = Runnable {
        if (!closed && !rendered && foreground) fail(false)
    }

    override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
        if (closed) return
        val target = Surface(surfaceTexture).also { surface = it }
        val player = MediaPlayer().also { media = it }
        player.setOnPreparedListener {
            if (media === it && !closed) {
                prepared = true
                if (foreground) runCatching { it.start() }.onFailure { fail(false) }
            }
        }
        player.setOnVideoSizeChangedListener { mp, w, h ->
            if (media !== mp) return@setOnVideoSizeChangedListener
            videoWidth = w
            videoHeight = h
            fitVideo()
        }
        player.setOnInfoListener { mp, what, _ ->
            if (media === mp && !closed && !rendered && what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                rendered = true
                timeoutHandler.removeCallbacks(startupTimeout)
                onFrame()
            }
            false
        }
        player.setOnErrorListener { mp, _, extra ->
            if (media === mp && !closed) {
                // Generic I/O/timeout is not proof that the channel is gone.
                fail(extra == MediaPlayer.MEDIA_ERROR_UNSUPPORTED || extra == MediaPlayer.MEDIA_ERROR_MALFORMED)
            }
            true
        }
        player.setOnCompletionListener { if (media === it && !closed) fail(false) }
        runCatching {
            player.setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
            player.setSurface(target)
            player.setDataSource(context, Uri.parse(url))
            player.prepareAsync()
            armTimeout()
        }.onFailure { fail(false) }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = fitVideo()
    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
    override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
        clearPlayer()
        return true
    }

    fun setForeground(visible: Boolean) {
        if (closed || foreground == visible) return
        foreground = visible
        if (visible) armTimeout() else timeoutHandler.removeCallbacks(startupTimeout)
        if (prepared) runCatching { if (visible) media?.start() else media?.pause() }
    }

    fun release() {
        closed = true
        clearPlayer()
    }

    private fun clearPlayer() {
        timeoutHandler.removeCallbacks(startupTimeout)
        media?.release()
        media = null
        surface?.release()
        surface = null
        prepared = false
        rendered = false
    }

    private fun armTimeout() {
        timeoutHandler.removeCallbacks(startupTimeout)
        if (foreground && !rendered) timeoutHandler.postDelayed(startupTimeout, 18_000L)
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
}
