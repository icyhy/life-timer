package org.lifetimer.app

import androidx.activity.compose.BackHandler
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
internal fun availablePhotos(owner:String,data:Snapshot,home:HomePrefs):List<AnniversaryPhoto> {
    val toggle=remember(owner) { photoSwitch(owner) }
    if(!home.allowed(toggle)) return emptyList()
    val pool=remember(owner,data) { data.anniversaryPhotos(owner) }
    return remember(owner,pool,home) { home.readablePhotos(owner,pool) }
}

@Composable
internal fun AnniversaryReader(owner:String,data:Snapshot,vm:LifeViewModel,close:()->Unit) {
    val home by vm.home.state.collectAsStateWithLifecycle()
    val photos=availablePhotos(owner,data,home)
    if(photos.isEmpty()) {
        Form("时光照片",close) { Text("暂无可读照片。选择已关闭、已撤回，或原手记已变化。",color=Quiet) }; return
    }
    var hash by rememberSaveable(owner) { mutableStateOf(photos.first().ref.hash) }
    val index=photos.indexOfFirst { it.ref.hash==hash }.coerceAtLeast(0)
    val photo=photos[index]
    key(photo.ref) {
        var originalHash by remember { mutableStateOf("") }
        if(originalHash==photo.ref.hash) {
            BackHandler { originalHash="" }
            Form("原手记",{ originalHash="" }) {
                Text(photo.date,color=Quiet)
                val entry=data.entries.find { it.id==photo.entryId && it.momentId==owner && !it.deleted }
                Text(entry?.body.orEmpty().ifBlank { "这条手记没有文字。" })
                Photo(photo.image.id,photo.image.caption)
            }
        } else Form("时光照片",close) {
            Text("${photo.date}  ·  第 ${index+1} / ${photos.size} 张",color=Quiet)
            Photo(photo.image.id,photo.image.caption,reading=true)
            if(photo.image.caption.isBlank()) Text("原手记没有图注",color=Quiet)
            ActionRow {
                TextButton(enabled=index>0,onClick={ hash=photos[index-1].ref.hash }) { Text("上一张") }
                TextButton(enabled=index<photos.lastIndex,onClick={ hash=photos[index+1].ref.hash }) { Text("下一张") }
            }
            TextButton(onClick={ originalHash=photo.ref.hash }) { Text("打开原手记  ›") }
        }
    }
}
