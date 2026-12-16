package org.lifetimer.app

import org.junit.Assert.*
import org.junit.Test

class FramePairStateTest {
    private val start = 1_800_000_000_000L
    private val frame = FrameReceiver().offer(42, start)
    private val phone = FrameSender().edit(FrameStyle(harbor = true)).link(frame.pair!!)!!.issue()!!
    private val code = phone.ticket!!.code()
    private fun restart(state: FrameReceiver) = FrameReceiver.restore(state.style.code(), state.record())

    @Test fun expiryPreviewCancelAndExplicitApply() {
        val restored = restart(frame)
        assertTrue(restored.preview(code, start + 599_999).isSuccess)
        assertEquals(FrameStyle(), restored.style)
        assertNull(restored.receipt)
        assertFalse(restored.linked)
        assertTrue(restored.applyTicket(code, start + 600_000, "0.9.0").isFailure)
        assertTrue(restored.preview(code, start - 1).isFailure)
        assertTrue(frame.offer(43, start).preview(code, start).isFailure)
        val applied = frame.applyTicket(code, start, "0.9.0").getOrThrow()
        assertEquals(phone.style, applied.style)
        assertTrue(applied.linked)
    }

    @Test fun lostReceiptAndRestart() {
        val applied = restart(frame.applyTicket(code, start, "0.9.0").getOrThrow())
        val retry = applied.applyTicket(code, start + 800_000, "0.10.0").getOrThrow()
        assertEquals(applied, retry)
        val restored = FrameSender.restore(phone.record())
        assertNull(restored.confirmation)
        val confirmed = restored.confirm(retry.receipt!!)!!
        assertEquals(confirmed, FrameSender.restore(confirmed.record()))
        assertEquals(start / 60_000, confirmed.confirmation!!.epochMinute)
        assertEquals("0.9.0", confirmed.confirmation!!.version)
        val next = confirmed.edit(FrameStyle()).edit(confirmed.style)
        assertNull(next.confirmation); assertNull(next.confirm(retry.receipt!!))
        val reissued = next.issue()!!
        assertEquals(2, reissued.revision); assertNull(reissued.confirm(retry.receipt!!))
        val newer = applied.applyTicket(reissued.ticket!!.code(), start + 800_000, "0.9.0").getOrThrow()
        assertTrue(newer.preview(code, start).isFailure)
    }

    @Test fun receiptMustMatchPairRevisionAndStyle() {
        val ticket = phone.ticket!!
        for (other in listOf(ticket.copy(pair = FramePairCode.pairCode(43)), ticket.copy(revision = 2), ticket.copy(style = FrameStyle()))) {
            assertNull(phone.confirm(other.receipt("0.9.0", 42)!!))
        }
        assertNull(phone.confirm(code)); assertNull(phone.confirm("")); assertNull(phone.copy(revision = 999).issue())
        val applied = frame.applyTicket(code, start, "0.9.0").getOrThrow()
        assertTrue(applied.preview(ticket.copy(style = FrameStyle()).code(), start).isFailure)
        assertTrue(restart(applied.legacy(FrameStyle())).preview(code, start).isFailure)
        assertNull(applied.legacy(FrameStyle()).receipt)
        assertEquals(FrameReceiver(), restart(applied.unlink()))
        assertTrue(applied.unlink().preview(code, start).isFailure)
        assertNull(FrameSender.restore(phone.unlink().record()).confirm(applied.receipt!!))
        assertEquals(phone.style, FrameReceiver.restore(phone.style.code(), null).style)
    }
}
