package org.lifetimer.app

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class DisplayConsentTest {
    @Test fun displayControlPreservesLegacyStateAndUsesExplicitBoolean() {
        val state=familyJson("link" to "pair","status" to "paired","peer" to "B","code" to "",
            "sent" to JSONArray(),"received" to JSONArray())
        assertNull(parseFamilyState(state).displayed)
        state.put("displayed",JSONArray())
        assertEquals(emptySet<String>(),parseFamilyState(state).displayed)
        state.put("displayed",JSONArray().put("only"))
        assertEquals(setOf("only"),parseFamilyState(state).displayed)
        val actions=mutableListOf<Boolean>()
        val api=FamilyGateway { action, body ->
            assertEquals("display",action)
            assertEquals(3,body.length())
            assertEquals("pair",body.get("link"))
            assertEquals("only",body.get("id"))
            actions.add(body.get("enabled") as Boolean)
            familyJson("ok" to true)
        }
        runBlocking { api.display("pair","only",true); api.display("pair","only",false) }
        assertEquals(listOf(true,false),actions)
    }
}
