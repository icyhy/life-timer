package org.lifetimer.app

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal object RestoreRoom {
    internal val restoring=Mutex()
    suspend fun recover(db:LifeDb,photos:File) = withContext(Dispatchers.IO) {
        restoring.withLock {
            val refs=db.dao().backupEntries().flatMap { it.images() }.map { it.id }.toSet()+db.dao().backupDreams().flatMap { it.photoIds() }
            try { BackupFiles(photos).reconcile(refs+db.dao().backupScenes().flatMap(RiverArchive::media)) } catch (_:java.io.IOException) { /* Retry on next launch. */ }
        }
    }
    suspend fun syncSnapshot(dao:LifeDao)=Snapshot(dao.profiles(),dao.tags(),dao.all(),dao.backupEntries(),dao.backupStatistics())
    suspend fun snapshot(dao:LifeDao)=syncSnapshot(dao).copy(dreams=dao.backupDreams(),scenes=dao.backupScenes())

    suspend fun saveDream(context:Context,db:LifeDb,dream:Dream,additions:List<Uri>) = withContext(Dispatchers.IO) {
        dream.validate()
        val retained=dream.photoIds()
        require(additions.size<=32-retained.size) { "每个梦境最多 32 张照片" }
        val photos=File(context.filesDir,"photos")
        val staged=mutableMapOf<String,File>()
        try {
            require(!Files.isSymbolicLink(photos.toPath())) { "照片目录无效" }
            var remaining=remainingAlbumBytes(retained.map { AlbumImage(it) }) { id ->
                File(photos,id).also { require(!Files.isSymbolicLink(it.toPath())) { "照片路径无效" } }
            }
            for(uri in additions) {
                val file=File.createTempFile("dream-",".part",context.cacheDir)
                staged[uid()]=file
                copyPhoto(context,context.pickedDocument(uri),file,remaining)
                RestoreImages.check(file); remaining-=file.length()
            }
            withContext(NonCancellable) { restoring.withLock {
                val files=BackupFiles(photos)
                try {
                    db.withTransaction {
                        val dao=db.dao(); val data=snapshot(dao)
                        require(dream.eventId.isEmpty() || dream.eventId in data.byId) { "关联事件不存在" }
                        require(dream.id !in data.byId && dream.id !in data.peopleById && dream.id !in data.tagsById &&
                            data.stats.none { it.id==dream.id } && data.entries.none { it.id==dream.id }) { "记录 ID 冲突" }
                        val owned=data.dreams.find { it.id==dream.id }?.photoIds().orEmpty()
                        require(retained.all { it in owned }) { "不能引用其他记录的照片" }
                        for((id,file) in staged) files.install(id,BackupPhoto(file,BackupZip.hash(file)))
                        dao.write(dream.copy(album=(retained+staged.keys).joinToString(",")))
                    }
                } catch(ex:Throwable) { files.rollback(); throw ex }
                files.committed()
            } }
        } finally { staged.values.forEach { it.delete() } }
    }

    suspend fun record(db:LifeDb,photos:File,staged:Map<String,File>,entry:Entry)=withContext(Dispatchers.IO+NonCancellable) {
        restoring.withLock {
            val files=BackupFiles(photos)
            try {
                db.withTransaction {
                    val existing=db.dao().entry(entry.id)?.images().orEmpty().map { it.id }.toSet()
                    val images=entry.images()
                    for(image in images) require(image.id in staged || image.id in existing) { "草稿照片缺失，请重新选择后保存" }
                    remainingAlbumBytes(images) { id -> staged[id] ?: File(photos,id) }
                    for((id,file) in staged) files.install(id,BackupPhoto(file,BackupZip.hash(file)))
                    LifeStore(db).record(entry)
                }
            } catch(ex:Throwable) { files.rollback(); throw ex }
            files.committed()
        }
    }

    suspend fun confirm(db:LifeDb,backup:ReadBackup,preview:BackupPreview,photos:File) = withContext(Dispatchers.IO+NonCancellable) {
        restoring.withLock {
            val files=BackupFiles(photos)
            try {
                db.withTransaction {
                    val dao=db.dao(); val now=BackupPreview.compare(snapshot(dao),backup,photos)
                    require(now==preview) { "本地数据或照片已变化，请重新选择备份预览" }
                    require(now.errors.isEmpty()) { "备份存在错误，未恢复" }
                    val data=backup.scan.data; val add=now.newIds
                    for(person in data.people) if(person.id in add) dao.write(person)
                    for(tag in data.tags) if(tag.id in add) dao.write(tag)
                    for(event in data.events) if(event.id in add) dao.write(event)
                    val installed=mutableSetOf<String>()
                    fun install(ids:List<String>) {
                        for(id in ids) if(installed.add(id)) {
                            val photo=backup.photos.getValue(id)
                            RestoreImages.check(photo.file); files.install(id,photo)
                        }
                    }
                    for(entry in data.entries) if(entry.id in add) install(entry.images().map { it.id })
                    for(dream in data.dreams) if(dream.id in add) { install(dream.photoIds()); dao.write(dream) }
                    for(entry in data.entries.asReversed()) if(entry.id in add) dao.write(entry)
                    for(stat in data.stats) if(stat.id in add) dao.write(stat)
                    for(scene in data.scenes) if(scene.id in add) {
                        for(work in scene.art()) checkDrawing(backup.photos.getValue(work.hash).file,work.bytes,work.hash)
                        install(RiverArchive.media(scene)); dao.write(scene)
                    }
                }
            } catch(ex:Throwable) {
                try { files.rollback() } catch(failure:Exception) { ex.addSuppressed(failure) }; throw ex
            }
            files.committed()
        }
    }
}
