package org.lifetimer.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun familyYears(label:String):Pair<Int,Int> {
    val date=Regex("^\\s*([0-9]{4})-[0-9]{2}(?:-[0-9]{2})?\\s*$").matchEntire(label)
    if(date!=null) return date.groupValues[1].toInt().let { it to it }
    val range=Regex("^\\s*([0-9]{1,4})\\s*年?\\s*[–至~—-]\\s*([0-9]{1,4})(?![0-9])").find(label)
    if(range!=null) return range.groupValues[1].toInt() to range.groupValues[2].toInt()
    val year=Regex("^\\s*([0-9]{1,4})(?![0-9])").find(label)?.groupValues?.get(1)?.toInt() ?: 0
    return year to year
}

@Composable internal fun FamilyShare(session:FamilySession,state:FamilyState,scene:RiverScene,art:RiverArt) {
    if(session.pending!=null) return
    var title by remember { mutableStateOf("") }; var label by remember { mutableStateOf(scene.era.ifBlank { "时间未定" }) }
    var recipient by remember { mutableStateOf(false) }; var draft by remember { mutableStateOf<FamilyDraft?>(null) }
    var busy by remember { mutableStateOf(false) }; var error by remember { mutableStateOf("") }; val scope=rememberCoroutineScope()
    Text("递给对方的固定版本",style=MaterialTheme.typography.titleMedium)
    val preview=draft
    if(preview!=null) {
        FamilyPreview(preview,state.peer) { session.send(state,preview) }
        TextButton(onClick={draft=null}) { Text("不发送，返回修改") }; return
    }
    Text("本机场景 · 第 ${scene.art().indexOf(art)+1} 版。不会附带正文、原照或生成描述。")
    FilterChip(selected=recipient,onClick={recipient=!recipient},label={Text("接收人：${state.peer}")})
    Field("分享标题",title) { title=it }; Field("展示时间",label) { label=it }
    val (start,end)=familyYears(label); Text(if(start==0) "将放入「时间未定」。" else if(start==end) "放在 $start 年的河面。" else "横跨 $start–$end 年。",color=Quiet)
    if(error.isNotEmpty()) Text(error,color=Ember)
    Button(enabled=!busy && recipient && familyText(title.trim(),60) && familyText(label.trim(),40) && start<=end,onClick={
        busy=true; error=""; val name=title.trim(); val whenText=label.trim()
        scope.launch { try { draft=withContext(Dispatchers.Default) { session.store.prepare(scene,art,state.link,name,whenText,start,end) } }
            catch(ex:CancellationException) { throw ex } catch(ex:Exception) { error="无法准备这一版画面，请检查原画及展示时间。" } finally { busy=false } }
    }) { Text(if(busy) "正在准备画面…" else "预览给对方的画") }
}

@Composable private fun FamilyPreview(draft:FamilyDraft,peer:String,retry:Boolean=false,send:()->Unit) {
    val work=draft.work
    var bitmap by remember(draft.work.id) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(draft.work.id) {
        bitmap=withContext(Dispatchers.Default) { runCatching { familyReceived(draft.body(),work.sha256,false) }.getOrNull() }
    }
    Text("对方看到的画面 · 接收人：$peer",style=MaterialTheme.typography.titleMedium)
    bitmap?.let { Image(it.asImageBitmap(),work.title,Modifier.fillMaxWidth().height(200.dp)) }
    Text(work.title,style=MaterialTheme.typography.titleLarge); Text("${work.dateLabel} · ${work.label}"); Text("第 ${draft.number} 版 · 分享后换封面不影响这一幅。对方已另存的副本无法收回。",color=Quiet)
    Button(enabled=bitmap!=null,onClick=send) { Text(if(retry) "重试同一笔" else "确认分享") }
}

@Composable internal fun FamilyRetry(session:FamilySession,state:FamilyState,draft:FamilyDraft) {
    Text("待核对的分享 · 尚未收到完成回执。刷新可查询原操作，重试不会创建另一份。",color=Ember)
    FamilyPreview(draft,state.peer,true) { session.send(state,draft) }
    var discard by remember { mutableStateOf(false) }; TextButton(onClick={discard=true}) { Text("放弃本机重试") }
    if(discard) FamilyConfirm("放弃重试","这不会收回可能已送达的作品。请在「我的分享」核对。",{discard=false}) {
        discard=false; session.act(state,"已放弃本机重试") { _,account -> withContext(Dispatchers.IO) { session.store.discard(account,draft) } }
    }
}
