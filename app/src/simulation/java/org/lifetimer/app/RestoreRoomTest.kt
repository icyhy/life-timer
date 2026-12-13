package org.lifetimer.app

import androidx.room.Room
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class RestoreRoomTest {
    @Test fun malformedArchiveCannotPartiallyImportValidRows() = runBlocking {
        val db=Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(),LifeDb::class.java).allowMainThreadQueries().build()
        val root=kotlin.io.path.createTempDirectory().toFile()
        try {
            val data=Snapshot(people=listOf(Profile(id="demo",name="合成甲")),entries=listOf(Entry("j","missing","2031-01-02","正文")))
            val bytes=ByteArrayOutputStream(); Archive.write(data,root,bytes)
            BackupZip.read(bytes.toByteArray().inputStream(),root).use { backup ->
                val local=RestoreRoom.snapshot(db.dao()); val dest=File(root,"photos"); val preview=BackupPreview.compare(local,backup,dest)
                assertTrue(preview.errors.any { "记录/" in it }); assertTrue(runCatching { RestoreRoom.confirm(db,backup,preview,dest) }.isFailure)
                assertEquals(local,RestoreRoom.snapshot(db.dao())); assertFalse(dest.exists())
            }
        } finally { db.close(); root.deleteRecursively() }
    }

    @Test fun additiveRollbackAndStalePreview() = runBlocking {
        val context=RuntimeEnvironment.getApplication()
        val db=Room.inMemoryDatabaseBuilder(context,LifeDb::class.java).allowMainThreadQueries().build()
        val root=kotlin.io.path.createTempDirectory().toFile(); val dest=File(root,"dest")
        try {
            val local=Category("教育","本地教育",3); db.dao().write(local)
            val incoming=Snapshot(people=listOf(Profile(id="p",name="合成档案")),tags=listOf(local.copy(name="教育")),
                events=listOf(Moment(id="m",title="例",owner="p",note="[[例]]")),
                entries=listOf(Entry("one","m","2020-01-01","甲","aa"),Entry("two","m","2020-01-02","乙","bb")),
                stats=listOf(Statistic("s","p")))
            val pixel=java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGMQjqsDAAF3APD80QbqAAAAAElFTkSuQmCC")
            for(entry in incoming.entries) File(root,entry.picture).writeBytes(pixel)
            val bytes=ByteArrayOutputStream(); Archive.write(incoming,root,bytes)
            BackupZip.read(bytes.toByteArray().inputStream(),root).use { backup ->
                suspend fun preview()=BackupPreview.compare(RestoreRoom.snapshot(db.dao()),backup,dest)
                val stale=preview(); assertEquals(0,db.dao().profiles().size); assertFalse(dest.exists())
                db.dao().write(Category("local","本地",0))
                assertTrue(runCatching { RestoreRoom.confirm(db,backup,stale,dest) }.isFailure)
                val before=preview(); assertEquals(setOf("教育"),before.conflictIds); assertTrue(before.errors.isEmpty())
                val second=backup.photos.getValue("bb").file; val saved=second.readBytes(); second.writeText("损坏")
                assertTrue(runCatching { RestoreRoom.confirm(db,backup,before,dest) }.isFailure)
                assertTrue(dest.listFiles().orEmpty().isEmpty()); assertTrue(db.dao().profiles().isEmpty()); assertTrue(db.dao().all().isEmpty())
                second.writeBytes(saved); RestoreRoom.confirm(db,backup,before,dest)
                assertEquals(local,db.dao().tags().single { it.id=="教育" }); assertEquals(incoming.people,db.dao().profiles())
                val repeat=preview(); assertEquals(5,repeat.sameIds.size); assertTrue(repeat.newIds.isEmpty()); RestoreRoom.confirm(db,backup,repeat,dest)
                assertArrayEquals(saved,File(dest,"bb").readBytes()); assertEquals(2,db.dao().backupEntries().size)
            }
        } finally { db.close(); root.deleteRecursively() }
    }
}
