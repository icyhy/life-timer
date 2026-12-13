package org.lifetimer.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import java.io.*
import java.time.LocalDate

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ArchiveButton(data:Snapshot,vm:LifeViewModel) {
    var exporting by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Pair<ReadBackup,BackupPreview>?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope=rememberCoroutineScope()
    val app=LocalContext.current.applicationContext
    val photos=File(app.filesDir,"photos")
    DisposableEffect(Unit) { onDispose { pending?.first?.close() } }
    val pick=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) scope.launch {
            loading=true; var staging:ReadBackup?=null
            try {
                val result=withContext(Dispatchers.IO) {
                    val backup=app.contentResolver.openInputStream(uri)?.use { BackupZip.read(it,app.cacheDir) } ?: error("无法读取备份")
                    staging=backup
                    val preview=BackupPreview.compare(data,backup,photos)
                    backup to preview.copy(errors=preview.errors+RestoreImages.errors(backup))
                }
                pending=result; staging=null
            } catch(ex:CancellationException) { throw ex }
            catch(ex:Exception) { problem=ex.message ?: "无法读取 ZIP" }
            finally { staging?.close(); loading=false }
        }
    }
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if(uri!=null) {
            exporting=true
            vm.write {
                try {
                    withContext(Dispatchers.IO) {
                        app.contentResolver.openOutputStream(uri,"wt")!!.use {
                            Archive.write(data,File(app.filesDir,"photos"),it)
                        }
                    }
                    vm.messages.emit("已导出笔记与照片")
                } finally { exporting=false }
            }
        }
    }
    Text("导出为 Markdown 笔记",color=Ink)
    Text("ZIP 包含所有档案、手记、照片和回收站内容，未加密。请选私密位置保存。",color=Quiet)
    OutlinedButton(enabled=!exporting && !loading,onClick={save.launch("人生计时器-${LocalDate.now()}.zip")}) {
        Text(if(exporting) "正在导出…" else "选择保存位置")
    }
    OutlinedButton(enabled=!loading && !exporting,onClick={pick.launch(arrayOf("application/zip","application/octet-stream","application/x-zip-compressed"))}) {
        Text(if(loading) "正在处理备份…" else "从备份恢复")
    }
    problem?.let { message -> AlertDialog(onDismissRequest={problem=null},title={Text("无法恢复")},
        text={Text("$message\n本次未导入任何记录。")},confirmButton={TextButton(onClick={problem=null}) { Text("关闭") }}) }
    pending?.let { (backup,preview) ->
        fun dismiss() { pending=null; backup.close() }
        AlertDialog(onDismissRequest=::dismiss,title={Text("恢复预览")},text={
            Column {
                Text("新增 ${preview.newIds.size} · 相同 ${preview.sameIds.size} · 冲突 ${preview.conflictIds.size} · 错误 ${preview.errors.size}")
                val records=backup.scan.data
                Text("人物 ${records.people.size} · 分类 ${records.tags.size} · 事件 ${records.events.size} · 手记 ${records.entries.size} · 统计 ${records.stats.size}")
                Text("照片 ${backup.photos.size} · 普通笔记（忽略）${backup.scan.ignored.size}")
                Text(if(backup.verified) "已核对 SHA-256 清单" else "旧版 ZIP：已核对 CRC，没有 SHA-256 清单")
                Text("只添加新记录。冲突保留本机版本，备份文件不变。")
                LazyColumn {
                    items(preview.errors) { Text("错误：${it.take(512)}",color=MaterialTheme.colorScheme.error) }
                    items(backup.scan.notes) { note ->
                        val status=when(note.id) { in preview.conflictIds->"冲突（跳过）"; in preview.sameIds->"相同"; else->"新增" }
                        Text("$status · ${note.path}\n${note.id}")
                    }
                }
            }
        },dismissButton={TextButton(onClick=::dismiss) { Text("关闭") }},confirmButton={
            Button(enabled=preview.errors.isEmpty() && preview.newIds.isNotEmpty(),onClick={
                if (loading || pending == null) return@Button
                pending=null; loading=true
                vm.write {
                    try {
                        vm.restoreBackup(backup,preview,photos)
                        vm.messages.emit("已新增 ${preview.newIds.size} 条记录，保留本机冲突项 ${preview.conflictIds.size} 条")
                    } finally { backup.close(); loading=false }
                }
            }) { Text("确认添加") }
        })
    }
}
