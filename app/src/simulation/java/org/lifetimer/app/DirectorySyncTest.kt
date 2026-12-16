package org.lifetimer.app

import androidx.room.Room
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class DirectorySyncTest {
    private class Tree(val root:File):SyncTree {
        val writes=mutableListOf<String>(); var failAfter=Int.MAX_VALUE; var truncate=false
        override fun paths()=root.walkTopDown().filter { it.isFile }.map { it.relativeTo(root).invariantSeparatorsPath }.toSet()
        override fun open(path:String)=File(root,path).takeIf { it.isFile }?.inputStream()
        override fun put(path:String,expected:String?,input:InputStream) {
            check(open(path)?.use { signature(it,BackupZip.photoLimit) }==expected)
            File(root,path).apply { parentFile!!.mkdirs(); outputStream().use { if(!truncate) input.copyTo(it) } }
            writes+=path; if(writes.size==failAfter) throw IOException("模拟关闭失败")
        }
    }

    private fun checkMerge(local:Snapshot,remote:Snapshot,expectedError:String,validRemote:Snapshot?=null,chooseRemote:Boolean=false):Unit = runBlocking {
        val root=kotlin.io.path.createTempDirectory().toFile()
        val db=Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(),LifeDb::class.java).allowMainThreadQueries().build()
        try {
            val tree=Tree(File(root,"dir").apply { mkdir() }); val state=File(root,"state"); val photos=File(root,"photos")
            val sync=DirectorySync(db,photos,root,state,tree)
            fun seed(data:Snapshot) = Archive.documents(data,{ error("unexpected photo") }) { path,text ->
                File(tree.root,path).apply { parentFile!!.mkdirs(); writeText(text) }
            }
            local.people.forEach { db.dao().write(it) }; local.tags.forEach { db.dao().write(it) }; local.events.forEach { db.dao().write(it) }
            seed(remote)
            val before=RestoreRoom.snapshot(db.dao()); val notes=tree.paths().associateWith { File(tree.root,it).readText() }
            val failure=if(chooseRemote) {
                val ticket=sync.preview()
                assertTrue(ticket.plan.conflicts.isNotEmpty())
                runCatching { sync.confirm(ticket,ticket.plan.conflicts.associate { it.key to Side.REMOTE }) }.exceptionOrNull()
            } else runCatching { sync.preview() }.exceptionOrNull()
            assertTrue("Expected $expectedError; got $failure",failure is IllegalArgumentException && failure.message.orEmpty().contains(expectedError))
            assertEquals(before,RestoreRoom.snapshot(db.dao())); assertTrue(tree.writes.isEmpty()); assertFalse(state.exists()); assertFalse(photos.exists())
            assertEquals(notes,tree.paths().associateWith { File(tree.root,it).readText() })
            assertZipRoundTrip(RestoreRoom.snapshot(db.dao()))
            if(validRemote!=null) {
                seed(validRemote); sync.confirm(sync.preview(),emptyMap())
                val after=RestoreRoom.snapshot(db.dao())
                assertEquals((local.people+validRemote.people).associateBy { it.id },after.peopleById)
                assertEquals((local.events+validRemote.events).associateBy { it.id },after.byId)
                assertZipRoundTrip(after)
            }
        } finally { db.close(); root.deleteRecursively() }
    }

    @Test fun birthdayUsesProfileZoneAndAcceptsToday() {
        val west=ZoneId.of("-12:00"); val east=ZoneId.of("+14:00")
        val person=Profile(id="person",name="示例",zone=west.id,birth=LocalDate.now(west).plusDays(1).toString())
        checkMerge(Snapshot(tags=listOf(Category("local","本地",0))),Snapshot(people=listOf(person)),"生日",
            Snapshot(people=listOf(person.copy(zone=east.id,birth=LocalDate.now(east).toString()))))
    }

    @Test fun duplicateCategoryNameAfterConflictChoiceIsRefused() {
        val existing=Category("first","分类",0); val edited=Category("second","另一分类",1)
        checkMerge(Snapshot(tags=listOf(existing,edited)),Snapshot(tags=listOf(edited.copy(name=existing.name))),"不同分类同名",chooseRemote=true)
    }

    @Test fun duplicateOwnerTemplateIsRefusedButDifferentOwnersAreValid() {
        val first=Profile(id="first",name="甲",birth="2000-01-01",zone="UTC"); val second=first.copy(id="second",name="乙")
        val event=Moment(id="one",owner=first.id,title="出生",template="birth",value=first.birth,zone="UTC")
        val incoming=event.copy(id="two",state="deleted")
        checkMerge(Snapshot(people=listOf(first,second),events=listOf(event)),Snapshot(events=listOf(incoming)),"自动节点标识重复",
            Snapshot(events=listOf(incoming.copy(owner=second.id))))
    }

    @Test fun photoBeforeReferenceResumeRenameMergeThenFreshRoomImport()=runBlocking {
        val context=RuntimeEnvironment.getApplication(); val root=kotlin.io.path.createTempDirectory().toFile()
        val tree=Tree(File(root,"目录").apply { mkdir() }); val photos=File(root,"photos").apply { mkdir() }
        val source=Room.inMemoryDatabaseBuilder(context,LifeDb::class.java).allowMainThreadQueries().build()
        val dest=Room.inMemoryDatabaseBuilder(context,LifeDb::class.java).allowMainThreadQueries().build()
        val state=File(root,"state"); fun session()=DirectorySync(source,photos,root,state,tree)
        try {
            val event=Moment(id="fixed",title="旧名",value="2025-01-01",zone="UTC",note="原文")
            val entry=Entry("journal",event.id,event.value,"手记",album=listOf(AlbumImage("aa","图注")).encoded())
            val pixel=java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGMQjqsDAAF3APD80QbqAAAAAElFTkSuQmCC")
            File(photos,"aa").writeBytes(pixel); source.dao().write(event); source.dao().write(entry)
            val initial=session().preview(); assertTrue(tree.paths().isEmpty()); assertFalse(state.exists())
            tree.failAfter=1; assertTrue(runCatching { session().confirm(initial,emptyMap()) }.isFailure)
            assertEquals(listOf("附件/aa.png"),tree.writes); val interrupted=session().preview()
            assertTrue(interrupted.recovering); assertNull(interrupted.state["base"])
            val privateDream=Dream(id="private-dream",eventId=event.id,diary="private-diary",album="bb")
            File(photos,"bb").writeBytes(pixel); source.dao().write(privateDream)
            assertEquals(interrupted,session().preview())
            session().confirm(interrupted,emptyMap()); val original=File(tree.root,tree.paths().single { it.startsWith("事件/") })
            val renamed=File(original.parentFile,"rename.md"); assertTrue(original.renameTo(renamed))
            renamed.writeText(renamed.readText().replace("lt_schema:","# 不动\ncustom: 'test'\nlt_schema:").replace("原文","[[目录]]"))
            val stale=session().preview(); source.dao().write(event.copy(title="本机")); val count=tree.writes.size
            assertTrue(runCatching { session().confirm(stale,emptyMap()) }.isFailure); assertEquals(count,tree.writes.size)
            session().confirm(session().preview(),emptyMap()); assertFalse(original.exists()); assertTrue(renamed.readText().contains("# 不动\ncustom: 'test'"))
            val copy=File(root,"fresh-photos"); val fresh=DirectorySync(dest,copy,root,File(root,"state2"),tree)
            val before=fresh.preview(); assertTrue(dest.dao().all().isEmpty()); fresh.confirm(before,emptyMap())
            assertEquals(event.copy(title="本机",note="[[目录]]"),dest.dao().all().single()); assertEquals(entry,dest.dao().entry("journal"))
            assertArrayEquals(pixel,File(copy,"aa").readBytes()); val done=tree.writes.size
            assertEquals(listOf(privateDream),source.dao().backupDreams()); assertTrue(dest.dao().backupDreams().isEmpty())
            assertFalse(tree.paths().any { "bb.png" in it || "梦境/" in it }); assertFalse(File(copy,"bb").exists())
            fresh.confirm(fresh.preview(),emptyMap()); assertEquals(done,tree.writes.size)
        } finally { source.close(); dest.close(); root.deleteRecursively() }
    }

    @Test fun failedReadbackNeverCommitsImportOrBaseline()=runBlocking {
        val context=RuntimeEnvironment.getApplication(); val root=kotlin.io.path.createTempDirectory().toFile()
        val db=Room.inMemoryDatabaseBuilder(context,LifeDb::class.java).allowMainThreadQueries().build()
        try {
            val tree=Tree(File(root,"dir").apply { mkdir() }); val state=File(root,"state")
            val sync=DirectorySync(db,File(root,"photos"),root,state,tree)
            val other=File(tree.root,"配置/分类/in.md"); other.parentFile!!.mkdirs()
            other.writeText("---\nlt_schema: 1\nlt_type: category\nlt_id: incoming\nlt_title: 新分类\n---\n")
            db.dao().write(Category("outgoing","本机分类",1)); val before=sync.preview(); tree.truncate=true
            assertTrue(runCatching { sync.confirm(before,emptyMap()) }.isFailure)
            assertEquals(listOf("outgoing"),db.dao().tags().map { it.id }); assertTrue(runCatching { sync.preview() }.isFailure)
            assertFalse(org.json.JSONObject(File(state,"state.json").readText()).has("base"))
            File(tree.root,tree.writes.single()).delete(); tree.truncate=false
            val recovery=sync.preview(); assertTrue(recovery.recovering); sync.confirm(recovery,emptyMap())
            assertEquals(setOf("incoming","outgoing"),db.dao().tags().map { it.id }.toSet())
        } finally { db.close(); root.deleteRecursively() }
    }
}
