package org.lifetimer.app

import java.time.Instant
import java.time.LocalDate
import org.lifetimer.app.CalendarEngine.Phase

internal fun roamIsoDate(text:String):LocalDate? = runCatching { LocalDate.parse(text) }.getOrNull()
    ?.takeIf { it.year in 1..9999 && it.toString()==text }

internal fun CalendarEngine.Target.onRoamDay(day:LocalDate) = day in first..last

internal fun CalendarEngine.Target.roamLabel(now:Instant):String {
    val phaseLabel=when(phase(now)) {
        Phase.FUTURE -> "未来"
        Phase.TODAY -> "今天"
        Phase.PAST -> "过去"
        Phase.WINDOW -> "预计期间"
        Phase.PENDING -> "过去 · 待确认"
    }
    return listOfNotNull(phaseLabel, "预计".takeIf { estimate && phase(now)!=Phase.WINDOW }, label, zone.id).joinToString(" · ")
}

internal fun roamAge(birth:String,day:LocalDate):String {
    val birthday=runCatching { LocalDate.parse(birth) }.getOrNull() ?: return "生日未填写"
    return ageOn(birthday,day)?.let { "$it 岁" } ?: "尚未出生"
}
