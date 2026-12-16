package org.lifetimer.app

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.LocalDate
import java.util.Base64
import java.util.UUID

internal fun pack(vararg fields:String)=fields.joinToString(".") { Base64.getUrlEncoder().withoutPadding().encodeToString(it.toByteArray()) }
internal fun unpack(text:String,count:Int)=text.split('.').also { require(it.size==count) }.map {
    Base64.getUrlDecoder().decode(it).decodeToString(throwOnInvalidSequence=true)
}
internal val riverId=Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
internal val imageHash=Regex("[0-9a-f]{64}")
internal const val maxDrawingBytes=8388608
internal data class RiverArt(val version:String,val hash:String,val bytes:Int,val prompt:String,val agent:String,val provider:String,
    val style:String,val aspect:String,val view:String,val policy:String) {
    init {
        require(riverId.matches(version) && imageHash.matches(hash) && bytes in 1..maxDrawingBytes)
        require(prompt.isNotBlank() && prompt.codePointCount(0,prompt.length)<=3000 && listOf(agent,provider,policy).all { it.isNotBlank() && it.length<=4096 })
        require(style in listOf("healing","minimal") && aspect in listOf("landscape","portrait") && view in listOf("first","wide"))
    }
    fun encoded()=pack(version,hash,bytes.toString(),prompt,agent,provider,style,aspect,view,policy)
    companion object { fun read(text:String)=unpack(text,10).let { RiverArt(it[0],it[1],it[2].toInt(),it[3],it[4],it[5],it[6],it[7],it[8],it[9]) } }
}

@Entity
data class RiverScene(@PrimaryKey val id:String=uid(),val kind:String="回忆",val title:String="",val story:String="",
    val era:String="",val origin:String="",val sourceId:String="",val journal:String="",val album:String="",
    val versions:String="",val cover:String="",val created:Long=System.currentTimeMillis(),val hidden:Boolean=false,val ownerId:String="self") {
    internal fun art()=if(versions.isEmpty()) emptyList() else versions.lines().map(RiverArt::read)
    internal fun photos()=if(album.isEmpty()) emptyList() else album.split(',').also { ids ->
        require(ids.size<=32 && ids.distinct()==ids); ids.forEach { AlbumImage(it) }
    }
    internal fun validate() {
        require(ownerId=="self") { "仅支持当前用户的私人场景" }
        require(riverId.matches(id) && kind in listOf("回忆","梦想") && title.isNotBlank() && title.length<=256 && story.length<=64000) { "标题或正文超长" }
        require(validEra(era)) { "请用年份、日期、年份与季节，或简短的人生阶段" }
        require(origin in listOf("","entry","dream") && (origin.isEmpty()==sourceId.isEmpty()) && created>=0)
        require(origin.isEmpty() || id==sourceKey(origin,sourceId)); photos()
        val works=art(); require(works.size<=32 && works.distinctBy { it.version }.size==works.size && (cover.isEmpty() || works.any { it.version==cover })) { "画面版本或封面引用无效" }
    }
}

internal fun validEra(era:String):Boolean {
    if(era.isEmpty()) return true
    if(era.length>32 || era!=era.trim() || era.any(Char::isISOControl)) return false
    if(!era.first().isDigit()) return true
    val years=Regex("([0-9]{4}) *[–至~-] *([0-9]{4})").matchEntire(era)
    if(years!=null) return years.groupValues[1].toInt() in 1..years.groupValues[2].toInt()
    if(era.length==7 && era[4]=='-') return runCatching { java.time.YearMonth.parse(era).year in 1..9999 }.getOrDefault(false)
    return era.matches(Regex("(?!0000)[0-9]{4}( *年)?([ ·]*[春夏秋冬](天|季)?)?")) ||
        runCatching { LocalDate.parse(era).year in 1..9999 }.getOrDefault(false)
}
internal fun sourceKey(type:String,id:String)=UUID.nameUUIDFromBytes("lifetimer:$type:$id".toByteArray()).toString()
internal fun Snapshot.river():List<RiverScene> {
    val overlays=scenes.associateBy { it.id }
    val records=buildList {
        addAll(scenes.filter { it.origin.isEmpty() })
        for(entry in entries) if(!entry.deleted && byId[entry.momentId]?.state=="active") {
            val key=sourceKey("entry",entry.id)
            add(overlays[key] ?: RiverScene(key,"回忆",byId.getValue(entry.momentId).title,entry.body,entry.date,"entry",entry.id,
                entry.id,entry.images().joinToString(",") { it.id },created=0))
        }
        for(dream in dreams) if(!dream.deleted) {
            val key=sourceKey("dream",dream.id)
            add(overlays[key] ?: RiverScene(key,"梦想",dream.title,dream.diary,dream.date,"dream",dream.id,album=dream.album,created=0))
        }
    }
    return records.filterNot { it.hidden }.sortedWith(compareBy({ if(it.era.isEmpty()) 2 else if(it.era.first().isDigit()) 0 else 1 },{it.era},{it.created},{it.id}))
}