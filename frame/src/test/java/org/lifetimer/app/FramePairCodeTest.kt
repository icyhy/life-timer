package org.lifetimer.app

import org.junit.Assert.*
import org.junit.Test

class FramePairCodeTest {
    private val pair = FramePairCode.pairCode(42)
    private fun mutations(code: String) = code.indices.flatMap { index ->
        ('0'..'9').filterNot { it == code[index] }.map { code.replaceRange(index, index + 1, it.toString()) }
    }

    @Test fun everyStyleAndSingleDigitError() {
        assertTrue(FramePairCode.validPair(pair))
        mutations(pair).forEach { assertFalse(FramePairCode.validPair(it)) }
        for (index in 0 until 120) {
            val ticket = FramePairCode.Ticket(pair, index + 1, FrameStyle.fromIndex(index)!!)
            assertEquals(ticket, FramePairCode.parseTicket(ticket.code()))
            assertTrue(mutations(ticket.code()).all { FramePairCode.parseTicket(it) == null })
            val receipt = ticket.receipt("0.9.0", 29_999_000)!!
            assertEquals(FramePairCode.Receipt(ticket, "0.9.0", 29_999_000), FramePairCode.parseReceipt(receipt))
            assertTrue(mutations(receipt).all { FramePairCode.parseReceipt(it) == null })
        }
    }

    @Test fun receiptLimitsAndMalformedInputs() {
        val ticket = FramePairCode.Ticket(pair, 999, FrameStyle())
        for (version in listOf("0.0.0", "12.0.34", "99.99.99")) {
            val receipt = ticket.receipt(version, 99_999_999)!!
            assertEquals(version, FramePairCode.parseReceipt(receipt)?.version)
        }
        assertNull(ticket.receipt("0.9-beta", 42))
        assertNull(ticket.receipt("0.9.0", -1))
        for (bad in listOf("", "０１２３４５", "12345", "0".repeat(200), ticket.code() + "x")) {
            assertNull(FramePairCode.parseTicket(bad)); assertNull(FramePairCode.parseReceipt(bad))
        }
    }
}
