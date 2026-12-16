package org.lifetimer.app

internal data class FrameReceiver(
    val style: FrameStyle = FrameStyle(), val pair: String? = null,
    val offeredAt: Long = 0, val revision: Int = 0, val receipt: String? = null
) {
    val linked get() = revision > 0
    fun offerValid(now: Long) = pair != null && !linked && now >= offeredAt && now - offeredAt < 600_000L
    fun offer(number: Int, now: Long): FrameReceiver {
        check(!linked)
        return copy(pair = FramePairCode.pairCode(number), offeredAt = now)
    }

    fun preview(code: String, now: Long): Result<FramePairCode.Ticket> = runCatching {
        val ticket = requireNotNull(FramePairCode.parseTicket(code)) { "同步码有误，请核对数字" }
        require(pair != null && ticket.pair == pair) { "同步码属于其他相框，请核对配对码" }
        require(linked || offerValid(now)) { "配对码已失效，请生成新码并在手机重新配对" }
        require(ticket.revision > revision || (receipt?.let(FramePairCode::parseReceipt)?.ticket == ticket)) {
            "此序号已用，请在手机重新生成同步码"
        }
        ticket
    }

    fun applyTicket(code: String, now: Long, version: String): Result<FrameReceiver> = preview(code, now).mapCatching { ticket ->
        if (ticket.revision == revision) this else {
            val ack = requireNotNull(ticket.receipt(version, now / 60_000L)) { "无法编码应用版本或时间，未应用" }
            copy(style = ticket.style, offeredAt = 0, revision = ticket.revision, receipt = ack)
        }
    }

    fun legacy(next: FrameStyle) = if (next == style) this else copy(style = next, receipt = null)
    fun unlink() = FrameReceiver()
    fun record(): String? = pair?.let { "$it:$offeredAt:$revision:${receipt.orEmpty()}" }

    companion object {
        fun restore(styleCode: String?, record: String?): FrameReceiver {
            val base = FrameReceiver(style = styleCode?.let(FrameStyle::decode) ?: FrameStyle())
            val fields = record?.split(':') ?: return base
            if (fields.size != 4 || !FramePairCode.validPair(fields[0])) return base
            val time = fields[1].toLongOrNull()?.takeIf { it >= 0 } ?: return base
            val revision = fields[2].toIntOrNull()?.takeIf { it in 0..999 } ?: return base
            val ticket = FramePairCode.Ticket(fields[0], revision, base.style)
            return base.copy(pair = fields[0], offeredAt = time, revision = revision,
                receipt = fields[3].takeIf { FramePairCode.parseReceipt(it)?.ticket == ticket })
        }
    }
}

internal data class FrameSender(
    val style: FrameStyle = FrameStyle(), val pair: String? = null, val revision: Int = 0,
    val issued: Boolean = false, val receipt: String? = null
) {
    val ticket get() = pair?.takeIf { issued }?.let { FramePairCode.Ticket(it, revision, style) }
    val confirmation get() = receipt?.let(FramePairCode::parseReceipt)?.takeIf { it.ticket == ticket }

    fun link(code: String) = if (pair == null && FramePairCode.validPair(code)) copy(pair = code) else null
    fun edit(next: FrameStyle) = if (next == style) this else copy(style = next, issued = false, receipt = null)
    fun issue() = if (pair == null || revision >= 999) null else copy(revision = revision + 1, issued = true, receipt = null)
    fun confirm(code: String): FrameSender? {
        val ack = FramePairCode.parseReceipt(code) ?: return null
        return if (ack.ticket == ticket) copy(receipt = code) else null
    }
    fun unlink() = FrameSender(style = style)
    fun record() = "${style.code()}:${pair.orEmpty()}:$revision:${if (issued) 1 else 0}:${receipt.orEmpty()}"

    companion object {
        fun restore(record: String?): FrameSender {
            val fields = record?.split(':') ?: return FrameSender()
            if (fields.size != 5) return FrameSender()
            val base = FrameSender(style = FrameStyle.decode(fields[0]) ?: return FrameSender())
            val linked = base.link(fields[1]) ?: return base
            val revision = fields[2].toIntOrNull()?.takeIf { it in 0..999 } ?: return base
            val draft = linked.copy(revision = revision, issued = revision > 0 && fields[3] == "1")
            return draft.confirm(fields[4]) ?: draft
        }
    }
}