package org.lifetimer.app

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class HomeMemoryTest {
    private val owner=token("event","parent")
    private fun source(id:String)=MemoryRef(token("entry",id),token("private sentence",id),setOf(owner,token("entry",id)))
    private val first=source("a"); private val second=source("b"); private val third=source("c")
    private val pool=listOf(first,second,third)

    @Test fun rotationOnlyRecordsWhenShown() {
        var prefs=HomePrefs()
        pool.forEach { prefs=prefs.permit(it,true) }
        assertNull(prefs.pick(pool,100))
        prefs=prefs.copy(enabled=true)
        assertNull(prefs.pick(emptyList(),100))
        val shown=mutableListOf<MemoryRef>()
        for(day in 100L..103L) {
            val choice=prefs.pick(pool,day)!!
            assertEquals(choice,prefs.pick(pool.reversed(),day))
            prefs=prefs.seen(choice,day); shown+=choice
            assertEquals(choice,prefs.pick(pool,day))
        }
        assertEquals(3,shown.take(3).distinct().size); assertEquals(shown.first(),shown.last())
    }

    @Test fun singleWaitsSevenDaysAndWithdrawalsAreImmediate() {
        val prefs=HomePrefs(enabled=true).permit(first,true).seen(first,100)
        assertEquals(first,prefs.pick(pool,100)); assertNull(prefs.pick(pool,99)); assertNull(prefs.pick(pool,106))
        assertEquals(first,prefs.pick(pool,107)); assertNull(prefs.permit(first,false).pick(pool,100))
        assertNull(prefs.pick(listOf(first.copy(hash=token("edited"))),100))
        assertNull(prefs.invalidate(owner).pick(pool,107)); assertNull(prefs.invalidate(first.key).pick(pool,107))
    }

    @Test fun fileRoundTripContainsOnlyMetadataAndForgetsWithdrawnConsent() {
        val dir=Files.createTempDirectory("scene-test").toFile()
        try {
            val file=File(dir,"home"); val store=HomeFile(file)
            assertEquals(HomePrefs(),store.state.value)
            val saved=HomePrefs(true,Scene.DAWN,true).permit(first,true).seen(first,333)
            store.update { saved }; assertEquals(saved,HomeFile(file).state.value)
            assertFalse(file.readText().contains("private sentence")); assertFalse(file.readText().contains("parent"))
            assertEquals(setOf("enabled","still","scene","grant.${first.key}"),file.readLines().map { it.substringBefore('=') }.toSet())
            store.update { it.invalidate(owner) }; assertFalse(HomeFile(file).state.value.allowed(first))
            file.writeText("damaged"); assertEquals(HomePrefs(),HomeFile(file).state.value)
        } finally { dir.deleteRecursively() }
    }
}
