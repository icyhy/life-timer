package org.lifetimer.app

import androidx.room.withTransaction
import java.io.*
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal interface SyncTree {
    fun paths():Set<String>
    fun open(path:String):InputStream?
    fun put(path:String,expected:String?,input:InputStream)
}

internal val syncFolders=setOf("事件","人物","记录","配置/分类","配置/统计")
internal val syncPhoto=Regex("附件/[a-f0-9-]{1,128}\\.(jpg|png|gif|webp|avif|heic|bin)")
internal fun signature(input:InputStream,limit:Long):String = BackupZip.digest().let { hash ->
    BackupZip.transfer(input,null,limit,hash); BackupZip.hex(hash)
}
private fun String.signature()=toByteArray().inputStream().use { signature(it,BackupZip.mib.toLong()) }
internal fun replayable(before:String?,now:String?,after:String?) = now==before || now==after

internal data class SyncInputs(val local:Notes,val remote:Notes,val localMedia:Notes,val remoteMedia:Notes)
internal data class SyncTicket(val before:SyncInputs,val state:Map<String,Notes>,val plan:MergeResult,val recovering:Boolean)
internal data class SyncRecord(val state:Map<String,Notes>,val pending:Boolean)

internal class DirectorySync(private val db:LifeDb,private val photos:File,private val cache:File,
                             private val stateDir:File,private val tree:SyncTree) {
    private val limit=BackupZip.mib*2L
    private val stateFile get()=File(stateDir,"state.json")
    private fun load(file:File=stateFile):Map<String,Notes> {
        if(!file.exists()) return emptyMap()
        val json=JSONObject(file.readText()); return json.keys().asSequence().associateWith { name ->
            val values=json.getJSONObject(name); values.keys().asSequence().associateWith(values::getString)
        }
    }
    private fun syncDirectory(directory: File) {
        java.nio.channels.FileChannel.open(directory.toPath(), java.nio.file.StandardOpenOption.READ).use { it.force(true) }
    }
    private fun save(target:File,values:Map<String,Notes>) {
        val missing = generateSequence(stateDir) { it.parentFile }.takeWhile { !it.isDirectory }.toList()
        check(stateDir.isDirectory || stateDir.mkdirs()) { "无法建立同步恢复目录" }
        for (created in missing.asReversed()) syncDirectory(checkNotNull(created.parentFile))
        val tmp=File.createTempFile("stage-",".tmp",stateDir)
        try {
            val bytes=JSONObject().apply { values.forEach { (k,v) -> put(k,JSONObject(v)) } }.toString().toByteArray()
            tmp.outputStream().use { it.write(bytes); it.fd.sync() }
            Files.move(tmp.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            syncDirectory(stateDir)
        } finally { tmp.delete() }
    }
    private fun encode(snapshot:Snapshot,filename:(String)->String):Notes = buildMap {
        var size=0L
        Archive.documents(snapshot,filename) { path,text ->
            val bytes=text.toByteArray().size; size+=bytes
            require(bytes<=BackupZip.mib && size<=limit && this.size<512) { "同步笔记过大或过多" }
            require(put(path,text)==null) { "$path: 文件名冲突" }
        }
    }
    private fun local(snapshot:Snapshot):Pair<Notes,Notes> {
        val hashes=mutableMapOf<String,String>(); val names=mutableMapOf<String,String>(); var size=0L
        val notes=encode(snapshot) { id -> names.getOrPut(id) {
            val file=File(photos,id); require(file.isFile && file.canonicalFile==File(photos.canonicalFile,id)) { "本机缺图 $id" }
            size+=file.length(); require(size<=BackupZip.totalLimit)
            val path="附件/$id.${Archive.imageExtension(file)}"; hashes[path]=BackupZip.hash(file); path.substringAfter('/')
        } }; return notes to hashes
    }
    private fun directory(scratch:File):Pair<Notes,Notes> {
        val paths=tree.paths(); require(paths.size<=512) { "目录文件超过 512 项" }
        var textSize=0L; var total=0L; val notes=mutableMapOf<String,String>(); val hashes=mutableMapOf<String,String>()
        for(path in paths) requireNotNull(tree.open(path)) { "$path: 扫描期间消失" }.use { input ->
            if(syncPhoto.matches(path)) {
                val file=File(scratch,path.substringAfter('/')); val digest=BackupZip.digest()
                file.outputStream().use { total+=BackupZip.transfer(input,it,minOf(BackupZip.photoLimit,BackupZip.totalLimit-total),digest) }
                hashes[path]=BackupZip.hex(digest)
            } else {
                val output=ByteArrayOutputStream(); textSize+=BackupZip.transfer(input,output,minOf(limit-textSize,BackupZip.mib.toLong()))
                notes[path]=output.toByteArray().decodeToString(throwOnInvalidSequence=true)
            }
        }; return notes to hashes
    }
    private suspend fun inputs(scratch:File):SyncInputs {
        val (local,lm)=local(db.withTransaction { RestoreRoom.syncSnapshot(db.dao()) }); val (remote,rm)=directory(scratch)
        return SyncInputs(local,remote,lm,rm)
    }
    private fun media(data:MarkdownScan,input:SyncInputs,base:Notes):Notes = buildMap {
        for(name in data.notes.flatMap { it.attachments }.distinct()) {
            val path="附件/$name"; require(syncPhoto.matches(path)); val local=input.localMedia[path]; val remote=input.remoteMedia[path]
            val hash=requireNotNull(local ?: remote) { "缺少附件 $path" }
            require((local==null || remote==null || local==remote) && (base[path]==null || base[path]==hash)) { "$path: 附件内容冲突，未覆盖" }
            require((input.localMedia.keys+input.remoteMedia.keys).none { it!=path && it.substringBeforeLast('.')==path.substringBeforeLast('.') }) { "$path: 照片 ID 重复" }
            put(path,hash)
        }
    }
    private suspend fun <T> locked(action:suspend (File)->T):T=withContext(Dispatchers.IO) {
        RestoreRoom.restoring.withLock {
            val scratch=Files.createTempDirectory(cache.toPath(),"m3-").toFile()
            try { action(scratch) } finally { scratch.deleteRecursively() }
        }
    }
    private fun validate(data:MarkdownScan,hashes:Notes,scratch:File) {
        data.data.validateActive()
        checkBackupRows(data.data.people,data.data.tags,data.data.events) { id,message -> throw IllegalArgumentException("$id: $message") }
        val pins=data.data.events.filter { it.pinned }
        require(pins.size<=1) { "多个事件置顶，请先处理：${pins.joinToString { it.id }}" }
        for((path,hash) in hashes) {
            val name=path.substringAfter('/'); val staged=File(scratch,name); val local=File(photos,name.substringBeforeLast('.'))
            val file=if(staged.exists()) staged else local
            require(file.isFile && Archive.imageExtension(file)==name.substringAfterLast('.') && BackupZip.hash(file)==hash) { "$path: 附件无效" }
            if(local.exists()) require(local.canonicalFile==File(photos.canonicalFile,local.name) && BackupZip.hash(local)==hash) { "$path: 本机原图冲突" }
            RestoreImages.check(file)
        }
    }
    private fun capacity(input:SyncInputs,target:Notes,hashes:Notes,scratch:File) {
        val notes=input.remote+target; val media=input.remoteMedia+hashes
        require(notes.size+media.size<=512 && notes.values.sumOf { it.toByteArray().size.toLong() }<=limit &&
            notes.values.all { it.toByteArray().size<=BackupZip.mib }) { "合并结果超过目录笔记限制" }
        require(media.keys.sumOf { path ->
            val name=path.substringAfter('/'); val staged=File(scratch,name)
            if(staged.isFile) staged.length() else File(photos,name.substringBeforeLast('.')).length()
        }<=BackupZip.totalLimit) { "合并后的附件超过 128 MiB" }
    }
    private fun ticket(input:SyncInputs,state:Map<String,Notes>,scratch:File):SyncTicket {
        val pending=state["target"]
        if(pending!=null) {
            require(input.local==state["local"] || input.local==state["localAfter"]) { "未完成同步后本机有新编辑" }
            val old=state.getValue("remoteHash"); val next=old+pending.mapValues { it.value.signature() }
            val now=input.remote.mapValues { it.value.signature() }
            require((old.keys+next.keys+now.keys).all { replayable(old[it],now[it],next[it]) }) { "目录存在第三种内容，请先核对未完成写入" }
            val oldMedia=state.getValue("remoteMedia"); val nextMedia=oldMedia+state.getValue("targetMedia")
            require((nextMedia.keys+input.remoteMedia.keys).all { replayable(oldMedia[it],input.remoteMedia[it],nextMedia[it]) }) { "暂存期间目录照片发生变化" }
            require(input.localMedia==state["localMedia"] || input.localMedia==state["targetMedia"]) { "暂存期间本机照片发生变化" }
        }
        val plan=if(pending==null) SyncMerge.plan(state["base"].orEmpty(),input.local,input.remote) else MergeResult(pending,emptyList(),heldBase=state["heldBase"].orEmpty(),heldLocal=state["heldLocal"].orEmpty())
        if(plan.conflicts.isEmpty()) {
            val parsed=SyncMerge.scan(plan.notes+plan.heldLocal); val hashes=media(parsed,input,state["baseMedia"].orEmpty()); validate(parsed,hashes,scratch)
            capacity(input,plan.notes,hashes,scratch)
            require(pending==null || hashes==state["targetMedia"]) { "附件与暂存目标不符" }
        }
        return SyncTicket(input,state,plan,pending!=null)
    }
    suspend fun preview()=locked { scratch -> ticket(inputs(scratch),load(),scratch) }

    suspend fun record()=locked {
        val state=load(); if("target" in state) SyncRecord(state,true) else {
            val last=stateDir.listFiles()?.filter { it.name.startsWith("conflict-") }?.maxByOrNull { it.lastModified() }
            last?.let { SyncRecord(load(it),false) }
        }
    }
    suspend fun leavePending(record:SyncRecord)=locked {
        val state=load(); require(record.pending && state==record.state && "target" in state) { "暂存状态已变化" }
        save(File(stateDir,"conflict-${uid()}.json"),state)
        save(stateFile,state.filterKeys { it=="base" || it=="baseMedia" })
    }

    suspend fun confirm(seen:SyncTicket,choices:Map<String,Side>)=withContext(NonCancellable) { locked { scratch ->
        val input=inputs(scratch); val state=load()
        require(input==seen.before && state==seen.state) { "预览已过期，请重新扫描" }
        val checked=ticket(input,state,scratch)
        require(checked.plan.conflicts.all { choices[it.key] in setOf(Side.LOCAL,Side.REMOTE) }) { "请先逐项选择冲突版本" }
        val plan=if(checked.recovering) checked.plan else SyncMerge.plan(state["base"].orEmpty(),input.local,input.remote,choices)
        val target=plan.notes
        val parsed=SyncMerge.scan(target+plan.heldLocal); val hashes=media(parsed,input,state["baseMedia"].orEmpty()); validate(parsed,hashes,scratch)
        capacity(input,target,hashes,scratch)
        val names=hashes.keys.map { it.substringAfter('/') }.associateBy { it.substringBeforeLast('.') }
        val after=encode(parsed.data,names::getValue)
        if(!checked.recovering) {
            val job=state+mapOf("target" to target,"targetMedia" to hashes,"local" to input.local,"localAfter" to after,
                "heldLocal" to plan.heldLocal,"heldBase" to plan.heldBase,
                "remoteHash" to input.remote.mapValues { it.value.signature() },"remoteMedia" to input.remoteMedia,"localMedia" to input.localMedia,
                "original" to input.remote.filterKeys { it in target })
            if(checked.plan.conflicts.isNotEmpty()) save(File(stateDir,"conflict-${uid()}.json"),job)
            save(stateFile,job)
        }
        fun write(path:String,expected:String?,desired:String,source:()->InputStream) {
            val max=if(syncPhoto.matches(path)) BackupZip.photoLimit else BackupZip.mib.toLong()
            require(tree.open(path)?.use { signature(it,max) }==expected) { "$path: 写入前发生变化" }
            source().use { tree.put(path,expected,it) }
            require(tree.open(path)?.use { signature(it,max) }==desired) { "$path: 写后回读不一致" }
        }
        val files=BackupFiles(photos)
        try {
            db.withTransaction {
                val dao=db.dao(); val before=local(RestoreRoom.syncSnapshot(dao))
                require(before==(input.local to input.localMedia)) { "本机已变化，请重做预览" }
                for((path,hash) in hashes) {
                    val id=path.substringAfter('/').substringBeforeLast('.')
                    if(path !in input.remoteMedia) write(path,null,hash) { File(photos,id).inputStream() }
                    else files.install(id,BackupPhoto(File(scratch,path.substringAfter('/')),hash))
                }
                for((path,text) in target) if(input.remote[path]!=text) write(path,input.remote[path]?.signature(),text.signature()) { text.byteInputStream() }
                val verified=directory(scratch)
                require(verified==(input.remote+target to input.remoteMedia+hashes)) { "目录最终回读不一致" }
                parsed.data.people.forEach { dao.write(it) }; parsed.data.tags.forEach { dao.write(it) }; parsed.data.events.forEach { dao.write(it) }
                parsed.data.entries.asReversed().forEach { dao.write(it) }; parsed.data.stats.forEach { dao.write(it) }
                require(local(RestoreRoom.syncSnapshot(dao))==(after to hashes)) { "本机回读不一致" }
            }
        } catch(ex:Throwable) { files.rollback(); throw ex }
        files.committed(); save(stateFile,mapOf("base" to target+plan.heldBase,"baseMedia" to hashes))
    } }
}
