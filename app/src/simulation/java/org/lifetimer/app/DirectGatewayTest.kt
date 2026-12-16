package org.lifetimer.app

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],manifest=Config.NONE)
class DirectGatewayTest {
    private val item=DirectItem("one","帆","1".repeat(64))

    @Test fun onlyBoundStateAcceptsItems() {
        val row=familyJson("id" to item.id,"title" to item.title,"sha256" to item.sha256)
        val reply=familyJson("status" to "bound","items" to JSONArray().put(row))
        assertEquals(listOf(item),parseDirectState(reply).items)
        val api=FamilyGateway { action,body -> assertEquals("frame_direct_state",action); assertEquals(0,body.length()); reply }
        assertEquals(listOf(item),runBlocking { api.directState() }.items)
        for(status in listOf("occupied","unbound","paired")) {
            assertThrows(IllegalArgumentException::class.java) { parseDirectState(reply.put("status",status)) }
        }
        for(status in listOf("occupied","unbound")) assertEquals(status,parseDirectState(
            familyJson("status" to status,"items" to JSONArray())).status)
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun preparingAgainUsesTheSelectedVersionAndDropsSourceMetadata() {
        val context=RuntimeEnvironment.getApplication(); val store=FamilyStore(context)
        val bytes=Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAAHHRFWHRBdXRob3IAcHJpdmF0ZSBzb3VyY2UgbWFya2VyA1nZNQAAAAxJREFUeJxj+M/AAAADAQEAyf6S7wAAAABJRU5ErkJggg==")
        val hash=familyHash(bytes)
        val photos=File(context.filesDir,"photos"); photos.mkdirs(); File(photos,hash).writeBytes(bytes)
        val art=RiverArt(uid(),hash,bytes.size,"local prompt","agent","provider","healing","landscape","wide","policy")
        val scene=RiverScene(versions=art.encoded(),title="private scene",story="private text")
        val account=FamilyAccount("local id","https://invalid.example","unused")
        val draft=store.prepareDirect(account,scene,art,"帆")
        val reselected=store.prepareDirect(account,scene,art,"帆")
        assertEquals(draft.png,reselected.png)
        assertNotEquals("A new preview after removal needs a new grant",draft.item.id,reselected.item.id)
        val stripped=Base64.getDecoder().decode(draft.png)
        assertEquals(familyHash(stripped),draft.item.sha256); assertNotEquals(hash,draft.item.sha256)
        assertFalse(stripped.decodeToString().contains("private source marker"))
        assertEquals(1,familyReceived(draft.body(),draft.item.sha256,false).width)
        for(ineligible in listOf(scene.copy(hidden=true),scene.copy(ownerId="other"),scene.copy(versions=""))) {
            assertThrows(IllegalArgumentException::class.java) { store.prepareDirect(account,ineligible,art,"帆") }
        }
    }

    @Test fun fixedRetryAndMinimalMutations() {
        val draft=DirectDraft(item,"AQ==")
        val calls=mutableListOf<Pair<String,String>>()
        val api=FamilyGateway { action,body -> calls.add(action to body.toString()); familyJson("ok" to true) }
        runBlocking { api.bindFrame("012345ABCDEF"); api.addDirect(draft); api.addDirect(draft); api.removeDirect(item.id); api.unbindFrame() }
        assertEquals(listOf("frame_bind","frame_direct_add","frame_direct_add","frame_direct_remove","frame_unbind"),calls.map { it.first })
        assertEquals(calls[1],calls[2]); assertEquals(setOf("id","title","sha256","png"),draft.body().keys().asSequence().toSet())
        assertEquals("{\"code\":\"012345ABCDEF\"}",calls.first().second); assertEquals("{\"id\":\"one\"}",calls[3].second); assertEquals("{}",calls.last().second)
        assertThrows(IllegalArgumentException::class.java) { runBlocking { api.bindFrame("012345abcdef") } }
        assertThrows(IllegalArgumentException::class.java) { runBlocking { FamilyGateway { _,_ -> familyJson("ok" to false) }.unbindFrame() } }
    }
}
