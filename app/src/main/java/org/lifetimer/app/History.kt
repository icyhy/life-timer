package org.lifetimer.app

import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal fun weekStart(birth:LocalDate,date:LocalDate):LocalDate =
    birth.plusWeeks(ChronoUnit.DAYS.between(birth,date).coerceAtLeast(0)/7)

internal fun ageOn(birth:LocalDate,date:LocalDate):Int? {
    if(date<birth) return null
    val years=date.year-birth.year
    return years - if(birth.plusYears(years.toLong())>date) 1 else 0
}

internal data class HistoryRow(val date:LocalDate,val moment:Moment,val entry:Entry?=null)
internal data class HistoryFilter(val person:String="",val category:String="",val year:String="",
    val start:String="",val end:String="",val text:String="") {
    val valid=(year.isEmpty() || (year.toIntOrNull() ?: 0) in 1..9999) && listOf(start,end).all {
        it.isEmpty() || runCatching { LocalDate.parse(it).year in 1..9999 }.getOrDefault(false)
    } && (start.isEmpty() || end.isEmpty() || start<=end)
    fun matches(row:HistoryRow):Boolean {
        val moment=row.moment; val date=row.date.toString(); val entry=row.entry
        return valid && (person.isEmpty() || moment.involves(person)) && (category.isEmpty() || moment.category==category) &&
            (year.isEmpty() || row.date.year==year.toIntOrNull()) && (start.isEmpty() || date>=start) && (end.isEmpty() || date<=end) &&
            (text.isBlank() || listOf(moment.title,entry?.body ?: moment.note).any { it.contains(text.trim(),true) } ||
                entry?.images()?.any { it.caption.contains(text.trim(),true) }==true)
    }
}

internal fun Snapshot.history(now:Instant):List<HistoryRow> = buildList {
    entries.filterNot { it.deleted }.forEach { entry -> byId[entry.momentId]?.let { add(HistoryRow(LocalDate.parse(entry.date),it,entry)) } }
    for(moment in events.filter { it.state=="active" }) {
        val target=runCatching { target(moment) }.getOrNull() ?: continue
        if(target.phase(now) in listOf(CalendarEngine.Phase.PAST,CalendarEngine.Phase.TODAY)) add(HistoryRow(target.first,moment))
    }
}.sortedByDescending { it.date }
