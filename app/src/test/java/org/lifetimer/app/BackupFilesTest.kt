package org.lifetimer.app

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class BackupFilesTest {
    @Test fun interruptedPhotoWritesHaveRecoveryRecords() {
        val root=kotlin.io.path.createTempDirectory().toFile()
        try {
            val file=File(root,"fixture").apply { writeText("photo") }
            val dir=File(root,"photos")
            BackupFiles(dir).install("abc",BackupPhoto(file,BackupZip.hash(file)))
            assertTrue(File(dir,".pending-abc").exists())
            BackupFiles(dir).install("def",BackupPhoto(file,BackupZip.hash(file)))
            BackupFiles(dir).reconcile(setOf("def"))
            assertEquals(listOf("def"),dir.list()!!.toList())
            assertEquals("photo",File(dir,"def").readText())
        } finally { root.deleteRecursively() }
    }
    @Test fun installedPhotoIsIndependentOfTemporaryPreview() {
        val root=kotlin.io.path.createTempDirectory().toFile()
        try {
            val source=File(root,"staged").apply { writeText("first") }
            val destination=File(root,"photos")
            val files=BackupFiles(destination)
            files.install("12",BackupPhoto(source,BackupZip.hash(source)))
            source.writeText("changed")
            assertEquals("first",File(destination,"12").readText())
            files.rollback()
            assertTrue(destination.listFiles()!!.isEmpty())
        } finally { root.deleteRecursively() }
    }
    @Test fun rollbackRemovesOnlyFilesInstalledByThisRestore() {
        val root=kotlin.io.path.createTempDirectory().toFile(); val dest=File(root,"out").apply { mkdir() }
        try {
            val file=File(root,"fixture").apply { writeText("synthetic") }; val source=BackupPhoto(file,BackupZip.hash(file))
            val existing=File(dest,"aa").apply { writeText("synthetic") }; val collision=File(dest,"cc").apply { writeText("different") }
            val files=BackupFiles(dest); files.install("aa",source); files.install("bb",source)
            assertTrue(runCatching { files.install("cc",source) }.isFailure); files.rollback()
            assertEquals("synthetic",existing.readText()); assertEquals("different",collision.readText()); assertFalse(File(dest,"bb").exists())
        } finally { root.deleteRecursively() }
    }
}
