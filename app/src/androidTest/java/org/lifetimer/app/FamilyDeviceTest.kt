package org.lifetimer.app

import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

class FamilyDeviceTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private fun isolated(test:(FamilyStore,File)->Unit) {
        val dir=File(context.noBackupFilesDir,"family-test-${uid()}")
        val wrapped=object:ContextWrapper(context) {
            override fun getNoBackupFilesDir()=File(dir,"private")
            override fun getFilesDir()=File(dir,"files")
        }
        try { test(FamilyStore(wrapped),dir) } finally { dir.deleteRecursively() }
    }
    private fun png(color:Int)=ByteArrayOutputStream().use { out ->
        Bitmap.createBitmap(24,18,Bitmap.Config.ARGB_8888).let { bitmap -> bitmap.eraseColor(color); bitmap.compress(Bitmap.CompressFormat.PNG,100,out); bitmap.recycle() }; out.toByteArray()
    }
    @Test fun selectedVersionSurvivesRetryWithoutLeakingPrivateFields()=isolated { store,dir ->
        store.configure("https://example.invalid","fixture-token"); val account=store.account()!!
        fun art(color:Int):RiverArt { val bytes=png(color); val hash=familyHash(bytes)
            File(dir,"files/photos").mkdirs(); File(dir,"files/photos/$hash").writeBytes(bytes)
            return RiverArt(uid(),hash,bytes.size,"私密提示词","工具","来源","minimal","landscape","wide","v1") }
        val chosen=art(Color.RED); val cover=art(Color.BLUE)
        val scene=RiverScene(title="私人标题",story="私人日记",versions=chosen.encoded()+"\n"+cover.encoded(),cover=cover.version)
        val draft=store.prepare(scene,chosen,"old","给你看","夏天",0,0); val body=draft.body()
        assertEquals(setOf("link","id","title","kind","when","start","end","sha256","png"),body.keys().asSequence().toSet())
        assertFalse(body.toString().contains("私")); assertEquals(Color.RED,familyReceived(body,draft.work.sha256,false).getPixel(0,0))
        assertThrows(IllegalArgumentException::class.java) { familyReceived(body,"0".repeat(64),true) }
        assertThrows(IllegalArgumentException::class.java) { store.prepare(scene,chosen.copy(version=uid()),"old","一幅画","夏天",0,0) }
        store.persistPending(account,draft); assertEquals(draft,store.pending(account)); store.persistPending(account,draft)
        assertThrows(IllegalArgumentException::class.java) { store.persistPending(account,draft.copy(work=draft.work.copy(title="另一幅"))) }
        assertTrue(File(dir,"private/family-v1").walk().filter(File::isFile).none { it.readBytes().decodeToString().contains(draft.png) })
        store.acknowledged(account,draft); assertNull(store.pending(account)); assertEquals(listOf(chosen.hash,"1"),store.receipt(account,"old",draft.work.id))
        assertNull(store.receipt(account,"new",draft.work.id)); store.configure("https://example.invalid","another-token")
        assertNull(store.receipt(store.account()!!,"old",draft.work.id)); assertThrows(IllegalArgumentException::class.java) { store.persistPending(account,draft) }
    }

    @Test fun closingWhileImageIsInFlightRejectsEvenUncooperativeCompletion()=isolated { store,_ -> runBlocking {
        store.configure("https://example.invalid","fixture-token"); val bytes=png(Color.BLUE); val hash=familyHash(bytes)
        val work=FamilyWork("opaque","雨","memory","1998",1998,1998,hash); val item=shareBody("link",work,"").apply { remove("png"); remove("link") }
        val state=familyJson("status" to "paired","link" to "link","peer" to "乙","code" to "","sent" to JSONArray(),"received" to JSONArray().put(item))
        val waiting=CompletableDeferred<Continuation<JSONObject>>()
        val api=FamilyGateway { action,body -> when(action) {
            "state" -> { assertEquals(0,body.length()); state }
            "image" -> { assertEquals("opaque",body.getString("id")); assertEquals("link",body.getString("link")); suspendCoroutine { waiting.complete(it) } }
            else -> error("意外操作")
        } }
        val session=FamilySession(store,{ api }); try {
            withContext(Dispatchers.Main) { session.refresh() }
            withTimeout(5000) { withContext(Dispatchers.Main) { while(session.snapshot==null) delay(10)
                session.picture(session.snapshot!!,work,FamilyPictureKey(work.id,false,false)) } }
            val late=withTimeout(5000) { waiting.await() }; withContext(Dispatchers.Main) { session.close() }
            late.resume(familyJson("sha256" to hash,"png" to java.util.Base64.getEncoder().encodeToString(bytes)))
            withContext(Dispatchers.Main) { assertNull(session.snapshot); assertTrue(session.images.isEmpty()); assertNull(session.account) }
        } finally { withContext(Dispatchers.Main) { session.close() } }
    } }
}
