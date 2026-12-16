package org.lifetimer.app

import java.io.*
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream

internal data class BackupPhoto(val file:File,val hash:String)
internal class ReadBackup(val scan:MarkdownScan,val photos:Map<String,BackupPhoto>,val verified:Boolean,
                          private val scratch:File):Closeable {
    override fun close() { scratch.deleteRecursively() }
}

internal object BackupZip {
    const val manifest="人生计时器/SHA256SUMS"
    const val marker="LifeTimer-backup-sha256-v2"
    const val mib=1024*1024
    const val fileLimit=2048
    const val totalLimit=128L*mib
    const val photoLimit=50L*mib
    const val notesLimit=8L*mib
    const val albumLimit=totalLimit-notesLimit
    private val photoPath=Regex("人生计时器/附件/([a-f0-9-]{1,128})\\.(jpg|png|gif|webp|avif|heic|bin)")
    fun transfer(input:InputStream,output:OutputStream?,limit:Long,digest:MessageDigest?=null):Long {
        val buffer=ByteArray(32768); var size=0L
        while(true) {
            val count=input.read(buffer); if(count<0) return size
            size+=count; require(count>0 && size<=limit) { "文件超过大小限制或无法读取" }
            digest?.update(buffer,0,count); output?.write(buffer,0,count)
        }
    }
    fun digest()=MessageDigest.getInstance("SHA-256")
    fun hex(hash:MessageDigest)=hash.digest().joinToString("") { (it.toInt() and 255).toString(16).padStart(2,'0') }
    fun hash(file:File):String { val hash=digest(); file.inputStream().use { transfer(it,null,photoLimit,hash) }; return hex(hash) }
    fun sums(hashes:Map<String,String>)=hashes.toSortedMap().entries.joinToString("") { "${it.value}  ${it.key}\n" }
    private fun u16(bytes:ByteArray,at:Int)=(bytes[at].toInt() and 255) or ((bytes[at+1].toInt() and 255) shl 8)
    private fun u32(bytes:ByteArray,at:Int)=u16(bytes,at).toLong() or (u16(bytes,at+2).toLong() shl 16)
    private fun RandomAccessFile.bytes(count:Int)=ByteArray(count).also { readFully(it) }
    private data class Member(val path:String,val offset:Long,val method:Int,val flags:Int,val size:Long,val packed:Long,val crc:Long)

    private fun directory(file:RandomAccessFile):Pair<List<Member>,String> {
        val length=file.length(); val tailSize=minOf(length,65557).toInt(); file.seek(length-tailSize)
        val tail=file.bytes(tailSize)
        val end=(tail.size-22 downTo 0).firstOrNull { u32(tail,it)==0x06054b50L && it+22+u16(tail,it+20)==tail.size }
            ?: error("ZIP 结尾损坏或截断")
        val count=u16(tail,end+10); val central=u32(tail,end+16); val endOffset=length-tailSize+end
        require(u32(tail,end+4)==0L && u16(tail,end+8)==count && count in 0..fileLimit && central+u32(tail,end+12)==endOffset) { "ZIP 目录无效" }
        val comment=tail.decodeToString(end+22,tail.size,throwOnInvalidSequence=true)
        file.seek(central); val seen=mutableSetOf<String>()
        val members=List(count) {
            val head=file.bytes(46); require(u32(head,0)==0x02014b50L && u16(head,34)==0) { "ZIP 索引损坏" }
            val flags=u16(head,8); val method=u16(head,10); require(flags and 0x080e.inv()==0 && method in listOf(0,8)) { "ZIP 加密或不支持的压缩方式" }
            require((u32(head,38) ushr 28) !in listOf(1L,2L,6L,10L,12L)) { "不支持 ZIP 特殊文件" }
            val nameSize=u16(head,28); require(nameSize in 1..512); val path=file.bytes(nameSize).decodeToString(throwOnInvalidSequence=true)
            val plain=path.removeSuffix("/"); require(plain.split('/').all { it.isNotEmpty() && it!="." && it!=".." } &&
                path.none { it.isISOControl() || it=='\\' || it==':' } && seen.add(plain.lowercase(Locale.ROOT))) { "不安全或重复的 ZIP 路径: $path" }
            file.seek(file.filePointer+u16(head,30)+u16(head,32))
            Member(path,u32(head,42),method,flags,u32(head,24),u32(head,20),u32(head,16))
        }.sortedBy { it.offset }
        require(file.filePointer==endOffset); var next=0L
        for(member in members) {
            require(member.offset==next) { "ZIP 条目边界损坏" }; file.seek(next); val head=file.bytes(30)
            require(u32(head,0)==0x04034b50L && u16(head,6)==member.flags && u16(head,8)==member.method &&
                u16(head,26)<=512 && file.bytes(u16(head,26)).decodeToString(throwOnInvalidSequence=true)==member.path) { "ZIP 本地头不匹配" }
            next=file.filePointer+u16(head,28)+member.packed
            if(member.flags and 8!=0) {
                require(u32(head,14) in listOf(0L,member.crc) && u32(head,18) in listOf(0L,member.packed) && u32(head,22) in listOf(0L,member.size)) { "ZIP 本地长度或 CRC 不匹配" }
                file.seek(next); val first=u32(file.bytes(4),0); val crc=if(first==0x08074b50L) u32(file.bytes(4),0) else first
                require(crc==member.crc && u32(file.bytes(4),0)==member.packed && u32(file.bytes(4),0)==member.size); next=file.filePointer
            } else require(u32(head,14)==member.crc && u32(head,18)==member.packed && u32(head,22)==member.size)
        }
        require(next==central) { "ZIP 本地目录不完整" }; return members to comment
    }

    fun read(input:InputStream,cache:File):ReadBackup {
        val scratch=Files.createTempDirectory(cache.toPath(),"lt-backup-").toFile()
        try {
            val archive=File(scratch,"input.zip"); archive.outputStream().use { transfer(input,it,totalLimit+2*mib) }
            val (members,comment)=RandomAccessFile(archive,"r").use(::directory)
            val files=linkedMapOf<String,String>(); val photos=mutableMapOf<String,BackupPhoto>(); val hashes=mutableMapOf<String,String>()
            var expected:String?=null; var total=0L; var notesSize=0L
            ZipInputStream(archive.inputStream().buffered()).use { zip -> for(member in members) {
                val path=member.path; val entry=zip.nextEntry ?: error("缺少 ZIP 条目: $path"); require(entry.name==path)
                val photo=photoPath.matchEntire(path); val limit=when {
                    entry.isDirectory -> 0L
                    photo!=null -> photoLimit
                    path.endsWith(".md",true) || path==manifest || path.startsWith(RiverArchive.prefix) && path.endsWith(".river") -> minOf(mib.toLong(),notesLimit-notesSize)
                    else -> error("不支持的 ZIP 条目: $path")
                }
                require(member.size<=minOf(limit,totalLimit-total)) { "$path: 超过大小限制" }; total+=member.size
                val hash=digest(); val bytes=ByteArrayOutputStream()
                val actual=if(photo!=null) {
                    val id=photo.groupValues[1]; require(id !in photos && member.size>0) { "$path: 照片为空或 ID 重复" }
                    val target=File(scratch,"photo-$id"); val size=target.outputStream().use { transfer(zip,it,member.size,hash) }
                    val signature=hex(hash); hashes[path]=signature; photos[id]=BackupPhoto(target,signature); size
                } else transfer(zip,bytes,member.size,hash)
                require(actual==member.size && entry.crc==member.crc && entry.compressedSize==member.packed) { "$path: 校验失败" }
                if(photo==null && !entry.isDirectory) {
                    val text=bytes.toByteArray().decodeToString(throwOnInvalidSequence=true); notesSize+=actual
                    if(path==manifest) expected=text else { hashes[path]=hex(hash); files[path]=text }
                }
            } }
            require(comment !in listOf(marker,"LifeTimer-backup-sha256-v1") || expected!=null) { "缺少 SHA-256 清单" }
            require(expected==null || expected==sums(hashes)) { "SHA-256 清单与内容不符" }
            archive.delete(); val privateFiles=files.filterKeys { it.startsWith(RiverArchive.prefix) }; require(privateFiles.isEmpty() || expected!=null) { "长河备份缺少摘要清单" }
            val scenes=privateFiles.map { (path,text) -> RiverArchive.read(path,text) }
            val base=BackupMarkdown.scan(files-privateFiles.keys); val scan=base.copy(data=base.data.copy(scenes=scenes))
            val errors=scan.errors.toMutableList(); val used=mutableSetOf<String>()
            for(scene in scenes) {
                RiverArchive.links(scene,scan.data)
                for(id in RiverArchive.media(scene)) { require(id in photos) { "长河附件缺失" }; used+=id }
                for(work in scene.art()) checkDrawing(photos.getValue(work.hash).file,work.bytes,work.hash)
            }
            val notes=scan.notes.associateBy { it.id }
            fun checkAttachments(id:String,ids:List<String>) {
                val note=notes.getValue(id)
                for((imageId,name) in ids.zip(note.attachments)) {
                    if("人生计时器/附件/$name" !in hashes) errors+="${note.path}: 缺少附件 $name" else used+=imageId
                }
            }
            for(entry in scan.data.entries) checkAttachments(entry.id,entry.images().map { it.id })
            for(dream in scan.data.dreams) {
                val ids=dream.photoIds(); checkAttachments(dream.id,ids)
                if(ids.sumOf { photos[it]?.file?.length() ?: 0L }>BackupZip.albumLimit) errors+="${notes.getValue(dream.id).path}: 照片总大小超限"
            }
            for(id in photos.keys-used) errors+="附件/$id: 未被记录引用"
            return ReadBackup(scan.copy(errors=errors),photos,expected!=null,scratch)
        } catch(ex:Throwable) { scratch.deleteRecursively(); throw ex }
    }
}
