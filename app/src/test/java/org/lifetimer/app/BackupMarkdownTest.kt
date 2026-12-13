package org.lifetimer.app

import org.junit.Assert.*
import org.junit.Test

class BackupMarkdownTest {
    @Test fun archivedFamilyKeepsInactiveReferences() {
        val parent=event("a","day","2025-01-01","lt_state: deleted")
        val child=event("b","offset","-100","lt_parent: a\nlt_anchor: a\nlt_state: deleted")
        fun read(c:String)=BackupMarkdown.scan(mapOf("p" to person,"a" to parent,"b" to c))
        assertTrue(read(child).errors.toString(),read(child).errors.isEmpty())
        assertTrue(read(child.replace("deleted","active")).errors.isNotEmpty())
    }
    @Test fun doNotGuessTimeForFormula() {
        fun scan(text:String)=BackupMarkdown.scan(mapOf("p" to person,"s" to note("s","statistic","lt_person: p",text)))
        val valid=scan("1 / max(0, 已过天数 - 101)")
        assertTrue(valid.errors.toString(),valid.errors.isEmpty())
        assertEquals("1",valid.data.stats.single().evaluate(102,0))
        assertTrue(scan("1 / 0 + 未定义").errors.isNotEmpty())
    }
    private fun note(id:String,type:String,fields:String,body:String="") =
        "---\nlt_schema: 1\nlt_type: $type\nlt_id: $id\nlt_title: \"测试\\\"人\"\n$fields\n---\n\n$body\n"
    private val person=note("p","person","lt_birth: 2000-02-29\ncustom: |\n  未知")
    private fun event(id:String, precision:String,date:String, more:String="") = note(id,"event",
        "lt_precision: $precision\nlt_date: $date\nlt_people:\n  - \"p\"\nlt_zone: UTC\n$more"," [[合成]]\n")

    @Test fun allPrecisionsRenamesAndRawText() {
        val files=linkedMapOf("renamed" to person,"ordinary" to "---\ntags: [test]\n---\n[[p]]")
        listOf("day" to "2020-01-01","year" to "2030","month" to "2030-05","instant" to "2020-01-01T13:00",
            "age" to "5","range" to "2020-01-01","offset" to "-17").forEach { (kind,value) ->
            files[kind]=event(kind,kind,value,when(kind){"offset"->"lt_anchor: day";"range"->"lt_extra: 2020-01-05";else->""})
        }
        val scan=BackupMarkdown.scan(files)
        assertEquals(emptyList<String>(),scan.errors); assertEquals(listOf("ordinary"),scan.ignored)
        assertEquals(person,scan.notes.first().raw); assertEquals("测试\"人",scan.data.people.single().name)
        assertEquals(7,scan.data.events.size); assertEquals("p",scan.data.events.last().owner)
        assertEquals(" [[合成]]\n",scan.data.events.last().note)
        assertEquals(scan.notes,BackupMarkdown.scan(files).notes)
    }

    @Test fun damagedNotesHaveLocations() {
        val files=mapOf("a" to person,"b" to person,"future" to person.replace("schema: 1","schema: 2"),
            "alien" to person.replace("type: person","type: object"),"id" to person.replace("lt_id: p\n",""),
            "badDate" to event("d","day","2020-02-30"),"badRef" to event("r","offset","+3","lt_anchor: missing"),
            "loop" to event("loop","day","2020-01-01","lt_parent: loop"))
        val errors=BackupMarkdown.scan(files).errors
        files.keys.forEach { path -> assertTrue("$path: $errors",errors.any { it.startsWith("$path:") }) }
    }

    @Test fun malformedLegacyPhotoDoesNotSilentlyBecomeBodyText() {
        val entry=note("j","entry","lt_event: event\nlt_date: 2020-01-01","正文\n\n![](../附件/bad/name.png)")
        assertTrue(BackupMarkdown.scan(mapOf("journal.md" to entry)).errors.any { it.startsWith("journal.md:") && "照片" in it })
    }

    @Test fun formulaWithVariableDenominatorAndCrlfFraming() {
        val stat=note("s","statistic","lt_person: p\nlt_variables: \"\"","1/(已过天数-100)").replace("\n","\r\n")
        val scan=BackupMarkdown.scan(mapOf("p" to person,"s" to stat))
        assertEquals(emptyList<String>(),scan.errors); assertEquals("1/(已过天数-100)",scan.data.stats.single().formula)
    }

    @Test fun rejectsContradictoryOwnerAndUnknownRepeatedHourChoice() {
        val owner=event("e","day","2020-01-01").replace("lt_people:\n  - \"p\"","lt_people: []\nlt_owner: p")
        val instant=event("i","instant","2020-11-01T01:30","lt_extra: maybe").replace("lt_zone: UTC","lt_zone: America/New_York")
        val scan=BackupMarkdown.scan(mapOf("p" to person,"owner" to owner,"instant" to instant))
        for(path in listOf("owner","instant")) assertTrue(scan.errors.toString(),scan.errors.any { it.startsWith("$path:") })
    }
}
