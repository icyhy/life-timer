package org.lifetimer.app;

import static org.junit.Assert.*;
import static org.lifetimer.app.CalendarEngine.*;
import java.time.*;
import java.util.*;
import org.junit.Test;

public class CalendarEngineTest {
    final Instant now = Instant.parse("2027-01-05T00:00:00Z");
    final String sh = "Asia/Shanghai";
    Target day(String d) { return resolve("日期", d, "", sh, false, null, null); }
    @Test public void exam() {
        Target exam=day("2027-06-07");
        assertEquals("153 天",exam.count(now,"天"));
        assertEquals("21 周 6 天",exam.count(now,"周"));
        assertEquals(0.848,exam.progress(LocalDate.parse("2024-09-01"),now),0.0005);
        assertEquals("154 天",day("2027-06-08").count(now,"天"));
    }
    @Test public void localMidnight() {
        Target e=day("2027-01-05");
        assertEquals(Phase.FUTURE,e.phase(Instant.parse("2027-01-04T15:59:59Z")));
        assertEquals(Phase.TODAY,e.phase(now));
        assertEquals(Phase.PAST,e.phase(Instant.parse("2027-01-05T16:00:00Z")));
    }
    @Test public void estimatedNeverSilentlyCompletes() {
        for (String kind : new String[]{"年份","月份","日期","区间"}) {
            String value=kind.equals("年份")?"2026":kind.equals("月份")?"2026-12":"2026-12-04";
            Target e=resolve(kind,value,"2026-12-31",sh,true,null,null);
            assertEquals(Phase.PENDING,e.phase(now));
            assertEquals("待确认",e.count(now,"天"));
        }
        assertEquals(Phase.WINDOW,resolve("年份","2027","",sh,true,null,null).phase(now));
    }
    @Test public void leapDay() {
        LocalDate birth=LocalDate.parse("2024-02-29");
        assertEquals("2025-02-28",resolve("年龄","1","",sh,false,birth,null).label);
        assertEquals("2025-03-01",resolve("年龄","1","3 月 1 日",sh,false,birth,null).label);
    }
    @Test public void relativeFollowsCorrection() {
        assertEquals("2027-02-27",resolve("相对","-100","",sh,false,null,day("2027-06-07")).label);
        assertEquals("2027-02-28",resolve("相对","-100","",sh,false,null,day("2027-06-08")).label);
        assertTrue(resolve("相对","-1","",sh,false,null,resolve("年份","2026","",sh,true,null,null)).estimate);
    }
    @Test public void endOfMonth() {
        assertEquals("0 年 1 月 0 天",day("2027-02-28").count(Instant.parse("2027-01-31T00:00:00Z"),"年月日"));
    }
    @Test public void dst() {
        String ny="America/New_York";
        assertThrows(IllegalArgumentException.class,()->resolve("时刻","2026-03-08 02:30","",ny,false,null,null));
        String d="2026-11-01 01:30";
        Target first=resolve("时刻",d,"第一次",ny,false,null,null);
        Target second=resolve("时刻",d,"第二次",ny,false,null,null);
        assertEquals("3600 秒",second.count(first.instant,"秒"));
        assertEquals(Phase.PAST,first.phase(first.instant));
    }
    @Test public void templatesAndSuppression() {
        LocalDate birth=LocalDate.parse("2009-05-15");
        List<Seed> seeds=templates(birth,true,0,0);
        Set<String> ids=new HashSet<>();
        for (Seed seed:seeds) {
            assertTrue(ids.add(seed.key));
            if(seed.key.equals("school:12")) assertEquals("2027",seed.value);
            if(seed.key.equals("hundred")) assertEquals(birth.plusDays(99).toString(),seed.value);
        }
        assertTrue(ids.contains("school:12"));
        assertFalse(shouldRefresh(true,true,false));
        assertFalse(shouldRefresh(true,false,true));
        assertTrue(shouldRefresh(true,false,false));
        assertFalse(templates(null,true,60,0).iterator().hasNext());
    }
}
