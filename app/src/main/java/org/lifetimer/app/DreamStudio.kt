package org.lifetimer.app

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString

@Composable
internal fun DreamStudio(title:String,diary:()->String,keepPrompt:(String)->Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var scene by rememberSaveable { mutableStateOf("") }
    var style by rememberSaveable { mutableStateOf("手绘") }
    var orientation by rememberSaveable { mutableStateOf("横屏") }
    TextButton(onClick={ expanded=!expanded }) { Text(if(expanded) "绘图提示词 ▴" else "绘图提示词 ▾") }
    if(!expanded) return
    Field("场景描述（选填）",scene,2) { scene=it }
    Pick("画风",listOf("手绘" to "手绘","极简" to "极简"),style) { style=it }
    Pick("画幅",listOf("横屏" to "横屏","竖屏" to "竖屏"),orientation) { orientation=it }
    var includeDiary by remember { mutableStateOf(false) }
    FilterChip(selected=includeDiary,onClick={ includeDiary=!includeDiary },
        label={ Text(if(includeDiary) "已加入未来日记（想象）" else "加入未来日记（想象）") })
    val preview=dreamPrompt(title,scene,style,orientation,if(includeDiary) diary else null)
    Text("提示词预览 · 每项最多取 $promptExcerptLimit 个字",style=MaterialTheme.typography.titleSmall)
    Text(preview)
    Text("提示词仅在本机整理，不读取关联事件或照片。只有点击复制才会写入系统剪贴板，请先确认预览中没有不想分享的内容。",color=Quiet)
    val clipboard=LocalClipboardManager.current
    var copied by remember(preview) { mutableStateOf(false) }
    OutlinedButton(onClick={
        clipboard.setText(AnnotatedString(preview))
        copied=true
    }) { Text("复制提示词") }
    if(copied) Text("已复制当前预览",color=Quiet)
    TextButton(onClick={ keepPrompt(preview) }) { Text("把提示词记入生成说明") }
    Text("场景描述仅用于预览。如需保留，请记入下方的生成说明，再点「保存梦想」。",color=Quiet)
    Text("如需 AI 绘图，请手动将提示词粘贴到外部工具。将图片保存到本机后，返回用「选择本机照片」添加。",color=Quiet)
}
