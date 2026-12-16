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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.time.*
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.*

@Composable
fun Settings(data:Snapshot,vm:LifeViewModel,edit:(Profile)->Unit) {
    var tag by remember { mutableStateOf<Category?>(null) }
    var direct by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if(direct) { DirectFrameScreen(null,null) { direct=false }; return }
    Form("我的") {
        HomeSettings(vm)
        HorizontalDivider()
        FramePhone { direct=true }
        HorizontalDivider()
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
        Text("已取消和回收站  ·  ${removed.size} 个事件，${data.entries.count { it.deleted }} 条手记",fontSize=19.sp)
        removed.forEach { m ->
            ListItem(headlineContent={Text(m.title)},supportingContent={Text(if(m.state=="deleted") "已移除" else "已取消")},
                trailingContent={TextButton(onClick={vm.write { setState(m,"active") }}) { Text("恢复") }})
        }
        data.entries.filter { it.deleted }.forEach { entry ->
            ListItem(headlineContent={Text("${entry.date} · ${data.byId[entry.momentId]?.title.orEmpty()}")},
                supportingContent={Text(entry.body.ifEmpty { "${entry.images().size} 张照片" },maxLines=2)},
                trailingContent={TextButton(onClick={vm.write { restoreEntry(entry) }}) { Text("恢复手记") }})
        }
        ArchiveButton(data,vm)
        SyncButton(vm.syncBinding)
        val label = if (BuildConfig.APPLICATION_ID.endsWith(".trial")) R.string.trial_name else R.string.app_name
        Text("${androidx.compose.ui.res.stringResource(label)}  ·  ${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）\n日常记录可离线使用；绘图、相框直连和家庭分享使用网关。卸载前请导出并核对私人备份。",color=Quiet)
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
fun Weeks(data:Snapshot,vm:LifeViewModel,visit:(String,LocalDate)->Unit,add:()->Unit) {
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
            key(person.id) { WeekGrid(data,person,from,to,visit) }
            var overview by rememberSaveable { mutableStateOf(false) }
            TextButton(onClick={overview=!overview}) { Text(if(overview) "收起总览" else "查看一生总览") }
            if(overview) {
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
private fun WeekGrid(data:Snapshot,person:Profile,birth:LocalDate,today:LocalDate,visit:(String,LocalDate)->Unit) {
    var year by rememberSaveable { mutableIntStateOf(today.year) }
    var input by rememberSaveable(year) { mutableStateOf(year.toString()) }
    var columns by rememberSaveable { mutableIntStateOf(7) }
    var position by rememberSaveable { mutableStateOf(weekStart(birth,today).toString()) }
    val first=weekStart(birth,maxOf(birth,LocalDate.of(year,1,1)))
    val last=weekStart(birth,minOf(today,LocalDate.of(year,12,31)))
    val now=LocalWallTime.current.toInstant()
    val counts=remember(data,person.id,birth,now) { data.history(now).filter { it.moment.involves(person.id) && it.date>=birth }
        .groupingBy { weekStart(birth,it.date) }.eachCount() }
    Field("跳至年份（${birth.year}–${today.year}）",input) { input=it.take(4) }
    ActionRow {
        TextButton(enabled=year>birth.year,onClick={year--}) { Text("上一年") }
        TextButton(enabled=(input.toIntOrNull() ?: 0) in birth.year..today.year,onClick={year=input.toInt()}) { Text("跳转") }
        TextButton(enabled=year<today.year,onClick={year++}) { Text("下一年") }
    }
    Choices("格子大小 · $year 年",listOf("小","中","大"),when(columns){10->"小";7->"中";else->"大"}) {
        columns=when(it){"小"->10;"中"->7;else->4}
    }
    Text("按出生日起每七天一格；● 表示有记录，点格查看这一周。",color=Quiet)
    val dates=generateSequence(first) { it.plusWeeks(1) }.takeWhile { it<=last }.toList()
    for(row in dates.chunked(columns)) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(2.dp)) {
        for(date in row) {
            val count=counts[date] ?: 0
            Box(Modifier.weight(1f).heightIn(min=42.dp).background(if(date.toString()==position) Ember else Mist)
                .clickable(onClickLabel="$date 至 ${date.plusDays(6)}，$count 条记录") { position=date.toString();visit(person.id,date) }
                .padding(2.dp),contentAlignment=Alignment.Center) {
                Text("${ChronoUnit.WEEKS.between(birth,date)+1}"+(if(count>0) "●" else ""),fontSize=11.sp)
            }
        }
        repeat(columns-row.size) { Spacer(Modifier.weight(1f)) }
    }
    Text("定位：$position 至 ${LocalDate.parse(position).plusDays(6)}",color=Quiet)
}

@Composable
fun Timeline(data:Snapshot,vm:LifeViewModel,initialPerson:String,week:String,close:(()->Unit)?,select:(Moment)->Unit) {
    var person by rememberSaveable { mutableStateOf(initialPerson) }
    var category by rememberSaveable { mutableStateOf("") }; var year by rememberSaveable { mutableStateOf("") }
    var start by rememberSaveable { mutableStateOf(week) }; var end by rememberSaveable { mutableStateOf(if(week.isEmpty()) "" else LocalDate.parse(week).plusDays(6).toString()) }
    var text by rememberSaveable { mutableStateOf("") }; var expanded by rememberSaveable { mutableStateOf(false) }
    var filling by rememberSaveable { mutableStateOf(false) }
    val filter=HistoryFilter(person,category,year,start,end,text)
    val now=LocalWallTime.current
    val history=remember(data,now.toInstant().epochSecond/60) { data.history(now.toInstant()) }
    val rows=remember(history,filter) { history.filter(filter::matches).groupBy { YearMonth.from(it.date) } }
    Column(Modifier.fillMaxSize().padding(horizontal=20.dp)) {
        Header(if(week.isEmpty()) "足迹" else "这周的足迹",close)
        LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            item {
                Text(listOf(data.peopleById[person]?.name,data.tagsById[category]?.name,year,start,end,text).filterNotNull().filter(String::isNotBlank).joinToString(" · ").ifEmpty { "全部记录" })
                ActionRow {
                    TextButton(onClick={expanded=!expanded}) { Text(if(expanded) "收起筛选" else "筛选") }
                    TextButton(onClick={filling=true}) { Text("＋ 补写手记") }
                }
                if(expanded) {
                    Pick("人物",listOf("" to "全部")+data.people.map { it.id to it.name },person) { person=it }
                    Pick("分类",listOf("" to "全部")+data.tags.map { it.id to it.name },category) { category=it }
                    Field("年份（可留空）",year) { year=it }; DateField("从",start) { start=it }; DateField("至",end) { end=it }
                    Field("标题、正文或照片说明",text) { text=it }
                    TextButton(onClick={person="";category="";year="";start="";end="";text=""}) { Text("清除筛选") }
                }
                if(!filter.valid) Text("请检查年份和起止日期",color=Ember)
            }
            if(rows.isEmpty()) item { Text("此范围还没有足迹。",color=Quiet) }
            rows.forEach { (month,records) ->
                item(key="month:$month") { Text(month.toString(),fontSize=20.sp,color=Ember) }
                items(records,key={if(it.entry!=null) "entry:${it.entry.id}" else "moment:${it.moment.id}"}) { row ->
                    val event=row.moment; val entry=row.entry
                    Column(Modifier.fillMaxWidth().clickable {
                        if(event.state=="active") select(event) else if(entry!=null) vm.edits.open(entry)
                    }.padding(vertical=8.dp)) {
                        val subject=data.peopleById[person.ifEmpty { event.owner }]
                        val age=subject?.birth?.takeIf(String::isNotEmpty)?.let { ageOn(LocalDate.parse(it),row.date) }
                        Text("${row.date}"+if(age!=null) " · ${subject?.name} $age 岁" else "",color=Quiet)
                        Text(event.title,fontSize=21.sp); Text(entry?.body ?: event.note,maxLines=4)
                        entry?.images()?.firstOrNull()?.let { Photo(it.id,it.caption) }
                    }; HorizontalDivider()
                }
            }
        }
    }
    if(filling) {
        val options=data.events.filter { it.state=="active" && (person.isEmpty() || it.involves(person)) && (category.isEmpty() || it.category==category) }
        var event by rememberSaveable { mutableStateOf(options.firstOrNull()?.id.orEmpty()) }
        var date by rememberSaveable { mutableStateOf(start.ifEmpty { now.toLocalDate().toString() }) }
        AlertDialog(onDismissRequest={filling=false},title={Text("选择补写的位置")},text={Column {
            if(options.isEmpty()) Text("没有符合条件的事件，请调整筛选或先创建事件。")
            else Pick("事件",options.map { it.id to it.title },event) { event=it }
            DateField("手记日期",date) { date=it }
        }},confirmButton={TextButton(enabled=options.any { it.id==event } && runCatching { LocalDate.parse(date).year in 1..9999 }.getOrDefault(false),
            onClick={filling=false;vm.edits.open(Entry(momentId=event,date=date,body=""))}) { Text("开始补写") }},
            dismissButton={TextButton(onClick={filling=false}) { Text("取消") }})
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

internal fun copyPhoto(context:Context,uri:Uri,dest:File,remaining:Long=BackupZip.albumLimit) {
    try {
        requireNotNull(context.contentResolver.openInputStream(uri)) { "照片已移动或不可读取，请重新选择" }.use { input ->
            dest.outputStream().use { output ->
                val buffer=ByteArray(65536)
                var total=0L
                while(true) {
                    val n=input.read(buffer)
                    if(n<0) break
                    total+=n
                    require(total<=BackupZip.photoLimit) { "请选择 50 MiB 以内的照片" }
                    require(total<=remaining) { albumLimitMessage }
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
fun Photo(name:String,caption:String="",draftFile:File?=null,reading:Boolean=false) {
    var full by rememberSaveable(name) { mutableStateOf(false) }
    Column(Modifier.clickable(onClickLabel="查看原图") { full=true }) {
        PhotoBitmap(name,caption,draftFile,false,reading)
        if(caption.isNotBlank()) Text(caption,color=Quiet)
    }
    if(full) androidx.compose.ui.window.Dialog(onDismissRequest={full=false},
        properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        Box(Modifier.fillMaxSize().background(Ink).safeDrawingPadding(),contentAlignment=Alignment.Center) {
            PhotoBitmap(name,caption,draftFile,true)
            Button(onClick={full=false},modifier=Modifier.align(Alignment.TopEnd)) { Text("关闭原图") }
            if(caption.isNotEmpty()) Text(caption,Modifier.align(Alignment.BottomCenter).background(Paper).padding(8.dp))
        }
    }
}

@Composable
internal fun PhotoBitmap(name:String,caption:String,draftFile:File?,full:Boolean,reading:Boolean=false) {
    val context=LocalContext.current
    var attempt by remember(name) { mutableIntStateOf(0) }
    var loading by remember(name) { mutableStateOf(true) }
    var bitmap by remember(name) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(name,attempt,full,reading,draftFile) {
        loading=true
        bitmap=try { withContext(Dispatchers.IO) {
            val source=draftFile ?: File(context.filesDir,"photos/$name")
            if(!source.isFile) return@withContext null
            val path=source.path
            val thumb=File(context.cacheDir,"thumb-$name-${source.length()}-${source.lastModified()}.jpg")
            if(!full && !reading && draftFile==null && thumb.isFile) BitmapFactory.decodeFile(thumb.path)?.let { return@withContext it }
            val opts=BitmapFactory.Options().apply { inJustDecodeBounds=true }
            BitmapFactory.decodeFile(path,opts)
            val limit=if(full) 2400 else if(reading) 1440 else 384
            while(maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize.coerceAtLeast(1)>limit) {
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
            Bitmap.createBitmap(original,0,0,original.width,original.height,transform,true).also { oriented ->
                if(oriented!==original) original.recycle()
                if(!full && !reading && draftFile==null) runCatching {
                    val temp=File.createTempFile("thumb-",".part",context.cacheDir)
                    try { if(temp.outputStream().use { oriented.compress(Bitmap.CompressFormat.JPEG,85,it) }) temp.renameTo(thumb) }
                    finally { temp.delete() }
                }
            }
        } } catch(e:CancellationException) { throw e } catch(e:Exception) { null }
        loading=false
    }
    bitmap?.let {
        Image(it.asImageBitmap(),contentDescription=caption.ifEmpty { "手记照片" },contentScale=ContentScale.Fit,
            modifier=if(full) Modifier.fillMaxSize() else Modifier.fillMaxWidth().heightIn(max=if(reading) 420.dp else 180.dp).clip(RoundedCornerShape(12.dp)))
    } ?: Column { Text(if(loading) "正在读取照片…" else "照片缺失或已损坏，请在「编辑手记」中重新选择",color=if(full) Paper else Quiet)
        if(!loading) Button(onClick={attempt++}) { Text("重试读取") }
    }
}

@Composable
fun Detail(d:Dated,data:Snapshot,vm:LifeViewModel,close:()->Unit,edit:(Moment)->Unit,select:(Moment)->Unit,readPhotos:()->Unit) {
    val m=d.moment
    var managingPhotos by rememberSaveable(m.id) { mutableStateOf(false) }
    if(managingPhotos) {
        AnniversarySettings(m,data,vm) { managingPhotos=false }; return
    }
    var deleting by remember(m.id) { mutableStateOf(false) }
    var trash by remember(m.id) { mutableStateOf<Entry?>(null) }
    val entries=data.entries.filter { !it.deleted && it.momentId==m.id }
    val day=LocalWallTime.current.withZoneSameInstant(d.target.zone).toLocalDate()
    val sources=remember(data,m.id,day) { data.memories(m.id,day).associateBy { it.kind to it.id } }
    val album=entries.flatMap { it.images() }
    Form("事件详情",close) {
        Text(m.title,fontSize=28.sp,fontFamily=FontFamily.Serif)
        album.find { it.id==m.cover }?.let { Photo(it.id,it.caption) }
        val progress=d.target.progress(progressStart(m.start),LocalWallTime.current.toInstant())
        if(progress>=0) { Text("进度 %.1f%%".format(progress*100)); LinearProgressIndicator(progress={progress.toFloat()},modifier=Modifier.fillMaxWidth()) }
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
        EventStyleButton(d,vm)
        PosterButton(d,vm)
        Text("首页回忆只展示逐条选入的旧记录。可在「我的」开启或关闭；修改、取消或回收后需要重新选入。",color=Quiet)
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
            MemoryPermission(sources["里程碑" to child.id],vm)
        }
        TextButton(onClick={edit(Moment(parent=m.id,owner=m.owner,others=m.others,category=m.category,
            zone=m.zone,kind="相对",anchor=m.id,value="-100",estimated=m.estimated))}) { Text("＋ 添加子事件或里程碑") }
        HorizontalDivider()
        Text("相册 · ${album.size} 张",fontSize=19.sp)
        TextButton(onClick={managingPhotos=true}) { Text("纪念日照片 · 管理选择") }
        val home by vm.home.state.collectAsStateWithLifecycle()
        if(availablePhotos(m.id,data,home).isNotEmpty()) TextButton(onClick=readPhotos) { Text("重看时光照片  ›") }
        if(album.isNotEmpty()) LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            items(album) { image -> Column(Modifier.width(144.dp)) {
                Photo(image.id,image.caption)
                TextButton(onClick={vm.write { setCover(m.id,if(m.cover==image.id) "" else image.id) }}) { Text(if(m.cover==image.id) "取消封面" else "设为封面") }
            } }
        }
        Text("时光记录",fontSize=19.sp)
        val today=LocalWallTime.current.withZoneSameInstant(ZoneId.of(m.zone)).toLocalDate()
        Save("写一条手记") { vm.edits.open(Entry(momentId=m.id,date=today.toString(),body="")) }
        entries.forEach { entry ->
            Text(entry.date,color=Quiet)
            entry.images().firstOrNull()?.let { Photo(it.id,it.caption) }
            if(entry.body.isNotEmpty()) Text(entry.body)
            MemoryPermission(sources["手记" to entry.id],vm)
            ActionRow { TextButton(onClick={vm.edits.open(entry)}) { Text("编辑手记") }
                TextButton(onClick={trash=entry}) { Text("回收手记") } }
            HorizontalDivider()
        }
    }
    trash?.let { entry -> AlertDialog(onDismissRequest={trash=null},title={Text("回收 ${entry.date} 的手记？")},
        text={Text("照片保留，可在「我的」恢复手记。")},confirmButton={TextButton(onClick={vm.write { removeEntry(entry) };trash=null}) { Text("确认回收") }},
        dismissButton={TextButton(onClick={trash=null}) { Text("取消") }}) }
    if(deleting) AlertDialog(onDismissRequest={deleting=false},title={Text("如何处理子事件和手记？")},
        text={Column { Text("保留：子事件独立，引用本事件的活动倒计时固定为当前日期或区间；手记保留在足迹。一起回收：连同下级及手记移入回收站。原图均保留，可按上级、子事件、手记的顺序恢复。")
            TextButton(onClick={vm.write { recycleEvent(m.id,true);close() };deleting=false}) { Text("子事件与手记一起回收",color=Ember) } }},
        confirmButton={TextButton(onClick={vm.write { recycleEvent(m.id,false);close() };deleting=false}) { Text("仅回收此事件") }},
        dismissButton={TextButton(onClick={deleting=false}) { Text("取消") }})
}

@Composable
internal fun JournalEditor(vm:LifeViewModel,draft:EditDraft<Entry>) {
        val picker=rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris -> vm.appendPhotos(draft,uris) }
        var item by vm.edits.binding(draft)
        val saving=vm.edits.saving
        AlertDialog(onDismissRequest=vm.edits::requestClose,title={Text("记录这一天")},text={
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if(vm.edits.error.isNotEmpty()) Text(vm.edits.error,color=Ember)
                DateField("记录日期",item.date) { item=item.copy(date=it) }
                Field("文字",item.body,4) { item=item.copy(body=it) }
                val images=item.images()
                fun replace(next:List<AlbumImage>) { item=item.copy(picture="",album=next.encoded()) }
                images.forEachIndexed { index,image -> key(image.id) {
                    val file=remember(image.id) { runCatching { vm.edits.photoFile(image.id) }.getOrNull()?.takeIf(File::isFile) }
                    Photo(image.id,image.caption,file)
                    Field("第 ${index+1} 张说明",image.caption) { caption -> replace(images.map { if(it.id==image.id) it.copy(caption=caption.take(256)) else it }) }
                    ActionRow {
                        TextButton(enabled=!saving && index>0,onClick={ replace(images.toMutableList().apply { add(index-1,removeAt(index)) }) }) { Text("前移") }
                        TextButton(enabled=!saving && index<images.lastIndex,onClick={ replace(images.toMutableList().apply { add(index+1,removeAt(index)) }) }) { Text("后移") }
                        TextButton(enabled=!saving,onClick={replace(images.filterNot { it.id==image.id })}) { Text("移除此图") }
                    }
                } }
                TextButton(enabled=!saving,onClick={
                    try { picker.launch("image/*") } catch(e:android.content.ActivityNotFoundException) { vm.edits.failed("未找到可选择照片的应用") }
                }) {
                    Text("＋ 添加照片（可多选）")
                }
                if(draft.photo.isNotEmpty()) TextButton(enabled=!saving,onClick={vm.edits.update(draft) { it.copy(photo="") }}) { Text("撤销本次选图") }
            }
        },confirmButton={Button(enabled=!saving && (item.body.isNotBlank() || item.images().isNotEmpty() || draft.photo.isNotEmpty()),
            onClick={vm.saveJournal(draft)}) { Text(if(saving) "保存中" else "保存") }},
            dismissButton={TextButton(enabled=!saving,onClick=vm.edits::requestClose) { Text("取消") }})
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
