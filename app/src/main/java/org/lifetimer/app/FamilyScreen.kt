package org.lifetimer.app

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable internal fun FamilyScreen(scene:RiverScene?,art:RiverArt?,close:()->Unit) {
    var demo by rememberSaveable { mutableStateOf(false) }; var live by rememberSaveable { mutableStateOf(scene!=null) }
    if(demo) { BackHandler { demo=false }; FamilyDemo { demo=false }; return }
    if(!live) {
        Form("那时的我们",close) {
            Text("沿同一段岁月，看两个人各自留下的画。连接不会公开私人长河，只有逐幅确认的 AI 画作才会展示。")
            Button(onClick={live=true}) { Text("打开家庭长河") }
            OutlinedButton(onClick={demo=true}) { Text("离线看虚构双河") }
        }; return
    }
    fun exit() { if(scene!=null) close() else live=false }
    BackHandler { exit() }
    GatewaySessionHost(false) { FamilyLive(it,scene,art,::exit) }
}

@Composable internal fun GatewaySessionHost(direct:Boolean,content:@Composable (FamilySession)->Unit) {
    val lifecycle=LocalLifecycleOwner.current.lifecycle; val context=LocalContext.current
    var session by remember { mutableStateOf<FamilySession?>(null) }
    fun stop() { session?.close(); session=null }
    DisposableEffect(lifecycle,direct) {
        val window=(context as? Activity)?.window; val secure=WindowManager.LayoutParams.FLAG_SECURE
        val alreadySecure=(window?.attributes?.flags ?: 0) and secure != 0; window?.addFlags(secure)
        val observer=LifecycleEventObserver { _,event -> when(event) {
            Lifecycle.Event.ON_RESUME -> if(session==null) session=FamilySession(FamilyStore(context.applicationContext),direct=direct).also { it.refresh() }
            Lifecycle.Event.ON_PAUSE,Lifecycle.Event.ON_STOP,Lifecycle.Event.ON_DESTROY -> stop()
            else -> Unit
        } }; lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); stop(); if(!alreadySecure) window?.clearFlags(secure) }
    }
    val active=session ?: return
    CompositionLocalProvider(LocalSaveableStateRegistry provides null) { key(active) { content(active) } }
}

@Composable private fun FamilyLive(session:FamilySession,scene:RiverScene?,art:RiverArt?,close:()->Unit) {
    var page by remember { mutableStateOf("home") }; val grant=session.snapshot; val state=grant?.state
    fun back() { if(page=="home") close() else { page="home"; session.refresh() } }
    BackHandler { back() }
    if(page=="settings") { FamilySettings(session) { page="home" }; return }
    if(page=="gallery" && grant!=null && state?.status=="paired") {
        key(state.link) { FamilyGallery("同一段岁月","我",state.peer,state.sent,state.received,::back) { work,own,detail,modifier ->
            FamilyImage(session,grant,work,own,detail,modifier)
        } }; return
    }
    Form(if(page=="sent") "我的分享" else "那时的我们",::back) {
        if(session.message.isNotBlank()) Text(session.message,color=Ember)
        if(session.busy) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("正在核对回执…"); TextButton(onClick={session.cancelRequest()}) { Text("停止等待") } }
        if(state==null) Text(if(!session.ready) "读取网关授权…" else if(session.account==null) "请设置本机独立的网关设备凭据。" else "尚未核验，暂不展示。请联网后刷新。",color=Quiet)
        OutlinedButton(onClick={session.refresh()},enabled=!session.busy && session.account!=null) { Text("刷新状态") }
        TextButton(onClick={page="settings"},enabled=!session.busy) { Text("设备网关设置") }
        if(state!=null) key(state.link,state.status) {
            when(state.status) {
                "none" -> {
                    var name by remember { mutableStateOf("") }; var code by remember { mutableStateOf("") }
                    Text("邀请一人 · 双方核对后才会连接"); Field("我的显示名",name) { name=it }
                    Button(enabled=familyText(name.trim(),24),onClick={session.act(state,"已生成一次性邀请") { api,_ -> api.invite(name.trim()) }}) { Text("生成邀请码") }
                    Field("对方的邀请码",code) { code=it }; OutlinedButton(enabled=code.isNotBlank() && familyText(name.trim(),24),onClick={session.act(state,"") { api,_ -> api.accept(code.trim(),name.trim()) }}) { Text("接受邀请") }
                }
                "invited" -> { Text("十分钟内有效，请长按复制并私下转交。仅可使用一次。"); SelectionContainer { Text(state.code,Modifier.testTag("family-code"),style=MaterialTheme.typography.headlineSmall) } }
                "waiting" -> Text("等待 ${state.peer} 核对并确认连接")
                "review" -> { Text("请核对接受邀请的人：${state.peer}"); Button(onClick={session.act(state,"连接已确认") { api,_ -> api.confirm(state.link) }}) { Text("确认与对方连接") } }
                "paired" -> {
                    Text("已连接 · ${state.peer}",style=MaterialTheme.typography.titleMedium)
                    if(page=="sent") FamilySent(session,state)
                    else {
                        ActionRow { Button(onClick={page="gallery"}) { Text("并排看双河") }; OutlinedButton(onClick={page="sent"}) { Text("我的分享") } }
                        if(scene!=null && art!=null) FamilyShare(session,state,scene,art)
                        else Text("从自己的场景 → 画面版本 → 分享这一版给家人，逐幅选择。",color=Quiet)
                    }
                    session.pending?.takeIf { it.link==state.link }?.let { draft -> FamilyRetry(session,state,draft) }
                }
            }
            if(state.status!="none") {
                val label=when(state.status) { "review" -> "拒绝邀请"; "paired" -> "解除关系"; else -> "取消邀请" }
                var confirm by remember { mutableStateOf(false) }; TextButton(onClick={confirm=true}) { Text(label,color=Ember) }
                if(confirm) FamilyConfirm(label,"连接及此连接下的所有分享都将失效。",{confirm=false}) {
                    confirm=false; session.act(state,"关系已结束") { api,_ -> api.disconnect(state.link) }; page="home"
                }
            }
        }
    }
}

@Composable internal fun FamilySettings(session:FamilySession,close:()->Unit) {
    var address by remember(session.account?.base) { mutableStateOf(session.account?.base.orEmpty()) }; var token by remember { mutableStateOf("") }
    Form("设备网关设置",close) {
        Text("相框直连与可选的家庭分享共用本机的网关设备凭据，无需加入家庭。请勿输入相框、绘图或签到凭据。移除本机凭据不会解绑或收回画作。")
        Field("网关 HTTPS 地址",address) { address=it }
        OutlinedTextField(token,{token=it},Modifier.fillMaxWidth().testTag("网关设备凭据"),label={Text("手机网关设备凭据")},singleLine=true,
            visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
        Button(enabled=session.ready && !session.busy && address.isNotBlank() && token.isNotBlank(),onClick={
            val value=token.trim(); token=""; session.local("网关授权已保存") { withContext(Dispatchers.IO) { session.store.configure(address.trim(),value) } }; close()
        }) { Text("保存设备授权") }
        if(session.account!=null) TextButton(enabled=!session.busy,onClick={session.local("本机授权已移除") { withContext(Dispatchers.IO) { session.store.forget() } }; close()}) { Text("移除本机网关授权") }
    }
}

@Composable internal fun FamilyConfirm(title:String,description:String,dismiss:()->Unit,confirm:()->Unit) {
    AlertDialog(onDismissRequest=dismiss,title={Text(title)},text={Text(description)},confirmButton={TextButton(onClick=confirm) { Text("确认$title") }},dismissButton={TextButton(onClick=dismiss) { Text("返回") }})
}

@Composable private fun FamilyImage(session:FamilySession,grant:FamilyGrant,work:FamilyWork,own:Boolean,detail:Boolean,modifier:Modifier) {
    val id=FamilyPictureKey(work.id,own,detail); var attempt by remember { mutableIntStateOf(0) }
    DisposableEffect(grant,id,attempt) { session.picture(grant,work,id); onDispose { session.release(id) } }
    val bitmap=session.images[id]
    if(bitmap!=null) Image(bitmap.asImageBitmap(),work.title,modifier,contentScale=ContentScale.Fit)
    else if(id in session.failed) TextButton(onClick={attempt++},modifier=modifier) { Text("画面未载入 · 重试") }
    else Box(modifier) { Text("读取画作…",color=Quiet) }
}

@Composable private fun FamilySent(session:FamilySession,state:FamilyState) {
    if(state.sent.isEmpty()) Text("还没有递给对方的画。")
    for(work in state.sent) key(work.id) {
        val current=session.account; var version by remember(current,state.link,work.id) { mutableStateOf("") }
        LaunchedEffect(current,state.link,work.id) {
            if(current!=null) version=withContext(Dispatchers.IO) { runCatching { session.store.receipt(current,state.link,work.id)?.last() }.getOrNull().orEmpty() }
        }
        Text(work.title,style=MaterialTheme.typography.titleMedium); Text("${state.peer} · 已分享 · ${if(version.isEmpty()) "固定版本 ${work.sha256.take(8)}" else "第 $version 版"}\n${work.whenText} · ${work.label}")
        state.displayed?.let { allowed ->
            val showing = work.id in allowed
            var ask by remember(state.link,showing) { mutableStateOf(false) }
            fun change(enabled:Boolean) {
                ask=false
                session.act(state,if(enabled) "已允许相框展示" else "已停止相框展示，最多 30 秒后生效") { api,_ ->
                    api.display(state.link,work.id,enabled)
                }
            }
            Text(if(showing) "家庭相框 · 已允许" else "家庭相框 · 未展示",color=Quiet)
            OutlinedButton(onClick={ if(showing) change(false) else ask=true }) {
                Text(if(showing) "停止相框展示" else "在相框展示")
            }
            if(ask) FamilyConfirm("在相框展示","允许家里的相框轮播《${work.title}》这幅画？在场的人都能看见。只发送图片，停止展示后最多 30 秒消失。",{ask=false}) { change(true) }
        }
        var confirm by remember { mutableStateOf(false) }; OutlinedButton(onClick={confirm=true}) { Text("收回这幅画") }
        if(confirm) FamilyConfirm("收回","停止展示《${work.title}》。已另存的副本无法收回。",{confirm=false}) {
            confirm=false; session.act(state,"已收回 · 网关已确认") { api,_ -> api.revoke(state.link,work.id) }
        }
    }
}
