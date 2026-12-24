package com.lvleerkat.airm.service

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent

/**
 * Volume and playback control through Android's standard media keys. The keys go to whichever
 * app holds the active media session; not every app responds to all of them.
 */
class MediaControls(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())

    private var seekKey = 0
    private var seekStart = 0L
    private var seekRepeat = 0
    private val seekTick = object : Runnable {
        override fun run() {
            if (seekKey == 0) return
            send(KeyEvent.ACTION_DOWN, seekKey, seekStart, ++seekRepeat)
            handler.postDelayed(this, SEEK_REPEAT_MS)
        }
    }

    fun volumeUp() = volume(AudioManager.ADJUST_RAISE)
    fun volumeDown() = volume(AudioManager.ADJUST_LOWER)
    fun playPause() = press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    fun nextTrack() = press(KeyEvent.KEYCODE_MEDIA_NEXT)
    fun previousTrack() = press(KeyEvent.KEYCODE_MEDIA_PREVIOUS)

    /** Holds the rewind or fast forward key down until [stopSeek]. */
    fun startSeek(forward: Boolean) {
        stopSeek()
        seekKey = if (forward) KeyEvent.KEYCODE_MEDIA_FAST_FORWARD else KeyEvent.KEYCODE_MEDIA_REWIND
        seekStart = SystemClock.uptimeMillis()
        seekRepeat = 0
        send(KeyEvent.ACTION_DOWN, seekKey, seekStart, 0)
        handler.postDelayed(seekTick, SEEK_REPEAT_MS)
    }

    fun stopSeek() {
        if (seekKey == 0) return
        handler.removeCallbacks(seekTick)
        send(KeyEvent.ACTION_UP, seekKey, seekStart, 0)
        seekKey = 0
    }

    private fun volume(direction: Int) {
        runCatching { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI) }
    }

    private fun press(key: Int) {
        val now = SystemClock.uptimeMillis()
        send(KeyEvent.ACTION_DOWN, key, now, 0)
        send(KeyEvent.ACTION_UP, key, now, 0)
    }

    private fun send(action: Int, key: Int, downTime: Long, repeat: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(downTime, SystemClock.uptimeMillis(), action, key, repeat))
    }

    private companion object {
        const val SEEK_REPEAT_MS = 500L
    }
}
