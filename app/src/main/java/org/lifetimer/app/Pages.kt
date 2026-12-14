package org.lifetimer.app

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.*
import java.io.File
import java.time.*
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.*

@Composable
fun Settings(data:Snapshot,vm:LifeViewModel,edit:(Profile)->Unit) {
    var tag by remember { mutableStateOf<Category?>(null) }
    Form("我的") {
        Text("人物档案",fontSize=19.sp)
        data.people.forEach { p ->
            ListItem(headlineContent={Text(p.name)},supportingContent={Text(p.relation+"　"+p.birth)},
                trailingContent={Text("编辑  ›")},modifier=Modifier.clickable { edit(p) })
        }
        Save("＋ 添加人物") { edit(Profile(relation=if(data.people.isEmpty()) "我" else "孩子")) }
        HorizontalDivider()
        Text("事件分类",fontSize=19.sp)
        ActionRow {
            data.tags.forEach { item ->
                OutlinedButton(onClick={tag=item}) { Text(item.name) }
            }
        }
        TextButton(onClick={tag=Category(uid(),"",(data.tags.maxOfOrNull { it.rank }?:0)+1)}) { Text("＋ 添加分类") }
        val removed=data.events.filter { it.state=="deleted" || it.state=="cancelled" }
        HorizontalDivider()
        Text("已取消和回收站  ·  ${removed.size}",fontSize=19.sp)
        removed.forEach { m ->
            ListItem(headlineContent={Text(m.title)},supportingContent={Text(if(m.state=="deleted") "已移除" else "已取消")},
                trailingContent={TextButton(onClick={vm.write { setState(m,"active") }}) { Text("恢复") }})
        }
        ArchiveButton(data,vm)
        val label = if (BuildConfig.APPLICATION_ID.endsWith(".trial")) R.string.trial_name else R.string.app_name
        Text("${androidx.compose.ui.res.stringResource(label)}  ·  ${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）\n当前为离线版，卸载前请先导出并核对备份。",color=Quiet)
    }
    tag?.let { item ->
        var name by remember(item) { mutableStateOf(item.name) }
        var deleting by remember(item) { mutableStateOf(false) }
        AlertDialog(onDismissRequest={tag=null},title={Text(if(deleting) "移除分类？" else "编辑分类")},
            text={
                if(deleting) Text("此分类下的 ${data.events.count { it.category==item.id }} 条事件会保留并转为未分类。")
                else Field("名称",name) { name=it.take(12) }
            },confirmButton={
                Button(onClick={
                    vm.write { if(deleting) dropCategory(item) else category(item.copy(name=name.trim())); tag=null }
                }) { Text(if(deleting) "确认移除" else "保存") }
            },dismissButton={
                if(item.id in data.tagsById && !deleting) TextButton(onClick={deleting=true}) { Text("移除",color=Ember) }
                else TextButton(onClick={tag=null}) { Text("取消") }
            })
    }
}

@Composable
fun Weeks(data:Snapshot,vm:LifeViewModel,add:()->Unit) {
    val people=data.people.filter { it.birth.isNotBlank() }
    var selected by rememberSaveable { mutableStateOf("") }
    val owner=vm.edits.draft<Statistic>()?.original?.personId ?: selected
    val person=people.find { it.id==owner } ?: people.firstOrNull()
    Form("人生周历") {
        if(person==null) {
            Text("填写生日，看看已经走过的每一周。",color=Quiet)
            Save("填写档案",add)
        } else {
            Pick("查看",people.map { it.id to it.name },person.id) { selected=it }
            val from=LocalDate.parse(person.birth)
            val to=LocalWallTime.current.withZoneSameInstant(ZoneId.of(person.zone)).toLocalDate()
            val days=ChronoUnit.DAYS.between(from,to).coerceAtLeast(0)
            val weeks=(days/7).toInt()
            Text("${weeks} 周 ${days%7} 天",fontSize=38.sp,fontFamily=FontFamily.Serif)
            Text("从 $from 到今天，已走过 $days 天。",color=Quiet)
            val rows=weeks/52+1
            Text("每格 7 天，每行 52 周，橙色为本周。",color=Quiet)
            val firstRow=maxOf(0,rows-110)
            if(firstRow>0) Text("仅展示最近 110 行")
            Canvas(Modifier.fillMaxWidth().aspectRatio(52f/(rows-firstRow))) {
                val step=size.width/52
                for(i in firstRow*52..weeks) {
                    val x=i%52; val y=i/52-firstRow
                    drawRoundRect(if(i==weeks) Ember else Quiet,Offset(step*x,step*y),
                        Size(step*.76f,step*.76f),CornerRadius(step*.14f))
                }
            }
            val yearStart=to.withDayOfYear(1)
            val completed=ChronoUnit.DAYS.between(yearStart,to).toFloat()/to.lengthOfYear()
            Text("今年已走过 ${(completed*100).toInt()}%",fontSize=18.sp)
            LinearProgressIndicator(progress={completed},modifier=Modifier.fillMaxWidth())
            Text("今年还剩 ${to.lengthOfYear()-to.dayOfYear} 个完整日历日。",color=Quiet)
            HorizontalDivider()
            key(person.id) { Statistics(data,vm,person,days) }
        }
    }
}

@Composable
fun Timeline(events:List<Dated>,data:Snapshot,select:(Moment)->Unit) {
    var person by remember { mutableStateOf("") }
    val visible=events.filter { person.isBlank() || it.moment.involves(person) }
    val related=visible.associateBy { it.moment.id }
    val history=visible.filter { it.phase==CalendarEngine.Phase.PAST || it.phase==CalendarEngine.Phase.TODAY }
        .map { Triple(it.target.first,it.moment,it.moment.note) }
    val journal=data.entries.mapNotNull { e -> related[e.momentId]?.let { Triple(LocalDate.parse(e.date),it.moment,e.body) } }
    val rows=(history+journal).sortedByDescending { it.first }
    Column(Modifier.fillMaxSize().padding(horizontal=20.dp)) {
        Header("足迹")
        Pick("人物",listOf("" to "全部")+data.people.map { it.id to it.name },person) { person=it }
        LazyColumn {
            if(rows.isEmpty()) item { Text("写下第一条手记，或添加一个过去的日子。",Modifier.padding(vertical=30.dp),color=Quiet) }
            items(rows) { (date,event,body) ->
                Column(Modifier.fillMaxWidth().clickable { select(event) }.padding(vertical=17.dp),
                    verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    Text("●    "+date.toString().replace('-','.'),color=Ember,fontSize=13.sp)
                    Text(event.title,fontSize=21.sp,fontFamily=FontFamily.Serif)
                    if(body.isNotEmpty()) Text(body,color=Quiet,maxLines=4)
                }
                HorizontalDivider()
            }
        }
    }
}

internal fun Context.pickedDocument(uri:Uri):Uri {
    val authority=uri.authority.orEmpty().substringAfterLast('@')
    require(uri.scheme=="content" && authority.isNotBlank()) { "请选择外部内容提供方的文件" }
    val providers=packageManager.getPackageInfo(packageName,android.content.pm.PackageManager.GET_PROVIDERS).providers
    require(providers.orEmpty().none { provider -> provider.authority.split(';').any { it.equals(authority,true) } }) {
        "不能选择本应用提供的文件"
    }
    return uri
}

internal suspend fun importPhoto(context:Context,uri:Uri):String = withContext(Dispatchers.IO) {
    val dir=File(context.filesDir,"photos").apply { mkdirs() }
    val dest=File(dir,uid())
    copyPhoto(context,uri,dest)
    dest.name
}

internal fun copyPhoto(context:Context,uri:Uri,dest:File) {
    try {
        requireNotNull(context.contentResolver.openInputStream(uri)) { "照片已移动或不可读取，请重新选择" }.use { input ->
            dest.outputStream().use { output ->
                val buffer=ByteArray(65536)
                var total=0L
                while(true) {
                    val n=input.read(buffer)
                    if(n<0) break
                    total+=n
                    require(total<=50L*1024*1024) { "请选择 50 MB 以内的照片" }
                    output.write(buffer,0,n)
                }
            }
        }
        val info=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        BitmapFactory.decodeFile(dest.path,info)
        require(info.outWidth>0 && info.outHeight>0) { "无法读取该照片，请重新选择" }
    } catch(e:Exception) {
        dest.delete()
        if(e is SecurityException || e is java.io.FileNotFoundException) throw IllegalArgumentException("无法读取所选照片，请重新选择",e)
        throw e
    }
}

@Composable
fun Photo(name:String) {
    val context=LocalContext.current
    var loading by remember(name) { mutableStateOf(true) }
    var bitmap by remember(name) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(name) {
        bitmap=try { withContext(Dispatchers.IO) {
            val path=File(context.filesDir,"photos/$name").path
            val opts=BitmapFactory.Options().apply { inJustDecodeBounds=true }
            BitmapFactory.decodeFile(path,opts)
            while(maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize.coerceAtLeast(1)>1200) {
                opts.inSampleSize=opts.inSampleSize.coerceAtLeast(1)*2
            }
            opts.inJustDecodeBounds=false
            val original=BitmapFactory.decodeFile(path,opts) ?: return@withContext null
            val orientation=runCatching {
                ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION,1)
            }.getOrDefault(1)
            val transform=Matrix().apply {
                when(orientation) {
                    2 -> setScale(-1f,1f)
                    3 -> setRotate(180f)
                    4 -> setScale(1f,-1f)
                    5 -> { setRotate(90f); postScale(-1f,1f) }
                    6 -> setRotate(90f)
                    7 -> { setRotate(-90f); postScale(-1f,1f) }
                    8 -> setRotate(-90f)
                }
            }
            Bitmap.createBitmap(original,0,0,original.width,original.height,transform,true)
        } } catch(e:CancellationException) { throw e } catch(e:Exception) { null }
        loading=false
    }
    bitmap?.let {
        Image(it.asImageBitmap(),contentDescription="手记照片",contentScale=ContentScale.Fit,
            modifier=Modifier.fillMaxWidth().heightIn(max=320.dp).clip(RoundedCornerShape(12.dp)))
    } ?: Text(if(loading) "正在读取照片…" else "照片缺失或已损坏，请在「编辑手记」中重新选择",color=Quiet)
}

@Composable
fun Detail(d:Dated,data:Snapshot,vm:LifeViewModel,close:()->Unit,edit:(Moment)->Unit,select:(Moment)->Unit) {
    val m=d.moment
    val context=LocalContext.current
    var deleting by remember(m.id) { mutableStateOf(false) }
    val draft=vm.edits.draft<Entry>()?.takeIf { it.original.momentId==m.id }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if(uri!=null && draft!=null) vm.selectPhoto(draft,uri)
    }
    Form("事件详情",close) {
        Text(m.title,fontSize=28.sp,fontFamily=FontFamily.Serif)
        Text(d.target.label+(if(d.target.estimate) "　·　预估" else ""),color=Quiet)
        val names=data.people.filter { m.involves(it.id) }.joinToString("、") { it.name }
        Text(listOfNotNull(data.tagsById[m.category]?.name,names.takeIf { it.isNotBlank() }).joinToString("　·　"))
        if(m.note.isNotBlank()) Text(m.note)
        if(d.phase==CalendarEngine.Phase.PENDING) Text("预估日期已过。请改为实际日期并选择确定，或延期、取消。",color=Ember)
        ActionRow {
            Button(onClick={edit(m)}) { Text("校正事件") }
            TextButton(onClick={vm.write { pin(m) }}) { Text(if(m.pinned) "取消置顶" else "置顶") }
            TextButton(onClick={deleting=true}) { Text("移至回收站",color=Ember) }
        }
        PosterButton(d,vm)
        data.byId[m.parent]?.takeIf { it.state=="active" }?.let { parent ->
            TextButton(onClick={select(parent)}) { Text("‹ "+parent.title) }
        }
        HorizontalDivider()
        Text("里程碑",fontSize=19.sp)
        data.events.filter { it.parent==m.id && it.state=="active" }.forEach { child ->
            val goal=runCatching { data.target(child) }.getOrNull()
            ListItem(headlineContent={Text(child.title)},supportingContent={Text(goal?.label?:"请校正日期")},
                trailingContent={Text(goal?.count(LocalWallTime.current.toInstant(),child.unit).orEmpty())},
                modifier=Modifier.clickable { select(child) })
        }
        TextButton(onClick={edit(Moment(parent=m.id,owner=m.owner,others=m.others,category=m.category,
            zone=m.zone,kind="相对",anchor=m.id,value="-100",estimated=m.estimated))}) { Text("＋ 添加子事件或里程碑") }
        HorizontalDivider()
        Text("时光记录",fontSize=19.sp)
        Save("写一条手记") { vm.edits.open(Entry(momentId=m.id,date=LocalDate.now().toString(),body="")) }
        data.entries.filter { it.momentId==m.id }.forEach { entry ->
            Text(entry.date,color=Quiet)
            if(entry.picture.isNotEmpty()) Photo(entry.picture)
            if(entry.body.isNotEmpty()) Text(entry.body)
            TextButton(onClick={vm.edits.open(entry)}) { Text("编辑手记") }
            HorizontalDivider()
        }
    }
    if(deleting) AlertDialog(onDismissRequest={deleting=false},title={Text("移至回收站？")},
        text={Text("手记和照片会保留，可在「我的」中恢复。")},
        confirmButton={TextButton(onClick={vm.write { setState(m,"deleted");close() };deleting=false}) { Text("移除") }},
        dismissButton={TextButton(onClick={deleting=false}) { Text("取消") }})
    draft?.let {
        var item by vm.edits.binding(draft)
        val saving=vm.edits.saving
        AlertDialog(onDismissRequest=vm.edits::requestClose,title={Text("记录这一天")},text={
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if(vm.edits.error.isNotEmpty()) Text(vm.edits.error,color=Ember)
                DateField("记录日期",item.date) { item=item.copy(date=it) }
                Field("文字",item.body,4) { item=item.copy(body=it) }
                TextButton(enabled=!saving,onClick={
                    try { picker.launch("image/*") } catch(e:android.content.ActivityNotFoundException) { vm.edits.failed("未找到可选择照片的应用") }
                }) {
                    Text(if(draft.photo.isNotEmpty()) "已选照片，重新选择" else if(item.picture.isNotBlank()) "更换照片" else "＋ 添加照片")
                }
                if(draft.photo.isNotEmpty()) TextButton(enabled=!saving,onClick={vm.edits.update(draft) { it.copy(photo="") }}) { Text("撤销本次选图") }
            }
        },confirmButton={Button(enabled=!saving && (item.body.isNotBlank() || item.picture.isNotBlank() || draft.photo.isNotEmpty()),
            onClick={
                vm.submit {
                    require(runCatching { LocalDate.parse(item.date) }.isSuccess) { "日期格式应为 yyyy-MM-dd" }
                    val imported=draft.photo.takeIf(String::isNotEmpty)?.let {
                        val uri=if(it.startsWith("content://")) context.pickedDocument(Uri.parse(it)) else Uri.fromFile(vm.edits.photoFile(it))
                        importPhoto(context,uri)
                    }
                    try { record(item.copy(picture=imported ?: item.picture)) }
                    catch(e:Exception) { if(imported!=null) File(context.filesDir,"photos/$imported").delete(); throw e }
                }
            }) { Text(if(saving) "保存中" else "保存") }},
            dismissButton={TextButton(enabled=!saving,onClick=vm.edits::requestClose) { Text("取消") }})
    }
}

@Composable
fun Statistics(data:Snapshot,vm:LifeViewModel,person:Profile,days:Long) {
    val draft=vm.edits.draft<Statistic>()?.takeIf { it.original.personId==person.id }
    var removing by rememberSaveable { mutableStateOf(false) }
    val active=data.events.filter { it.state=="active" }
    val time=LocalWallTime.current
    fun evaluate(s:Statistic) = runCatching {
        val event=active.find { it.id==s.eventId }
        val target=event?.let { data.target(it) }
        val remaining=target?.takeIf { it.first==it.last }?.let {
            ChronoUnit.DAYS.between(time.withZoneSameInstant(it.zone).toLocalDate(),it.first).coerceAtLeast(0)
        }
        s.evaluate(days,remaining)+" "+s.unit
    }
    Text("自定义统计",fontSize=21.sp)
    data.stats.filter { it.personId==person.id }.forEach { saved ->
        Card(onClick={vm.edits.open(saved)},modifier=Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Mist)) {
            Column(Modifier.padding(18.dp)) {
                Text(saved.name,color=Quiet)
                Text(evaluate(saved).getOrNull()?.let { "约 $it" }?:"参数已失效，请编辑",fontSize=23.sp)
                Text(saved.formula,fontSize=13.sp,color=Quiet)
            }
        }
    }
    OutlinedButton(onClick={vm.edits.open(Statistic(personId=person.id))}) { Text("＋ 新增统计") }
    draft?.let {
        var s by vm.edits.binding(draft)
        val output=evaluate(s)
        if(removing) {
            AlertDialog(onDismissRequest={removing=false},title={Text("删除这条统计？")},
                text={Text("仅移除统计公式和参数，关联的人物和事件将保留。")},
                confirmButton={TextButton(onClick={removing=false;vm.submit { removeStatistic(s) }}) { Text("确认删除") }},
                dismissButton={TextButton(onClick={removing=false}) { Text("取消") }})
            return
        }
        AlertDialog(onDismissRequest=vm.edits::requestClose,title={Text("编辑统计")},text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                if(data.stats.any { it.id==s.id }) TextButton(onClick={removing=true}) { Text("删除统计",color=Ember) }
                Text("修改下方示例或自定义公式，结果是按参数计算的估计值。")
                if(vm.edits.error.isNotEmpty()) Text(vm.edits.error,color=Ember)
                Field("名称",s.name) { s=s.copy(name=it) }
                Field("单位",s.unit) { s=s.copy(unit=it) }
                Field("参数，每行一个",s.variables,3) { s=s.copy(variables=it) }
                Pick("关联",listOf("" to "无")+active.map { it.id to it.title },s.eventId) { s=s.copy(eventId=it) }
                Field("公式",s.formula,2) { s=s.copy(formula=it) }
                Text("可用已过天数和关联事件的剩余天数。支持 + − × ÷、括号、min、max、ceil、floor。",color=Quiet,fontSize=13.sp)
                Text(output.fold({ "约 $it" },{ it.message?:"请检查公式" }),color=if(output.isSuccess) Ink else Ember)
            }
        },confirmButton={Button(enabled=!vm.edits.saving && output.isSuccess && s.name.isNotBlank(),onClick={
            vm.submit { statistic(s) }
        }) { Text("保存") }},dismissButton={TextButton(onClick=vm.edits::requestClose) { Text("取消") }})
    }
}
