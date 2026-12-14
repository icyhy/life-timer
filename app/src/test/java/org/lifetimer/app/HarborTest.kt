package org.lifetimer.app

import java.time.Instant
import java.time.LocalDate
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class HarborTest {
    private val goal=CalendarEngine.resolve("日期","2026-12-14","","Asia/Shanghai",false,null,null)
    private val start=LocalDate.parse("2026-12-10")
    private val eve=Instant.parse("2026-12-12T16:00:00Z")

    @Test fun followsExistingCalendarProgressInEventZone() {
        val frame=harborFrame(goal,"日期","active",start,eve,Scene.DUSK,true)
        assertEquals(.75f,frame.progress,0f)
    }

    @Test fun malformedAndEmptyOriginsAreNotJourneys() {
        for(text in listOf(""," ","2026-02-30","invalid")) assertNull(progressStart(text))
        assertEquals(start,progressStart("2026-12-10"))
    }

    @Test fun lightChangesAtEventMidnightNotDeviceMidnight() {
        fun lit(time:Instant,scene:Scene,lamp:Boolean=true)=harborFrame(goal,"日期","active",start,time,scene,lamp).lit
        assertFalse(lit(eve.minusSeconds(1),Scene.NIGHT))
        assertFalse(lit(eve,Scene.DAY)); assertTrue(lit(eve,Scene.DUSK)); assertTrue(lit(eve,Scene.NIGHT))
        val today=eve.plusSeconds(86400)
        assertTrue(lit(today,Scene.DAY)); assertFalse(lit(today,Scene.NIGHT,false))
        assertFalse(lit(today.plusSeconds(86400),Scene.NIGHT))
    }

    @Test fun onlyExplicitActiveCertainTargetsWithValidStartsSail() {
        fun checkIdle(kind:String="日期",state:String="active",origin:LocalDate?=start,target:CalendarEngine.Target=goal) {
            assertEquals(HarborFrame(0f,false),harborFrame(target,kind,state,origin,eve.plusSeconds(172800),Scene.NIGHT,true))
        }
        checkIdle(origin=null); checkIdle(origin=goal.first); checkIdle(origin=goal.first.plusDays(1))
        for(kind in listOf("区间","月份","年份","年龄","相对")) checkIdle(kind=kind)
        for(state in listOf("cancelled","deleted")) checkIdle(state=state)
        checkIdle(target=CalendarEngine.resolve("日期","2026-12-14","",goal.zone.id,true,null,null))
    }

    @Test fun postponedTargetMovesBackAndTimedCountsKeepTheirOwnPhase() {
        val day=eve.plusSeconds(86400)
        fun frame(value:String)=harborFrame(CalendarEngine.resolve("时刻",value,"",goal.zone.id,false,null,null),
            "时刻","active",start,day,Scene.NIGHT,true)
        assertEquals(HarborFrame(1f,true),frame("2026-12-14T12:00"))
        assertEquals(HarborFrame(.5f,false),frame("2026-12-18T12:00"))
        assertEquals(CalendarEngine.Phase.FUTURE,CalendarEngine.resolve("时刻","2026-12-14T12:00","",goal.zone.id,false,null,null).phase(day))
        assertEquals(HarborFrame(1f,false),harborFrame(goal,"日期","active",start,day.plusSeconds(86400),Scene.DUSK,true))
    }

    @Test fun styleSurvivesReopenResetIsScopedAndBadStyleDoesNotTouchConsent() {
        val dir=Files.createTempDirectory("harbor").toFile()
        try {
            val file=dir.resolve("home"); val store=HomeFile(file)
            val style=EventStyle(HomeTheme.HARBOR,Sail.LAKE,Scene.NIGHT,false)
            val ref=MemoryRef(token("item"),token("body"),setOf(token("item")))
            store.update { it.permit(ref,true).withStyle("first",style).withStyle("second",style.copy(sail=Sail.APRICOT)) }
            val reopened=HomeFile(file)
            assertEquals(style,reopened.state.value.styleFor("first"))
            reopened.update { it.withStyle("first",EventStyle()) }
            file.appendText("style.${token("event","broken")}=unknown\n")
            val saved=HomeFile(file).state.value
            assertEquals(EventStyle(),saved.styleFor("first")); assertEquals(EventStyle(),saved.styleFor("broken"))
            assertEquals(Sail.APRICOT,saved.styleFor("second").sail); assertTrue(saved.allowed(ref))
        } finally { dir.deleteRecursively() }
    }

    @Test fun originalAlwaysUsesMySceneAndHarborCanOverrideIt() {
        assertEquals(Scene.STATIC,EventStyle(light=Scene.DUSK).scene(Scene.STATIC))
        assertEquals(Scene.STATIC,EventStyle(theme=HomeTheme.HARBOR).scene(Scene.STATIC))
        assertEquals(Scene.DAWN,EventStyle(theme=HomeTheme.HARBOR,light=Scene.DAWN).scene(Scene.NIGHT))
    }
}
