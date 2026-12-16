package org.lifetimer.app

import java.io.*
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object Archive {
    private fun quoted(s:String):String = buildString {
        append('"')
        s.forEach {
            when(it) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if(it.code<32) append("\\u%04x".format(it.code)) else append(it)
            }
        }
        append('"')
    }
    private fun name(s:String)=s.filter { it.isLetterOrDigit() || it=='-' }.take(36).ifEmpty { "未命名" }
    internal fun imageExtension(file:File):String {
        val bytes=ByteArray(16)
        file.inputStream().use { it.read(bytes) }
        val header=String(bytes,Charsets.ISO_8859_1)
        return when {
            header.startsWith("\u00ff\u00d8") -> "jpg"
            header.startsWith("\u0089PNG") -> "png"
            header.startsWith("GIF8") -> "gif"
            header.substring(8,12)=="WEBP" -> "webp"
            header.substring(8,12)=="avif" -> "avif"
            header.substring(4,8)=="ftyp" -> "heic"
            else -> "bin"
        }
    }
    fun write(data:Snapshot,photos:File,output:OutputStream,onClosed:()->Unit={}) {
        ZipOutputStream(BufferedOutputStream(output)).use { zip ->
            data.events.forEach(data::validateLinks)
            zip.setComment(BackupZip.marker)
            val hashes=mutableMapOf<String,String>(); var total=0L; var notesSize=0L
            fun member(path:String,input:InputStream,limit:Long) {
                require(hashes.size<BackupZip.fileLimit && path.toByteArray().size<=512) { "备份条目过多或路径过长" }
                val digest=BackupZip.digest(); zip.putNextEntry(ZipEntry(path))
                total+=BackupZip.transfer(input,zip,minOf(limit,BackupZip.totalLimit-total),digest)
                zip.closeEntry(); hashes[path]=BackupZip.hex(digest)
            }
            fun markdown(path:String,text:String) {
                val bytes=text.toByteArray(); notesSize+=bytes.size
                require(notesSize<=BackupZip.notesLimit) { "笔记总大小超过限制" }
                member(path,bytes.inputStream(),BackupZip.mib.toLong())
            }
            val media=mutableMapOf<String,String>()
            fun attachment(id:String):String=media.getOrPut(id) {
                val file=File(photos,id)
                require(file.isFile && file.length() in 1..BackupZip.photoLimit && file.canonicalFile==File(photos.canonicalFile,id)) { "手记照片缺失或无效，未能完整导出" }
                val filename=id+"."+imageExtension(file)
                file.inputStream().use { member("人生计时器/附件/$filename",it,BackupZip.photoLimit) }; filename
            }
            documents(data,::attachment,includeDreams=true) { path,text -> markdown("人生计时器/$path",text) }
            for(scene in data.scenes) {
                RiverArchive.links(scene,data); scene.validate()
                for(work in scene.art()) checkDrawing(File(photos,work.hash),work.bytes,work.hash)
                RiverArchive.media(scene).forEach { attachment(it) }
                markdown("${RiverArchive.prefix}${scene.id}.river",RiverArchive.encode(scene))
            }
            markdown(BackupZip.manifest,BackupZip.sums(hashes))
        }
        onClosed()
    }

    internal fun documents(data:Snapshot,filename:(String)->String,includeDreams:Boolean=false,markdown:(String,String)->Unit) {
            fun note(folder:String,title:String,id:String,type:String,body:String="",vararg fields:Pair<String,Any>) {
                val text=buildString {
                    append("---\nlt_schema: 1\nlt_type: $type\nlt_id: ${quoted(id)}\nlt_title: ${quoted(title)}\n")
                    for ((key,value) in fields) {
                        append("lt_$key: ")
                        append(when(value) {
                            is Boolean,is Int -> value.toString()
                            is List<*> -> value.joinToString(", ","[","]") { quoted(it.toString()) }
                            else -> quoted(value.toString())
                        })
                        append('\n')
                    }
                    append("---\n\n")
                    append(body)
                    append('\n')
                }
                markdown("$folder/${name(title)}-${name(id)}.md",text)
            }
            for(p in data.people) note("人物",p.name,p.id,"person","",
                "birth" to p.birth,"relation" to p.relation,"gender" to p.gender,"zone" to p.zone,
                "retirement_age" to p.retirementAge,"school_year" to p.schoolYear)
            for(c in data.tags) note("配置/分类",c.name,c.id,"category","","rank" to c.rank)
            for(s in data.stats) note("配置/统计",s.name,s.id,"statistic",s.formula,
                "person" to s.personId,"unit" to s.unit,"variables" to s.variables,"event" to s.eventId)
            for(m in data.events) note("事件",m.title,m.id,"event",m.note,
                "date" to m.value,"precision" to when(m.kind) {
                    "日期"->"day"; "时刻"->"instant"; "年份"->"year"; "月份"->"month"
                    "年龄"->"age"; "相对"->"offset"; "区间"->"range"; else->error("未知时间精度")
                },
                "zone" to m.zone,"extra" to m.extra,
                "certainty" to if(m.estimated) "estimated" else "confirmed",
                "origin" to if(m.template.isBlank() || m.corrected) "manual" else "auto",
                "people" to (listOf(m.owner)+m.others.split(',')).filter { it.isNotBlank() }.distinct(),
                "owner" to m.owner,"category" to m.category,"template" to m.template,
                "corrected" to m.corrected,"state" to m.state,"pinned" to m.pinned,
                "anchor" to m.anchor,"parent" to m.parent,"progress_start" to m.start,"unit" to m.unit,"cover" to m.cover)
            for(e in data.entries) {
                var link=""
                var attachment=""
                val albumFiles=mutableListOf<String>()
                for(image in e.images()) {
                    val name=filename(image.id)
                    if(image.id==e.picture) { attachment=name; link="\n\n![](../附件/$attachment)" } else albumFiles+=name
                }
                note("记录",e.date,e.id,"entry",e.body+link+albumLinks(albumFiles),"event" to e.momentId,"date" to e.date,"picture" to attachment,
                    "album" to e.album,"album_files" to albumFiles.joinToString(","),"deleted" to e.deleted)
            }
            if(includeDreams) for(dream in data.dreams) {
                dream.validate()
                require(dream.eventId.isEmpty() || dream.eventId in data.byId) { "梦境关联事件不存在" }
                val names=dream.photoIds().map(filename)
                note("梦境",dream.title,dream.id,"dream",dream.diary+albumLinks(names),
                    "date" to dream.date,"event" to dream.eventId,"deleted" to dream.deleted,"style" to dream.style,
                    "light" to dream.light,"still" to dream.still,"album" to dream.album,"album_files" to names.joinToString(","),
                    "source" to dream.source,"content_type" to dream.contentType,"generation_note" to dream.generationNote)
            }
    }
}
