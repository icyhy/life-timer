package org.lifetimer.app

import android.os.Build
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Run only in two blank emulator probes. Supply two previously rendered, fictional PNGs. */
class FamilyFixtureTest {
    @Test fun preparePrivateScenes() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val role = InstrumentationRegistry.getArguments().getString("role")
        assumeTrue(BuildConfig.LOCAL_PROBE && app.packageName == "org.lifetimer.app.probe")
        check(Build.HARDWARE in setOf("ranchu","goldfish") && role in setOf("Alice","Bob"))
        val deviceToken = File(app.cacheDir,"fixture-device")
        try { FamilyStore(app).configure("http://10.0.2.2:18183",deviceToken.readText().trim()) }
        finally { deviceToken.delete() }
        val art = listOf("first.png","second.png").map { name ->
            val data = File(app.cacheDir,name).readBytes()
            val digest = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
            val out = File(File(app.filesDir,"photos").apply { mkdirs() },digest)
            if(!out.exists()) out.writeBytes(data)
            assertArrayEquals(data,out.readBytes())
            RiverArt(uid(),digest,data.size,"private-prompt-$role","fixture","local","healing","landscape","first","test")
        }
        val db = Room.databaseBuilder(app,LifeDb::class.java,"life-timer.db").build()
        try { runBlocking {
            val saved = db.dao().backupScenes()
            listOf("Pier","Hidden").forEachIndexed { index, label ->
                val title = "$label-$role"
                val scene = RiverScene(kind=if(role=="Alice") "回忆" else "梦想",title=title,story="private-story-$role",era="1998 年夏",versions=art.joinToString("\n") { it.encoded() },cover=art[index].version)
                scene.validate()
                if(saved.none { it.title==title }) db.dao().write(scene)
                assertEquals(2,db.dao().backupScenes().single { it.title==title }.art().size)
            }
        } } finally { db.close() }
    }
}
