package org.lifetimer.app

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun FramePhone(manageDirect:()->Unit) {
    val context=LocalContext.current
    val store=remember(context) { FramePhoneStore(context) }
    val style=store.sender.style
    fun edit(next: FrameStyle) = store.save(store.sender.edit(next))
    val code=style.code()

    val scope=rememberCoroutineScope()
    var pendingCode by rememberSaveable { mutableStateOf<String?>(null) }
    val launcher=rememberLauncherForActivityResult(CreateDocument("text/plain")) { uri ->
        val payload=pendingCode
        pendingCode=null
        if(uri!=null && payload!=null) scope.launch {
            val message=try {
                withContext(Dispatchers.IO) {
                    val output=context.contentResolver.openOutputStream(uri) ?: throw IOException()
                    output.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                }
                "短码已导出"
            } catch(_:IOException) { "导出失败，请重试" }
              catch(_:SecurityException) { "无法写入，请重新选择位置" }
            Toast.makeText(context,message,Toast.LENGTH_SHORT).show()
        }
    }

    Text("时光相框",fontSize=19.sp)
    OutlinedButton(onClick=manageDirect) { Text("管理直连相框") }
    Box(Modifier.fillMaxWidth().height(160.dp).clipToBounds()) { FrameArtwork(style) }
    Pick("风景",listOf("classic" to "经典湖景","harbor" to HomeTheme.HARBOR.label),if(style.harbor) "harbor" else "classic") {
        edit(style.copy(harbor=it=="harbor"))
    }
    if(style.harbor) Pick("帆色",Sail.entries.map { it.name to it.label },style.sail.name) { edit(style.copy(sail=Sail.valueOf(it))) }
    Pick("光线",listOf(Scene.AUTO,Scene.DAWN,Scene.DAY,Scene.DUSK,Scene.NIGHT).map { it.name to it.label },style.scene.name) {
        edit(style.copy(scene=Scene.valueOf(it)))
    }
    HomeSwitch("动态效果",style.motion) { edit(style.copy(motion=it)) }
    HomeSwitch("显示时钟",style.clock) { edit(style.copy(clock=it)) }
    OutlinedButton(onClick={ edit(FrameStyle()) }) { Text("预览默认风景") }
    FramePhonePair(store)
    Text("旧版五位码：在相框输入或导入文件。仅含外观，不生成回执。")
    SelectionContainer { Text(code,fontFamily=FontFamily.Monospace) }
    OutlinedButton(enabled=pendingCode==null,onClick={
        try {
            pendingCode=code
            launcher.launch("LifeTimer-frame.txt")
        } catch(_:ActivityNotFoundException) {
            pendingCode=null
            Toast.makeText(context,"无法打开文件选择器",Toast.LENGTH_SHORT).show()
        }
    }) { Text("导出短码") }
}
