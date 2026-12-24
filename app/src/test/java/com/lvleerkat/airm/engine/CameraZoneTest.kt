package com.lvleerkat.airm.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class CameraZoneTest {
    @Test fun fullKeepsTheBox() {
        assertEquals(0.35f, CameraZone.FULL.x(0.35f), 1e-4f)
        assertEquals(0.65f, CameraZone.FULL.y(0.65f), 1e-4f)
    }

    @Test fun bottomSitsLowerAndIsShorter() {
        val z = CameraZone.BOTTOM
        assertEquals(0.35f, z.x(0.35f), 1e-4f)
        assertEquals(0.6375f, z.y(0.35f), 1e-4f)
        assertEquals(0.8625f, z.y(0.65f), 1e-4f)
    }
}
