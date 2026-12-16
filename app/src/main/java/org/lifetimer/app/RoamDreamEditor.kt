package org.lifetimer.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier

private object RoamPhotoPicker : ActivityResultContracts.OpenMultipleDocuments() {
    override fun createIntent(context:Context,input:Array<String>) =
        super.createIntent(context,input).putExtra(Intent.EXTRA_LOCAL_ONLY,true)
}

@Composable
internal fun RoamDreamEditor(source:Dream,data:Snapshot,vm:LifeViewModel,saves:RoamSaves,close:()->Unit) {
    var title by rememberSaveable { mutableStateOf(source.title) }
    var date by rememberSaveable { mutableStateOf(source.date) }
    var diary by rememberSaveable { mutableStateOf(source.diary) }
    var showSource by rememberSaveable { mutableStateOf(false) }
    var contentType by rememberSaveable { mutableStateOf(source.contentType) }
    var sourceText by rememberSaveable { mutableStateOf(source.source) }
    var generationNote by rememberSaveable { mutableStateOf(source.generationNote) }
    var eventId by rememberSaveable { mutableStateOf(source.eventId) }
    var picked by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var pickerError by remember { mutableStateOf(false) }
    val picker=rememberLauncherForActivityResult(RoamPhotoPicker) { uris ->
        picked=ArrayList((picked+uris.map { it.toString() }).distinct())
    }
    val validDate=date.isBlank() || roamIsoDate(date.trim())!=null
    BackHandler { if(!saves.saving) close() }
    LaunchedEffect(saves.editorDone) {
        if(saves.editorDone==source.id) { saves.editorDone=""; close() }
    }
    if(saves.saving) { Text("正在保存梦想…"); return }
    Form("写下梦想",close) {
        Field("梦想标题",title) { title=it }
        Field("日期（选填，YYYY-MM-DD）",date) { date=it }
        if(!validDate) Text("请填写有效日期，如 2035-04-08；也可以留空。",color=Ember)
        Field("未来日记 · 想象（选填）",diary,4) { diary=it }
        DreamStudio(title,diary={ diary }) { preview ->
            generationNote=appendPrompt(generationNote,preview)
            showSource=true
        }
        TextButton(onClick={ showSource=!showSource }) { Text(if(showSource) "内容来源 ▴" else "内容来源 ▾") }
        if(showSource) {
            Pick("内容类型",listOf("imagination" to "想象","user_original" to "本人原作","generated" to "含 AI 生成"),contentType) { contentType=it }
            Field("来源（选填，如笔记标题或生成工具）",sourceText) { sourceText=it }
            Field("生成说明（选填）",generationNote,2) { generationNote=it }
        }
        val options=listOf("" to "不关联")+data.events.filter { it.state=="active" || it.id==eventId }.map { it.id to it.title }
        Pick("关联事件（选填）",options,eventId) { eventId=it }
        RoamPhotos(source)
        OutlinedButton(onClick={
            pickerError=false
            try { picker.launch(arrayOf("image/*")) } catch(error:ActivityNotFoundException) { pickerError=true }
        }) { Text("选择本机照片（可多选）") }
        if(pickerError) Text("无法打开系统文件选择器。",color=Ember)
        if(picked.isNotEmpty()) TextButton(onClick={picked=arrayListOf()}) { Text("待添加 ${picked.size} 张 · 撤销选择") }
        Button(modifier=Modifier.fillMaxWidth(),enabled=title.isNotBlank() && validDate,onClick={
            saves.save(vm,source.copy(title=title.trim(),date=date.trim(),diary=diary,eventId=eventId,
                contentType=contentType,source=sourceText,generationNote=generationNote),
                additions=picked.map { Uri.parse(it) },fromEditor=true)
        }) { Text("保存梦想") }
    }
}
