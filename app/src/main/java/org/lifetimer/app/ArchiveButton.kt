package org.lifetimer.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import java.io.*
import java.time.LocalDate
import java.time.Instant
import java.time.format.DateTimeFormatter

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ArchiveButton(data:Snapshot,vm:LifeViewModel) {
    var exporting by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Pair<ReadBackup,BackupPreview>?>(null) }
    var problem by vm.backupProblem
    val scope=rememberCoroutineScope()
    val app=LocalContext.current.applicationContext
    val photos=File(app.filesDir,"photos")
    val exportedAt by vm.lastExport.collectAsState()
    DisposableEffect(Unit) { onDispose { pending?.first?.close() } }
    val pick=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) scope.launch {
            loading=true; var staging:ReadBackup?=null
            try {
                val result=withContext(Dispatchers.IO) {
                    val backup=app.contentResolver.openInputStream(app.pickedDocument(uri))?.use { input ->
                        BackupZip.read(input,app.cacheDir).also { staging=it }
                    } ?: error("无法读取备份")
                    val preview=BackupPreview.compare(data,backup,photos)
                    backup to preview.copy(errors=preview.errors+RestoreImages.errors(backup))
                }
                pending=result; staging=null
            } catch(ex:CancellationException) { throw ex }
            catch(ex:Exception) { problem="无法读取备份：${ex.message.orEmpty()}。请选择原始 ZIP，检查读取权限、文件完整性和可用空间。" }
            finally { staging?.close(); loading=false }
        }
    }
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if(uri!=null) {
            exporting=true
            vm.write {
                try {
                    vm.exportBackup(uri)
                    vm.messages.emit("已导出笔记与照片")
                } catch(ex:CancellationException) { throw ex }
                catch(ex:Exception) { problem="导出未确认：${ex.message.orEmpty()}。请检查写入权限和剩余空间，换一个新文件重试；不要使用不完整的 ZIP。" }
                finally { exporting=false }
            }
        }
    }
    Text("导出为 Markdown 笔记",color=Ink)
    Text("最近成功导出："+if(exportedAt==0L) "暂无记录" else Instant.ofEpochMilli(exportedAt).atZone(LocalWallTime.current.zone)
        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z")),color=Quiet)
    Text("ZIP 包含所有档案、手记、照片和回收站内容，未加密。请选私密位置保存。",color=Quiet)
    OutlinedButton(enabled=!exporting && !loading,onClick={try { save.launch("人生计时器-${LocalDate.now()}.zip") }
        catch(ex:android.content.ActivityNotFoundException) { problem="无法选择保存位置，请启用系统文件选择器。" }}) {
        Text(if(exporting) "正在导出…" else "选择保存位置")
    }
    OutlinedButton(enabled=!loading && !exporting,onClick={try { pick.launch(arrayOf("application/zip","application/octet-stream","application/x-zip-compressed")) }
        catch(ex:android.content.ActivityNotFoundException) { problem="无法打开备份，请启用系统文件选择器。" }}) {
        Text(if(loading) "正在处理备份…" else "从备份恢复")
    }
    problem?.let { message -> AlertDialog(onDismissRequest={problem=null},title={Text("备份操作未完成")},
        text={Text(message)},confirmButton={TextButton(onClick={problem=null}) { Text("关闭") }}) }
    pending?.let { (backup,preview) ->
        fun dismiss() { pending=null; backup.close() }
        AlertDialog(onDismissRequest=::dismiss,title={Text("恢复预览")},text={
            LazyColumn {
                item {
                    Text("新增 ${preview.newIds.size} · 相同 ${preview.sameIds.size} · 冲突 ${preview.conflictIds.size} · 错误 ${preview.errors.size}")
                    val records=backup.scan.data
                    Text("人物 ${records.people.size} · 分类 ${records.tags.size} · 事件 ${records.events.size} · 手记 ${records.entries.size} · 统计 ${records.stats.size} · 梦境 ${records.dreams.size}")
                    Text("照片 ${backup.photos.size} · 普通笔记（忽略）${backup.scan.ignored.size}")
                    Text("私人长河 ${records.scenes.size} · AI 版本 ${records.scenes.sumOf { it.art().size }}（不恢复凭据或绘图任务）")
                    Text(if(backup.verified) "已核对 SHA-256 清单" else "旧版 ZIP：已核对 CRC，没有 SHA-256 清单")
                    Text("只添加新记录。冲突保留本机版本，备份文件不变。")
                }
                items(preview.errors) { Text("错误：${it.take(512)}",color=MaterialTheme.colorScheme.error) }
                items(backup.scan.notes) { note ->
                    val status=when(note.id) { in preview.conflictIds->"冲突（跳过）"; in preview.sameIds->"相同"; else->"新增" }
                    Text("$status · ${note.path}\n${note.id}")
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
                    } catch(ex:CancellationException) { throw ex }
                    catch(ex:Exception) { problem="无法恢复：${ex.message.orEmpty()}。请检查本机空间，重新选择备份并核对预览。" }
                    finally { backup.close(); loading=false }
                }
            }) { Text("确认添加") }
        })
    }
}
