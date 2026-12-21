package com.alzawy.launcher.ui

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView

/** Video latar tanpa suara, berulang terus, memenuhi layar (center-crop) tanpa meregangkan gambar. */
class LoopingVideoView(context: Context, private val rawRes: Int) : TextureView(context), TextureView.SurfaceTextureListener {
    private var mp: MediaPlayer? = null
    private var surface: Surface? = null
    private var vw = 0
    private var vh = 0

    init { surfaceTextureListener = this }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
        surface = Surface(st)
        // kalau gagal, latar cadangan (Canvas) di belakangnya tetap terlihat
        mp = runCatching {
            MediaPlayer().apply {
                resources.openRawResourceFd(rawRes).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                setSurface(surface)
                isLooping = true
                setVolume(0f, 0f)
                setOnVideoSizeChangedListener { _, a, b -> vw = a; vh = b; cover() }
                setOnPreparedListener { it.start() }
                prepareAsync()
            }
        }.getOrNull()
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = cover()
    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        mp?.release(); mp = null
        surface?.release(); surface = null
        return true
    }

    fun pausePlayback() { runCatching { mp?.pause() } }
    fun resumePlayback() { runCatching { mp?.start() } }

    private fun cover() {
        if (vw == 0 || vh == 0 || width == 0 || height == 0) return
        val viewAspect = width.toFloat() / height
        val videoAspect = vw.toFloat() / vh
        val sx = if (videoAspect > viewAspect) videoAspect / viewAspect else 1f
        val sy = if (videoAspect > viewAspect) 1f else viewAspect / videoAspect
        setTransform(Matrix().apply { setScale(sx, sy, width / 2f, height / 2f) })
    }
}
