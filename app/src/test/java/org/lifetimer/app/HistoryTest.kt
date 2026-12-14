package org.lifetimer.app

import java.time.LocalDate
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class HistoryTest {
    private fun day(value:String)=LocalDate.parse(value)
    @Test fun timedEventEntersHistoryWithoutChangingCalendarDate() {
        val data=Snapshot(events=listOf(Moment(kind="时刻",value="2024-06-03T12:30",zone="UTC")))
        val due=Instant.parse("2024-06-03T12:30:00Z")
        assertTrue(data.history(due.minusSeconds(1)).isEmpty())
        assertEquals(day("2024-06-03"),data.history(due).single().date)
    }
    @Test fun birthdayWeeksCrossYearAndAgeChangesOnAnniversary() {
        assertEquals(day("2023-12-30"),weekStart(day("2023-12-30"),day("2024-01-02")))
        assertEquals(22,ageOn(day("2000-02-29"),day("2023-02-27")))
        assertEquals(23,ageOn(day("2000-02-29"),day("2023-02-28")))
        assertNull(ageOn(day("2000-02-29"),day("1999-01-01")))
    }
    @Test fun combinedFiltersUseJournalDateAndExcludeTrash() {
        val moment=Moment(id="m",title="行走",owner="p",category="旅行",value="2020-01-01",zone="UTC")
        val entry=Entry("j","m","2024-01-02","海边")
        val data=Snapshot(events=listOf(moment),entries=listOf(entry,entry.copy(id="deleted",deleted=true)))
        val rows=data.history(Instant.parse("2025-01-01T00:00:00Z"))
        val filter=HistoryFilter("p","旅行","2024","2024-01-02","2024-01-02","海")
        assertEquals(listOf("j"),rows.filter(filter::matches).map { it.entry?.id })
        for(other in listOf(filter.copy(person="x"),filter.copy(category="x"),filter.copy(year="2023"),
            filter.copy(end="2024-01-01"),filter.copy(text="山"))) assertTrue(rows.none(other::matches))
    }
}
