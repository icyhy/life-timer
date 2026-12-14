package org.lifetimer.app

import androidx.room.withTransaction
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal object RestoreRoom {
    internal val restoring=Mutex()
    suspend fun recover(db:LifeDb,photos:File) = withContext(Dispatchers.IO) {
        restoring.withLock {
            val refs=db.dao().backupEntries().flatMap { it.images() }.map { it.id }.toSet()
            try { BackupFiles(photos).reconcile(refs) } catch (_:java.io.IOException) { /* Retry on next launch. */ }
        }
    }
    suspend fun snapshot(dao:LifeDao)=Snapshot(dao.profiles(),dao.tags(),dao.all(),dao.backupEntries(),dao.backupStatistics())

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
                    for(entry in data.entries) if(entry.id in add) {
                        for(image in entry.images()) if(installed.add(image.id)) {
                            val photo=backup.photos.getValue(image.id)
                            RestoreImages.check(photo.file); files.install(image.id,photo)
                        }
                    }
                    for(entry in data.entries.asReversed()) if(entry.id in add) dao.write(entry)
                    for(stat in data.stats) if(stat.id in add) dao.write(stat)
                }
            } catch(ex:Throwable) {
                try { files.rollback() } catch(failure:Exception) { ex.addSuppressed(failure) }; throw ex
            }
            files.committed()
        }
    }
}
