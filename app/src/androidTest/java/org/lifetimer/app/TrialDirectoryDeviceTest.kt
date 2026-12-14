package org.lifetimer.app

import androidx.room.Room
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class TrialDirectoryDeviceTest {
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
    @Test fun photoBeforeReferenceResumeRenameMergeThenFreshRoomImport()=runBlocking {
        val context=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext; val root=kotlin.io.path.createTempDirectory(context.cacheDir.toPath(),"lt04-").toFile()
        val tree=Tree(File(root,"目录").apply { mkdir() }); val photos=File(root,"photos").apply { mkdir() }
        val source=Room.inMemoryDatabaseBuilder(context,LifeDb::class.java).allowMainThreadQueries().build()
        val dest=Room.inMemoryDatabaseBuilder(context,LifeDb::class.java).allowMainThreadQueries().build()
        val state=File(root,"state"); fun session()=DirectorySync(source,photos,root,state,tree)
        try {
            val event=Moment(id="fixed",title="旧名",value="2025-01-01",zone="UTC",note="原文")
            val entry=Entry("journal",event.id,event.value,"手记",album=listOf(AlbumImage("aa","图注"),AlbumImage("bb","第二张")).encoded())
            val pixel=java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGMQjqsDAAF3APD80QbqAAAAAElFTkSuQmCC")
            File(photos,"bb").writeBytes(pixel+byteArrayOf(3)); File(photos,"aa").writeBytes(pixel); source.dao().write(event); source.dao().write(entry)
            val initial=session().preview(); assertTrue(tree.paths().isEmpty()); assertFalse(state.exists())
            tree.failAfter=1; assertTrue(runCatching { session().confirm(initial,emptyMap()) }.isFailure)
            assertEquals(1,tree.writes.size); assertTrue(tree.writes.single().startsWith("附件/")); val interrupted=session().preview()
            assertTrue(interrupted.recovering); assertNull(interrupted.state["base"])
            session().confirm(interrupted,emptyMap()); val original=File(tree.root,tree.paths().single { it.startsWith("事件/") })
            val renamed=File(original.parentFile,"rename.md"); assertTrue(original.renameTo(renamed))
            renamed.writeText(renamed.readText().replace("lt_schema:","# 不动\ncustom: 'test'\nlt_schema:").replace("原文","[[目录]]"))
            val stale=session().preview(); source.dao().write(event.copy(title="本机")); val count=tree.writes.size
            assertTrue(runCatching { session().confirm(stale,emptyMap()) }.isFailure); assertEquals(count,tree.writes.size)
            session().confirm(session().preview(),emptyMap()); assertFalse(original.exists()); assertTrue(renamed.readText().contains("# 不动\ncustom: 'test'"))
            val copy=File(root,"fresh-photos"); val fresh=DirectorySync(dest,copy,root,File(root,"state2"),tree)
            val before=fresh.preview(); assertTrue(dest.dao().all().isEmpty()); fresh.confirm(before,emptyMap())
            assertEquals(event.copy(title="本机",note="[[目录]]"),dest.dao().all().single()); assertEquals(entry,dest.dao().entry("journal"))
            assertArrayEquals(pixel,File(copy,"aa").readBytes()); assertArrayEquals(pixel+byteArrayOf(3),File(copy,"bb").readBytes()); val done=tree.writes.size
            fresh.confirm(fresh.preview(),emptyMap()); assertEquals(done,tree.writes.size)
        } finally { source.close(); dest.close(); root.deleteRecursively() }
    }

    @Test fun failedReadbackNeverCommitsImportOrBaseline()=runBlocking {
        val context=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext; val root=kotlin.io.path.createTempDirectory(context.cacheDir.toPath(),"lt04-").toFile()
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