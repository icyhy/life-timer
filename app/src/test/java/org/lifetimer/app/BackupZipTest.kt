package org.lifetimer.app

import java.io.*
import java.util.zip.*
import org.junit.Assert.*
import org.junit.Test

class BackupZipTest {
    private fun zip(files:Map<String,ByteArray>,comment:String?=null)=ByteArrayOutputStream().also { output ->
        ZipOutputStream(output).use { zip -> zip.setComment(comment); for((path,bytes) in files) {
            zip.putNextEntry(ZipEntry(path)); zip.write(bytes); zip.closeEntry()
        } }
    }.toByteArray()
    private fun unzip(bytes:ByteArray)=buildMap {
        ZipInputStream(bytes.inputStream()).use { zip -> while(true) { val entry=zip.nextEntry?:break; put(entry.name,zip.readBytes()) } }
    }
    @Test fun rejectsCrcDamageAndUnsafeNamesEvenWithoutManifest() {
        val bytes="synthetic text".toByteArray()
        val stored=ByteArrayOutputStream().also { stream -> ZipOutputStream(stream).use { out ->
            out.putNextEntry(ZipEntry("plain.md").apply { method=ZipEntry.STORED; size=bytes.size.toLong(); crc=CRC32().apply { update(bytes) }.value })
            out.write(bytes); out.closeEntry()
        } }.toByteArray()
        val modified=stored.copyOf().apply { this[30+"plain.md".length]=33 }
        val dir=kotlin.io.path.createTempDirectory().toFile()
        try {
            val unsafe=listOf("/root.md","a\\b.md","C:/b.md","./d.md","a//b.md").map { zip(mapOf(it to bytes)) }
            for(bad in unsafe+listOf(modified,stored.copyOf(stored.size-22),zip(mapOf("a.md" to bytes,"A.md" to bytes)))) {
                assertTrue(runCatching { BackupZip.read(bad.inputStream(),dir).close() }.isFailure)
            }
            assertTrue(dir.listFiles()!!.isEmpty())
        } finally { dir.deleteRecursively() }
    }
    @Test fun fullRoundTripAndLegacy() {
        val dir=kotlin.io.path.createTempDirectory().toFile()
        try {
            val file=File(dir,"feed"); file.writeBytes(byteArrayOf(-1,-40,-1,5))
            val data=Snapshot(listOf(Profile(id="p",name="造例")),listOf(Category("教育","教育",3)),
                listOf(Moment(id="m",owner="p",category="教育",value="2030-01-05",title="合成例",note="\r\n[[例]]\n")),
                listOf(Entry("e","m","2030-01-01","\n观察\n","feed")),listOf(Statistic(id="s",personId="p",eventId="m")))
            val output=ByteArrayOutputStream(); Archive.write(data,dir,output)
            val files=unzip(output.toByteArray()); assertTrue(BackupZip.manifest in files)
            val legacy=files.filterKeys { it!=BackupZip.manifest }.mapValues { (key,value)->
                if("/记录/" in key) value.decodeToString().replace(Regex("(?m)^lt_picture: .*\n"),"").toByteArray() else value
            }
            for((bytes,verified) in listOf(output.toByteArray() to true,zip(legacy) to false)) {
                BackupZip.read(bytes.inputStream(),dir).use { backup ->
                    assertEquals(emptyList<String>(),backup.scan.errors); assertEquals(data,backup.scan.data)
                    assertArrayEquals(file.readBytes(),backup.photos.getValue("feed").file.readBytes()); assertEquals(verified,backup.verified)
                }
            }
            val damaged=files.toMutableMap(); val path=files.keys.first { it.endsWith(".md") }; damaged[path]=damaged.getValue(path)+33.toByte()
            for(bytes in listOf(zip(damaged),output.toByteArray().dropLast(1).toByteArray(),zip(emptyMap(),BackupZip.marker),
                zip(mapOf("人生计时器/../x.md" to byteArrayOf())),zip(mapOf("note.md" to ByteArray(1024*1024+1))))) {
                assertTrue(runCatching { BackupZip.read(bytes.inputStream(),dir).close() }.isFailure)
            }
            assertEquals(listOf("feed"),dir.list()!!.toList())
        } finally { dir.deleteRecursively() }
    }

    @Test fun independentLegacyFixtureSurvivesRenameAndKeepsFinalNewline() {
        fun note(type:String,id:String,title:String,props:String,body:String="")=
            "---\nlt_schema: 1\nlt_type: $type\nlt_id: \"$id\"\nlt_title: \"$title\"\n$props\n---\n\n$body\n".toByteArray()
        val bytes=zip(mapOf("a.md" to note("person","p","合成甲","lt_zone: UTC"),
            "b.md" to note("category","教育","教育","lt_rank: 3"),
            "独立命名.md" to note("event","m","日期","lt_date: 2031-01-02\nlt_precision: day\nlt_people: [\"p\"]\nlt_category: 教育"),
            "改名.md" to note("entry","j","2031-01-01","lt_event: m\nlt_date: 2031-01-01","[[合成]]\n\n\n![](../附件/ff.png)"),
            "c.md" to note("statistic","s","试算","lt_person: p\nlt_variables: \"个数=2\\n倍数=3\"","个数 × 倍数"),
            "人生计时器/附件/ff.png" to byteArrayOf(1,2,3),"nothing.md" to "普通笔记".toByteArray()))
        val dir=kotlin.io.path.createTempDirectory().toFile()
        try { BackupZip.read(bytes.inputStream(),dir).use { backup ->
            assertTrue(backup.scan.errors.toString(),backup.scan.errors.isEmpty()); assertEquals(5,backup.scan.notes.size)
            assertEquals("教育",backup.scan.data.events.single().category); assertEquals("p",backup.scan.data.events.single().owner)
            assertEquals("[[合成]]\n",backup.scan.data.entries.single().body); assertEquals("ff",backup.scan.data.entries.single().picture)
            assertEquals("6",backup.scan.data.stats.single().evaluate(0,null)); assertEquals(listOf("nothing.md"),backup.scan.ignored)
        } } finally { dir.deleteRecursively() }
    }
}
