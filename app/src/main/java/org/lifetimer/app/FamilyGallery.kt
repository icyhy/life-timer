package org.lifetimer.app

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

internal data class FamilyWork(val id:String,val title:String,val kind:String,val whenText:String,val start:Int,val end:Int,val sha256:String) {
    val label get()=(if(kind=="dream") "梦想" else "回忆")+" · AI 画作"
    val dateLabel get()=if(start>0 && end>start && !(whenText.contains(start.toString()) && whenText.contains(end.toString()))) "$whenText · $start–$end 年" else whenText
    fun visible(year:Int,undated:Boolean)=if(undated) start==0 else start>0 && year in start..end
}

private val pier=FamilyWork("pier","等末班船","memory","1998 年夏天",1998,1998,"")
private val rain=FamilyWork("rain","到家前下了雨","memory","1998 年夏",1998,1998,"")

@Composable internal fun FamilyDemo(close:()->Unit) {
    FamilyGallery("虚构双河","阿禾","小岚",listOf(pier,pier.copy(id="early",title="还没建桥的几年",whenText="1995–1997",start=1995,end=1997)),
        listOf(rain,pier.copy(id="dream",title="如果我也在船上",kind="dream"),rain.copy(id="later",title="未寄出的雨景",whenText="时间未定",start=0,end=0)),close,initialYear=1998) { work,_,_,modifier ->
        Image(painterResource(if(work.id in listOf("rain","later")) R.drawable.family_rain else R.drawable.family_pier),work.title,modifier,contentScale=ContentScale.Fit)
    }
}

@Composable internal fun FamilyGallery(title:String,me:String,peer:String,sent:List<FamilyWork>,received:List<FamilyWork>,close:()->Unit,
    initialYear:Int?=null, picture:@Composable (FamilyWork,Boolean,Boolean,Modifier)->Unit) {
    val years=(sent+received).flatMap { listOf(it.start,it.end) }.filter { it>0 }.distinct().sorted()
    var year by rememberSaveable { mutableIntStateOf(initialYear ?: years.firstOrNull() ?: java.time.Year.now().value) }
    var undated by rememberSaveable { mutableStateOf(false) }; var selected by remember { mutableStateOf<Pair<Boolean,String>?>(null) }
    val detail=selected?.let { (own,id) -> (if(own) sent else received).find { it.id==id } }
    if(detail!=null) {
        BackHandler { selected=null }; Form(detail.title,{selected=null}) { Text("${if(selected?.first==true) me else peer} · ${detail.label}"); Text(detail.dateLabel); picture(detail,selected?.first==true,true,Modifier.fillMaxWidth().height(300.dp)) }; return
    }
    val landscape=LocalConfiguration.current.orientation==Configuration.ORIENTATION_LANDSCAPE
    Column(Modifier.fillMaxSize().padding(horizontal=12.dp)) {
        Header("$title · ${if(undated) "时间未定" else "$year 年"}",close)
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(onClick={undated=false;year=(year-1).coerceAtLeast(1)}) { Text("上一年") }; TextButton(onClick={undated=false;year=(year+1).coerceAtMost(9999)}) { Text("下一年") }
            TextButton(onClick={undated=!undated}) { Text(if(undated) "回到年份" else "时间未定") }
            years.forEach { target -> TextButton(onClick={undated=false;year=target}) { Text("$target") } }
        }
        val lane:@Composable (Boolean,Modifier)->Unit={ own,modifier ->
            val heading=if(own) me else peer
            Column(modifier.fillMaxSize().padding(3.dp).background(if(own) Color(0xfff4ede0) else Color(0xffe3efec),RoundedCornerShape(16.dp)).testTag(if(own) "family-mine" else "family-peer").pointerInput(undated) {
                var distance=0f; val step=72.dp.toPx()
                detectHorizontalDragGestures(onDragStart={distance=0f}) { change,delta ->
                    change.consume(); distance+=delta
                    if(!undated && kotlin.math.abs(distance)>=step) { val steps=(distance/step).toInt(); year=(year-steps).coerceIn(1,9999);distance-=steps*step }
                }
            }.padding(8.dp)) {
                Text("$heading 的河 · ${if(undated) "时间未定" else "$year 年"}",style=MaterialTheme.typography.titleMedium)
                val works=(if(own) sent else received).filter { it.visible(year,undated) }
                if(works.isEmpty()) Text("这里还没有展示的画",Modifier.padding(12.dp),color=Quiet)
                LazyColumn(verticalArrangement=Arrangement.spacedBy(6.dp)) { items(works,key={it.id}) { work ->
                    Card(onClick={selected=own to work.id},modifier=Modifier.fillMaxWidth()) { Row(Modifier.padding(6.dp)) {
                        picture(work,own,false,Modifier.width(110.dp).height(78.dp)); Column(Modifier.padding(start=10.dp)) { Text(work.title,style=MaterialTheme.typography.titleMedium); Text(work.dateLabel); Text(work.label,style=MaterialTheme.typography.labelMedium) }
                    } }
                } }
            }
        }
        if(landscape) Row { lane(true,Modifier.weight(1f)); lane(false,Modifier.weight(1f)) }
        else Column { lane(true,Modifier.weight(1f)); lane(false,Modifier.weight(1f)) }
    }
}
