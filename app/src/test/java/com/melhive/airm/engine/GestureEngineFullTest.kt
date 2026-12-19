package com.melhive.airm.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Long press, drag, pinch release, navigation poses, button toggle. */
class GestureEngineFullTest {

    private class Run(val engine: GestureEngine) {
        var now = 0L
        val events = mutableListOf<GestureEvent>()
        lateinit var last: EngineSnapshot

        fun feed(frame: HandFrame?, durationMs: Long) {
            val end = now + durationMs
            while (now < end) {
                val out = engine.process(frame, now)
                events += out.events
                last = out.snapshot
                now += 33L
            }
        }

        fun arm() {
            feed(TestHands.point(), 300)
            feed(TestHands.fist(), 1100)
            feed(TestHands.point(), 700)
            events.clear()
        }

        inline fun <reified T : GestureEvent> of() = events.filterIsInstance<T>()
    }

    private fun armed(config: EngineConfig = EngineConfig()) = Run(GestureEngine(config)).apply { arm() }

    @Test fun longPressFiresOnceAndSuppressesTap() {
        val r = armed()
        r.feed(TestHands.pinch(), 1200)
        r.feed(TestHands.point(), 100)
        assertEquals(1, r.of<GestureEvent.LongPress>().size)
        assertTrue(r.of<GestureEvent.Tap>().isEmpty())
    }

    @Test fun pinchAndMoveDrags() {
        val r = armed()
        r.feed(TestHands.pinch(), 100)
        r.feed(TestHands.pinch(dy = -0.1f), 400)
        assertEquals(EngineState.DRAGGING, r.last.state)
        r.feed(TestHands.point(dy = -0.1f), 100)
        assertEquals(1, r.of<GestureEvent.DragStart>().size)
        assertTrue(r.of<GestureEvent.DragMove>().isNotEmpty())
        val end = r.of<GestureEvent.DragEnd>()
        assertEquals(1, end.size)
        val start = r.of<GestureEvent.DragStart>()[0]
        assertTrue("drag should move up", end[0].y < start.y - 0.1f)
        assertTrue(r.of<GestureEvent.Tap>().isEmpty())
        assertTrue(r.of<GestureEvent.LongPress>().isEmpty())
    }

    @Test fun dragAlwaysEndsWhenHandIsLost() {
        val r = armed()
        r.feed(TestHands.pinch(), 100)
        r.feed(TestHands.pinch(dy = -0.1f), 300)
        r.feed(null, 100)
        assertEquals(1, r.of<GestureEvent.DragEnd>().size)
    }

    @Test fun dragAlwaysEndsOnExternalDisarm() {
        val r = armed()
        r.feed(TestHands.pinch(), 100)
        r.feed(TestHands.pinch(dy = -0.1f), 300)
        val ev = r.engine.disarm("stop", r.now)
        assertTrue(ev.any { it is GestureEvent.DragEnd })
        assertTrue(ev.any { it is GestureEvent.ArmChanged })
    }

    private fun poseFires(frame: HandFrame, holdMs: Long, expected: GestureEvent) {
        val r = armed()
        r.feed(frame, holdMs + 100)
        assertEquals(listOf(expected), r.events)
        r.feed(frame, 2000) // latched: holding longer must not repeat
        assertEquals(1, r.events.size)
    }

    @Test fun twoFingersIsBack() = poseFires(TestHands.two(), 600, GestureEvent.GlobalAction(NavAction.BACK))
    @Test fun threeFingersIsHome() = poseFires(TestHands.three(), 600, GestureEvent.GlobalAction(NavAction.HOME))
    @Test fun fourFingersIsRecents() = poseFires(TestHands.four(), 600, GestureEvent.GlobalAction(NavAction.RECENTS))
    @Test fun openPalmTogglesControls() = poseFires(TestHands.openPalm(), 1000, GestureEvent.ToggleControls)

    @Test fun briefPoseDoesNothing() {
        val r = armed()
        r.feed(TestHands.two(), 300)
        r.feed(TestHands.point(), 300)
        assertTrue(r.events.isEmpty())
    }

    @Test fun posesNeedArming() {
        val r = Run(GestureEngine())
        r.feed(TestHands.two(), 1500)
        r.feed(TestHands.openPalm(), 1500)
        assertTrue(r.events.isEmpty())
    }

    @Test fun poseShowsProgressAndLabel() {
        val r = armed()
        r.feed(TestHands.three(), 300)
        assertEquals("Home", r.last.poseLabel)
        assertTrue(r.last.poseProgress in 0.3f..0.7f)
    }

    @Test fun pinchEndFollowsTap() {
        val r = armed()
        r.feed(TestHands.pinch(), 150)
        r.feed(TestHands.point(), 100)
        assertEquals(1, r.of<GestureEvent.Tap>().size)
        assertEquals(GestureEvent.PinchEnd, r.events.last())
    }

    @Test fun pinchEndFollowsLongPressOnRelease() {
        val r = armed()
        r.feed(TestHands.pinch(), 1200)
        assertTrue("still held", r.of<GestureEvent.PinchEnd>().isEmpty())
        r.feed(TestHands.point(), 100)
        assertEquals(1, r.of<GestureEvent.PinchEnd>().size)
    }

    @Test fun pinchEndsWhenHandIsLost() {
        val r = armed()
        r.feed(TestHands.pinch(), 1200)
        r.feed(null, 200)
        assertEquals(1, r.of<GestureEvent.PinchEnd>().size)
    }

    @Test fun pinchEndsOnExternalDisarm() {
        val r = armed()
        r.feed(TestHands.pinch(), 1200)
        assertTrue(r.engine.disarm("screen off", r.now).contains(GestureEvent.PinchEnd))
    }

    @Test fun holdingAPinchDoesNotRepeat() {
        val r = armed()
        r.feed(TestHands.pinch(), 4000)
        assertEquals(1, r.of<GestureEvent.LongPress>().size)
        assertTrue(r.of<GestureEvent.Tap>().isEmpty())
    }

    @Test fun movingTheHandNeverScrollsByItself() {
        val r = armed()
        r.feed(TestHands.point(dy = -0.25f), 1500)
        r.feed(TestHands.point(dy = 0.1f), 1500)
        assertTrue(r.events.isEmpty())
    }

    @Test fun fingertipDotsSurroundCursor() {
        val r = Run(GestureEngine())
        r.feed(TestHands.openPalm(), 500)
        assertEquals(5, r.last.fingertips.size)
        val index = r.last.fingertips[1]
        assertTrue("index tip dot above the cursor", index.y < r.last.cursorY)
    }
}
