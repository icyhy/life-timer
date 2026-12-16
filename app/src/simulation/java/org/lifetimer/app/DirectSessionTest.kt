package org.lifetimer.app

import android.os.Looper
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.io.IOException

@Implements(FamilyStore::class, isInAndroidSdk=false)
internal class DirectSessionStoreShadow {
    @Implementation fun account()=FamilyAccount("fixture","https://example.invalid","unused")
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],manifest=Config.NONE,shadows=[DirectSessionStoreShadow::class])
class DirectSessionTest {
    private val item=DirectItem("one","帆","1".repeat(64))
    private val bound=DirectState("bound",listOf(item))
    private val warning="连接未完成，请联网后刷新状态。未自动重发。"
    private fun reply()=familyJson("status" to "bound","items" to JSONArray().put(
        familyJson("id" to item.id,"title" to item.title,"sha256" to item.sha256)))
    private fun session(api:FamilyGateway)=FamilySession(FamilyStore(RuntimeEnvironment.getApplication()),{ api },direct=true)

    private fun awaitState(condition:()->Boolean) {
        repeat(500) {
            shadowOf(Looper.getMainLooper()).idle()
            if(condition()) return
            Thread.sleep(10)
        }
        fail("Timed out waiting for FamilySession")
    }

    @Test fun successfulRefreshClearsConnectionWarning() {
        var reads=0
        val session=session(FamilyGateway { action,_ ->
            assertEquals("frame_direct_state",action)
            if(++reads==1) throw IOException()
            reply()
        })
        try {
            session.refresh(); awaitState { session.message.isNotEmpty() }
            assertEquals(warning,session.message); assertNull(session.directState)
            session.refresh(); awaitState { session.directState!=null }
            assertEquals(bound,session.directState); assertEquals("",session.message)
        } finally { session.close() }
    }

    @Test fun uncertainRemoveReconcilesWithoutConfirmationOrRetry() {
        val calls=mutableListOf<String>()
        val session=session(FamilyGateway { action,_ ->
            calls.add(action)
            if(action=="frame_direct_remove") throw IOException()
            assertEquals("frame_direct_state",action); reply()
        })
        try {
            session.refresh(); awaitState { session.directState==bound }
            session.actDirect(bound,"已移除") { it.removeDirect(item.id) }
            awaitState { session.directState==bound && calls.size>=3 }
            assertEquals(listOf("frame_direct_state","frame_direct_remove","frame_direct_state"),calls)
            assertTrue(session.message.contains("未收到回执")); assertNotEquals("已移除",session.message)
            session.refresh(); awaitState { session.directState==bound && calls.size==4 }
            assertEquals("",session.message)
            assertEquals(1,calls.count { it=="frame_direct_remove" })
        } finally { session.close() }
    }
}
