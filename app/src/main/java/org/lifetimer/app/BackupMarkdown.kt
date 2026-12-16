package org.lifetimer.app

import java.time.LocalDate
import java.time.ZoneId

data class BackupNote(val path:String, val id:String, val type:String, val raw:String,
                      val fields:Map<String,String>, val body:String, val unsupported:Set<String>,val attachments:List<String> = emptyList())
data class MarkdownScan(val notes:List<BackupNote>, val ignored:List<String>, val errors:List<String>, val data:Snapshot)

object BackupMarkdown {
    val kinds=mapOf("day" to "日期", "instant" to "时刻", "month" to "月份", "year" to "年份",
        "age" to "年龄", "offset" to "相对", "range" to "区间")
    private val delimiter=Regex("(?m)^---(?:\\r\\n|\\n|\\z)")
    private val declared=Regex("(?m)^lt_[a-zA-Z0-9_]+:")
    private val safeId=Regex("[\\p{L}\\p{N}_-]{1,128}")
    private val imageLink=Regex("(?:\\r\\n\\r\\n|\\n\\n)!\\[\\]\\(\\.\\./附件/([a-f0-9-]{1,128})\\.(jpg|png|gif|webp|avif|heic|bin)\\)\\z")
    fun attachment(body:String)=imageLink.find(body)?.value?.substringAfter("../附件/")?.dropLast(1)

    private fun scalar(raw:String):String {
        val value=raw.trim()
        if(value.startsWith('\'')) {
            require(value.length>=2 && value.endsWith('\'')) { "单引号无效" }
            val content=value.substring(1,value.length-1); require('\'' !in content.replace("''","")) { "单引号无效" }
            return content.replace("''", "'")
        }
        if(!value.startsWith('"')) {
            require('\n' !in value && value.firstOrNull() !in listOf('[','{','|','>','&','*','!')) { "不支持此标量" }
            return value
        }
        var pos=1
        return buildString {
            while(pos<value.length && value[pos]!='"') {
                val ch=value[pos++]
                if(ch!='\\') { require(ch.code>=32); append(ch); continue }
                require(pos<value.length)
                append(when(val esc=value[pos++]) {
                    'n'->'\n'; 'r'->'\r'; 't'->'\t'; '"','\\','/'->esc; 'b'->'\b'; 'f'->'\u000c'
                    'u'->value.substring(pos,pos+4).toInt(16).toChar().also { pos+=4 }
                    else->error("无效转义")
                })
            }
            require(pos==value.lastIndex && value[pos]=='"') { "引号未闭合或有多余内容" }
        }
    }

    private fun people(value:String):List<String> {
        val items=when {
            value.isBlank() || value.trim()=="[]" -> emptyList()
            value.startsWith('[') && value.endsWith(']') -> value.drop(1).dropLast(1).split(',').map(::scalar)
            else -> value.trim().lines().map { line ->
                val item=line.trim(); require(item.startsWith("- ")) { "lt_people 应为列表" }; scalar(item.drop(2))
            }
        }
        require(items.all(safeId::matches) && items.distinct()==items) { "人物标识无效或重复" }; return items
    }

    fun scan(files:Map<String,String>,validateReferences:Boolean=true,allowDreams:Boolean=true):MarkdownScan {
        val notes=mutableListOf<BackupNote>(); val ignored=mutableListOf<String>(); val errors=mutableListOf<String>()
        val profiles=mutableListOf<Profile>(); val tags=mutableListOf<Category>(); val events=mutableListOf<Moment>()
        val entries=mutableListOf<Entry>(); val stats=mutableListOf<Statistic>(); val seen=mutableMapOf<String,String>()
        val dreams=mutableListOf<Dream>()
        for((path,raw) in files) try {
            val text=raw.removePrefix("\uFEFF"); val opening=delimiter.find(text)
            if(opening?.range?.first!=0) { ignored+=path; continue }
            val close=delimiter.find(text,opening.range.last+1)
            val header=text.substring(opening.range.last+1,close?.range?.first ?: text.length)
            if(!declared.containsMatchIn(header)) { ignored+=path; continue }
            require(close!=null) { "属性区未闭合" }
            require(header.length<=65536) { "属性区超过 65536 字符" }
            val eol=if(close.value.endsWith("\r\n")) "\r\n" else "\n"
            val body=text.substring(close.range.last+1).removePrefix(eol).removeSuffix(eol)
            val fields=linkedMapOf<String,String>(); var key=""; var parts=StringBuilder()
            fun finish() { if(key.isNotEmpty()) fields[key]=parts.toString().trim() }
            for((index,line) in header.lineSequence().withIndex()) {
                if(line.isBlank() || line.trimStart().startsWith('#')) continue
                if(line.first().isWhitespace() || line.startsWith("- ")) {
                    require(key.isNotEmpty()) { "第 ${index+2} 行缩进无效" }; parts.append('\n').append(line); continue
                }
                finish(); key=line.substringBefore(':').trim()
                require(':' in line && key.isNotEmpty() && key !in fields && fields.size<128) { "第 ${index+2} 行属性重复、过多或无效" }
                parts=StringBuilder(line.substringAfter(':').trim())
            }
            finish()
            val used=mutableSetOf<String>()
            fun field(name:String,default:String?=null):String {
                used+="lt_$name"; return fields["lt_$name"]?.let(::scalar) ?: default ?: error("缺少 lt_$name")
            }
            require(field("schema")=="1") { "不支持的 lt_schema" }
            val type=field("type"); val id=field("id"); require(safeId.matches(id)) { "lt_id 无效" }
            seen.put(id,path)?.let { other-> errors+="$other: 重复 ID $id ($path)"; errors+="$path: 重复 ID $id ($other)" }
            val title=field("title"); require(type=="dream" || title.isNotBlank()) { "标题为空" }
            var unusedBody=false
            var attachments=emptyList<String>()
            when(type) {
                "person" -> {
                    val profile=Profile(id,title,field("relation","我"),field("birth",""),field("gender","未填写"),
                        field("zone","UTC"),field("retirement_age","0").toInt(),field("school_year","0").toInt())
                    ZoneId.of(profile.zone); val dob=profile.birth.takeIf(String::isNotEmpty)?.let(LocalDate::parse)
                    require(dob==null || dob.year in 1..9999) { "生日无效" }
                    require(profile.retirementAge in 0..120 && (profile.schoolYear==0 || dob!=null && profile.schoolYear in dob.year+1..dob.year+25)) { "年龄或入学年无效" }
                    profiles+=profile; unusedBody=body.isNotEmpty()
                }
                "category" -> { tags+=Category(id,title,field("rank","0").toInt()); unusedBody=body.isNotEmpty() }
                "event" -> {
                    used+="lt_people"; val persons=people(fields["lt_people"].orEmpty())
                    val owner=field("owner",persons.firstOrNull().orEmpty())
                    require(owner.isEmpty() || "lt_people" !in fields || owner in persons) { "lt_owner 与 lt_people 不一致" }
                    val certainty=field("certainty","confirmed"); require(certainty in listOf("confirmed","estimated"))
                    val state=field("state","active"); require(state in listOf("active","inactive","deleted","cancelled")) { "未知状态" }
                    val template=field("template",""); val corrected=field("corrected","false").toBooleanStrict()
                    val origin=if(template.isEmpty() || corrected) "manual" else "auto"
                    require(field("origin",origin)==origin) { "lt_origin 与模板不一致" }
                    events+=Moment(id,title,kinds[field("precision")] ?: error("未知时间精度"),field("date"),field("extra",""),
                        field("zone","UTC"),certainty=="estimated",field("unit","天"),field("progress_start",""),field("category",""),
                        owner,persons.filter { it!=owner }.joinToString(","),field("anchor",""),body,template,corrected,state,
                        field("parent",""),field("pinned","false").toBooleanStrict(),field("cover",""))
                }
                "entry" -> {
                    val date=field("date"); require(LocalDate.parse(date).year in 1..9999)
                    val link=attachment(body); val pic=field("picture",link.orEmpty())
                    require(pic.isEmpty() || pic==link) { "照片链接不匹配" }
                    require("lt_picture" in fields || link!=null || !body.substringAfterLast('\n').startsWith("![](../附件/")) { "旧版照片链接无效" }
                    val entry=Entry(id,field("event"),date,if(pic.isEmpty()) body else body.removeRange(imageLink.find(body)!!.range),pic.substringBeforeLast('.'),
                        field("album",""),field("deleted","false").toBooleanStrict())
                    val images=entry.images()
                    val files=field("album_files","").let { if(it.isEmpty()) emptyList() else it.split(',') }
                    require(files.all { it.substringAfterLast('.') in listOf("jpg","png","gif","webp","avif","heic","bin") } &&
                        files.map { it.substringBeforeLast('.') } == (if(entry.album.isEmpty()) emptyList() else images.map { it.id })) { "相册附件顺序或标识不匹配" }
                    val suffix=albumLinks(files).replace("\n",eol); require(entry.body.endsWith(suffix)) { "相册链接不匹配" }
                    attachments=if(pic.isEmpty()) files else listOf(pic)
                    entries+=entry.copy(body=entry.body.removeSuffix(suffix))
                    unusedBody=title!=date
                }
                "dream" -> {
                    require(allowDreams) { "目录同步不支持梦境" }
                    val dream=Dream(id,title,field("date"),body,field("event"),field("deleted").toBooleanStrict(),
                        field("style"),field("light"),field("still").toBooleanStrict(),field("album"),field("source"),
                        field("content_type"),field("generation_note"))
                    dream.validate()
                    attachments=field("album_files").let { if(it.isEmpty()) emptyList() else it.split(',') }
                    require(attachments.all { it.substringAfterLast('.') in listOf("jpg","png","gif","webp","avif","heic","bin") && '.' in it } &&
                        attachments.map { it.substringBeforeLast('.') }==dream.photoIds()) { "梦境附件顺序或标识不匹配" }
                    val suffix=albumLinks(attachments).replace("\n",eol)
                    require(body.endsWith(suffix)) { "梦境照片链接不匹配" }
                    dreams+=dream.copy(diary=body.removeSuffix(suffix))
                }
                "statistic" -> stats+=Statistic(id,field("person"),title,field("unit","天"),body,field("variables",""),field("event",""))
                else -> error("未知 lt_type: $type")
            }
            notes+=BackupNote(path,id,type,raw,fields,body,(fields.keys-used)+if(unusedBody) setOf("正文或标题") else emptySet(),attachments)
        } catch(ex:Exception) { errors+="$path: ${ex.message ?: "属性无效"}" }
        val data=Snapshot(profiles,tags,events,entries,stats,dreams)
        if(!validateReferences) return MarkdownScan(notes,ignored,errors,data)
        val media=entries.groupBy { it.momentId }.mapValues { (_,rows) -> rows.flatMap { it.images() }.map { it.id }.toSet() }
        fun check(id:String,action:()->Unit) { try { action() } catch(ex:Exception) { errors+="${seen[id]}: ${ex.message ?: "关联无效"}" } }
        for(moment in events) check(moment.id) {
            require(moment.cover.isEmpty() || moment.cover in media[moment.id].orEmpty()) { "封面不属于此事件" }
            ZoneId.of(moment.zone); data.validate(moment)
            if(moment.kind=="时刻") require(moment.extra in listOf("","第一次","第二次")) { "重复时刻的选择无效" }
            if(moment.kind=="年龄") require(moment.extra in listOf("","2 月 28 日","3 月 1 日")) { "闰日约定无效" }
            if(moment.start.isNotEmpty()) require(LocalDate.parse(moment.start).year in 1..9999) { "进度开始年份无效" }
            require((moment.kind=="相对")==moment.anchor.isNotEmpty()) { "参照事件不匹配" }
            require(moment.category.isEmpty() || moment.category in data.tagsById) { "分类不存在: ${moment.category}" }
            require((moment.others.split(',')+moment.owner).all { it.isEmpty() || it in data.peopleById }) { "关联人物不存在" }
        }
        for(entry in entries) check(entry.id) { require(entry.momentId in data.byId) { "手记关联事件不存在" } }
        for(dream in dreams) check(dream.id) { require(dream.eventId.isEmpty() || dream.eventId in data.byId) { "梦境关联事件不存在" } }
        for(stat in stats) check(stat.id) {
            require(stat.personId in data.peopleById && (stat.eventId.isEmpty() || stat.eventId in data.byId)) { "统计关联不存在" }
            stat.validateFormula()
        }
        return MarkdownScan(notes,ignored,errors,data)
    }
}
