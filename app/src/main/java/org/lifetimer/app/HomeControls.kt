package org.lifetimer.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun HomeSwitch(label:String,checked:Boolean,change:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked,role=Role.Switch,onValueChange=change).heightIn(min=48.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f).padding(end=8.dp)); Switch(checked=checked,onCheckedChange=null)
    }
}

@Composable
internal fun HomeSettings(vm:LifeViewModel) {
    val home by vm.home.state.collectAsStateWithLifecycle()
    Text("时光湖景",fontSize=19.sp)
    Pick("湖景",Scene.entries.map { it.name to it.label },home.scene.name) { value ->
        vm.changeHome { it.copy(scene=Scene.valueOf(value)) }
    }
    val local=LocalWallTime.current
    val scene=remember(home.scene,local.hour) { home.scene.at(local) }
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        for(past in listOf(true,false)) Column(Modifier.weight(1f)) {
            Box(Modifier.fillMaxWidth().height(84.dp)) { Lake(past,scene,true) }
            Text((if(past) "过去" else "未来")+" · "+scene.label,color=Quiet)
        }
    }
    HomeSwitch("减少动态 · 不显示水纹",home.still) { still -> vm.changeHome { it.copy(still=still) } }
    HorizontalDivider()
    HomeSwitch("首页回忆",home.enabled) { enabled -> vm.changeHome { it.copy(enabled=enabled) } }
    Text("默认关闭。在事件详情中逐条选入旧手记或已发生的里程碑。关闭后保留本机选择，不会展示原文。",color=Quiet)
}

@Composable
internal fun MemoryPermission(source:MemorySource?,vm:LifeViewModel) {
    if(source==null) return
    val home by vm.home.state.collectAsStateWithLifecycle()
    HomeSwitch("允许这条${source.kind}在首页出现",home.allowed(source.ref)) { vm.allowMemory(source,it) }
}

@Composable
internal fun ClockMemory(data:Snapshot,owner:String,day:LocalDate,home:HomePrefs,vm:LifeViewModel,night:Boolean,readingHash:String,read:(String)->Unit) {
    val sources=remember(data,owner,day) { data.memories(owner,day) }
    val source=remember(sources,home,day) {
        val selected=home.pick(sources.map { it.ref },day.toEpochDay())
        sources.find { it.ref==selected }
    } ?: return
    key(source.ref,day) {
        var hiding by remember { mutableStateOf(false) }
        var visible by remember { mutableStateOf(false) }
        if(!hiding) {
            LaunchedEffect(visible) {
                if(visible) try {
                    withContext(Dispatchers.IO) { vm.home.update { it.seen(source.ref,day.toEpochDay()) } }
                } catch(ex:java.io.IOException) { hiding=true; vm.messages.emit("未能保存展示日期，本次已隐藏。") }
            }
            val ink=if(night) Paper else Ink
            val brief=remember(source) { if(source.kind=="手记") source.body.trimStart().lineSequence().first() else source.title }
            val dateLabel="${source.date}　·　${source.kind}"
            Column(Modifier.background((if(night) Ink else Paper).copy(alpha=.93f),RoundedCornerShape(14.dp))
                .clickable(onClickLabel="阅读原文") { read(source.ref.hash) }.onGloballyPositioned { visible=!it.boundsInWindow().isEmpty }
                .padding(horizontal=14.dp,vertical=8.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                Text(brief,color=ink,fontFamily=FontFamily.Serif,maxLines=1,overflow=TextOverflow.Ellipsis,textAlign=TextAlign.Center)
                Text("$dateLabel　›",color=ink,fontSize=13.sp)
            }
            if(readingHash==source.ref.hash) AlertDialog(onDismissRequest={read("")},title={Text("${source.kind}原文")},text={
                Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    Text(source.title,fontSize=20.sp); Text(dateLabel,color=Quiet)
                    if(source.body.isNotBlank()) Text(source.body)
                    if(source.kind=="手记") data.entries.find { it.id==source.id }?.images()?.forEach { Photo(it.id,it.caption) }
                }
            },confirmButton={TextButton(onClick={read("")}) { Text("回到时光") }},dismissButton={
                TextButton(onClick={hiding=true;read("");vm.allowMemory(source,false)}) { Text("隐藏这条") }
            })
        }
    }
}
