package org.lifetimer.app

import java.time.ZonedDateTime

internal enum class Scene(val label:String) {
    AUTO("跟随本地时间"), STATIC("静态原景"), DAWN("清晨"), DAY("白天"), DUSK("黄昏"), NIGHT("星夜");

    fun at(time:ZonedDateTime):Scene = if(this!=AUTO) this else when(time.hour) {
        in 5..7 -> DAWN
        in 8..16 -> DAY
        in 17..19 -> DUSK
        else -> NIGHT
    }
}
