package org.nomadpocket.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.nomadpocket.app.conditions.Balloon
import org.nomadpocket.app.map.balloonFeatures

/** The map's weather-balloon layer: a dot, a landing ring and a line between them. */
class BalloonMapTest {
    private val flying = Balloon("Y2134033", "RS41-SG", 32.7, -96.25, 27967.0, -20.0, 1_000L, 403.0,
        Balloon.Landing(32.6, -95.4, 5_000L))
    private val down = Balloon("26055411", "DFM17", 27.97, -96.13, 900.0, 0.0, 1_000L, 400.0,
        Balloon.Landing(27.9, -96.0, 2_000L))

    @Test fun flyingBalloonGetsDotLandingAndLine() {
        val f = balloonFeatures(listOf(flying), now = 2_000L).features()!!
        assertEquals(3, f.size)
        assertEquals(listOf("Point", "Point", "LineString"), f.map { it.geometry()!!.type() })
        assertTrue(f[0].getStringProperty("label").startsWith("Y2134033 · "))
        assertTrue("landing still ahead", f[1].getStringProperty("label").startsWith("lands "))
        assertTrue("landing time passed", balloonFeatures(listOf(flying), now = 9_000L).features()!![1]
            .getStringProperty("label").startsWith("landed ~"))
    }

    @Test fun balloonOnTheGroundIsJustADot() {
        val f = balloonFeatures(listOf(down), now = 2_000L).features()!!
        assertEquals(1, f.size)
        assertEquals("26055411 · down", f[0].getStringProperty("label"))
    }
}
