package org.lifetimer.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun SyncButton(binding:SyncBinding) {
    val scope=rememberCoroutineScope(); var selected by remember { mutableStateOf(binding.selected) }
    var pending by remember { mutableStateOf<SyncTicket?>(null) }; var busy by remember { mutableStateOf(false) }
    var record by remember { mutableStateOf<SyncRecord?>(null) }
    var status by remember { mutableStateOf("") }; val choices=remember { mutableStateMapOf<String,Side>() }
    fun preview(uri:Uri) {
        busy=true; status="正在只读扫描…"; choices.clear(); pending=null
        scope.launch {
            try { pending=binding.session(uri).preview(); status="" }
            catch(ex:CancellationException) { throw ex } catch(ex:Exception) { status="未同步：${ex.message}" }
            finally { busy=false }
        }
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if(uri!=null) try { binding.bind(uri); selected=uri; preview(uri) } catch(ex:Exception) { status="无法绑定：${ex.message}" }
    }
    HorizontalDivider(); Text("Obsidian 本地目录 · 手动同步")
    Text("仅选择专属的「人生计时器」子目录，不要选整个 Vault。笔记和原图未加密。选择后先预览，不自动写入。",color=Quiet)
    OutlinedButton(enabled=!busy,onClick={ try { picker.launch(null) } catch(ex:Exception) { status="无法打开系统目录选择器" } }) { Text("选择本地子目录") }
    selected?.let { uri -> Text(android.provider.DocumentsContract.getTreeDocumentId(uri),color=Quiet)
        OutlinedButton(enabled=!busy,onClick={preview(uri)}) { Text("只读预览差异") }
        TextButton(enabled=!busy,onClick={ scope.launch {
            try { record=binding.session(uri).record(); if(record==null) status="没有暂存或冲突副本" }
            catch(ex:Exception) { status="无法读取暂存：${ex.message}" }
        } }) { Text("查看暂存或最近冲突副本") } }
    if(status.isNotEmpty()) Text(status)
    record?.let { saved -> AlertDialog(onDismissRequest={record=null},title={Text(if(saved.pending) "未完成的同步" else "上次保留的副本")},text={
        LazyColumn {
            item { Text("以下是确认时的笔记，可长按复制。若系统文件只写了一部分，请先另存现有内容，再人工核对。退出暂存不会撤销已写文件，不改 Room 或旧基线。") }
            for((key,label) in listOf("original" to "目录原文","local" to "本机原文","target" to "预期结果")) {
                items(saved.state[key].orEmpty().toList()) { (path,text) -> Text("$label · $path"); SelectionContainer { Text(text) } }
            }
        }
    },dismissButton={TextButton(onClick={record=null}) { Text("关闭") }},confirmButton={ if(saved.pending) TextButton(onClick={
        record=null; val uri=requireNotNull(selected); busy=true
        scope.launch { try { binding.session(uri).leavePending(saved); status="已保留副本并退出暂存，请重新只读预览。" }
            catch(ex:Exception) { status="未能退出暂存：${ex.message}" } finally { busy=false } }
    }) { Text("保留副本并退出暂存") } }) }
    pending?.let { seen -> AlertDialog(onDismissRequest={pending=null},title={Text(if(seen.recovering) "未完成同步 · 恢复预览" else "本地同步预览")},text={
        LazyColumn {
            item { Text("目标 ${seen.plan.notes.size} 篇 · 冲突 ${seen.plan.conflicts.size} 处\n附件：本机 ${seen.before.localMedia.size} · 目录 ${seen.before.remoteMedia.size}") }
            if(seen.recovering) item { Text("已核对暂存前后版本。确认后补完剩余写入，再更新基线。") }
            items(seen.plan.details) { Text(it) }
            items(seen.plan.conflicts) { conflict ->
                Text(conflict.key); Text("本机：${conflict.local}"); TextButton(onClick={choices[conflict.key]=Side.LOCAL}) { Text(if(choices[conflict.key]==Side.LOCAL) "✓ 已选本机" else "采用本机") }
                Text("目录：${conflict.remote}"); TextButton(onClick={choices[conflict.key]=Side.REMOTE}) { Text(if(choices[conflict.key]==Side.REMOTE) "✓ 已选目录" else "采用目录") }
            }
        }
    },dismissButton={TextButton(onClick={pending=null}) { Text("取消") }},confirmButton={
        TextButton(enabled=seen.plan.conflicts.all { it.key in choices },onClick={
            val uri=requireNotNull(selected); val picked=choices.toMap(); pending=null; busy=true; status="正在校验并同步…"
            scope.launch {
                try { binding.session(uri).confirm(seen,picked); status="双向回读完成，已保存共同基线。" }
                catch(ex:CancellationException) { throw ex } catch(ex:Exception) { status="未完成：${ex.message}。请重新预览。" }
                finally { busy=false }
            }
        }) { Text("确认手动同步") }
    }) }
}
