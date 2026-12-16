package org.lifetimer.app

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.LocalDate

@Entity
data class Dream(
    @PrimaryKey val id:String=uid(), val title:String="", val date:String="", val diary:String="",
    val eventId:String="", val deleted:Boolean=false, val style:String="paint", val light:String="day",
    val still:Boolean=false, val album:String="", val source:String="", val contentType:String="imagination",
    val generationNote:String=""
)

fun Dream.photoIds():List<String> {
    if(album.isEmpty()) return emptyList()
    require(album.length<=32*129) { "照片清单过长" }
    return album.split(',').also { ids ->
        require(ids.size<=32 && ids==ids.distinct()) { "每个梦境最多 32 张不重复的照片" }
        ids.forEach { AlbumImage(it) }
    }
}

internal fun Dream.validate() {
    require(id.matches(Regex("[\\p{L}\\p{N}_-]{1,128}"))) { "梦境 ID 无效" }
    require(style in setOf("paint","flat") && light in setOf("day","auto","dawn","dusk","night")) { "梦境画风或光线无效" }
    require(contentType in setOf("imagination","user_original","generated")) { "梦境内容类型无效" }
    if(date.isNotEmpty()) require(LocalDate.parse(date).toString()==date) { "梦境日期无效" }
    photoIds()
}
