package org.lifetimer.app

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.Base64
import java.util.zip.ZipInputStream
import org.junit.Assert.*
import org.junit.Test

class RiverBehaviorTest {
    @Test fun fuzzyPastAndUnknownAreNotInventedDates() {
        assertTrue(validEra("1998–2001")); assertFalse(validEra("2001–1998")); assertTrue(validEra("1998-07"))
        assertTrue(validEra("1998 年夏")); assertTrue(validEra("小学时")); assertFalse(validEra("1998-02-30"))
        val memory=Entry("legacy","event","1998-07-01","过河")
        val dream=Dream("past","另一班船","1998-07-01"); val undated=RiverScene(title="时间未定",kind="梦想")
        val data=Snapshot(events=listOf(Moment("event","旧渡口")),entries=listOf(memory),dreams=listOf(dream),scenes=listOf(undated))
        val river=data.river(); assertEquals(undated,river.last()); assertEquals(setOf("legacy","past"),river.take(2).map { it.sourceId }.toSet())
        val overlay=river.first { it.origin=="entry" }.copy(story="私人修改")
        assertEquals(3,data.copy(scenes=listOf(overlay,undated)).river().size); assertEquals("过河",data.entries.single().body)
        assertFalse(data.copy(entries=listOf(memory.copy(deleted=true)),scenes=listOf(overlay)).river().any { it.id==overlay.id })
    }

    @Test fun endpointAndPromptLimitsAreEnforcedBeforeNetwork() {
        for(url in listOf("http://10.0.2.2:8765","https://user:secret@example.invalid","https://example.invalid/?key=x","https://example.invalid/#fragment","https://example.invalid/a/../b"))
            assertThrows(Exception::class.java) { gatewayBase(url,false) }
        assertEquals("http://10.0.2.2:8765",gatewayBase("http://10.0.2.2:8765/",true)); assertThrows(Exception::class.java) { gatewayBase("http://localhost:8765",true) }
        assertEquals("半个橘子\n画面调整：船尾",drawingPrompt("半个橘子","船尾","")); assertEquals("半个橘子\n场景年代：1998",drawingPrompt("半个橘子","","1998"))
        val request=DrawingRequest(uid(),"🍊".repeat(3000),"healing","landscape","first","v1")
        assertThrows(IllegalArgumentException::class.java) { request.copy(prompt=request.prompt+"!") }; assertThrows(IllegalArgumentException::class.java) { request.copy(style="other") }
    }

    @Test fun onlyReferencedFilesAndVerifiedCoversTravel() {
        val root=Files.createTempDirectory("synthetic-river").toFile()
        try {
            val pixel=Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGMQjqsDAAF3APD80QbqAAAAAElFTkSuQmCC")
            val original=File(root,"aa").apply { writeBytes(pixel) }; val hash=BackupZip.hash(original); File(root,hash).writeBytes(pixel)
            File(root,"credentials").writeText("synthetic-not-exportable")
            val first=RiverArt(uid(),hash,pixel.size,"合成描述","agent","provider","minimal","portrait","wide","policy")
            val second=first.copy(version=uid(),prompt="船尾"); val scene=RiverScene(title="旧渡口",album="aa",versions=listOf(first,second).joinToString("\n") { it.encoded() },cover=second.version)
            val data=Snapshot(scenes=listOf(scene)); fun bytes():ByteArray=ByteArrayOutputStream().apply { Archive.write(data,root,this) }.toByteArray()
            val zip=bytes(); val paths=ZipInputStream(zip.inputStream()).use { stream -> generateSequence { stream.nextEntry?.name }.toList() }
            assertEquals(4,paths.size); assertFalse(paths.any { it.contains("credential") }); val directory=mutableListOf<String>()
            Archive.documents(data,{error("private photo requested")}) { path,_ -> directory+=path }; assertTrue(directory.isEmpty())
            BackupZip.read(zip.inputStream(),root).use { backup -> assertTrue(backup.verified); assertEquals(data,backup.scan.data); assertEquals(setOf(hash,"aa"),backup.photos.keys) }
            assertThrows(IllegalArgumentException::class.java) { scene.copy(cover=uid()).validate() }
            File(root,hash).writeBytes(pixel.copyOf(pixel.size-1)); assertThrows(IllegalArgumentException::class.java) { bytes() }
            original.writeBytes(pixel+byteArrayOf(0)); assertThrows(IllegalArgumentException::class.java) { checkDrawing(original,pixel.size+1,BackupZip.hash(original)) }
        } finally { root.deleteRecursively() }
    }
}
