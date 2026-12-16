package org.lifetimer.app

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable internal fun DirectFrameScreen(scene:RiverScene?,art:RiverArt?,close:()->Unit) {
    BackHandler(onBack=close)
    GatewaySessionHost(true) { session ->
        var settings by remember { mutableStateOf(false) }
        if(settings) {
            BackHandler { settings=false }; FamilySettings(session) { settings=false }
        } else Form("我的直连相框",close) {
            Text("直接展示选中的 AI 画作，无需连接家人。")
            if(session.message.isNotBlank()) Text(session.message,color=Ember)
            if(session.busy) TextButton(onClick={session.cancelRequest()}) { Text("停止等待回执") }
            TextButton(enabled=session.ready && !session.busy,onClick={settings=true}) { Text("设备网关设置") }
            OutlinedButton(enabled=session.account!=null && !session.busy,onClick={session.refresh()}) { Text("刷新相框状态") }
            val state=session.directState
            when(state?.status) {
                null -> Text(if(session.busy || !session.ready) "正在核对…" else if(session.account==null) "请设置手机网关设备凭据。" else "尚未核验，请联网后刷新。")
                "occupied" -> Text("相框已绑定其他手机，请在相框上解除直连。")
                "unbound" -> {
                    var code by remember { mutableStateOf("") }
                    Text("未绑定。在相框设置中生成直连码，10 分钟内输入。")
                    Field("12 位直连码",code) { code=it.trim().uppercase() }
                    Button(enabled=directPairCode.matches(code),onClick={session.actDirect(state,"绑定成功") { it.bindFrame(code) }}) { Text("绑定相框") }
                }
                "bound" -> {
                    Text("已绑定 · ${state.items.size} 幅展示作品")
                    if(scene==null) Text("打开时光长河中的本机场景，从「画面版本」选择一版预览后展示。")
                    for(item in state.items) key(item.id) {
                        Text(item.title); OutlinedButton(onClick={session.actDirect(state,"已停止展示，最多 30 秒后生效") { it.removeDirect(item.id) }}) { Text("停止展示《${item.title}》") }
                    }
                    var confirm by remember { mutableStateOf(false) }
                    TextButton(onClick={confirm=true}) { Text("解除直连") }
                    if(confirm) FamilyConfirm("解除直连","此手机将停止向相框展示直连作品。不会更改手动外观设置。",{confirm=false}) {
                        confirm=false; session.actDirect(state,"已解除直连") { it.unbindFrame() }
                    }
                }
            }
            val account=session.account
            if(scene!=null && art!=null && account!=null && (state==null || state.status=="bound")) key(account.key,scene.id,art) {
                DirectPost(session,account,state,scene,art)
            }
        }
    }
}

@Composable private fun DirectPost(session:FamilySession,account:FamilyAccount,state:DirectState?,scene:RiverScene,art:RiverArt) {
    var title by remember { mutableStateOf("") }; var selectedTitle by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<Pair<DirectDraft,Bitmap>?>(null) }
    var attempted by remember { mutableStateOf(false) }; var error by remember { mutableStateOf("") }
    if(state==null) return
    val name=selectedTitle
    Text("相框上展示的固定版本 · 第 ${scene.art().indexOf(art)+1} 版")
    if(name==null) {
        Field("相框展示标题",title) { title=it }; if(error.isNotEmpty()) Text(error,color=Ember)
        Button(enabled=familyText(title.trim(),60),onClick={selectedTitle=title.trim(); error=""}) { Text("预览相框画面") }; return
    }
    val fixed=preview
    if(fixed==null) {
        Text("正在准备画面…")
        LaunchedEffect(name) {
            try { preview=withContext(Dispatchers.IO) {
                val draft=session.store.prepareDirect(account,scene,art,name)
                draft to familyReceived(draft.body(),draft.item.sha256,false)
            } } catch(ex:CancellationException) { throw ex } catch(_:Exception) { error="无法准备这一版原画，请重试。"; selectedTitle=null }
        }
    } else {
        val (draft,bitmap)=fixed
        Image(bitmap.asImageBitmap(),name,Modifier.fillMaxWidth().height(200.dp))
        Text(name); Text("只发送这张处理后的画面和标题，不附带原照、正文或生成描述。")
        if(state.items.any { it.sha256==draft.item.sha256 }) {
            Text("已在相框展示列表中")
            LaunchedEffect(draft.item.id) {
                if(attempted) { preview=null; selectedTitle=null; attempted=false }
            }
        } else Button(onClick={attempted=true; session.actDirect(state,"已加入相框展示列表") { it.addDirect(draft) }}) { Text(if(attempted) "重试同一笔展示" else "确认在相框展示") }
    }
    TextButton(onClick={preview=null; selectedTitle=null; attempted=false}) { Text("返回修改标题") }
}
