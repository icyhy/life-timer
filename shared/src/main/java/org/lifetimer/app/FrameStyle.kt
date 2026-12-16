package org.lifetimer.app

internal enum class Sail(val label:String) { CLAY("陶橙"), APRICOT("杏黄"), LAKE("湖蓝") }
internal data class HarborFrame(val progress:Float,val lit:Boolean)

internal data class FrameStyle(
    val harbor: Boolean = false,
    val sail: Sail = Sail.CLAY,
    val scene: Scene = Scene.AUTO,
    val motion: Boolean = false,
    val clock: Boolean = false
) {
    val wireIndex: Int get() = ((sails.indexOf(sail) * lights.size + lights.indexOf(scene)) * 8) +
            (if (harbor) 4 else 0) + (if (motion) 2 else 0) + (if (clock) 1 else 0)

    fun code(): String {
        val body = "1" + wireIndex.toString().padStart(3, '0')
        return body + checkDigit(body)
    }

    companion object {
        // Wire order is fixed for version 1.
        private val sails = listOf(Sail.CLAY, Sail.APRICOT, Sail.LAKE)
        val lights = listOf(Scene.AUTO, Scene.DAWN, Scene.DAY, Scene.DUSK, Scene.NIGHT)
        private fun checkDigit(body: String): Int = body.mapIndexed { i, c ->
            (c - '0') * if (i % 2 == 0) 3 else 1
        }.sum() % 10

        fun decode(code: String): FrameStyle? {
            if (code.length != 5 || code[0] != '1' || code.any { it !in '0'..'9' }) return null
            if (code.last() - '0' != checkDigit(code.dropLast(1))) return null
            return fromIndex(code.substring(1, 4).toInt())
        }

        fun fromIndex(index: Int): FrameStyle? {
            if (index !in 0 until sails.size * lights.size * 8) return null
            return FrameStyle(index and 4 != 0, sails[index / (8 * lights.size)],
                lights[index / 8 % lights.size], index and 2 != 0, index and 1 != 0)
        }
    }
}
