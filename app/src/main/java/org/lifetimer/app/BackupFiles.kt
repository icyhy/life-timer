package org.lifetimer.app

import java.io.File
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files

internal class BackupFiles(private val directory:File) {
    private val created=mutableListOf<Pair<File,String>>()

    fun install(id:String,photo:BackupPhoto) {
        require(id.matches(Regex("[a-f0-9-]{1,128}")) && !Files.isSymbolicLink(directory.toPath())) { "不安全的照片路径" }
        require(BackupZip.hash(photo.file)==photo.hash) { "预览后的暂存照片发生变化: $id" }
        Files.createDirectories(directory.toPath()); val target=File(directory,id)
        if(Files.exists(target.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            require(!Files.isSymbolicLink(target.toPath()) && target.isFile && BackupZip.hash(target)==photo.hash) { "本地照片冲突: $id" }
            return
        }
        // Android can deny hard links even between two app-private files.
        val temp=File.createTempFile(".restore-", ".part", directory)
        try {
            photo.file.inputStream().use { source ->
                temp.outputStream().use { out ->
                    BackupZip.transfer(source,out,BackupZip.photoLimit)
                    out.fd.sync()
                }
            }
            require(BackupZip.hash(temp)==photo.hash) { "照片写入校验失败: $id" }
            val marker=File(directory,".pending-$id")
            require(marker.createNewFile()) { "照片有未处理的恢复记录，请重新打开应用" }
            try {
                marker.outputStream().use { it.write(photo.hash.toByteArray()); it.fd.sync() }
                Files.move(temp.toPath(),target.toPath())
                created+=target to photo.hash
            } catch(ex:FileAlreadyExistsException) {
                marker.delete()
                require(!Files.isSymbolicLink(target.toPath()) && target.isFile && BackupZip.hash(target)==photo.hash) { "本地照片冲突: $id" }
            } catch(ex:Exception) {
                marker.delete(); throw ex
            }
        } finally { temp.delete() }
    }

    fun rollback() {
        for((target,hash) in created.asReversed()) {
            if(!Files.isSymbolicLink(target.toPath()) && target.isFile && BackupZip.hash(target)==hash) Files.delete(target.toPath())
            File(directory,".pending-${target.name}").delete()
        }
    }

    fun committed() { created.forEach { (target,_) -> File(directory,".pending-${target.name}").delete() } }

    // Called under the restore mutex, with a fresh set of committed references.
    fun reconcile(referenced:Set<String>) {
        if(!directory.isDirectory || Files.isSymbolicLink(directory.toPath())) return
        for(marker in directory.listFiles().orEmpty()) {
            if(!marker.isFile || Files.isSymbolicLink(marker.toPath())) continue
            if(marker.name.startsWith(".restore-") && marker.name.endsWith(".part")) { marker.delete(); continue }
            if(!marker.name.matches(Regex("[.]pending-[a-f0-9-]{1,128}"))) continue
            val id=marker.name.removePrefix(".pending-")
            val target=File(directory,id)
            if(id !in referenced && marker.length()==64L && !Files.isSymbolicLink(target.toPath()) && target.isFile &&
                BackupZip.hash(target)==marker.readText() && !target.delete()) continue
            marker.delete()
        }
    }
}
