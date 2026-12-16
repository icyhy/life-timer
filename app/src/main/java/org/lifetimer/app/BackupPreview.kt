package org.lifetimer.app

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.time.LocalDate
import java.time.ZoneId

internal fun checkBackupRows(people:List<Profile>,tags:List<Category>,events:List<Moment>,local:Snapshot=Snapshot(),
                             issue:(String,String)->Unit) {
    for(person in people) if(person.birth.isNotEmpty() && LocalDate.parse(person.birth)>LocalDate.now(ZoneId.of(person.zone))) issue(person.id,"生日晚于今天")
    val names=local.tags.map { it.name }.toMutableSet()
    for(tag in tags) if(!names.add(tag.name)) issue(tag.id,"不同分类同名")
    val templates=local.events.filter { it.template.isNotEmpty() }.map { it.owner to it.template }.toMutableSet()
    for(event in events) if(event.template.isNotEmpty() && !templates.add(event.owner to event.template)) issue(event.id,"自动节点标识重复")
}

internal data class BackupPreview(val local:Snapshot,val newIds:Set<String>,val sameIds:Set<String>,
                                  val conflictIds:Set<String>,val errors:List<String>) {
    companion object {
        fun compare(local:Snapshot,backup:ReadBackup,dir:File):BackupPreview {
            val scan=backup.scan; val errors=scan.errors.toMutableList(); val locations=scan.notes.associate { it.id to it.path }
            fun issue(id:String,message:String) { errors+="${locations[id] ?: id}: $message" }
            fun rows(data:Snapshot)=buildMap<String,Any> {
                fun row(id:String,value:Any) { if(put(id,value)!=null) issue(id,"同一 ID 对应多条记录") }
                data.people.forEach { row(it.id,it) }; data.tags.forEach { row(it.id,it) }; data.events.forEach { row(it.id,it) }
                data.entries.forEach { row(it.id,it) }; data.stats.forEach { row(it.id,it) }
                data.dreams.forEach { row(it.id,it) }
                data.scenes.forEach { if(it.ownerId!="self") issue(it.id,"归属不符"); row(it.id,it) }
            }
            val saved=rows(local); val incoming=rows(scan.data); val added=mutableSetOf<String>(); val same=mutableSetOf<String>(); val conflicts=mutableSetOf<String>()
            for((id,row) in incoming) when(val old=saved[id]) {
                null -> added+=id
                row -> same+=id
                else -> { conflicts+=id; if(old.javaClass!=row.javaClass) issue(id,"与本地记录类型不同") }
            }
            scan.notes.filter { it.unsupported.isNotEmpty() }.forEach { issue(it.id,"Room 不能无损保存: ${it.unsupported.joinToString()}") }
            val localPictures=local.entries.flatMap { it.images() }.map { it.id }.toSet()+local.dreams.flatMap { it.photoIds() }+local.scenes.flatMap(RiverArchive::media)
            val references=scan.data.entries.flatMap { entry -> entry.images().map { it.id to entry } }
            val owners=references.map { it.first to it.second.id }+scan.data.dreams.flatMap { dream -> dream.photoIds().map { it to dream.id } }
            val riverOwners=scan.data.scenes.flatMap { scene -> RiverArchive.media(scene).map { it to scene.id } }
            for((id,records) in (owners+riverOwners).groupBy({ it.first },{ it.second })) {
                val photo=backup.photos[id] ?: continue
                try {
                    val dest=File(dir,id); require(!Files.isSymbolicLink(dir.toPath()) && !Files.isSymbolicLink(dest.toPath())) { "照片路径为符号链接" }
                    if(Files.exists(dest.toPath(),NOFOLLOW_LINKS)) {
                        require(dest.isFile) { "照片路径不是文件" }
                        if(dest.length()!=photo.file.length() || BackupZip.hash(dest)!=photo.hash) for(record in records) {
                            if(same.remove(record)) conflicts+=record
                            if(record in added) issue(record,"照片 $id 与本地文件内容不同")
                        }
                    } else if(id in localPictures) issue(records.first(),"本地引用的照片 $id 缺失")
                } catch(ex:Exception) { issue(records.first(),ex.message ?: "无法检查照片") }
            }
            fun refs(row:Any):List<String> = when(row) {
                is Moment -> row.others.split(',')+listOf(row.owner,row.category,row.anchor,row.parent)+
                    references.filter { it.first==row.cover && it.second.momentId==row.id }.map { it.second.id }
                is Entry -> listOf(row.momentId)
                is Dream -> listOf(row.eventId)
                is RiverScene -> listOf(row.sourceId,row.journal)
                is Statistic -> listOf(row.personId,row.eventId)
                else -> emptyList()
            }
            val dependents=mutableMapOf<String,MutableList<String>>()
            for((id,row) in incoming) for(ref in refs(row).filter(String::isNotEmpty)) dependents.getOrPut(ref){mutableListOf()}.add(id)
            val ambiguous=conflicts.toMutableSet(); val queue=ArrayDeque(conflicts)
            while(queue.isNotEmpty()) for(id in dependents[queue.removeFirst()].orEmpty()) if(ambiguous.add(id)) {
                queue.addLast(id); if(id in added) issue(id,"依赖冲突记录，不能安全关联")
            }
            val addedEvents=scan.data.events.filter { it.id in added }
            checkBackupRows(scan.data.people,scan.data.tags.filter { it.id in added },addedEvents,local,::issue)
            var pinned=local.events.any { it.pinned }
            for(event in addedEvents) {
                if(event.pinned && pinned) issue(event.id,"已有另一个置顶事件"); pinned=pinned || event.pinned
            }
            return BackupPreview(local,added,same,conflicts,errors)
        }
    }
}