package org.lifetimer.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import java.time.LocalDate

internal val retirementExample=Dream(id="lake-example",title="退休后的一天",
    diary="清晨，沿着湖岸慢慢走。午后挑一块平坦的石头坐下，看水面一点点变成金色。")

@Composable
internal fun RoamExample(open:()->Unit) {
    Surface(color=Mist,shape=MaterialTheme.shapes.extraLarge) {
        Column(Modifier.fillMaxWidth().padding(20.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("湖边来信  /  示例",color=Quiet,style=MaterialTheme.typography.labelLarge)
            Text(retirementExample.title,fontFamily=FontFamily.Serif,style=MaterialTheme.typography.headlineMedium)
            Text("未来日记 · 想象",color=Ember)
            Text(retirementExample.diary)
            Button(onClick=open) { Text("去湖边") }
        }
    }
}

@Composable
internal fun RoamDreamCard(dream:Dream,today:LocalDate,event:Moment?,canOpen:Boolean,open:()->Unit,actions:@Composable ()->Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text(dream.title,fontFamily=FontFamily.Serif,style=MaterialTheme.typography.titleLarge)
            val date=runCatching { LocalDate.parse(dream.date) }.getOrNull()
            Text(when { date==null -> "未定日期"; date<today -> "过去的日期 · $date"; date>today -> "未来 · $date"; else -> "今天 · $date" },color=Quiet)
            if(dream.eventId.isNotEmpty()) Text("关联事件 · "+(event?.title ?: "事件已不可用"),color=Quiet)
            if(dream.diary.isNotBlank()) { Text("未来日记 · 想象",color=Ember); Text(dream.diary) }
            val origin = when (dream.contentType) {
                "generated" -> "含 AI 生成"
                "user_original" -> "本人原作"
                else -> "想象"
            }
            val hasDetails = dream.source.isNotBlank() || dream.generationNote.isNotBlank()
            var expanded by remember(dream) { mutableStateOf(false) }
            ActionRow {
                Text("创作标记 · $origin",color=Quiet,style=MaterialTheme.typography.labelLarge)
                if (hasDetails) TextButton(onClick={ expanded = !expanded }) {
                    Text(if (expanded) "收起来源" else "查看来源")
                }
            }
            if (expanded) {
                if (dream.source.isNotBlank()) Text("来源 · ${dream.source}")
                if (dream.generationNote.isNotBlank()) Text("生成说明 · ${dream.generationNote}")
            }
            RoamPhotos(dream)
            ActionRow {
                if(!dream.deleted) TextButton(enabled=canOpen,onClick=open) { Text("去湖边") }
                actions()
            }
        }
    }
}

@Composable
internal fun RoamPhotos(dream:Dream) {
    val photos=dream.photoIds()
    if(photos.isEmpty()) return
    var opened by rememberSaveable(dream.id,dream.album) { mutableIntStateOf(-1) }
    Text("梦想相册 · ${photos.size} 张 · 点按查看大图",color=Quiet)
    LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        itemsIndexed(photos) { index,id ->
            Box(Modifier.width(180.dp).heightIn(max=180.dp)
                .clickable(onClickLabel="查看大图") { opened=index }) {
                PhotoBitmap(id,"${dream.title} · 第 ${index+1} 张照片",null,full=false,reading=true)
            }
        }
    }
    if (opened in photos.indices) Dialog(
        onDismissRequest={ opened = -1 },
        properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)
    ) {
        val pager=rememberPagerState(initialPage=opened) { photos.size }
        Box(Modifier.fillMaxSize().background(Ink).safeDrawingPadding()) {
            HorizontalPager(state=pager,modifier=Modifier.fillMaxSize()) { page ->
                PhotoBitmap(photos[page],"${dream.title} · 第 ${page+1} 张照片",null,full=true)
            }
            Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.SpaceBetween) {
                Text("${pager.currentPage+1} / ${photos.size}",
                    Modifier.background(Ink.copy(alpha=.8f),MaterialTheme.shapes.large).padding(12.dp),color=Paper)
                Button(onClick={ opened = -1 }) { Text("关闭大图") }
            }
        }
    }
}

internal const val dreamBackupNote="梦想、未来日记和照片可随 ZIP 备份与恢复，不参与目录同步。移入回收站的梦想可以恢复。"
