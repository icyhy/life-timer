package org.lifetimer.app

import android.content.Context
import androidx.room.Room
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class M2RestoreTest {
    @Test fun pickingOneByteOverRemainingBudgetDiscardsOnlyTheCopy() {
        val context=RuntimeEnvironment.getApplication()
        val root=kotlin.io.path.createTempDirectory().toFile()
        try {
            val bytes=java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGMQjqsDAAF3APD80QbqAAAAAElFTkSuQmCC")
            val original=File(root,"original").apply { writeBytes(bytes) }
            val copy=File(root,"copy"); val uri=android.net.Uri.fromFile(original)
            assertThrows(IllegalArgumentException::class.java) { copyPhoto(context,uri,copy,original.length()-1) }
            assertFalse(copy.exists()); assertArrayEquals(bytes,original.readBytes())
            copyPhoto(context,uri,copy,original.length())
            assertArrayEquals(bytes,copy.readBytes())
        } finally { root.deleteRecursively() }
    }
    @Test fun oversizedAlbumEditLeavesStoredJournalAndPhotosAlone() = runBlocking {
        val db=Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(),LifeDb::class.java).build()
        val root=kotlin.io.path.createTempDirectory().toFile()
        try {
            val photos=File(root,"photos").apply { mkdir() }
            val original=Entry("entry","event","2020-01-01","original","aa")
            db.dao().write(Moment(id="event")); db.dao().write(original)
            val retained=File(photos,"aa")
            val staged=listOf("bb","cc").associateWith { File(root,it) }
            for(file in staged.values+retained) java.io.RandomAccessFile(file,"rw").use { it.setLength(BackupZip.photoLimit) }
            val edit=original.copy(picture="",album=listOf("aa","bb","cc").map { AlbumImage(it) }.encoded())
            val failure=runCatching { RestoreRoom.record(db,photos,staged,edit) }.exceptionOrNull()
            assertTrue(failure is IllegalArgumentException)
            assertEquals(original,db.dao().entry(original.id))
            assertEquals(listOf("aa"),photos.list()!!.toList())
            assertEquals(BackupZip.photoLimit,retained.length())
        } finally { db.close(); root.deleteRecursively() }
    }
    @Test fun upgradeBackfillRecycleExportRestore() = runBlocking {
        val context=RuntimeEnvironment.getApplication()
        val name="synthetic-${uid()}.db"
        val schema=javaClass.getResourceAsStream("/org.lifetimer.app.LifeDb/1.json")!!.bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        context.openOrCreateDatabase(name,Context.MODE_PRIVATE,null).use { old ->
            val tables=schema.getJSONArray("entities")
            for(index in 0 until tables.length()) {
                val table=tables.getJSONObject(index)
                old.execSQL(table.getString("createSql").replace("\u0024{TABLE_NAME}",table.getString("tableName")))
            }
            val setup=schema.getJSONArray("setupQueries")
            for(index in 0 until setup.length()) old.execSQL(setup.getString(index))
            old.execSQL("INSERT INTO Moment VALUES ('root','旅行','日期','2020-01-01','','UTC',0,'天','','','','','','说明','',0,'active','',0)")
            old.execSQL("INSERT INTO Entry VALUES ('legacy','root','2020-01-01','旧手记','aa')")
            old.version=1
        }
        val upgraded=Room.databaseBuilder(context,LifeDb::class.java,name).addMigrations(MIGRATION_1_2,MIGRATION_2_3,MIGRATION_3_4).allowMainThreadQueries().build()
        val target=Room.inMemoryDatabaseBuilder(context,LifeDb::class.java).allowMainThreadQueries().build()
        val root=kotlin.io.path.createTempDirectory().toFile()
        try {
            val dao=upgraded.dao(); val store=LifeStore(upgraded); val legacy=requireNotNull(dao.entry("legacy"))
            assertEquals(Entry("legacy","root","2020-01-01","旧手记","aa"),legacy)
            val child=Moment(id="child",title="里程碑",kind="相对",value="2",parent="root",anchor="root")
            store.saveEvent(child)
            val outside=child.copy(id="outside",parent="",title="独立引用")
            store.saveEvent(outside)
            val before=RestoreRoom.snapshot(dao)
            for(cascade in listOf(true,false)) {
                assertTrue(runCatching { store.recycleEvent("root",cascade) }.isFailure)
                assertEquals(before,RestoreRoom.snapshot(dao))
            }
            store.setState(outside,"deleted")
            val copied=File(root,"originals").apply { mkdir() }; val restored=File(root,"restored")
            val pixel=java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGMQjqsDAAF3APD80QbqAAAAAElFTkSuQmCC")
            val originals=listOf("aa","bb","cc").associateWith { pixel+it.toByteArray() }
            File(copied,"aa").writeBytes(originals.getValue("aa"))
            val staged=listOf("bb","cc").associateWith { File(root,it).apply { writeBytes(originals.getValue(it)) } }
            val images=listOf(AlbumImage("cc","周末;\n第二行"),AlbumImage("bb","海边"))
            val journal=Entry("new","child","2020-01-03","海岸",album=images.encoded())
            assertTrue(runCatching { RestoreRoom.record(upgraded,copied,emptyMap(),journal) }.isFailure)
            assertNull(dao.entry(journal.id))
            RestoreRoom.record(upgraded,copied,staged,journal)
            store.record(journal.copy(date="2019-12-31")); store.setCover("child","cc")
            store.removeEntry(journal); store.restoreEntry(journal)
            store.recycleEvent("root",true)
            val source=RestoreRoom.snapshot(dao)
            assertTrue(source.entries.all { it.deleted }); assertTrue(source.events.all { it.state=="deleted" })
            val stream=ByteArrayOutputStream(); Archive.write(source,copied,stream)
            BackupZip.read(stream.toByteArray().inputStream(),root).use { backup ->
                val preview=BackupPreview.compare(Snapshot(),backup,restored)
                assertEquals(emptyList<String>(),preview.errors)
                RestoreRoom.confirm(target,backup,preview,restored)
                assertEquals(source,RestoreRoom.snapshot(target.dao()))
                for(image in images+AlbumImage("aa")) assertArrayEquals(originals.getValue(image.id),File(restored,image.id).readBytes())
                val recovered=LifeStore(target)
                recovered.setState(source.byId.getValue("root"),"active"); recovered.setState(child,"active"); recovered.restoreEntry(journal)
                recovered.recycleEvent("root",false)
                val kept=RestoreRoom.snapshot(target.dao()); val survivor=kept.byId.getValue("child")
                assertEquals("active",survivor.state); assertEquals("",survivor.parent); assertEquals("2020-01-03",survivor.value)
                assertEquals("cc",survivor.cover); assertEquals(images,kept.entries.single { !it.deleted }.images())
                val filter=HistoryFilter(start="2019-12-30",end="2020-01-05",text="海边")
                assertEquals("new",kept.history(Instant.parse("2021-01-01T00:00:00Z")).single(filter::matches).entry?.id)
            }
        } finally { upgraded.close(); target.close(); context.deleteDatabase(name); root.deleteRecursively() }
    }
}
