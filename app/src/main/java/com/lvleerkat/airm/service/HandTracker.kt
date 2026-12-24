package com.lvleerkat.airm.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Range
import android.util.Size
import android.view.Display
import android.widget.Toast
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import com.lvleerkat.airm.BuildConfig
import com.lvleerkat.airm.bus.GestureBus
import com.lvleerkat.airm.engine.HandFrame
import com.lvleerkat.airm.engine.Handedness
import com.lvleerkat.airm.engine.Landmark
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Front camera (CameraX ImageAnalysis) → upright + mirrored bitmap → MediaPipe HandLandmarker
 * (LIVE_STREAM). Results are delivered to [onFrame] on MediaPipe's thread.
 *
 * Frames live only in memory and are dropped right after processing. Nothing is saved or sent.
 */
class HandTracker(
    private val context: Context,
    private val owner: LifecycleOwner,
    private val onFrame: (HandFrame?, Long) -> Unit,
) {
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val displayManager = context.getSystemService(DisplayManager::class.java)

    @Volatile private var landmarker: HandLandmarker? = null
    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var camera: Camera? = null
    /** Camera frame rate last asked for; 0 = not asked yet. */
    @Volatile private var requestedFps = 0

    private val gpuPrefs = context.getSharedPreferences("gpu", Context.MODE_PRIVATE)
    /** Results still needed before the GPU attempt counts as working; 0 = proven or on CPU. */
    @Volatile private var gpuUnproven = 0
    @Volatile private var paused = false
    @Volatile private var lastHandSeenMs = 0L
    /** Time slot of the last processed frame, see [analyze]. */
    private var frameSlotMs = 0.0
    private var lastTimestamp = 0L
    /** Raw camera copy, written over every frame. Analysis thread only. */
    private var rawFrame: Bitmap? = null
    private var fpsCount = 0
    private var fpsWindowStart = 0L

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) analysis?.targetRotation = currentRotation()
        }
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
    }

    fun start() {
        analysisExecutor.execute { landmarker = createLandmarker() }
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                provider = future.get()
                if (!paused) bind()
            } catch (e: Exception) {
                showError("AirM could not start the camera")
            }
        }, ContextCompat.getMainExecutor(context))
        displayManager.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
    }

    /** Main thread. Releases the camera (screen off). */
    fun pause() {
        if (paused) return
        paused = true
        provider?.unbindAll()
        analysis = null
        camera = null
    }

    /** Main thread. */
    fun resume() {
        if (!paused) return
        paused = false
        bind()
    }

    /** Main thread. */
    fun stop() {
        paused = true
        runCatching { displayManager.unregisterDisplayListener(displayListener) }
        provider?.unbindAll()
        analysis = null
        camera = null
        analysisExecutor.execute {
            clearGpuMark() // a normal stop is not a crash
            runCatching { landmarker?.close() }
            landmarker = null
        }
        analysisExecutor.shutdown()
        GestureBus.fps.value = 0f
    }

    private fun showError(message: String) {
        ContextCompat.getMainExecutor(context).execute {
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    private fun currentRotation(): Int =
        displayManager.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: 0

    private fun bind() {
        val p = provider ?: return
        val selector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            .setResolutionStrategy(
                ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
            )
            .build()
        val a = ImageAnalysis.Builder()
            .setResolutionSelector(selector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setTargetRotation(currentRotation())
            .build()
        a.setAnalyzer(analysisExecutor, ::analyze)
        try {
            p.unbindAll()
            camera = p.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, a)
            analysis = a
            requestedFps = 0 // a newly opened camera is back at its default rate
        } catch (e: Exception) {
            showError("AirM could not open the front camera")
        }
    }

    /**
     * Asks the camera to capture only as fast as needed, so frames that would be skipped are not
     * captured or converted at all. Phones offer a fixed set of ranges; without a suitable one the
     * camera keeps its default and [analyze] does the pacing alone. Main thread.
     */
    @SuppressLint("UnsafeOptInUsageError")
    private fun applyCameraFps(fps: Int) {
        val control = camera?.cameraControl ?: return
        val info = camera?.cameraInfo ?: return
        runCatching {
            val options = CaptureRequestOptions.Builder()
            val ranges: Array<Range<Int>>? = Camera2CameraInfo.from(info)
                .getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            // Top speed exactly [fps]. A lower bottom lets exposure lengthen in dim light.
            val matching = ranges.orEmpty().filter { it.upper == fps }
            val range = matching.filter { it.lower >= 10 }.minByOrNull { it.lower }
                ?: matching.maxByOrNull { it.lower }
            // Only while waiting. Asking for the armed rate may make hands near the bottom of the
            // view harder to detect, so armed uses the camera default and is paced in [analyze].
            if (range != null && fps == WAITING_FPS) {
                options.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, range)
            }
            // Replaces the earlier request, so an empty one returns to the default rate.
            Camera2CameraControl.from(control).setCaptureRequestOptions(options.build())
        }
    }

    /**
     * GPU first: it tracks more smoothly. The GPU delegate can fail or crash natively on some
     * devices, so each attempt is marked until it has delivered results. A mark left over from a
     * process that died, or a GPU error, means CPU until the next app update.
     */
    private fun createLandmarker(): HandLandmarker? {
        val crashed = gpuPrefs.getBoolean(KEY_GPU_TRYING, false)
        if (crashed) markGpuFailed()
        if (!crashed && gpuPrefs.getInt(KEY_GPU_FAILED, -1) != BuildConfig.VERSION_CODE) {
            // commit, not apply: the mark must be on disk before native code runs
            gpuPrefs.edit().putBoolean(KEY_GPU_TRYING, true).commit()
            gpuUnproven = GPU_PROOF_RESULTS
            buildLandmarker(Delegate.GPU)?.let { return it }
            markGpuFailed()
        }
        return buildLandmarker(Delegate.CPU)
    }

    private fun markGpuFailed() {
        gpuUnproven = 0
        gpuPrefs.edit().putBoolean(KEY_GPU_TRYING, false).putInt(KEY_GPU_FAILED, BuildConfig.VERSION_CODE).commit()
    }

    private fun clearGpuMark() {
        gpuPrefs.edit().putBoolean(KEY_GPU_TRYING, false).apply()
    }

    /** A GPU that loads but cannot run: switch to CPU without restarting AirM. */
    private fun onTrackingError() {
        if (gpuUnproven == 0 || paused) return
        runCatching {
            analysisExecutor.execute {
                if (gpuUnproven == 0) return@execute
                markGpuFailed()
                runCatching { landmarker?.close() }
                landmarker = buildLandmarker(Delegate.CPU)
            }
        }
    }

    private fun buildLandmarker(delegate: Delegate): HandLandmarker? {
        return try {
            val base = BaseOptions.builder()
                .setModelAssetPath(MODEL_ASSET)
                .setDelegate(delegate)
                .build()
            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(base)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(1)
                .setMinHandDetectionConfidence(0.6f)
                .setMinHandPresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .setResultListener { result: HandLandmarkerResult, image: MPImage -> onResult(result, image) }
                .setErrorListener { _: RuntimeException -> onTrackingError() }
                .build()
            HandLandmarker.createFromOptions(context, options)
        } catch (e: Throwable) {
            if (delegate == Delegate.CPU) showError("AirM could not load hand tracking")
            null
        }
    }

    private fun analyze(image: ImageProxy) {
        val now = SystemClock.uptimeMillis()
        val lm = landmarker
        // 24 fps only while armed (cursor in use). Waiting states run slower: with no hand
        // MediaPipe runs the costly palm detector on every frame, which is the main heat source.
        val interval = frameIntervalMs(now)
        val cameraFps = if (interval == ARMED_FRAME_INTERVAL_MS) ARMED_FPS else WAITING_FPS
        if (!paused && cameraFps != requestedFps) {
            requestedFps = cameraFps
            ContextCompat.getMainExecutor(context).execute { applyCameraFps(cameraFps) }
        }
        val due = frameSlotMs + interval
        if (paused || lm == null || now < due - FRAME_JITTER_MS) {
            image.close()
            return
        }
        // Advance by whole intervals so the average rate holds even when the camera delivers
        // frames at another rate (30 fps camera: 4 of 5 frames are used). Restart after a gap.
        frameSlotMs = if (now - due > interval) now.toDouble() else due

        val upright: Bitmap
        try {
            val src = rawBitmap(image)
            val m = Matrix().apply {
                postRotate(image.imageInfo.rotationDegrees.toFloat())
                postScale(-1f, 1f) // mirror: front camera behaves like a mirror, as MediaPipe expects
            }
            upright = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, false)
        } catch (e: Exception) {
            return
        } finally {
            image.close()
        }

        val ts = if (now <= lastTimestamp) lastTimestamp + 1 else now
        lastTimestamp = ts
        try {
            lm.detectAsync(BitmapImageBuilder(upright).build(), ts)
        } catch (_: Exception) {
            // Drop this frame; the next one is tried as normal.
            onTrackingError()
        }
    }

    /**
     * The camera pixels as a bitmap, reusing one buffer to save an allocation per frame. Only for
     * making the upright copy straight away: MediaPipe must never be handed this one, as the next
     * frame overwrites it. Rows with padding take the library's own conversion instead.
     */
    private fun rawBitmap(image: ImageProxy): Bitmap {
        val plane = image.planes[0]
        if (plane.pixelStride != 4 || plane.rowStride != image.width * 4) return image.toBitmap()
        val bitmap = rawFrame?.takeIf { it.width == image.width && it.height == image.height }
            ?: Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888).also { rawFrame = it }
        plane.buffer.rewind()
        bitmap.copyPixelsFromBuffer(plane.buffer)
        return bitmap
    }

    private fun frameIntervalMs(now: Long): Double {
        val sinceHand = now - lastHandSeenMs
        val armed = GestureBus.snapshot.value.armed
        return when {
            // Armed stays at 8 fps until it auto-disarms, so a returning hand is found quickly.
            // Not while the GPU is still on trial, which needs results to finish.
            !armed && gpuUnproven == 0 && sinceHand > DEEP_IDLE_AFTER_MS -> DEEP_IDLE_INTERVAL_MS
            sinceHand > IDLE_AFTER_MS -> IDLE_FRAME_INTERVAL_MS
            !armed -> DISARMED_FRAME_INTERVAL_MS
            else -> ARMED_FRAME_INTERVAL_MS
        }
    }

    private fun onResult(result: HandLandmarkerResult, image: MPImage) {
        val now = SystemClock.uptimeMillis()
        if (gpuUnproven > 0 && --gpuUnproven == 0) clearGpuMark()
        countFps(now)
        val hand = result.landmarks().firstOrNull()
        if (hand == null || hand.size < 21) {
            onFrame(null, now)
            return
        }
        lastHandSeenMs = now
        val landmarks = hand.map { Landmark(it.x(), it.y(), it.z()) }
        // Input is mirrored (selfie), which is what MediaPipe's handedness labels assume.
        val label = result.handedness().firstOrNull()?.firstOrNull()?.categoryName()
        val handedness = when (label?.lowercase()) {
            "left" -> Handedness.LEFT
            "right" -> Handedness.RIGHT
            else -> Handedness.UNKNOWN
        }
        val aspect = if (image.height > 0) image.width.toFloat() / image.height else 1f
        val world = result.worldLandmarks().firstOrNull()?.map { Landmark(it.x(), it.y(), it.z()) }.orEmpty()
        onFrame(HandFrame(landmarks, handedness, aspect, world), now)
    }

    private fun countFps(now: Long) {
        if (fpsWindowStart == 0L) fpsWindowStart = now
        fpsCount++
        val elapsed = now - fpsWindowStart
        if (elapsed >= 1000) {
            GestureBus.fps.value = fpsCount * 1000f / elapsed
            fpsCount = 0
            fpsWindowStart = now
        }
    }

    companion object {
        const val MODEL_ASSET = "hand_landmarker.task"
        private const val KEY_GPU_TRYING = "trying"
        private const val KEY_GPU_FAILED = "failed_version"
        private const val GPU_PROOF_RESULTS = 30
        private const val ARMED_FPS = 24
        /** Camera rate in every other state; the slower idle rates skip frames from this. */
        private const val WAITING_FPS = 15
        /** A frame this much early still counts, so camera timing jitter does not skip frames. */
        private const val FRAME_JITTER_MS = 8
        private const val ARMED_FRAME_INTERVAL_MS = 1000.0 / ARMED_FPS
        /** No hand for this long: ~8 fps. */
        private const val IDLE_AFTER_MS = 3000L
        private const val IDLE_FRAME_INTERVAL_MS = 125.0
        /** Disarmed with no hand for this long: 1 fps. A hand showing up is picked up within a second. */
        private const val DEEP_IDLE_AFTER_MS = 5_000L
        private const val DEEP_IDLE_INTERVAL_MS = 1000.0
        /** Hand visible but not armed (waiting for the arm gesture): ~15 fps is plenty. */
        private const val DISARMED_FRAME_INTERVAL_MS = 1000.0 / WAITING_FPS
    }
}
