package org.lifetimer.app

internal typealias Notes = Map<String,String>
internal enum class Side { LOCAL, REMOTE, CONFLICT }
internal data class SyncConflict(val key:String,val local:String,val remote:String)
internal data class MergeResult(val notes:Notes,val conflicts:List<SyncConflict>,val details:List<String> = emptyList(),
                                val heldBase:Notes=emptyMap(),val heldLocal:Notes=emptyMap())

internal object SyncMerge {
    private fun side(base:String?,local:String?,remote:String?) = when {
        local == remote -> Side.REMOTE
        local == base -> Side.REMOTE
        remote == base -> Side.LOCAL
        else -> Side.CONFLICT
    }

    private val property=Regex("""^([\p{L}\p{N}_-]+):([ \t]*)("(?:[^"\\]++|\\.)*+"|'(?:[^']++|'')*+'|\[[^\[\]#{}]*\]|(?:(?![\s"'])[^#\[\]{}]+?)?)([ \t]+#.*|[ \t]*)$""")
    private val holdId=Regex("""lt_id:[ \t]*(["']?)([\p{L}\p{N}_-]{1,128})\1[ \t]*(?: #.*)?""")
    private class Unsupported:IllegalArgumentException("不支持的 YAML，未改写")
    private val opening=Regex("^\uFEFF?---(\r?\n)")
    private val closing=Regex("(?m)^---(?:\r\n|\n|\\z)")
    private data class Layout(val start:String,val lines:List<String>,val end:String,val tail:String,val eol:String) {
        fun render(changes:Notes=emptyMap(),body:String?=null,clean:Boolean=false):String = buildString {
            append(start); val rest=changes.toMutableMap()
            for(line in lines) {
                val match=property.matchEntire(line)
                if(match==null) append(line) else {
                    val (key,space,value,comment)=match.destructured
                    val update=rest.remove(key)
                    append(key).append(':').append(if(space.isEmpty() && update!=null) " " else space)
                    append(update ?: value); if(!clean) append(comment)
                }
                append(eol)
            }
            for((key,value) in rest) append("$key: $value$eol")
            append(end)
            if(body==null) append(tail) else {
                if(!end.endsWith('\n')) append(eol)
                if(tail.startsWith(eol)) append(eol)
                append(body.replace("\r\n","\n").replace("\n",eol)); if(tail.endsWith(eol)) append(eol)
            }
        }
    }
    private fun layout(raw:String):Layout? {
        val open=opening.find(raw) ?: return null
        val close=closing.find(raw,open.range.last+1)
        val header=raw.substring(open.range.last+1,close?.range?.first ?: raw.length)
        if(!Regex("(?m)^\\s*lt_\\w+:").containsMatchIn(header)) return null
        require(close!=null && header.length<=65536) { "属性区未闭合或过大" }
        val eol=open.groupValues[1]; val lines=header.removeSuffix(eol).split(eol)
        for(line in lines) {
            if(line.isBlank() || line.trimStart().startsWith('#')) continue
            val match=property.matchEntire(line) ?: throw Unsupported()
            val value=match.groupValues[3].trim()
            if(value.isNotEmpty() && match.groupValues[2].isEmpty() || value.startsWith("- ") || line.any { it=='\r' || it=='\n' }) throw Unsupported()
            if(!(value.firstOrNull() !in listOf('|','>','&','*','!','%','@','`','?') &&
                (value.startsWith('"') || value.startsWith('\'') || ": " !in value) &&
                (!value.startsWith('[') || match.groupValues[1]=="lt_people" &&
                    Regex("""\[\s*(?:["']?[\p{L}\p{N}_-]+["']?(?:\s*,\s*["']?[\p{L}\p{N}_-]+["']?)*)?\s*\]""").matches(value)))) throw Unsupported()
        }
        return Layout(open.value,lines,close.value,raw.substring(close.range.last+1),eol)
    }
    private data class Doc(val path:String,val raw:String,val layout:Layout,val note:BackupNote,val fields:Notes) {
        val deleted get() = fields["lt_state"]=="\"deleted\"" || fields["lt_deleted"]=="true"
    }
    fun scan(notes:Notes):MarkdownScan {
        val clean=notes.mapNotNull { (path,raw) -> at(path) { layout(raw)?.let { path to it.render(clean=true) } } }.toMap()
        return BackupMarkdown.scan(clean,allowDreams=false).also { require(it.errors.isEmpty()) { it.errors.joinToString("\n") } }
    }
    private inline fun <T> at(path:String,action:()->T):T = try { action() } catch(ex:Exception) {
        throw IllegalArgumentException("$path: ${ex.message}",ex)
    }
    private fun docs(notes:Notes):Map<String,Doc> = buildMap {
        for((path,raw) in notes) at(path) {
            val layout=layout(raw) ?: return@at
            val scan=BackupMarkdown.scan(mapOf(path to layout.render(clean=true)),false,allowDreams=false)
            require(scan.errors.isEmpty()) { scan.errors.joinToString() }; val note=scan.notes.single()
            val filenames=note.attachments.associateBy { it.substringBeforeLast('.') }
            Archive.documents(scan.data,filenames::getValue) { _,canonical ->
                val normalized=BackupMarkdown.scan(mapOf(path to canonical),false).notes.single()
                val entry=scan.data.entries.firstOrNull(); val body=entry?.body ?: normalized.body
                val fields=normalized.fields+mapOf("body" to body.replace("\r\n","\n"),"links" to normalized.body.removePrefix(body).replace("\r\n","\n"))
                require(put(note.id,Doc(path,raw,layout,note,fields))==null) { "重复 ID ${note.id}" }
            }
        }
    }

    fun plan(base:Notes,local:Notes,remote:Notes,choices:Map<String,Side> = emptyMap()):MergeResult {
        val old=docs(base); val ours=docs(local); val skipped=mutableMapOf<String,String>()
        val supported=remote.filter { (path,raw) -> try { layout(raw); true } catch(_:Unsupported) {
            val open=opening.find(raw)!!; val close=closing.find(raw,open.range.last+1)!!
            val lines=raw.substring(open.range.last+1,close.range.first).lines().filter { it.trimStart().startsWith("lt_id:") }
            val id=lines.singleOrNull()?.let { holdId.matchEntire(it)?.groupValues?.get(2) }
            require(id!=null && skipped.put(id,path)==null) { "$path: 不支持的 YAML，无法唯一确认 ID" }; false
        } }
        val theirs=docs(supported); require(skipped.keys.intersect(theirs.keys).isEmpty()) { "跳过的文件与其他笔记 ID 重复" }
        val heldBase=mutableMapOf<String,String>(); val heldLocal=mutableMapOf<String,String>()
        val conflicts=mutableListOf<SyncConflict>(); val output=linkedMapOf<String,String>(); val details=mutableListOf<String>()
        for((id,path) in skipped) {
            details+="$path · 跳过不支持的 YAML（保留双方和原基线）"
            require(listOfNotNull(old[id],ours[id]).all { it.note.attachments.isEmpty() }) { "$path: 无法安全核对已关联附件，请先处理 YAML" }
            old[id]?.let { heldBase[it.path]=it.raw }; ours[id]?.let { heldLocal["skip/$id"]=it.raw }
        }
        for(id in old.keys+ours.keys+theirs.keys) {
            if(id in skipped) continue
            val before=old[id]; val left=ours[id] ?: before; val right=theirs[id] ?: before
            val template=right ?: requireNotNull(left)
            val path=template.path
            require(path !in heldBase && path !in output && (path !in remote || theirs[id]?.path==path)) { "$path: 文件名被占用" }
            require(listOfNotNull(before,left,right).all { it.note.type==template.note.type }) { "$id: 类型发生变化" }
            fun choice(field:String,l:String,r:String):Side {
                val key="$id/$field"; conflicts+=SyncConflict(key,l,r); return choices[key] ?: Side.REMOTE
            }
            val changes=mutableMapOf<String,String>(); var body:String?=null
            var expected: Map<String,String>? = null
            if(left!=null && right!=null) {
                val deletion=left.deleted!=right.deleted && (before==null ||
                    left.deleted!=before.deleted && right.raw!=before.raw || right.deleted!=before.deleted && left.fields!=before.fields)
                val entire=if(deletion) choice("回收或编辑",left.raw,right.raw) else null
                val fields=right.fields.toMutableMap()
                for((key,value) in left.fields) {
                    val other=right.fields.getValue(key)
                    val selected=entire ?: when(val result=side(before?.fields?.get(key),value,other)) {
                        Side.CONFLICT -> choice(key,value,other); else -> result
                    }
                    if(selected==Side.LOCAL && value!=other) {
                        fields[key]=value; if(key!="body" && key!="links") changes[key]=value
                    }
                }
                if("lt_people" in changes && "lt_owner" in fields) changes["lt_owner"]=fields.getValue("lt_owner")
                expected=fields
                if(fields["body"]!=right.fields["body"] || fields["links"]!=right.fields["links"]) body=fields.getValue("body")+fields.getValue("links")
            }
            output[path]=if(changes.isEmpty() && body==null) template.raw else template.layout.render(changes,body)
            if (changes.isNotEmpty() || body!=null) {
                require(docs(mapOf(path to output.getValue(path))).getValue(id).fields==expected) { "$path: 合并内容回读不符" }
            }
            val action=buildList {
                if(theirs[id]==null) add("写入新文件") else if(output[path]!=right?.raw) add("更新目录")
                if(ours[id]==null) add("导入本机") else if(right!=null && right.fields!=left?.fields && right.fields!=before?.fields) add("目录有修改")
                if(before!=null && theirs[id]!=null && before.path!=path) add("按 ID 识别改名")
                if((left?.deleted==true || right?.deleted==true) && (left?.deleted!=before?.deleted || right?.deleted!=before?.deleted)) add("含回收标记")
            }; if(action.isNotEmpty()) details+="$path · ${action.joinToString("、")}"
        }
        return MergeResult(output,conflicts,details,heldBase,heldLocal)
    }
}
