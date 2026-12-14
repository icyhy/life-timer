package org.lifetimer.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun AnniversarySettings(event:Moment,data:Snapshot,vm:LifeViewModel,close:()->Unit) {
    val owner=event.id
    val home by vm.home.state.collectAsStateWithLifecycle()
    val pool=remember(data,owner) { data.anniversaryPhotos(owner) }
    val original=remember(home,owner) { home.photoGrants(owner) }
    val scope=rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    BackHandler { if(!saving) close() }
    key(owner,original,pool) {
        var on by rememberSaveable { mutableStateOf(home.allowed(photoSwitch(owner))) }
        var hashes by rememberSaveable { mutableStateOf<List<String>>(pool.filter { home.allowed(it.ref) }.map { it.ref.hash }) }
        Column(Modifier.fillMaxSize().padding(horizontal=20.dp).padding(bottom=8.dp)) {
            Header("纪念日照片") { if(!saving) close() }
            LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(10.dp),contentPadding=PaddingValues(bottom=32.dp)) {
                item {
                    Text("${event.title} · 仅在本机生效",color=Quiet)
                    HomeSwitch("启用本事件的纪念日照片",on) { if(!saving) on=it }
                    Text("纪念日当天，时光页会提醒你点开照片。平时可从事件详情重看。关闭后保留选择。",color=Quiet)
                    if(pool.isEmpty()) Text("本事件还没有可选的手记照片。")
                }
                itemsIndexed(pool,key={ _,photo -> photo.ref.key }) { index,photo ->
                    Column {
                        PhotoBitmap(photo.image.id,photo.image.caption,null,false)
                        HomeSwitch("${index+1} · ${photo.date} · ${photo.image.caption.ifBlank { "无图注" }}",photo.ref.hash in hashes) { select ->
                            if(!saving) hashes=if(select) hashes+photo.ref.hash else hashes-photo.ref.hash
                        }
                        HorizontalDivider()
                    }
                }
            }
            HorizontalDivider()
            Text("已选 ${hashes.size} 张",color=Quiet)
            if(error.isNotEmpty()) Text(error,color=Ember)
            ActionRow {
                TextButton(enabled=!saving,onClick={ hashes=emptyList() }) { Text("清空选择") }
                TextButton(enabled=!saving,onClick=close) { Text("取消") }
                Button(enabled=!saving,onClick={
                    val refs=pool.filter { it.ref.hash in hashes }.map { it.ref }.toSet()
                    saving=true
                    scope.launch {
                        try { vm.saveAnniversary(owner,on,refs,original); close() }
                        catch(ex:CancellationException) { throw ex }
                        catch(ex:Exception) { error="未能保存，请检查照片来源后重试。" }
                        finally { saving=false }
                    }
                }) { Text("保存") }
            }
        }
    }
}
