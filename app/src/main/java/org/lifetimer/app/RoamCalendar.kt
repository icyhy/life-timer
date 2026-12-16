package org.lifetimer.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.*
import java.time.*

@Composable
internal fun RoamCalendar(data:Snapshot,day:LocalDate,today:LocalDate,now:Instant,onDay:(LocalDate)->Unit) {
    val events=remember(data) {
        data.events.filter { it.state=="active" }.mapNotNull { moment ->
            runCatching { moment to data.target(moment) }.getOrNull()
        }
    }
    val matches=remember(events,day) { events.filter { it.second.onRoamDay(day) } }
    val month=YearMonth.from(day)
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("日历手札",color=Ember,style=MaterialTheme.typography.labelLarge)
        Text("${day.year} 年 ${day.monthValue} 月",fontFamily=FontFamily.Serif,style=MaterialTheme.typography.headlineMedium)
        ActionRow {
            for((label,months) in listOf("上一年" to -12L,"上个月" to -1L,"今天" to 0L,"下个月" to 1L,"下一年" to 12L)) {
                val next=if(months==0L) today else day.plusMonths(months)
                TextButton(onClick={ onDay(next) },enabled=next.year in 1..9999) { Text(label) }
            }
        }
        Surface(color=Mist.copy(alpha=.55f),shape=MaterialTheme.shapes.large) {
            RoamMonth(month,day,onDay) { date -> events.any { it.second.onRoamDay(date) } }
        }
        Text("圆点表示当天有事件，日期按事件所在地计算。",color=Quiet,style=MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        val period=when { day<today -> "过去"; day>today -> "未来"; else -> "今天" }
        Text("$period  /  $day",color=Ember)
        if(matches.isEmpty()) Text("这一天没有事件。",color=Quiet)
        for((moment,target) in matches) {
            Text(moment.title,fontFamily=FontFamily.Serif,style=MaterialTheme.typography.titleLarge)
            Text(target.roamLabel(now),color=Quiet)
            for(person in data.people.filter { moment.involves(it.id) }) {
                Text("${person.name} · 当天${roamAge(person.birth,day)}")
            }
            HorizontalDivider()
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun RoamMonth(month:YearMonth,selected:LocalDate,onDay:(LocalDate)->Unit,marked:(LocalDate)->Boolean) {
    val weekdays="一二三四五六日"
    val offset=month.atDay(1).dayOfWeek.value-1
    BoxWithConstraints(Modifier.fillMaxWidth().padding(4.dp)) {
        val compact=maxWidth/7 < (32*LocalDensity.current.fontScale).dp
        FlowRow(Modifier.fillMaxWidth(),maxItemsInEachRow=7) {
            if(!compact) {
                for(label in weekdays) Box(Modifier.weight(1f).heightIn(min=32.dp),contentAlignment=Alignment.Center) { Text("$label",color=Quiet) }
            }
            val slots=if(compact) month.lengthOfMonth() else ((offset+month.lengthOfMonth()+6)/7)*7
            for(slot in 0 until slots) {
                val number=slot+1-(if(compact) 0 else offset)
                val cell=if(compact) Modifier else Modifier.weight(1f)
                if(number !in 1..month.lengthOfMonth()) { Spacer(cell); continue }
                val date=month.atDay(number)
                val chosen=date==selected
                val hasEvents=marked(date)
                val weekday=weekdays[date.dayOfWeek.value-1]
                Column(cell.background(if(chosen) Ink else androidx.compose.ui.graphics.Color.Transparent,MaterialTheme.shapes.medium)
                    .selectable(selected=chosen,onClick={onDay(date)}).semantics {
                        contentDescription="$date 星期$weekday"+(if(hasEvents) "，有事件" else "")+(if(chosen) "，已选中" else "")
                    }.heightIn(min=48.dp).padding(horizontal=2.dp),horizontalAlignment=Alignment.CenterHorizontally,
                    verticalArrangement=Arrangement.Center) {
                    Text(if(compact) "$number 周$weekday" else "$number",color=if(chosen) Paper else Ink)
                    if(hasEvents) Spacer(Modifier.size(4.dp).background(if(chosen) Paper else Ember,MaterialTheme.shapes.small))
                }
            }
        }
    }
}
