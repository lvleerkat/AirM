package com.melhive.airm.bus

import com.melhive.airm.engine.EngineSnapshot
import com.melhive.airm.engine.GestureEvent
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow

/**
 * In-process hub connecting HandTrackingService (producer), AirMAccessibilityService
 * (consumer: cursor + input injection) and the UI (status).
 */
object GestureBus {
    private val _events = MutableSharedFlow<GestureEvent>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<GestureEvent> = _events

    fun emit(event: GestureEvent) {
        _events.tryEmit(event)
    }

    /** Latest engine state, updated every processed frame. */
    val snapshot = MutableStateFlow(EngineSnapshot())

    val engineRunning = MutableStateFlow(false)
    val accessibilityConnected = MutableStateFlow(false)
    val fps = MutableStateFlow(0f)
    /**
     * When true, the accessibility service drops every input event (used while calibrating,
     * so pinches on the calibration screen don't click anything).
     */
    val inputSuppressed = MutableStateFlow(false)
}
