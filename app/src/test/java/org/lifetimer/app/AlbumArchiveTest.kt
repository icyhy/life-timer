package org.lifetimer.app

import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class AlbumArchiveTest {
    @Test fun albumBudgetCountsOriginalBytesAcrossFiles() {
        val root=kotlin.io.path.createTempDirectory().toFile()
        try {
            val images=listOf("aa","bb","cc").map { AlbumImage(it) }
            val sizes=listOf(BackupZip.photoLimit,BackupZip.photoLimit,BackupZip.albumLimit-2*BackupZip.photoLimit)
            for((image,size) in images.zip(sizes)) java.io.RandomAccessFile(File(root,image.id),"rw").use { it.setLength(size) }
            fun remaining()=remainingAlbumBytes(images) { File(root,it) }
            assertEquals(0L,remaining())
            File(root,"cc").appendBytes(byteArrayOf(0))
            assertThrows(IllegalArgumentException::class.java) { remaining() }
        } finally { root.deleteRecursively() }
    }
    @Test fun independentVersionOneManifestAndSinglePicture() {
        val directory=kotlin.io.path.createTempDirectory().toFile()
        try {
            val members=sortedMapOf("event.md" to "---\nlt_schema: 1\nlt_type: event\nlt_id: event\nlt_title: 旅行\nlt_precision: day\nlt_date: 2020-01-02\n---\n\n注\n".toByteArray(),
                "journal.md" to "---\nlt_schema: 1\nlt_type: entry\nlt_id: journal\nlt_title: 2020-01-02\nlt_event: event\nlt_date: 2020-01-02\nlt_picture: ab.png\n---\n\n旧手记\n\n![](../附件/ab.png)\n".toByteArray(),
                "人生计时器/附件/ab.png" to byteArrayOf(1,2,3))
            val manifest=members.entries.joinToString("") { (path,bytes) ->
                val digest=java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                "$digest  $path\n"
            }
            members["人生计时器/SHA256SUMS"]=manifest.toByteArray()
            val out=ByteArrayOutputStream(); java.util.zip.ZipOutputStream(out).use { zip ->
                zip.setComment("LifeTimer-backup-sha256-v1")
                for((path,bytes) in members) { zip.putNextEntry(java.util.zip.ZipEntry(path)); zip.write(bytes); zip.closeEntry() }
            }
            BackupZip.read(out.toByteArray().inputStream(),directory).use { backup ->
                assertTrue(backup.verified); assertEquals(emptyList<String>(),backup.scan.errors)
                assertEquals(Entry("journal","event","2020-01-02","旧手记","ab"),backup.scan.data.entries.single())
                assertEquals(listOf(AlbumImage("ab")),backup.scan.data.entries.single().images())
                assertArrayEquals(byteArrayOf(1,2,3),backup.photos.getValue("ab").file.readBytes())
            }
        } finally { directory.deleteRecursively() }
    }

    @Test fun orderedMarkdownLinksDoNotConsumeUserTextAndRetainDeletedOriginals() {
        val directory=kotlin.io.path.createTempDirectory().toFile()
        try {
            val photos=listOf(AlbumImage("bb","海边 [二]\n同行"),AlbumImage("aa",""))
            val journal=Entry("journal","event","2020-02-29","正文\n\n![](../附件/aa.png)\n",album=photos.encoded(),deleted=true)
            val event=Moment(id="event",title="合成",state="deleted",cover="bb")
            val source=Snapshot(events=listOf(event),entries=listOf(journal))
            photos.forEach { File(directory,it.id).writeText("原件 ${it.id}") }
            val bytes=ByteArrayOutputStream(); Archive.write(source,directory,bytes)
            BackupZip.read(bytes.toByteArray().inputStream(),directory).use { backup ->
                assertEquals(emptyList<String>(),backup.scan.errors); assertEquals(source,backup.scan.data)
                val markdown=backup.scan.notes.single { it.id==journal.id }.body
                assertTrue(markdown.indexOf("../附件/bb.bin") in 0 until markdown.indexOf("../附件/aa.bin"))
                assertEquals(photos,backup.scan.data.entries.single().images())
                for(photo in photos) assertEquals("原件 ${photo.id}",backup.photos.getValue(photo.id).file.readText())
            }
            File(directory,"bb").delete()
            assertTrue(runCatching { Archive.write(source,directory,ByteArrayOutputStream()) }.isFailure)
        } finally { directory.deleteRecursively() }
    }
}
