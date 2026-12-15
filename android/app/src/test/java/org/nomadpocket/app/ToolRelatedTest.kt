package org.nomadpocket.app

import org.junit.Assert.assertEquals
import org.junit.Test
import org.nomadpocket.app.tools.PocketMath
import org.nomadpocket.app.tools.ToolKind

class ToolRelatedTest {
    @Test fun calculatorQuestions() {
        assertEquals(ToolKind.CALCULATORS, ToolKind.related("what is the voltage drop over 100 feet"))
        assertEquals(ToolKind.CALCULATORS, ToolKind.related("convert feet to metres"))
        assertEquals(ToolKind.CALCULATORS, ToolKind.related("safe working load of this rope"))
        assertEquals(ToolKind.WATER, ToolKind.related("bleach per gallon of water"))
    }

    @Test fun howNumbersAndGaugesAreShown() {
        assertEquals("0.3048", PocketMath.show(0.3048, false))
        assertEquals("1,5", PocketMath.show(1.5, true))
        assertEquals("96.5606", PocketMath.show(96.56064, false))
        assertEquals("1234570", PocketMath.show(1234567.0, false))
        assertEquals("0", PocketMath.show(0.0, false))
        assertEquals("4/0", PocketMath.gaugeName(-3))
        assertEquals("1/0", PocketMath.gaugeName(0))
        assertEquals("12", PocketMath.gaugeName(12))
    }
}
