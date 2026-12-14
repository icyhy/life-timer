package org.lifetimer.app

import org.junit.Assert.*
import org.junit.Test
import java.time.*
import java.lang.reflect.Proxy
import java.nio.file.Files
import kotlinx.coroutines.runBlocking

class MemorySourceTest {
    private val event=Moment(id="root",zone="America/Los_Angeles",title="目标")
    private val old=Entry(id="j",momentId=event.id,date="2026-12-13",body="旧手记\n第二段",picture="aa")
    private val child=event.copy(id="m",parent=event.id,title="节点",value=old.date)
    private val data=Snapshot(events=listOf(event,child),entries=listOf(old))
    private val day=LocalDate.parse("2026-12-14")

    @Test fun onlyOlderRelatedTextOrPrecisePastChild() {
        val other=event.copy(id="other")
        val mixed=data.copy(events=data.events+listOf(other,child.copy(id="future",value="2027-01-01"),child.copy(id="estimated",estimated=true),
            child.copy(id="window",kind="区间",extra=old.date),child.copy(id="gone",state="cancelled"),child.copy(id="unrelated",parent=other.id)),
            entries=data.entries+listOf(old.copy(id="gone",deleted=true),old.copy(id="unrelated",momentId=other.id),old.copy(id="empty",body="   "),old.copy(id="today",date=day.toString())))
        assertEquals(setOf(old.id,child.id),mixed.memories(event.id,day).map { it.id }.toSet())
        assertTrue(mixed.memories(event.id,Instant.parse("2026-12-14T04:00:00Z").atZone(ZoneId.of(event.zone)).toLocalDate()).isEmpty())
        assertTrue(mixed.copy(events=listOf(event.copy(state="deleted"),child)).memories(event.id,day).isEmpty())
    }

    @Test fun contentHashChangesEvenIfExcerptDoesNot() {
        val original=data.memories(event.id,day).single { it.id==old.id }
        val revised=data.copy(entries=listOf(old.copy(body=old.body+"。"))).memories(event.id,day).single { it.id==old.id }
        assertNotEquals(original.ref,revised.ref)
        assertEquals(old.body,original.body); assertEquals(old.date,original.date.toString())
    }

    @Test fun dateLineDoesNotTurnAFutureInstantIntoAPastMilestone() {
        val east=event.copy(zone="Pacific/Kiritimati")
        val west=child.copy(zone="Pacific/Honolulu",kind="时刻",value="2026-12-13T23:59:00")
        val across=Snapshot(events=listOf(east,west))
        assertTrue(across.memories(east.id,day).isEmpty())
        assertEquals(west.id,across.memories(east.id,day.plusDays(1)).single().id)
    }

    @Test fun commonWritePathRevokesBeforeCommitAndIdenticalRecoveryDoesNotRegrant()=runBlocking {
        val folder=Files.createTempDirectory("consent-test").toFile()
        try {
            val file=folder.resolve("prefs"); val home=HomeFile(file)
            val ref=data.memories(event.id,day).single { it.id==old.id }.ref
            var entry=old; var parent=event
            val raw=Proxy.newProxyInstance(LifeDao::class.java.classLoader,arrayOf(LifeDao::class.java)) { _,method,args -> when(method.name) {
                "entry" -> entry
                "all" -> listOf(parent,child)
                "write" -> { when(val value=args[0]) { is Entry -> entry=value; is Moment -> parent=value }; Unit }
                "markEntry" -> { entry=entry.copy(deleted=args[1] as Boolean); Unit }
                else -> error(method.name)
            } } as LifeDao
            val guarded=HomeDao(raw,home)
            fun grant()=home.update { it.permit(ref,true) }
            fun revoked()=assertFalse(HomeFile(file).state.value.allowed(ref))
            grant(); guarded.write(old); guarded.write(event.copy(pinned=true,unit="周")); assertTrue(home.state.value.allowed(ref))
            guarded.write(old.copy(body="同步修改")); guarded.write(old); revoked()
            grant(); guarded.markEntry(old.id,true); guarded.markEntry(old.id,false); revoked()
            grant(); guarded.write(event.copy(state="cancelled")); guarded.write(event); revoked()
            val pool=data.anniversaryPhotos(event.id)
            fun authorizePhoto()=home.update { it.replacePhotos(event.id,true,setOf(pool.single().ref),pool) }
            fun photoRevoked()=assertTrue(HomeFile(file).state.value.readablePhotos(event.id,pool).isEmpty())
            authorizePhoto(); guarded.write(event.copy(cover="aa"))
            assertEquals(pool,home.state.value.readablePhotos(event.id,data.copy(events=listOf(parent)).anniversaryPhotos(event.id)))
            guarded.write(old.copy(body="同步修改")); guarded.write(old); photoRevoked()
            authorizePhoto(); guarded.markEntry(old.id,true); guarded.markEntry(old.id,false); photoRevoked()
            for(state in listOf("cancelled","deleted")) {
                authorizePhoto(); guarded.write(event.copy(state=state)); guarded.write(event); photoRevoked()
            }
        } finally { folder.deleteRecursively() }; Unit
    }
}
