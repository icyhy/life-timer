package org.lifetimer.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun DrawingStudio(scene:RiverScene,vm:LifeViewModel,back:()->Unit) {
    val engine=vm.riverDrawing
    var pending by remember { mutableStateOf<DrawingTask?>(null) }; var base by remember { mutableStateOf("") }; var loaded by remember { mutableStateOf(false) }
    var consent by remember { mutableStateOf<DrawingConsent?>(null) }; var settings by remember { mutableStateOf(false) }; var address by remember { mutableStateOf("") }; var token by remember { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }; var refine by rememberSaveable { mutableStateOf("") }; var era by rememberSaveable { mutableStateOf(false) }
    var style by rememberSaveable { mutableStateOf("healing") }; var aspect by rememberSaveable { mutableStateOf("landscape") }; var view by rememberSaveable { mutableStateOf("first") }
    var busy by remember { mutableStateOf(false) }; var message by remember { mutableStateOf("") }; var discard by remember { mutableStateOf(false) }
    suspend fun readLocal() { base=engine.currentBase(); pending=engine.pending(scene.id); loaded=true }
    LaunchedEffect(scene.id) { try { readLocal() } catch(ex:Exception) { message="本机绘图记录无法读取，请检查设备密钥。" } }
    fun act(block:suspend ()->Unit) {
        if(busy) return; busy=true; message=""
        vm.viewModelScope.launch {
            try { block() } catch(ex:CancellationException) { throw ex }
            catch(ex:Exception) { message=if(ex is java.io.IOException) "连接未完成。未自动重发，请核对原任务。" else ex.message ?: "绘图操作未完成" }
            finally { try { readLocal() } catch(_:Exception) { message="本机绘图记录无法读取" }; busy=false }
        }
    }
    fun exit() { when { consent!=null -> consent=null; settings -> { settings=false; token="" }; else -> back() } }
    BackHandler { exit() }
    Form(if(settings) "专用绘图网关" else if(consent!=null) "发送前确认" else "画面创作",::exit) {
        if(message.isNotEmpty()) Text(message,color=Ember)
        val preview=consent; val task=pending
        when {
            settings -> {
                Text("只填自己授权的绘图入口，不要使用通用 Agent 密钥。更换地址或凭据后不能查询原授权的任务。",color=Quiet)
                Field("HTTPS 网关地址",address) { address=it }
                CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
                    OutlinedTextField(token,{token=it},Modifier.fillMaxWidth(),singleLine=true,label={Text("专用 Bearer 凭据")},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
                }
                Button(enabled=!busy && token.isNotEmpty(),onClick={act { engine.configure(address,token); token=""; settings=false; message="已保存在本机，尚未联网。" }}) { Text("保存网关") }
                if(base.isNotEmpty()) TextButton(enabled=!busy,onClick={act { engine.forgetAccount(); token=""; settings=false }}) { Text("移除本机授权") }
            }
            preview!=null -> {
                val info=preview.info; Text("经由 ${preview.base}",color=Quiet); Text("Agent：${info.agent}\n绘图服务：${info.provider}\n费用：${info.cost}\n留存：${info.retention}\n政策：${info.policy}")
                Text("将发送的完整描述",style=MaterialTheme.typography.titleMedium); Text(preview.request.prompt)
                Text("完整请求（不含认证头）",color=Quiet); Text(preview.request.json(),style=MaterialTheme.typography.bodySmall)
                Text("仅确认后发给上述服务。照片、关联日记和旧图不会随附。一次确认生成一张，可能产生费用。",color=Quiet)
                Button(enabled=!busy,onClick={consent=null; act { engine.submit(scene,preview); message="已提交。可以离开，稍后手动查看。" }}) { Text("确认发送并生成一张") }
                OutlinedButton(onClick={consent=null}) { Text("不发送，返回修改") }
            }
            else -> {
                Text("${scene.kind}   /   ${scene.title}",style=MaterialTheme.typography.titleLarge)
                Text("离线可自由写作。只有点「核对服务与发送内容」才会查询网关，不会发送描述。",color=Quiet)
                OutlinedButton(enabled=loaded && !busy,onClick={settings=true; address=base; token=""}) { Text(if(base.isEmpty()) "设置绘图网关" else "管理绘图授权") }
                if(task!=null) {
                    val state=mapOf("unknown" to "提交结果未明","queued" to "排队中","running" to "绘制中","ready" to "可取回","failed" to "绘制失败","expired" to "已过期")
                    Text("原任务 · ${state[task.state]}",style=MaterialTheme.typography.titleMedium); Text("本次依据：${task.request.prompt}",color=Quiet)
                    if(task.remote.isNotEmpty()) Button(enabled=!busy,onClick={act { engine.refresh(scene.id); if(engine.pending(scene.id)==null) message="已验证并保存。返回场景可预览并选封面。" }}) { Text("查询原任务并取回画面") }
                    else Button(enabled=!busy,onClick={act { consent=engine.preview(scene,"","healing","landscape","first") }}) { Text("核对同一申请 · 不新建任务") }
                    TextButton(enabled=!busy,onClick={discard=true}) { Text("放弃本机任务记录") }
                } else {
                    Field("要画的描述",text,3) { text=it }; TextButton(onClick={text=scene.story}) { Text("使用本场景原文") }
                    scene.art().lastOrNull()?.let { last -> TextButton(onClick={text=last.prompt; era=false; refine=""; style=last.style; aspect=last.aspect; view=last.view}) { Text("沿用上版描述与构图") } }
                    Field("画面调整（选填）",refine,2) { refine=it }; Text("再画一版是按文字重新生成，构图可能变化，不是局部修图。",color=Quiet)
                    Pick("画风",listOf("healing" to "治愈手绘","minimal" to "极简风景"),style) { style=it }; Pick("构图",listOf("landscape" to "横幅","portrait" to "竖幅"),aspect) { aspect=it }
                    Pick("视角",listOf("first" to "第一人称","wide" to "远景"),view) { view=it }
                    if(scene.era.isNotEmpty()) FilterChip(selected=era,onClick={era=!era},label={Text("附上年代：${scene.era}")})
                    val prompt=drawingPrompt(text,refine,if(era) scene.era else ""); val length=prompt.codePointCount(0,prompt.length)
                    Text("本次描述 $length / 3000 字",color=Quiet)
                    Button(enabled=loaded && !busy && base.isNotEmpty() && text.isNotBlank() && length in 1..3000,onClick={act { consent=engine.preview(scene,prompt,style,aspect,view) }}) { Text("核对服务与发送内容") }
                }
                if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
    if(discard) AlertDialog(onDismissRequest={discard=false},title={Text("放弃查询此任务？")},text={Text("不会取消服务端已产生的费用。再次生成将是新申请。")},confirmButton={TextButton(onClick={discard=false;act { engine.abandon(scene.id) }}) { Text("放弃查询") }},dismissButton={TextButton(onClick={discard=false}) { Text("保留任务") }})
}
