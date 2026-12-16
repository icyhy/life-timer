package org.lifetimer.app

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class RoamDateTest {
    @Test fun dreamDatesAreStrictCalendarDates() {
        assertEquals(LocalDate.of(2024,2,29),roamIsoDate("2024-02-29"))
        for(value in listOf("", "2025-02-29", "2025-04", "0000-01-01", "2025-1-2")) assertNull(roamIsoDate(value))
    }

    private fun target(kind:String,value:String,end:String="") =
        CalendarEngine.resolve(kind,value,end,"Pacific/Auckland",false,null,null)

    @Test fun impreciseEventsKeepTheirInclusiveWindow() {
        val month=target("月份","2024-02")
        assertTrue(month.onRoamDay(LocalDate.parse("2024-02-01")))
        assertTrue(month.onRoamDay(LocalDate.parse("2024-02-29")))
        assertFalse(month.onRoamDay(LocalDate.parse("2024-03-01")))
        val now=Instant.parse("2024-03-01T12:00:00Z")
        assertTrue(month.roamLabel(now).contains("待确认"))
        assertTrue(month.roamLabel(now).contains("2024-02"))
        assertTrue(target("年份","2025").onRoamDay(LocalDate.parse("2025-12-31")))
        assertFalse(target("区间","2025-03-03","2025-03-06").onRoamDay(LocalDate.parse("2025-03-02")))
    }

    @Test fun eventZoneAndExactTimeDecidePastOrFuture() {
        val now=Instant.parse("2025-01-01T11:30:00Z") // Jan 2, 00:30 in Auckland
        val day=target("日期","2025-01-02")
        assertTrue(day.roamLabel(now).contains("今天"))
        val timed=target("时刻","2025-01-02T01:00")
        assertTrue(timed.onRoamDay(LocalDate.parse("2025-01-02")))
        assertFalse(timed.onRoamDay(LocalDate.parse("2025-01-01")))
        assertTrue(timed.roamLabel(now).contains("未来"))
        assertTrue(timed.roamLabel(now.plusSeconds(3600)).contains("过去"))
    }

    @Test fun ageIsAtTheBrowsedDayNotToday() {
        val day=LocalDate.parse("2024-05-01")
        assertEquals("23 岁",roamAge("2000-05-02",day))
        assertEquals("24 岁",roamAge("2000-05-01",day))
        assertEquals("尚未出生",roamAge("2024-05-02",day))
        assertEquals("生日未填写",roamAge("",day))
    }
}
