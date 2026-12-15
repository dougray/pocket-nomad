package org.nomadpocket.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.nomadpocket.app.tools.PocketMath
import org.nomadpocket.app.tools.PocketMath.Measure
import kotlin.math.PI

class PocketMathTest {
    @Test fun parse() {
        assertEquals(1.5, PocketMath.parse("1,5", true)!!, 0.0)
        assertEquals(1000.0, PocketMath.parse("1,000", false)!!, 0.0)
        assertEquals(1.5, PocketMath.parse("1.5", true)!!, 0.0)
        assertNull(PocketMath.parse("1.000", true))
        assertEquals(2.5, PocketMath.parse(" 2.5 ", false)!!, 0.0)
        for (bad in listOf("", "abc", "1,5", "1.2.3", "inf", "nan", "1e999")) assertNull(bad, PocketMath.parse(bad, false))
    }

    private fun conv(v: Double, a: Measure, b: Measure) = PocketMath.convert(v, a, b)!!

    @Test fun convert() {
        assertEquals(0.3048, conv(1.0, Measure.FOOT, Measure.METRE), 1e-9)
        assertEquals(45.359237, conv(100.0, Measure.POUND, Measure.KILOGRAM), 1e-6)
        assertEquals(3.785411784, conv(1.0, Measure.US_GALLON, Measure.LITRE), 1e-9)
        assertEquals(100.0, conv(212.0, Measure.FAHRENHEIT, Measure.CELSIUS), 1e-9)
        assertEquals(-40.0, conv(-40.0, Measure.CELSIUS, Measure.FAHRENHEIT), 1e-9)
        assertEquals(689.4757, conv(100.0, Measure.PSI, Measure.KILOPASCAL), 1e-3)
        assertEquals(96.56064, conv(60.0, Measure.MPH, Measure.KMH), 1e-6)
        assertNull(PocketMath.convert(1.0, Measure.FOOT, Measure.POUND))
        assertNull(PocketMath.convert(-273.16, Measure.CELSIUS, Measure.KELVIN))
    }

    @Test fun wire() {
        assertEquals(0.0052107, PocketMath.ohmsPerMetre(12)!!, 1e-6)
        assertEquals(3.1264, PocketMath.voltageDrop(30.0, 10.0, 12)!!, 1e-3)
        assertEquals(2, PocketMath.smallestGauge(30.0, 10.0, 12.0, 3.0))
        assertEquals(15, PocketMath.smallestGauge(10.0, 15.0, 120.0, 3.0))
        assertNull(PocketMath.smallestGauge(5000.0, 100.0, 12.0, 3.0))
        assertNull(PocketMath.voltageDrop(0.0, 10.0, 12))
        assertNull(PocketMath.ohmsPerMetre(31))
    }

    @Test fun shapesAndRope() {
        assertEquals(24.0, PocketMath.boxVolume(2.0, 3.0, 4.0)!!, 0.0)
        assertEquals(PI / 4, PocketMath.cylinderVolume(1.0, 1.0)!!, 1e-9)
        assertEquals(PI, PocketMath.circleArea(2.0)!!, 1e-9)
        assertNull(PocketMath.boxVolume(-1.0, 3.0, 4.0))
        assertNull(PocketMath.boxVolume(1e200, 1e200, 1.0))
        assertEquals(500.0, PocketMath.workingLoad(5000.0, 10.0, false)!!, 0.0)
        assertEquals(250.0, PocketMath.workingLoad(5000.0, 10.0, true)!!, 0.0)
        assertNull(PocketMath.workingLoad(5000.0, 0.0, false))
    }

    @Test fun showNeverThrowsOnOverflow() {
        assertEquals("∞", PocketMath.show(Double.POSITIVE_INFINITY, false))
        assertEquals("∞", PocketMath.show(Double.NaN, true))
    }
}
