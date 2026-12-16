package org.lifetimer.frame

import android.os.SystemClock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*
import java.io.File

@Composable internal fun FrameBindingControls(directory:File,unbound:()->Unit) {
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val scope=rememberCoroutineScope()
    var request by remember { mutableStateOf<Job?>(null) }
    var code by remember { mutableStateOf("") }; var message by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }; var busy by remember { mutableStateOf(false) }
    fun clear() { request?.cancel(); request=null; confirm=false; busy=false; code=""; message="" }
    DisposableEffect(lifecycle) {
        val observer=LifecycleEventObserver { _,event -> if(event==Lifecycle.Event.ON_PAUSE) clear() }
        lifecycle.addObserver(observer); onDispose { lifecycle.removeObserver(observer); clear() }
    }
    fun run(unlink:Boolean) {
        if(busy || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        clear(); busy=true
        val started=SystemClock.elapsedRealtime()
        request=scope.launch {
            try {
                val value=withContext(Dispatchers.IO) {
                    val feed=requireNotNull(FrameFeed.load(directory)); val context=currentCoroutineContext()
                    val deadline=started+FrameSlideshow.LEASE
                    if(unlink) { feed.unbind(deadline) { context.ensureActive() }; "" }
                    else feed.pairCode(deadline) { context.ensureActive() }
                }
                busy=false
                if(unlink) { message="已解除直连"; unbound() }
                else {
                    val remaining=started+600_000L-SystemClock.elapsedRealtime()
                    if(remaining>0) { code=value; delay(remaining) }
                    code=""; message="直连码已到期，请重新生成。"
                }
            } catch(ex:CancellationException) { throw ex } catch(_:Exception) {
                busy=false; message=if(unlink) "未收到解绑回执，请核对后重试。" else "未取得直连码。相框已绑定时无法生成；请检查连接后重试。"
            }
        }
    }
    if(code.isNotEmpty()) Text("手机直连码：$code（最多 10 分钟有效）")
    if(message.isNotEmpty()) Text(message)
    if(busy) Text("正在等待网关回执…")
    OutlinedButton(enabled=!busy,onClick={run(false)}) { Text("生成手机直连码") }
    TextButton(enabled=!busy,onClick={confirm=true}) { Text("解除手机直连") }
    if(confirm) AlertDialog(onDismissRequest={confirm=false},title={Text("解除手机直连？")},text={Text("停止已绑定手机的直连展示，不更改手动风景。")},
        confirmButton={TextButton(onClick={confirm=false; run(true)}) { Text("确认解除") }},dismissButton={TextButton(onClick={confirm=false}) { Text("返回") }})
}
