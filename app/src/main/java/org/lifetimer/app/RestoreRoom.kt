package org.lifetimer.app

import androidx.room.withTransaction
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal object RestoreRoom {
    private val restoring=Mutex()
    suspend fun recover(db:LifeDb,photos:File) = withContext(Dispatchers.IO) {
        restoring.withLock {
            val refs=db.dao().backupEntries().map { it.picture }.toSet()
            try { BackupFiles(photos).reconcile(refs) } catch (_:java.io.IOException) { /* Retry on next launch. */ }
        }
    }
    suspend fun snapshot(dao:LifeDao)=Snapshot(dao.profiles(),dao.tags(),dao.all(),dao.backupEntries(),dao.backupStatistics())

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
                        if(entry.picture.isNotEmpty() && installed.add(entry.picture)) {
                            val photo=backup.photos.getValue(entry.picture)
                            RestoreImages.check(photo.file); files.install(entry.picture,photo)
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
