package org.lifetimer.app

import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test

class ReleaseBackupTest {
    @Test fun receiptOnlyAfterDestinationClosesSuccessfully() {
        var receipt=17L
        val photos=java.io.File(".")
        fun export(fail:Boolean) {
            var closed=false
            val destination=object:ByteArrayOutputStream() {
                override fun close() { if(fail) throw java.io.IOException("full"); closed=true }
            }
            Archive.write(Snapshot(),photos,destination) { assertTrue(closed); receipt=29L }
        }
        assertThrows(java.io.IOException::class.java) { export(true) }; assertEquals(17L,receipt)
        export(false); assertEquals(29L,receipt)
    }
    private val person=Profile(id="sample",name="示例",birth="2001-02-03",zone="UTC")
    private val generated=Snapshot().profileChanges(person).map { it.after }

    @Test fun clearedBirthdayRoundTripsAndReactivatesOriginalNodes() {
        val cleared=person.copy(birth="")
        val previous=Snapshot(people=listOf(person),events=generated)
        val inactive=Snapshot(people=listOf(cleared),events=previous.profileChanges(cleared).map { it.after })
        val temp=kotlin.io.path.createTempDirectory().toFile()
        try {
            val bytes=ByteArrayOutputStream(); Archive.write(inactive,temp,bytes)
            BackupZip.read(bytes.toByteArray().inputStream(),temp).use { backup ->
                assertEquals(emptyList<String>(),BackupPreview.compare(Snapshot(),backup,temp).errors)
                assertEquals(inactive,backup.scan.data)
                assertEquals(generated,backup.scan.data.profileChanges(person).map { it.after })
            }
        } finally { temp.deleteRecursively() }
    }

    @Test fun importedTemplateKeepsIdAndLocalEdits() {
        val imported=generated.single { it.template=="age:18" }.copy(id="legacy",note="备注")
        val snapshot=Snapshot(people=listOf(person),events=listOf(imported))
        val change=snapshot.profileChanges(person.copy(birth="2002-03-04")).single { it.after.template==imported.template }
        assertEquals(imported,change.before); assertEquals(imported,change.after)
        for(row in listOf(imported.copy(corrected=true),imported.copy(state="deleted"))) {
            assertFalse(snapshot.copy(events=listOf(row)).profileChanges(person).any { it.after.template==row.template })
        }
    }

    @Test fun saveAndExportShareRestoreDepthBoundary() {
        val rows=(1..65).map { Moment(id="m$it",title="节点",parent=if(it==1) "" else "m${it-1}") }
        Snapshot(events=rows.take(64)).validateActive()
        val snapshot=Snapshot(events=rows)
        assertThrows(IllegalArgumentException::class.java) { snapshot.validateActive() }
        assertThrows(IllegalArgumentException::class.java) { Archive.write(snapshot,java.io.File("."),ByteArrayOutputStream()) }
        fun scan(count:Int)=BackupMarkdown.scan(rows.take(count).asReversed().associate { row -> row.id to
            "---\nlt_schema: 1\nlt_type: event\nlt_id: ${row.id}\nlt_title: 节点\nlt_precision: day\nlt_date: 2001-01-01\nlt_parent: \"${row.parent}\"\n---\n\n" })
        assertTrue(scan(64).errors.isEmpty()); assertTrue(scan(65).errors.any { "64" in it })
    }

    @Test fun archivedOffsetToDormantAgeValidatesWithoutInventingABirthday() {
        val age=generated.single { it.template=="age:18" }.copy(state="inactive")
        val offset=Moment(title="提前一天",id="offset",kind="相对",value="-1",anchor=age.id,state="deleted")
        val snapshot=Snapshot(people=listOf(person.copy(birth="")),events=listOf(age,offset))
        snapshot.validate(offset); snapshot.validate(age.copy(state="cancelled"))
        for(invalid in listOf(age.copy(value="bad"),offset.copy(value="100001"),offset.copy(state="active"))) {
            assertThrows(IllegalArgumentException::class.java) { snapshot.validate(invalid) }
        }
    }
}
