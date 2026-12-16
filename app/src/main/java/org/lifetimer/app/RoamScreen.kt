package org.lifetimer.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate

@Composable
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
internal fun RoamScreen(data:Snapshot,vm:LifeViewModel,saves:RoamSaves,close:()->Unit) {
    val wallTime=LocalWallTime.current
    val today=wallTime.toLocalDate()
    var selected by rememberSaveable { mutableStateOf(today.toString()) }
    val day=LocalDate.parse(selected)
    val calendarScroll=rememberLazyListState()
    val dreamScroll=rememberLazyListState()
    val riverState=rememberSaveableStateHolder()
    LaunchedEffect(data.dreams,saves.completed) { saves.reconcile(data.dreams) }
    var editId by rememberSaveable { mutableStateOf("") }
    if(editId.isNotEmpty()) {
        val source=data.dreams.find { it.id==editId && !it.deleted }
        if(source==null) { LaunchedEffect(editId) { editId="" }; return }
        key(editId) { RoamDreamEditor(source,data,vm,saves) { editId="" } }
        return
    }
    var lake by rememberSaveable { mutableStateOf("") }
    var exampleStyle by rememberSaveable { mutableStateOf(retirementExample.style) }
    var exampleLight by rememberSaveable { mutableStateOf(retirementExample.light) }
    var exampleStill by rememberSaveable { mutableStateOf(retirementExample.still) }
    val example=lake==retirementExample.id
    val visiting=if(example) retirementExample.copy(style=exampleStyle,light=exampleLight,still=exampleStill)
        else data.dreams.find { it.id==lake && !it.deleted }?.let { saves.display(it) }
    if(visiting!=null) {
        val home by vm.home.state.collectAsStateWithLifecycle()
        DreamLake(visiting,home.still,onChange={ next ->
            if(example) {
                if(next.style!=visiting.style) exampleStyle=next.style
                if(next.light!=visiting.light) exampleLight=next.light
                if(next.still!=visiting.still) exampleStill=next.still
            } else saves.changeScene(vm,visiting,next)
        },onExit={lake=""})
        return
    }
    Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId=true }) {
        riverState.SaveableStateProvider("river") {
            RiverScreen(data,vm,close,
                calendar={ back, scenes, open ->
                    LazyColumn(state=calendarScroll,contentPadding=PaddingValues(16.dp),
                        verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        item { Header("日历",back) }
                        item { RoamCalendar(data,day,today,wallTime.toInstant()) { selected=it.toString() } }
                        val matches=scenes.filter { it.kind=="梦想" && it.era==selected }
                        if(matches.isNotEmpty()) item { Text("这一天的梦想 · 想象",color=Ember) }
                        items(matches,key={it.id}) { scene ->
                            OutlinedCard(onClick={open(scene.id)},modifier=Modifier.fillMaxWidth()) {
                                Text(scene.title,Modifier.padding(16.dp),style=MaterialTheme.typography.titleLarge)
                            }
                        }
                    }
                },
                example={ back -> Form("湖边示例",back) { RoamExample(open={ lake=retirementExample.id }) } },
                originals={ back, originals, title ->
                    LazyColumn(state=dreamScroll,contentPadding=PaddingValues(16.dp),
                        verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        item { Header(title,back); Text(dreamBackupNote,color=Quiet) }
                        if(originals.isEmpty()) item { Text("回收站是空的。",color=Quiet) }
                        items(originals,key={it.id}) { dream ->
                            RoamDreamCard(dream,today,data.byId[dream.eventId],!saves.saving,{lake=dream.id}) {
                                if(!dream.deleted) TextButton(enabled=!saves.saving,onClick={editId=dream.id}) { Text("编辑原稿") }
                                TextButton(enabled=!saves.saving,onClick={saves.save(vm,dream.copy(deleted=!dream.deleted))}) {
                                    Text(if(dream.deleted) "恢复" else "移入回收站")
                                }
                            }
                        }
                    }
                })
        }
    }
}
