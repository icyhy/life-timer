package org.lifetimer.app;

import java.time.Instant;
import org.junit.Test;
import static org.junit.Assert.*;

public class AnniversaryDateTest {
    @Test public void localLeapDayDoesNotMoveOrStartBeforeTheEvent() {
        CalendarEngine.Target target = CalendarEngine.resolve("时刻", "2024-02-29T09:00", "", "Pacific/Kiritimati", false, null, null);
        assertFalse(target.anniversaryAt(Instant.parse("2024-02-28T18:59:59Z")));
        assertTrue(target.anniversaryAt(Instant.parse("2024-02-28T19:00:00Z")));
        assertTrue(target.anniversaryAt(Instant.parse("2028-02-28T10:00:00Z")));
        for (String day : new String[]{"2020-02-29", "2025-02-28", "2025-03-01", "2028-03-01"})
            assertFalse(target.anniversaryAt(Instant.parse(day + "T00:00:00Z")));
    }

    @Test public void dateOnlyStartsAtLocalMidnightAndEstimatesNeverQualify() {
        Instant midnight = Instant.parse("2026-12-15T08:00:00Z");
        for (boolean estimate : new boolean[]{true, false}) {
            CalendarEngine.Target target = CalendarEngine.resolve("日期", "2026-12-15", "", "America/Los_Angeles", estimate, null, null);
            assertFalse(target.anniversaryAt(midnight.minusSeconds(1)));
            assertEquals(!estimate, target.anniversaryAt(midnight));
        }
    }
}
