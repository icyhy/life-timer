package org.lifetimer.app

import org.junit.Assert.*
import org.junit.Test

class EditingTest {
    private val exam=Moment(title="小林高考",template="school:12",kind="年份",value="2027",estimated=true)

    @Test fun metadataDoesNotCorrectTime() {
        for (edit in listOf(exam.copy(note="带准考证"),exam.copy(title="我们的约定"),
            exam.copy(category="亲情"),exam.copy(unit="周"))) {
            assertFalse("${edit.title} / ${edit.note}: corrected",edit.editedFrom(exam).corrected)
        }
        assertTrue(exam.copy(value="2028").editedFrom(exam).corrected)
        assertTrue(exam.copy(estimated=false).editedFrom(exam).corrected)
    }

    @Test fun profilePreviewAndRefreshAgreeIncludingResolvedAges() {
        val child=Profile(name="小林",relation="孩子",birth="2009-05-15")
        val empty=Snapshot()
        val seeds=empty.profileChanges(child).map { it.after }
        val rows=seeds.map { when(it.template) {
            "school:12" -> it.copy(title="一起加油",category="",note="带文具",unit="周")
            "hundred" -> it.copy(state="deleted")
            "school:9" -> it.copy(state="cancelled")
            "school:6" -> it.copy(corrected=true,value="2025")
            else -> it
        } }
        val before=Snapshot(people=listOf(child),events=rows)
        val changes=before.profileChanges(child.copy(name="小桐",birth="2010-05-15",schoolYear=2018))
        val updated=changes.single { it.after.template=="school:12" }.after
        assertEquals(rows.single { it.id==updated.id }.copy(value="2030"),updated)
        assertFalse(changes.any { it.after.template in listOf("hundred","school:9","school:6") })
        assertEquals("小桐出生",changes.single { it.after.template=="birth" }.after.title)
        assertTrue(before.profileChanges(child.copy(birth="2009-05-16")).any { it.after.template=="age:18" })
        assertTrue(before.profileChanges(child).isEmpty())
    }

    @Test fun activeDependenciesCannotPointToTrashOrFormCycles() {
        val parent=Moment(id="p",title="根")
        val child=parent.copy(id="c",parent="p")
        for (invalid in listOf(parent.copy(parent="c"),parent.copy(kind="相对",anchor="c",value="1"),
            parent.copy(parent="missing"))) {
            assertThrows(IllegalArgumentException::class.java) { Snapshot(events=listOf(invalid,child)).validate(invalid) }
        }
        for (invalid in listOf(child,child.copy(parent="",kind="相对",anchor="p",value="1"))) {
            assertThrows(IllegalArgumentException::class.java) {
                Snapshot(events=listOf(invalid,parent.copy(state="cancelled"))).validate(invalid)
            }
        }
    }
}
