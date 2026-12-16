package org.lifetimer.app

import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class DreamArchiveTest {
    private val event=Moment(id="event",title="Synthetic",value="2030-01-01",zone="UTC")
    private val dream=Dream(id="dream",date="2024-02-29",eventId=event.id,diary="[[fiction]]\r\n---\n",
        deleted=true,style="flat",light="dusk",still=true,album="bb,aa",source="made up",contentType="generated",generationNote="line\n\"two\"")
    private val data=Snapshot(events=listOf(event),dreams=listOf(dream))

    @Test fun zipPreservesEveryFieldAndOrderedOriginalsAndProtectsConflicts() {
        val dir=kotlin.io.path.createTempDirectory().toFile()
        try {
            for(id in dream.photoIds()) File(dir,id).writeText("synthetic-$id")
            val output=ByteArrayOutputStream(); Archive.write(data,dir,output)
            BackupZip.read(output.toByteArray().inputStream(),dir).use { backup ->
                assertTrue(backup.verified); assertEquals(data,backup.scan.data)
                assertEquals(emptyList<String>(),backup.scan.errors)
                for(id in dream.photoIds()) assertEquals("synthetic-$id",backup.photos.getValue(id).file.readText())
                fun plan(local:Snapshot)=BackupPreview.compare(local,backup,dir)
                assertEquals(setOf(event.id,dream.id),plan(data).sameIds)
                assertEquals(setOf(dream.id),plan(data.copy(dreams=listOf(dream.copy(generationNote="local")))).conflictIds)
                assertTrue(plan(Snapshot(events=listOf(event.copy(title="local")))).errors.isNotEmpty())
                assertTrue(plan(Snapshot(tags=listOf(Category(dream.id,"collision",0)))).errors.isNotEmpty())
                File(dir,"bb").writeText("different")
                assertEquals(setOf(dream.id),plan(data).conflictIds); assertTrue(plan(Snapshot()).errors.isNotEmpty())
            }
        } finally { dir.deleteRecursively() }
    }

    @Test fun rejectsMalformedDreamsWithoutGuessingOrExposingThemToSync() {
        val notes=mutableMapOf<String,String>()
        Archive.documents(data,{ "$it.png" },includeDreams=true) { path,text -> notes[path]=text }
        val path=notes.keys.single { it.startsWith("梦境/") }; val text=notes.getValue(path)
        fun errors(from:String,to:String):List<String> {
            require(from in text); return BackupMarkdown.scan(notes+(path to text.replaceFirst(from,to))).errors
        }
        for((from,to) in listOf("flat" to "unknown","dusk" to "evening","2024-02-29" to "2023-02-29",
            "generated" to "unknown","bb,aa" to "bb,bb","bb,aa" to "../bb,aa","bb.png,aa.png" to "aa.png,bb.png",
            "../附件/bb.png" to "../bad/bb.png", "lt_event: \"event\"" to "lt_event: \"missing\"")) {
            assertTrue("$from -> $to",errors(from,to).isNotEmpty())
        }
        assertTrue(runCatching { SyncMerge.scan(mapOf("事件/test.md" to text)) }.isFailure)
        val publicNotes=mutableListOf<String>()
        Archive.documents(data,{ error("dream photo requested by sync") }) { _,note -> publicNotes+=note }
        assertEquals(1,publicNotes.size); assertFalse(publicNotes.single().contains("fiction"))
        assertTrue(data.anniversaryPhotos(event.id).isEmpty()); assertTrue(data.memories(event.id,LocalDate.of(2031,1,1)).isEmpty())
    }

    @Test fun missingAndUnreferencedDreamAttachmentsBlockTheWholePreview() {
        val root=kotlin.io.path.createTempDirectory().toFile()
        try {
            val output=ByteArrayOutputStream()
            ZipOutputStream(output).use { zip ->
                fun member(path:String,bytes:ByteArray) {
                    zip.putNextEntry(ZipEntry("人生计时器/$path")); zip.write(bytes); zip.closeEntry()
                }
                Archive.documents(data,{ "$it.png" },includeDreams=true) { path,text -> member(path,text.toByteArray()) }
                member("附件/aa.png",byteArrayOf(1)); member("附件/cc.png",byteArrayOf(2))
            }
            BackupZip.read(output.toByteArray().inputStream(),root).use { backup ->
                val plan=BackupPreview.compare(Snapshot(),backup,root)
                assertTrue(plan.errors.any { "bb.png" in it }); assertTrue(plan.errors.any { "附件/cc" in it })
            }
        } finally { root.deleteRecursively() }
    }
}
