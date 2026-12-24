package com.lvleerkat.airm.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.lvleerkat.airm.R
import com.lvleerkat.airm.bus.GestureBus
import com.lvleerkat.airm.data.AppSettings
import com.lvleerkat.airm.data.SettingsRepository
import com.lvleerkat.airm.engine.EngineSnapshot
import com.lvleerkat.airm.engine.GestureEngine
import com.lvleerkat.airm.engine.GestureEvent
import com.lvleerkat.airm.engine.HandFrame
import com.lvleerkat.airm.ui.MainActivity
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Foreground service (type camera) that owns the camera pipeline and the gesture engine.
 * Must be started while the activity is visible (Android's while-in-use camera rule).
 */
class HandTrackingService : LifecycleService() {

    private val engine = GestureEngine()
    private val engineExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var tracker: HandTracker? = null
    private var running = false
    private val mainHandler = Handler(Looper.getMainLooper())
    /** Last time a hand was seen, or the service started / the screen came on. Engine thread + receiver. */
    @Volatile private var lastActivityMs = 0L
    /** From settings; 0 = never turn off. Engine thread. */
    private var idleStopMs = AppSettings().idleStopMin * 60_000L

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    disarm("screen off")
                    tracker?.pause()
                }
                Intent.ACTION_SCREEN_ON -> {
                    lastActivityMs = SystemClock.uptimeMillis()
                    tracker?.resume()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (running) return START_NOT_STICKY

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "AirM needs camera permission", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0,
            )
        } catch (e: Exception) {
            Toast.makeText(this, "Could not start. Open AirM and press Start.", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        startPipeline()
        return START_NOT_STICKY
    }

    private fun startPipeline() {
        GestureBus.engineRunning.value = true
        lastActivityMs = SystemClock.uptimeMillis()

        lifecycleScope.launch {
            SettingsRepository(this@HandTrackingService).flow.collect { settings ->
                val cfg = settings.toEngineConfig()
                post {
                    engine.config = cfg
                    idleStopMs = settings.idleStopMin * 60_000L
                }
            }
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        tracker = HandTracker(this, this) { frame, now ->
            post { onFrame(frame, now) }
        }.also { it.start() }
    }

    /** Engine thread. */
    private fun onFrame(frame: HandFrame?, nowMs: Long) {
        if (frame != null) {
            lastActivityMs = nowMs
        } else if (idleStopMs > 0 && nowMs - lastActivityMs > idleStopMs) {
            // Nobody has used AirM for a while: stop the camera. The Quick Settings tile restarts it.
            mainHandler.post { stopSelf() }
            return
        }
        val out = engine.process(frame, nowMs)
        GestureBus.snapshot.value = out.snapshot
        out.events.forEach(::publish)
    }

    private fun publish(event: GestureEvent) {
        GestureBus.emit(event)
    }

    /** Runs [block] on the engine thread; silently dropped once the service is shutting down. */
    private fun post(block: () -> Unit) {
        try {
            engineExecutor.execute(block)
        } catch (_: java.util.concurrent.RejectedExecutionException) {
        }
    }

    private fun disarm(reason: String) {
        post {
            val events = engine.disarm(reason, SystemClock.uptimeMillis())
            if (events.isNotEmpty()) {
                GestureBus.snapshot.value = GestureBus.snapshot.value.copy(armed = false)
                events.forEach(::publish)
            }
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        if (running) {
            runCatching { unregisterReceiver(screenReceiver) }
            tracker?.stop()
            tracker = null
            disarm("engine stopped")
        }
        engineExecutor.shutdown()
        running = false
        GestureBus.engineRunning.value = false
        GestureBus.snapshot.value = EngineSnapshot()
        super.onDestroy()
    }

    private fun buildNotification(): android.app.Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.notif_channel_name), NotificationManager.IMPORTANCE_LOW)
        )
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val stop = PendingIntent.getService(
            this, 1, Intent(this, HandTrackingService::class.java).setAction(ACTION_STOP), flags
        )
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), flags)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_airm)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(R.string.notif_text))
            .setOngoing(true)
            .setColor(ContextCompat.getColor(this, R.color.airm_accent))
            .setContentIntent(open)
            .addAction(0, getString(R.string.notif_stop), stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        const val ACTION_START = "com.lvleerkat.airm.action.START"
        const val ACTION_STOP = "com.lvleerkat.airm.action.STOP"
        private const val CHANNEL_ID = "tracking"
        private const val NOTIFICATION_ID = 1
        /** No hand for this long: AirM stops itself to save battery. */

        /** Call only while the activity is in the foreground. */
        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context, Intent(context, HandTrackingService::class.java).setAction(ACTION_START)
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, HandTrackingService::class.java))
        }
    }
}
