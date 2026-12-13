package org.lifetimer.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import java.io.*
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Export only. Never scans the vault or tries to infer deletions from a missing file. */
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
    private fun imageExtension(file:File):String {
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
    fun write(data:Snapshot,photos:File,output:OutputStream) {
        ZipOutputStream(BufferedOutputStream(output)).use { zip ->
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
                zip.putNextEntry(ZipEntry("人生计时器/$folder/${name(title)}-${name(id)}.md"))
                zip.write(text.toByteArray())
                zip.closeEntry()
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
                    "年龄"->"age"; "相对"->"offset"; else->"range"
                },
                "zone" to m.zone,"extra" to m.extra,
                "certainty" to if(m.estimated) "estimated" else "confirmed",
                "origin" to if(m.template.isBlank() || m.corrected) "manual" else "auto",
                "people" to (listOf(m.owner)+m.others.split(',')).filter { it.isNotBlank() }.distinct(),
                "owner" to m.owner,"category" to m.category,"template" to m.template,
                "corrected" to m.corrected,"state" to m.state,"pinned" to m.pinned,
                "anchor" to m.anchor,"parent" to m.parent,"progress_start" to m.start,"unit" to m.unit)
            val copied=mutableSetOf<String>()
            for(e in data.entries) {
                var link=""
                if(e.picture.isNotBlank()) {
                    require(e.picture.matches(Regex("[a-f0-9-]+"))) { "照片标识无效" }
                    val file=File(photos,e.picture)
                    require(file.isFile) { "手记照片缺失，未能完整导出" }
                    val attachment=e.picture+"."+imageExtension(file)
                    if(copied.add(attachment)) {
                        zip.putNextEntry(ZipEntry("人生计时器/附件/$attachment"))
                        file.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                    link="\n\n![](../附件/$attachment)"
                }
                note("记录",e.date,e.id,"entry",e.body+link,"event" to e.momentId,"date" to e.date)
            }
        }
    }
}

@Composable
fun ArchiveButton(data:Snapshot,vm:LifeViewModel) {
    var exporting by remember { mutableStateOf(false) }
    val app=LocalContext.current.applicationContext
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if(uri!=null) {
            exporting=true
            vm.write {
                try {
                    withContext(Dispatchers.IO) {
                        app.contentResolver.openOutputStream(uri,"wt")!!.use {
                            Archive.write(data,File(app.filesDir,"photos"),it)
                        }
                    }
                    vm.messages.emit("已导出笔记与照片")
                } finally { exporting=false }
            }
        }
    }
    Text("导出为 Markdown 笔记",color=Ink)
    Text("ZIP 包含所有档案、手记、照片和回收站内容，未加密。请选私密位置保存。当前仅支持导出。",color=Quiet)
    OutlinedButton(enabled=!exporting,onClick={save.launch("人生计时器-${LocalDate.now()}.zip")}) {
        Text(if(exporting) "正在导出…" else "选择保存位置")
    }
}
