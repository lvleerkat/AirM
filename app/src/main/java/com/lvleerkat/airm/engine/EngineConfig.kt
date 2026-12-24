package com.lvleerkat.airm.engine

enum class HandPreference { ANY, LEFT, RIGHT }

/**
 * Where the hand is expected in the upright, mirrored camera image (so left is the user's left).
 * The movement box is centred on ([centerX], [centerY]) and scaled: a smaller scale needs
 * proportionally less hand travel. The bottom zones are centred where the lower quarter begins.
 */
enum class CameraZone(val label: String, val centerX: Float, val centerY: Float, val scaleX: Float, val scaleY: Float) {
    FULL("Full", 0.5f, 0.5f, 1f, 1f),
    BOTTOM("Bottom", 0.5f, 0.75f, 1f, 0.75f),
    BOTTOM_LEFT("Bottom left", 0.375f, 0.75f, 0.75f, 0.75f),
    BOTTOM_RIGHT("Bottom right", 0.625f, 0.75f, 0.75f, 0.75f),
    ;

    /** Where [box] (0..1 across the full view) lands in this zone. */
    fun x(box: Float) = centerX + (box - 0.5f) * scaleX
    fun y(box: Float) = centerY + (box - 0.5f) * scaleY
}

data class EngineConfig(
    /** Active region of the camera image (normalized) that maps to the full screen. */
    val regionLeft: Float = 0.2f,
    val regionTop: Float = 0.2f,
    val regionRight: Float = 0.8f,
    val regionBottom: Float = 0.8f,
    /** >1 shrinks the active region around its center: smaller hand motion, faster cursor. Per axis. */
    val sensitivityX: Float = 1f,
    val sensitivityY: Float = 1f,
    /** One Euro filter parameters (normalized screen units per second). */
    val minCutoff: Float = 1.0f,
    val beta: Float = 4f,
    /** Pinch closes below [pinchOn] and opens above [pinchOff] (hysteresis). */
    val pinchOn: Float = 0.30f,
    val pinchOff: Float = 0.45f,
    /** The 3D thumb-index distance may be this many times [pinchOn]: depth is a rough estimate. */
    val pinchDepthSlack: Float = 1.5f,
    /** A thumb tip this close to the middle or ring knuckle (in hand sizes) is tucked, not pinching. */
    val thumbTuckedDist: Float = 0.4f,
    val handPreference: HandPreference = HandPreference.ANY,
    /** Set true if the input image is NOT already mirrored. The pipeline mirrors, so default false. */
    val mirrorX: Boolean = false,
    val armHoldMs: Long = 1000,
    /** The arm/disarm hold cannot start until this long after a pinch. */
    val armAfterPinchMs: Long = 1000,
    val autoDisarmMs: Long = 10_000,
    /** Pinches shorter than this are glitches. Held this long without moving = long press. */
    val tapMinMs: Long = 50,
    val longPressMs: Long = 600,
    /** Cursor travel (normalized screen units) while pinched that turns a pinch into a drag. */
    val dragStartDist: Float = 0.035f,
    /** Hold time for the Back/Recents/buttons poses; the open palm (Home) is longer so a raised hand is not enough. */
    val poseHoldMs: Long = 600,
    val palmHoldMs: Long = 1000,
    val poseCooldownMs: Long = 800,
    val tapDebounceMs: Long = 250,
    /** After arming, ignore pinches for this long (hand is still moving out of the horns pose). */
    val armGraceMs: Long = 500,
    /** Tap lands where the cursor was this long before the pinch closed. */
    val pinchRewindMs: Long = 100,
    /** Reset smoothing if the hand was gone at least this long. */
    val handLostResetMs: Long = 500,
) {
    fun sanitized(): EngineConfig {
        val l = regionLeft.coerceIn(0f, 0.95f)
        val t = regionTop.coerceIn(0f, 0.95f)
        val on = pinchOn.coerceIn(0.05f, 1.5f)
        return copy(
            regionLeft = l,
            regionTop = t,
            regionRight = regionRight.coerceIn(l + 0.05f, 1f),
            regionBottom = regionBottom.coerceIn(t + 0.05f, 1f),
            sensitivityX = sensitivityX.coerceIn(0.25f, 4f),
            sensitivityY = sensitivityY.coerceIn(0.25f, 4f),
            minCutoff = minCutoff.coerceIn(0.05f, 20f),
            beta = beta.coerceIn(0f, 100f),
            pinchOn = on,
            pinchOff = pinchOff.coerceAtLeast(on + 0.03f),
        )
    }
}
