package org.lifetimer.app

import java.io.*
import org.junit.Assert.*
import org.junit.Test

class BackupPreviewTest {
    @Test fun separatesIndependentConflictsAndBlocksAmbiguousReferences() {
        val dir=kotlin.io.path.createTempDirectory().toFile()
        try {
            val person=Profile(id="p",name="合成人物"); val incoming=Snapshot(people=listOf(person),
                tags=listOf(Category("c","合成分类",0)),events=listOf(Moment(id="d",title="测试",owner="p")))
            val bytes=ByteArrayOutputStream(); Archive.write(incoming,dir,bytes)
            BackupZip.read(bytes.toByteArray().inputStream(),dir).use { backup ->
                fun plan(local:Snapshot)=BackupPreview.compare(local,backup,dir)
                val first=plan(Snapshot()); assertEquals(setOf("p","c","d"),first.newIds); assertTrue(first.errors.isEmpty())
                val same=plan(incoming); assertEquals(3,same.sameIds.size); assertTrue(same.newIds.isEmpty())
                val conflict=plan(Snapshot(tags=listOf(Category("c","本地",0))))
                assertEquals(setOf("c"),conflict.conflictIds); assertEquals(2,conflict.newIds.size); assertTrue(conflict.errors.isEmpty())
                assertTrue(plan(Snapshot(people=listOf(person.copy(name="已改")))).errors.any { "d" in it })
            }
        } finally { dir.deleteRecursively() }
    }
}
