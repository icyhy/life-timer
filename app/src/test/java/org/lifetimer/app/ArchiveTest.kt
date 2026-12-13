package org.lifetimer.app

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream
import org.junit.Assert.*
import org.junit.Test

class ArchiveTest {
    @Test fun safeNamesAndLinks() {
        val profile=Profile(name="孩子")
        val event=Moment(title="../高考/问\"日期\"",owner=profile.id,value="2027-06-07",note="正文\n[[双链]]")
        val temp=kotlin.io.path.createTempDirectory().toFile()
        try {
            val image=File(temp,uid())
            image.writeBytes(byteArrayOf(0xff.toByte(),0xd8.toByte(),0xff.toByte(),5))
            val entry=Entry(momentId=event.id,date="2027-01-05",body="散步",picture=image.name)
            val data=Snapshot(people=listOf(profile),events=listOf(event),entries=listOf(entry,entry.copy(id=uid())))
            val bytes=ByteArrayOutputStream()
            Archive.write(data,temp,bytes)
            val names=mutableMapOf<String,ByteArray>()
            ZipInputStream(ByteArrayInputStream(bytes.toByteArray())).use { stream ->
                while(true) {
                    val path=stream.nextEntry?.name?:break
                    assertTrue(path.startsWith("人生计时器/"))
                    assertFalse(path.contains(".."))
                    names[path]=stream.readBytes()
                }
            }
            assertEquals(6,names.size)
            assertTrue(BackupZip.manifest in names)
            assertArrayEquals(image.readBytes(),names["人生计时器/附件/${image.name}.jpg"])
            val md=names.entries.single { it.key.startsWith("人生计时器/事件/") }.value.decodeToString()
            assertTrue(md.contains(profile.id))
            assertTrue(md.contains("lt_date: \"2027-06-07\""))
            assertTrue(md.contains("正文\n[[双链]]"))
            assertTrue(md.contains("\\\"日期\\\""))
        } finally { temp.deleteRecursively() }
    }
}
