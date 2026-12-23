package com.alzawy.launcher.ui

import android.content.Context
import android.media.MediaPlayer
import android.view.SurfaceHolder
import android.view.SurfaceView

/** Video latar tanpa suara, berulang. SurfaceView dipakai karena jauh lebih ringan daripada TextureView. */
class LoopingVideoView(context: Context, private val rawRes: Int) : SurfaceView(context), SurfaceHolder.Callback {
    private var mp: MediaPlayer? = null

    init { holder.addCallback(this) }

    override fun surfaceCreated(h: SurfaceHolder) {
        mp = runCatching {
            MediaPlayer().apply {
                resources.openRawResourceFd(rawRes).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                setDisplay(h)
                isLooping = true
                setVolume(0f, 0f)
                setOnPreparedListener {
                    it.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING)
                    it.start()
                }
                prepareAsync()
            }
        }.getOrNull()
    }

    override fun surfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) {}
    override fun surfaceDestroyed(h: SurfaceHolder) { mp?.release(); mp = null }

    fun pausePlayback() { runCatching { mp?.pause() } }
    fun resumePlayback() { runCatching { mp?.start() } }
}
