package org.lifetimer.app

import android.content.Context
import android.net.Uri
import androidx.room.Room
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class DreamStorageTest {
    private val pixel=Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGMQjqsDAAF3APD80QbqAAAAAElFTkSuQmCC")

    @Test fun pickerUpdateRecycleAndRecoveryKeepOriginalsPrivate() = runBlocking {
        val context=RuntimeEnvironment.getApplication()
        val db=Room.inMemoryDatabaseBuilder(context,LifeDb::class.java).allowMainThreadQueries().build()
        val photos=File(context.filesDir,"photos")
        val uri=Uri.parse("content://synthetic.picker/pixel")
        try {
            val draft=Dream(id="dream",diary="fiction",source="synthetic",contentType="user_original")
            shadowOf(context.contentResolver).registerInputStream(uri,pixel.inputStream())
            RestoreRoom.saveDream(context,db,draft,listOf(uri))
            val saved=LifeStore(db).state.first().dreams.single(); val id=saved.photoIds().single()
            val original=File(photos,id); assertArrayEquals(pixel,original.readBytes())
            val recycled=saved.copy(deleted=true,diary="revised")
            RestoreRoom.saveDream(context,db,recycled,emptyList())
            File(photos,".pending-$id").writeText(BackupZip.hash(original)); RestoreRoom.recover(db,photos)
            assertFalse(File(photos,".pending-$id").exists()); assertArrayEquals(pixel,original.readBytes())
            assertEquals(listOf(recycled),db.dao().backupDreams())
            RestoreRoom.saveDream(context,db,saved,emptyList())
            val prior=RestoreRoom.snapshot(db.dao()); val priorFiles=photos.list()!!.toSet()
            assertTrue(runCatching { RestoreRoom.saveDream(context,db,saved.copy(id="other"),emptyList()) }.isFailure)
            shadowOf(context.contentResolver).registerInputStream(uri,pixel.inputStream())
            assertTrue(runCatching { RestoreRoom.saveDream(context,db,saved,listOf(uri,Uri.fromFile(original))) }.isFailure)
            assertEquals(prior,RestoreRoom.snapshot(db.dao())); assertEquals(priorFiles,photos.list()!!.toSet())
        } finally { db.close() }
    }

    @Test fun failedPhotoRollsBackNewDreamsThenRetryRestoresWithoutOverwriting() = runBlocking {
        val context=RuntimeEnvironment.getApplication()
        val db=Room.inMemoryDatabaseBuilder(context,LifeDb::class.java).allowMainThreadQueries().build()
        val root=kotlin.io.path.createTempDirectory().toFile(); val dest=File(root,"dest")
        try {
            val keep=Dream(id="keep",diary="local")
            val first=Dream(id="first",title="one",album="aa",deleted=true)
            val second=Dream(id="second",title="two",album="bb")
            db.dao().write(keep)
            val data=Snapshot(dreams=listOf(keep.copy(diary="foreign"),first,second))
            listOf("aa","bb").forEach { File(root,it).writeBytes(pixel) }
            val bytes=ByteArrayOutputStream(); Archive.write(data,root,bytes)
            BackupZip.read(bytes.toByteArray().inputStream(),root).use { backup ->
                val prior=RestoreRoom.snapshot(db.dao()); val plan=BackupPreview.compare(prior,backup,dest)
                assertTrue(plan.errors.isEmpty()); assertEquals(setOf("keep"),plan.conflictIds)
                val staged=backup.photos.getValue("bb").file; staged.writeText("bad image")
                assertTrue(runCatching { RestoreRoom.confirm(db,backup,plan,dest) }.isFailure)
                assertEquals(prior,RestoreRoom.snapshot(db.dao())); assertTrue(dest.listFiles().orEmpty().isEmpty())
                staged.writeBytes(pixel); RestoreRoom.confirm(db,backup,plan,dest)
                assertEquals(listOf(keep,first,second),db.dao().backupDreams())
                for(id in listOf("aa","bb")) assertArrayEquals(pixel,File(dest,id).readBytes())
            }
        } finally { db.close(); root.deleteRecursively() }
    }

    @Test fun upgradeRealV2SchemaPreservesRecycledJournalAndPhotoId() = runBlocking {
        val context=RuntimeEnvironment.getApplication(); val name="synthetic-${uid()}.db"
        val schema=javaClass.getResourceAsStream("/org.lifetimer.app.LifeDb/2.json")!!.bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        context.openOrCreateDatabase(name,Context.MODE_PRIVATE,null).use { old ->
            val tables=schema.getJSONArray("entities")
            for(index in 0 until tables.length()) tables.getJSONObject(index).let { table ->
                old.execSQL(table.getString("createSql").replace("\u0024{TABLE_NAME}",table.getString("tableName")))
            }
            val setup=schema.getJSONArray("setupQueries"); for(index in 0 until setup.length()) old.execSQL(setup.getString(index))
            old.execSQL("INSERT INTO Entry(id,momentId,date,body,picture,album,deleted) VALUES ('old','parent','2020-01-01','legacy','','aa:',1)")
            old.version=2
        }
        val db=Room.databaseBuilder(context,LifeDb::class.java,name).addMigrations(MIGRATION_2_3,MIGRATION_3_4).allowMainThreadQueries().build()
        try {
            assertEquals(Entry("old","parent","2020-01-01","legacy",album="aa:",deleted=true),db.dao().entry("old"))
            assertTrue(db.dao().backupDreams().isEmpty())
            val dream=Dream(id="new"); db.dao().write(dream); assertEquals(listOf(dream),db.dao().backupDreams())
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
