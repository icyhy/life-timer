package org.lifetimer.app

import androidx.room.Room
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

internal suspend fun assertZipRoundTrip(source:Snapshot) {
    val root=kotlin.io.path.createTempDirectory().toFile()
    val dest=Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(),LifeDb::class.java).allowMainThreadQueries().build()
    try {
        val stream=ByteArrayOutputStream(); Archive.write(source,root,stream)
        BackupZip.read(stream.toByteArray().inputStream(),root).use { backup ->
            val photos=File(root,"restored")
            val preview=BackupPreview.compare(RestoreRoom.snapshot(dest.dao()),backup,photos)
            assertEquals(emptyList<String>(),preview.errors)
            RestoreRoom.confirm(dest,backup,preview,photos)
            assertEquals(source,RestoreRoom.snapshot(dest.dao()))
        }
    } finally { dest.close(); root.deleteRecursively() }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class StorageTest {
    private val context get()=RuntimeEnvironment.getApplication()
    private fun open()=Room.databaseBuilder(context,LifeDb::class.java,"integration.db")
        .allowMainThreadQueries().build()

    @Test fun clearingBirthRefusesDeletedManualAge() = checkBirthRefusal("deleted",false)
    @Test fun clearingBirthRefusesCancelledCorrectedAge() = checkBirthRefusal("cancelled",true)

    private fun checkBirthRefusal(state:String,corrected:Boolean) = runBlocking {
        val db=Room.inMemoryDatabaseBuilder(context,LifeDb::class.java).allowMainThreadQueries().build()
        try {
            val store=LifeStore(db)
            val person=Profile(id="person",name="示例",birth="2000-01-01",zone="UTC")
            store.saveProfile(person)
            val event=if(corrected) db.dao().all().single { it.template=="age:18" }.copy(corrected=true)
                else Moment(id="manual",title="手动年龄",owner=person.id,kind="年龄",value="18")
            store.saveEvent(event); store.setState(event,state)
            val before=RestoreRoom.snapshot(db.dao())
            val failure=runCatching { store.saveProfile(person.copy(birth="")) }.exceptionOrNull()
            assertTrue("Clearing birth should refuse the $state age event",failure is IllegalArgumentException)
            assertEquals(before,RestoreRoom.snapshot(db.dao()))
            assertZipRoundTrip(RestoreRoom.snapshot(db.dao()))
        } finally { db.close() }
    }

    @Test fun clearingBirthPreservesDormantAutoAges() = runBlocking {
        val db=Room.inMemoryDatabaseBuilder(context,LifeDb::class.java).allowMainThreadQueries().build()
        try {
            val store=LifeStore(db); val person=Profile(id="person",name="示例",birth="2000-01-01",retirementAge=60)
            store.saveProfile(person)
            val events=db.dao().all()
            val deleted=events.single { it.template=="age:18" }; val cancelled=events.single { it.template=="retirement" }
            store.setState(deleted,"deleted"); store.setState(cancelled,"cancelled")
            store.saveProfile(person.copy(birth=""))
            val after=RestoreRoom.snapshot(db.dao())
            assertEquals("",after.people.single().birth)
            assertEquals(events.map { it.id }.toSet(),after.byId.keys)
            assertEquals(deleted.copy(state="deleted"),after.byId[deleted.id]); assertEquals(cancelled.copy(state="cancelled"),after.byId[cancelled.id])
            assertZipRoundTrip(after)
        } finally { db.close() }
    }

    @Test fun correctedDatesAndTrashSurviveReopening() = runBlocking {
        val person=Profile(name="小林",birth="2009-05-15",relation="孩子",zone="Asia/Shanghai")
        context.deleteDatabase("integration.db")
        val first=open()
        try {
            val store=LifeStore(first)
            store.initialize()
            val count=store.saveProfile(person)
            assertTrue(count>=10)
            assertEquals(0,store.saveProfile(person))
            val rows=first.dao().all()
            assertEquals(count,rows.size)
            val exam=rows.single { it.template=="school:12" }
            assertEquals("2027",exam.value)
            val fixed=exam.copy(kind="日期",value="2027-06-07",estimated=false,corrected=true)
            store.saveEvent(fixed)
            store.setState(rows.single { it.template=="hundred" },"deleted")
            store.record(Entry(momentId=exam.id,date="2026-12-13",body="一起散步"))
            store.saveProfile(person.copy(birth="2010-05-12"))
        } finally { first.close() }
        val second=open()
        try {
            val store=LifeStore(second)
            store.initialize()
            val data=store.state.first()
            val exam=data.events.single { it.template=="school:12" }
            assertEquals("2027-06-07",data.target(exam).label)
            assertFalse(data.target(exam).estimate)
            assertEquals("deleted",data.events.single { it.template=="hundred" }.state)
            assertEquals("2010-05-12",data.events.single { it.template=="birth" }.value)
            assertEquals("一起散步",data.entries.single().body)
            assertEquals(10,data.tags.size)
            store.dropCategory(data.tags.single { it.id=="教育" })
            assertEquals("",second.dao().all().single { it.id==exam.id }.category)
        } finally { second.close() }
    }

    @Test fun launchActivity() {
        val controller=Robolectric.buildActivity(MainActivity::class.java).setup()
        assertFalse(controller.get().isFinishing)
        controller.pause().stop().destroy()
    }

    @Test fun legacyDepthDoesNotBlockUnrelatedSavesOrIncrementalRepair() = runBlocking {
        val db=Room.inMemoryDatabaseBuilder(context,LifeDb::class.java).allowMainThreadQueries().build()
        try {
            val store=LifeStore(db)
            val chain=(1..67).map { Moment(id="node$it",title="节点",parent=if(it==1) "" else "node${it-1}") }
            for(row in chain) db.dao().write(row)
            val separate=Moment(id="separate",title="独立")
            store.saveEvent(separate); store.setState(separate,"deleted"); store.setState(separate,"active")
            store.saveProfile(Profile(id="person",name="示例"))
            store.saveEvent(chain.last().copy(parent="node65"))
            suspend fun rejected(row:Moment) {
                assertTrue(runCatching { store.saveEvent(row) }.exceptionOrNull() is IllegalArgumentException)
            }
            rejected(chain.last()); rejected(separate.copy(parent="node64"))
            rejected(chain.first().copy(parent=separate.id))
            rejected(chain.last().copy(kind="相对",value="1",anchor="node64",parent="node65"))
            store.saveEvent(chain[3].copy(parent=""))
            Snapshot(events=db.dao().all()).validateActive()
        } finally { db.close() }
    }

    @Test fun templateMetadataRestoreAndDependencyTransactions() = runBlocking {
        val db=Room.inMemoryDatabaseBuilder(context,LifeDb::class.java).allowMainThreadQueries().build()
        try {
            val store=LifeStore(db)
            store.initialize()
            val person=Profile(name="测试",birth="2010-05-12",relation="孩子")
            store.saveProfile(person)
            suspend fun exam()=db.dao().all().single { it.template=="school:12" }
            val original=exam()
            val renamed=original.copy(title="考试",category="亲情",unit="周",note="加油")
            store.saveEvent(renamed.editedFrom(original))
            store.saveProfile(person.copy(schoolYear=2018))
            assertEquals(renamed.copy(value="2030"),exam())
            store.saveEvent(exam().copy(kind="日期",value="2030-06-07",estimated=false))
            store.saveProfile(person.copy(schoolYear=2019))
            assertEquals("2030-06-07",exam().value)
            assertEquals(renamed.copy(value="2031"),store.restoreAuto(exam()))
            val relative=Moment(title="倒计时",parent=original.id,kind="相对",anchor=original.id,value="-1")
            store.saveEvent(relative)
            suspend fun rejected(block:suspend ()->Unit) { assertTrue(runCatching { block() }.exceptionOrNull() is IllegalArgumentException) }
            rejected { store.saveEvent(exam().copy(parent=relative.id)) }
            rejected { store.setState(original,"cancelled") }
            rejected { store.saveProfile(person.copy(relation="其他")) }
            assertEquals("孩子",db.dao().profiles().single().relation)
            store.setState(relative,"deleted")
            store.setState(original,"cancelled")
            rejected { store.pin(original) }
            store.saveProfile(person.copy(schoolYear=2020))
            assertEquals("cancelled",exam().state)
            rejected { store.setState(relative,"active") }
            store.setState(original,"active")
            store.setState(relative,"active")
            assertEquals(renamed.copy(value="2032"),exam())
        } finally { db.close() }
    }
}
