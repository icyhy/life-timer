package org.lifetimer.app

import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeParseException

internal enum class HomeTheme(val label:String) { ORIGINAL("跟随原景"), HARBOR("等风靠岸") }
internal enum class Sail(val label:String) { CLAY("陶橙"), APRICOT("杏黄"), LAKE("湖蓝") }

internal data class EventStyle(val theme:HomeTheme=HomeTheme.ORIGINAL,val sail:Sail=Sail.CLAY,
    val light:Scene?=null,val lamp:Boolean=true) {
    fun scene(myScene:Scene)=if(theme==HomeTheme.ORIGINAL) myScene else light ?: myScene
    fun encode()="${theme.name}:${sail.name}:${light?.name.orEmpty()}:$lamp"

    companion object {
        fun decode(value:String):EventStyle? = runCatching {
            val fields=value.split(':'); require(fields.size==4)
            val light=fields[2].takeIf { it.isNotEmpty() }?.let(Scene::valueOf)
            require(light!=Scene.AUTO && light!=Scene.STATIC)
            EventStyle(HomeTheme.valueOf(fields[0]),Sail.valueOf(fields[1]),light,fields[3].toBooleanStrict())
        }.getOrNull()
    }
}

internal data class HarborFrame(val progress:Float,val lit:Boolean)

internal fun progressStart(text:String):LocalDate? = if(text.isBlank()) null else try {
    LocalDate.parse(text)
} catch(_:DateTimeParseException) { null }

internal fun harborFrame(target:CalendarEngine.Target,kind:String,state:String,start:LocalDate?,now:Instant,scene:Scene,lamp:Boolean):HarborFrame {
    val progress=target.progress(start,now)
    if(state!="active" || (kind!="日期" && kind!="时刻") || target.estimate || progress<0) return HarborFrame(0f,false)
    val daysLeft=target.first.toEpochDay()-now.atZone(target.zone).toLocalDate().toEpochDay()
    val evening=scene==Scene.DUSK || scene==Scene.NIGHT
    return HarborFrame(progress.toFloat(),lamp && (daysLeft==0L || (daysLeft==1L && evening)))
}
