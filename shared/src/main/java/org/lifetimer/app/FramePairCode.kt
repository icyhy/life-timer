package org.lifetimer.app

internal object FramePairCode {
    data class Ticket(val pair: String, val revision: Int, val style: FrameStyle) {
        private val body get() = pair.dropLast(1) + digits(revision, 3) + digits(style.wireIndex, 3)
        fun code() = checked(body)

        fun receipt(version: String, epochMinute: Long): String? {
            val parts = version.split('.')
            if (parts.size != 3 || epochMinute !in 0L..99_999_999L) return null
            var packed = 0
            for (part in parts) {
                val number = part.toIntOrNull() ?: return null
                if (number !in 0..99 || number.toString() != part) return null
                packed = packed * 100 + number
            }
            return checked(body + packed + digits(epochMinute.toInt(), 8))
        }
    }

    data class Receipt(val ticket: Ticket, val version: String, val epochMinute: Long)

    private fun digits(value: Int, width: Int) = value.toString().padStart(width, '0')
    private fun checked(body: String): String {
        val sum = body.reversed().mapIndexed { index, digit ->
            val value = (digit - '0') * if (index % 2 == 0) 2 else 1
            value / 10 + value % 10
        }.sum()
        return body + ((10 - sum % 10) % 10)
    }

    private fun body(code: String, length: IntRange): String? {
        if (code.length !in length || code.any { it !in '0'..'9' }) return null
        return code.dropLast(1).takeIf { checked(it) == code }
    }

    fun pairCode(number: Int): String {
        require(number in 0..99_999)
        return checked(digits(number, 5))
    }

    fun validPair(code: String) = body(code, 6..6) != null

    private fun ticketFromBody(body: String): Ticket? {
        val revision = body.substring(5, 8).toInt().takeIf { it != 0 } ?: return null
        val style = FrameStyle.fromIndex(body.substring(8, 11).toInt()) ?: return null
        return Ticket(checked(body.take(5)), revision, style)
    }

    fun parseTicket(code: String): Ticket? = body(code, 12..12)?.let(::ticketFromBody)

    fun parseReceipt(code: String): Receipt? {
        val payload = body(code, 21..26) ?: return null
        val ticket = ticketFromBody(payload) ?: return null
        val packed = payload.substring(11, payload.length - 8)
        val version = packed.toInt()
        if (version.toString() != packed) return null
        return Receipt(ticket, "${version / 10000}.${version / 100 % 100}.${version % 100}", payload.takeLast(8).toLong())
    }

    fun grouped(code: String) = code.chunked(4).joinToString(" ")
}
