package org.lifetimer.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun Dated.harborFrame(now:Instant,scene:Scene,lamp:Boolean)=harborFrame(target,moment.kind,moment.state,
    progressStart(moment.start),now,scene,lamp)

@Composable
internal fun EventStyleButton(d:Dated,vm:LifeViewModel):Unit = key(d.moment.id) {
    val home by vm.home.state.collectAsStateWithLifecycle()
    val saved=remember(home.styles,d.moment.id) { home.styleFor(d.moment.id) }
    var open by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick={open=true}) { Text("首页样式　·　${saved.theme.label}　›") }
    if(open) {
        var encoded by rememberSaveable { mutableStateOf(saved.encode()) }
        val draft=remember(encoded) { EventStyle.decode(encoded) ?: EventStyle() }
        var saving by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf("") }
        val scope=rememberCoroutineScope()
        Dialog(onDismissRequest={if(!saving) open=false},properties=DialogProperties(usePlatformDefaultWidth=false)) {
            Surface(Modifier.fillMaxSize(),color=Paper) {
                Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal=18.dp)) {
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=12.dp),
                        verticalArrangement=Arrangement.spacedBy(4.dp)) {
                        Text("首页样式",fontSize=23.sp); Text(d.moment.title,color=Quiet)
                        Pick("风景",HomeTheme.entries.map { it.name to it.label },draft.theme.name) {
                            encoded=draft.copy(theme=HomeTheme.valueOf(it)).encode()
                        }
                        if(draft.theme==HomeTheme.HARBOR) {
                            Pick("帆色",Sail.entries.map { it.name to it.label },draft.sail.name) {
                                encoded=draft.copy(sail=Sail.valueOf(it)).encode()
                            }
                            Pick("光线",listOf("" to "跟随「我的」")+listOf(Scene.DAWN,Scene.DAY,Scene.DUSK,Scene.NIGHT).map { it.name to it.label },
                                draft.light?.name.orEmpty()) { encoded=draft.copy(light=it.takeIf(String::isNotEmpty)?.let(Scene::valueOf)).encode() }
                            HomeSwitch("码头迎船灯",draft.lamp) { encoded=draft.copy(lamp=it).encode() }
                        }
                        HarborPreview(d,draft,home.scene)
                        TextButton(enabled=!saving,onClick={encoded=EventStyle().encode()}) { Text("恢复默认") }
                    }
                    if(error.isNotEmpty()) Text(error,color=Ember)
                    Row(Modifier.fillMaxWidth().padding(vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(12.dp, androidx.compose.ui.Alignment.End)) {
                        OutlinedButton(enabled=!saving,onClick={open=false}) { Text("取消") }
                        Button(enabled=!saving,onClick={
                            saving=true
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { vm.home.update { it.withStyle(d.moment.id,draft) } }
                                    open=false
                                } catch(_:IOException) { error="未能保存，设置仍可重试。" }
                                finally { saving=false }
                            }
                        }) { Text("保存") }
                    }
                }
            }
        }
    }
}

@Composable
private fun HarborPreview(d:Dated,draft:EventStyle,myScene:Scene) {
    val local=LocalWallTime.current
    val scene=draft.scene(myScene.at(local))
    var stage by rememberSaveable { mutableStateOf("now") }
    val original=draft.theme==HomeTheme.ORIGINAL
    val sample=!original && stage!="now"
    if(!original) Pick("预览日期",listOf("now" to "本事件 · 此刻","-4" to "示例 · 航程中段","-1" to "示例 · 前一天",
        "0" to "示例 · 当天","1" to "示例 · 次日"),stage) { stage=it }
    val frame=when {
        original -> null
        !sample -> d.harborFrame(local.toInstant(),scene,draft.lamp)
        else -> {
            val goal=remember(d.target.zone) { CalendarEngine.resolve("日期","2026-06-15","",d.target.zone.id,false,null,null) }
            val now=goal.first.plusDays(stage.toLong()).atStartOfDay(goal.zone).toInstant()
            harborFrame(goal,"日期","active",goal.first.minusDays(8),now,scene,draft.lamp)
        }
    }
    val past=if(sample) stage=="1" else d.phase==CalendarEngine.Phase.PAST
    Box(Modifier.fillMaxWidth().height(140.dp).clipToBounds()) { Lake(past,scene,true,frame,draft.sail) }
    if(frame!=null) {
        val boat=when(frame.progress) { 0f -> "远处静泊"; 1f -> "已停靠"; else -> "航程 %.1f%%".format(frame.progress*100) }
        Text("${if(sample) "示例" else "本事件"} · ${scene.label} · $boat · ${if(frame.lit) "灯亮" else "灯熄"}",color=Ink)
        Text("明确的日期或时刻设有有效起点才会启航。前一天黄昏、星夜迎船灯亮，当天留灯，次日熄灯静泊。",color=Quiet)
    }
}
