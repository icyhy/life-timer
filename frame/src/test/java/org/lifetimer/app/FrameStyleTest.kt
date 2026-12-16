package org.lifetimer.app

import org.junit.Assert.*
import org.junit.Test

class FrameStyleTest {
    @Test fun everyValidStyleRoundTrips() {
        val codes = mutableSetOf<String>()
        for (harbor in listOf(false, true)) for (sail in Sail.entries)
            for (scene in FrameStyle.lights) for (motion in listOf(false, true)) for (clock in listOf(false, true)) {
                val style = FrameStyle(harbor, sail, scene, motion, clock)
                assertTrue(codes.add(style.code()))
                assertEquals(style, FrameStyle.decode(style.code()))
            }
    }

    @Test fun rejectsSingleDigitErrorsAndOtherPayloads() {
        val code = FrameStyle().code()
        for (index in code.indices) for (other in '0'..'9') if (code[index] != other) {
            assertNull(FrameStyle.decode(code.replaceRange(index, index + 1, other.toString())))
        }
        for (bad in listOf("", "${code}0", " $code", "１２３４５", "private payload")) assertNull(FrameStyle.decode(bad))
    }
}
