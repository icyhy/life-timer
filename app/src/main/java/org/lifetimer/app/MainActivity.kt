package org.lifetimer.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.time.*
import kotlinx.coroutines.delay
import org.lifetimer.app.CalendarEngine.Phase
import kotlin.math.*

val Ink=Color(0xFF193F3B)
val Mist=Color(0xFFDDEDE5)
val Paper=Color(0xFFFAF9F4)
val Ember=Color(0xFFA94F31)
val Quiet=Color(0xFF4A6963)
val colors=lightColorScheme(primary=Ink, secondary=Ember, background=Paper, surface=Paper,
    onSurface=Ink, onBackground=Ink, secondaryContainer=Mist, onSecondaryContainer=Ink)

class MainActivity : ComponentActivity() {
    private val model: LifeViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try { model.edits.recover(savedInstanceState?.getString("edit-draft")) }
        catch(e:Exception) { android.widget.Toast.makeText(this,"未能读取草稿，已保存的记录不受影响",android.widget.Toast.LENGTH_LONG).show() }
        enableEdgeToEdge()
        val clock=ForegroundClock(this); lifecycle.addObserver(clock)
        setContent { CompositionLocalProvider(LocalWallTime provides clock.time) {
            MaterialTheme(colorScheme=colors) { LifeTimer(model,clock) }
        } }
    }
    override fun onSaveInstanceState(outState:Bundle) {
        try { model.edits.checkpoint()?.let { outState.putString("edit-draft",it) } }
        catch(e:Exception) { android.widget.Toast.makeText(this,"草稿暂存失败，请返回保存",android.widget.Toast.LENGTH_LONG).show() }
        super.onSaveInstanceState(outState)
    }
    override fun onDestroy() {
        if(isFinishing) model.edits.finish()
        super.onDestroy()
    }
}

data class Dated(val moment: Moment, val target: CalendarEngine.Target, val phase: Phase)
data class Editor(val event: Moment?=null,val person: Profile?=null)
val pages = listOf("时光","人生","足迹","我的")

@Composable
internal fun LifeTimer(vm: LifeViewModel,clock:ForegroundClock) {
    val data by vm.snapshot.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var past by rememberSaveable { mutableStateOf(false) }
    var focus by rememberSaveable { mutableStateOf("") }
    var opened by rememberSaveable { mutableStateOf("") }
    var photoOwner by rememberSaveable { mutableStateOf("") }
    var listing by rememberSaveable { mutableStateOf(false) }
    val pagesState=rememberSaveableStateHolder()
    var week by rememberSaveable { mutableStateOf("") }
    var weekPerson by rememberSaveable { mutableStateOf("") }
    val editing=vm.edits.current?.original
    val now=LocalWallTime.current.toInstant()
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val snackbar=remember { SnackbarHostState() }
    LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(it) } }
    val targets = remember(data) {
        data.events.filter { it.state=="active" }.mapNotNull { m ->
            runCatching { data.target(m) }.getOrNull()?.let { m to it }
        }
    }
    val seconds = targets.any { it.second.instant!=null }
    LaunchedEffect(lifecycle, seconds) {
        if(seconds) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                clock.refresh()
                delay(1000L-Math.floorMod(System.currentTimeMillis(),1000L))
            }
        }
    }
    val events=targets.map { (moment,target) -> Dated(moment,target,target.phase(now)) }
    val current=events.find { it.moment.id==opened }
    LaunchedEffect(data.events) {
        if (data.events.isNotEmpty() && focus.isEmpty()) {
            val first=events.find { it.moment.pinned } ?: events.find { it.phase!=Phase.PAST } ?: events.firstOrNull()
            if (first!=null) {
                past=first.phase==Phase.PAST
                focus=first.moment.id.takeIf { first.moment.pinned } ?: "_"
            }
        }
    }
    fun show(m: Moment) {
        focus=m.id
        past=data.target(m).phase(Instant.now())==Phase.PAST
        listing=false
        tab=0
    }
    fun select(m: Moment) { opened=m.id; listing=false }
    fun edit(m: Moment) { vm.edits.open(m) }
    fun close() {
        when {
            editing!=null -> vm.edits.requestClose()
            photoOwner.isNotEmpty() -> photoOwner=""
            listing -> listing=false
            opened.isNotEmpty() -> opened=""
            week.isNotEmpty() && tab==2 -> { week="";tab=1 }
            else -> tab=0
        }
    }
    val overlay=editing!=null || listing || current!=null || photoOwner.isNotEmpty()
    BackHandler(overlay || tab!=0) { close() }
    Scaffold(contentWindowInsets=WindowInsets.safeDrawing,
        snackbarHost={SnackbarHost(snackbar)},
        bottomBar={
            if (!overlay) NavigationBar(containerColor=Paper,tonalElevation=0.dp) {
                pages.forEachIndexed { i,name ->
                    NavigationBarItem(selected=tab==i,onClick={week="";tab=i},label={Text(name)},icon={
                        Canvas(Modifier.size(24.dp)) { navIcon(i,if(tab==i) Ink else Quiet) }
                    })
                }
            }
        }
    ) { padding ->
        // safeDrawing already includes the IME when the bottom bar is hidden.
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            when {
                data.tags.isEmpty() -> CircularProgressIndicator()
                editing is Profile -> ProfileForm(editing,vm,::close)
                editing is Moment -> EventForm(editing,data,vm,::close) { saved ->
                    if (saved.parent.isNotEmpty()) {
                        opened=saved.parent
                    } else {
                        opened=""; show(saved)
                    }
                }
                listing -> EventList(events,data,::close,{ show(it) }) { edit(Moment()) }
                photoOwner.isNotEmpty() -> key(photoOwner) { AnniversaryReader(photoOwner,data,vm,::close) }
                current!=null -> Detail(current,data,vm,::close,::edit,::select) { photoOwner=current.moment.id }
                tab==1 || editing is Statistic -> pagesState.SaveableStateProvider("weeks") {
                    Weeks(data,vm,{ person,start ->
                        pagesState.removeState("weekTimeline");weekPerson=person;week=start.toString();tab=2
                    }) { vm.edits.open(Profile()) }
                }
                tab==0 -> ClockPage(events,data,past,focus,now,
                    { past=it; focus="_" },{ focus=it },{ listing=true },::edit,::select,vm) { photoOwner=it }
                tab==2 -> pagesState.SaveableStateProvider(if(week.isEmpty()) "timeline" else "weekTimeline") {
                    Timeline(data,vm,if(week.isEmpty()) "" else weekPerson,week,if(week.isEmpty()) null else ::close,::select)
                }
                else -> Settings(data,vm) { vm.edits.open(it) }
            }
        }
    }
    vm.edits.draft<Entry>()?.let { JournalEditor(vm,it) }
    if(vm.edits.discarding) AlertDialog(onDismissRequest=vm.edits::keepEditing,
        title={Text("放弃未保存的修改？")},text={Text("可以继续编辑，已保存的记录不会改变。")},
        confirmButton={TextButton(onClick=vm.edits::finish) { Text("放弃修改") }},
        dismissButton={TextButton(onClick=vm.edits::keepEditing) { Text("继续编辑") }})
}

fun DrawScope.navIcon(i:Int,c:Color) {
    val w=size.width; val stroke=androidx.compose.ui.graphics.drawscope.Stroke(w*.067f)
    fun line(x:Float,y:Float,a:Float,b:Float)=drawLine(c,Offset(x*w,y*w),Offset(a*w,b*w),stroke.width,StrokeCap.Round)
    when(i) {
        0 -> { drawCircle(c,w*.42f,style=stroke);line(.5f,.25f,.5f,.51f);line(.5f,.51f,.69f,.65f) }
        1 -> { drawArc(c,180f,180f,false,Offset(w*.15f,w*.28f),Size(.7f*w,.7f*w),style=stroke)
            line(.08f,.68f,.92f,.68f);line(.23f,.86f,.77f,.86f);line(.5f,.04f,.5f,.12f) }
        2 -> { drawCircle(c,w*.11f,Offset(.2f*w,.77f*w),style=stroke)
            line(.31f,.77f,.72f,.77f);drawArc(c,-90f,180f,false,Offset(w*.57f,w*.47f),Size(w*.3f,w*.3f),style=stroke)
            line(.72f,.47f,.31f,.47f); drawArc(c,90f,180f,false,Offset(w*.16f,w*.17f),Size(w*.3f,w*.3f),style=stroke);line(.31f,.17f,.77f,.17f) }
        else -> { drawCircle(c,w*.2f,Offset(.5f*w,.29f*w),style=stroke);drawArc(c,180f,180f,false,Offset(w*.11f,w*.59f),Size(.78f*w,.62f*w),style=stroke) }
    }
}

@Composable
internal fun Lake(past:Boolean,scene:Scene,still:Boolean,harbor:HarborFrame?=null,sail:Sail=Sail.CLAY) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val moving=!still && scene!=Scene.STATIC && lifecycle==Lifecycle.State.RESUMED
    val ripple=remember(scene,past) { Animatable(0f) }
    var played by remember(scene,past) { mutableStateOf(false) }
    var animating by remember(scene,past) { mutableStateOf(false) }
    LaunchedEffect(ripple,moving) {
        if(moving && !played && coroutineContext[MotionDurationScale]?.scaleFactor!=0f) {
            played=true; animating=true
            try { ripple.animateTo(1f,tween(850)) } finally { animating=false }
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val w=size.width; val h=size.height
        val sky=when(scene) {
            Scene.DAWN -> if(past) Color(0xFFF3CEB9) else Color(0xFFD4DAEA)
            Scene.DAY -> if(past) Color(0xFFF4E6C9) else Color(0xFFC9E8F1)
            Scene.DUSK -> if(past) Color(0xFFEFB29E) else Color(0xFFD8BED5)
            Scene.NIGHT -> if(past) Color(0xFF332934) else Color(0xFF16283F)
            else -> if(past) Color(0xFFF2DACE) else Color(0xFFDCECE9)
        }
        val horizon=when(scene) {
            Scene.NIGHT -> if(past) Color(0xFF654A51) else Color(0xFF456277)
            Scene.DUSK -> Color(0xFFFFCD94)
            Scene.DAWN -> Color(0xFFFFE4CF)
            else -> Color(0xFFFFF3DE)
        }
        drawRect(Brush.verticalGradient(listOf(sky,horizon),endY=h*.65f))
        if(scene==Scene.NIGHT) repeat(48) { star ->
            drawCircle(Paper.copy(alpha=.4f+(star%4)*.12f),(.7f+(star%3)*.35f).dp.toPx(),Offset(w*((star*73+11)%101)/101f,h*((star*29+3)%59)/110f))
        }
        val sun=if(scene==Scene.NIGHT) Color(0xFFFFEAC8) else if(past) Color(0xFFEE9362) else Color(0xFFFFB277)
        // Keep bright discs out of the central countdown, including at large font scales.
        val sunHeight=when(scene) { Scene.DAY -> .46f; Scene.NIGHT -> .46f; Scene.DAWN -> .57f; else -> .56f }
        if(scene==Scene.NIGHT || scene==Scene.DAY)
            drawCircle(sun,min(w*.052f,h*.035f),Offset(w*.885f,h*sunHeight))
        else drawCircle(sun,min(w*.084f,h*.05f),Offset(w*.72f,h*sunHeight))
        val mountains=if(past) listOf(0xFFE1BE9C,0xFFC19A81,0xFF956D5E,0xFF664C42) else
            listOf(0xFFC5D4C6,0xFF9AB9B0,0xFF5D8981,0xFF2E5D57)
        mountains.forEachIndexed { j,rgb ->
            val shape=Path().apply {
                moveTo(0f,h*.71f)
                for (x in 0..200) {
                    val u=x/200f
                    val y=.61f+j*.032f-.14f*abs(u-.52f)+.017f*sin(8f*u+j*2f)+.004f*sin(57f*u+j)+.003f*sin(x*3.7f)
                    lineTo(w*u,h*y)
                }
                lineTo(w,h*.71f); close()
            }
            drawPath(shape,if(scene==Scene.NIGHT) lerp(Color(rgb),sky,.64f) else Color(rgb))
        }
        val deep=if(past) Color(0xFF48332C) else Color(0xFF153D3A)
        val shore=if(scene==Scene.NIGHT) horizon else if(past) Color(0xFFE4B38C) else Color(0xFF99BCB4)
        drawRect(Brush.verticalGradient(listOf(shore,deep),
            startY=h*.69f,endY=h*.88f),Offset(0f,.69f*h),Size(w,h*.31f))
        repeat(85) { i ->
            val x=w*((i*83)%101)/101f; val y=h*(.694f+((i*31)%87)/760f)
            drawLine(Paper.copy(alpha=.26f),Offset(x,y),Offset(x+w*.045f,y),1.dp.toPx())
        }
        val mast=if(harbor!=null) drawHarbor(harbor,sail,scene) else {
            val center=w*.54f
            drawPath(Path().apply { moveTo(center,h*.705f);lineTo(center,h*.768f);lineTo(center-w*.055f,h*.768f);close() },Paper)
            drawPath(Path().apply { moveTo(center+w*.008f,h*.72f);lineTo(center+w*.008f,h*.768f);lineTo(center+w*.044f,h*.768f);close() },Color(0xFFF5BD85))
            drawLine(deep,Offset(center-w*.06f,h*.776f),Offset(center+w*.05f,h*.776f),4.dp.toPx(),StrokeCap.Round)
            center
        }
        val wave=ripple.value
        if(moving && animating && wave>0f && wave<1f) {
            val width=w*(.04f+.14f*wave); val height=h*(.004f+.01f*wave)
            drawOval(Paper.copy(alpha=.52f*(1f-wave)),Offset(mast-width/2,h*.79f-height/2),Size(width,height),
                style=androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        }
    }
}

@Composable
fun ClockPage(all:List<Dated>,data:Snapshot,past:Boolean,focus:String,now:Instant,
    switch:(Boolean)->Unit,focusOn:(String)->Unit,list:()->Unit,edit:(Moment)->Unit,
    detail:(Moment)->Unit,vm:LifeViewModel,readPhotos:(String)->Unit) {
    val items=all.filter { (it.phase==Phase.PAST)==past && (it.moment.parent.isEmpty() || it.moment.pinned || it.moment.id==focus) }
        .sortedWith(compareByDescending<Dated> { it.moment.pinned }
            .thenBy { it.phase==Phase.PENDING }
            .thenBy { it.target.first.toEpochDay() * (if(past) -1L else 1L) }
            .thenBy { it.target.instant }.thenBy { it.moment.id })
    val home by vm.home.state.collectAsStateWithLifecycle()
    val local=LocalWallTime.current
    val myScene=remember(home.scene,local.hour) { home.scene.at(local) }
    val pager=key(past) { rememberPagerState(initialPage=items.indexOfFirst { it.moment.id==focus }.coerceAtLeast(0)) { items.size } }
    val shown=items.getOrNull(pager.currentPage)
    val style=remember(home.styles,shown?.moment?.id) { shown?.let { home.styleFor(it.moment.id) } ?: EventStyle() }
    val scene=style.scene(myScene)
    val harbor=shown?.takeIf { style.theme==HomeTheme.HARBOR }?.harborFrame(now,scene,style.lamp)
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val foreground=lifecycle==Lifecycle.State.RESUMED && vm.edits.current==null
    val night=scene==Scene.NIGHT
    val foregroundInk=if(night) Paper else if(past && scene!=Scene.STATIC) Color(0xFF482E28) else Ink
    val secondaryInk=if(night) Color(0xFFE1E6E9) else if(scene==Scene.STATIC) Quiet else foregroundInk
    var readingHash by rememberSaveable { mutableStateOf("") }
    val largeText=LocalDensity.current.fontScale>1.2f
    val scrim=(if(night) Color(0xFF192636) else Paper).copy(alpha=.92f)
    Box(Modifier.fillMaxSize()) {
        Lake(past,scene,home.still || myScene==Scene.STATIC || !foreground,harbor,style.sail)
        Column {
            ActionRow(Modifier.padding(horizontal=8.dp)) {
                TextButton(onClick=list) { Text("全部",color=foregroundInk) }
                for (p in listOf(true,false)) {
                    TextButton(onClick={switch(p)}) {
                        Text(if(p) "过去" else "未来",fontSize=18.sp,color=if(p==past) foregroundInk else secondaryInk,
                            fontWeight=if(p==past) FontWeight.Bold else FontWeight.Normal,
                            textDecoration=if(p==past) TextDecoration.Underline else null)
                    }
                }
                TextButton(onClick={edit(Moment())}) { Text("新建",color=foregroundInk) }
            }
            if (items.isEmpty()) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top=24.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    Text(if(past) "记下一个走过的日子" else "你在期待哪一天？",fontFamily=FontFamily.Serif,fontSize=23.sp,color=foregroundInk)
                    Spacer(Modifier.height(20.dp))
                    Button(onClick={ edit(Moment(value=LocalDate.now().minusDays(if(past) 1 else -1).toString())) }) {
                        Text("添加事件")
                    }
                }
            } else key(past) {
                LaunchedEffect(focus,items.map { it.moment.id }) {
                    val to=items.indexOfFirst { it.moment.id==focus }
                    if(to>=0 && to!=pager.currentPage && !pager.isScrollInProgress) pager.scrollToPage(to)
                }
                LaunchedEffect(pager,items.map { it.moment.id }) {
                    var swiping=false
                    snapshotFlow { pager.isScrollInProgress }.collect { moving ->
                        if (!moving && swiping) items.getOrNull(pager.settledPage)?.let { focusOn(it.moment.id) }
                        swiping=moving
                    }
                }
                HorizontalPager(state=pager,modifier=Modifier.weight(1f),key={items[it].moment.id}) { i ->
                    val d=items[i]
                    val m=d.moment
                    val goal=d.target
                    val count=goal.count(now,m.unit)
                    val title=when(d.phase) {
                        Phase.PAST -> m.title+"至今"
                        Phase.TODAY,Phase.PENDING,Phase.WINDOW -> m.title
                        else -> if(goal.first!=goal.last) m.title+" · 预计" else "距离"+m.title+(if(goal.estimate) "约还有" else "还有")
                    }
                    val units=if(goal.instant!=null) listOf("天","周","年月日","时分秒","小时","秒") else listOf("天","周","年月日")
                    val progress=goal.progress(progressStart(m.start),now)
                    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal=22.dp)) {
                        val compact=maxHeight<475.dp
                        val size=min(maxWidth.value,maxHeight.value*.61f)
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.SpaceBetween) {
                            Column(Modifier.fillMaxWidth().padding(top=if(compact) 0.dp else (this@BoxWithConstraints.maxHeight*.065f))
                                .then(if(compact || largeText) Modifier.background(scrim,MaterialTheme.shapes.medium) else Modifier),
                                horizontalAlignment=Alignment.CenterHorizontally) {
                                Text(title,Modifier.clickable { detail(m) }.padding(6.dp),fontSize=if(compact) 17.sp else 23.sp,
                                    textAlign=TextAlign.Center,maxLines=2,overflow=TextOverflow.Ellipsis,fontFamily=FontFamily.Serif,color=foregroundInk)
                                Row(Modifier.clickable {
                                    if(d.phase==Phase.PENDING || goal.first!=goal.last) edit(m)
                                    else vm.write { switchUnit(m,units[(units.indexOf(m.unit)+1)%units.size]) }
                                }.padding(vertical=5.dp),verticalAlignment=Alignment.Bottom) {
                                    val big=count.matches(Regex("[0-9]+ 天"))
                                    Text(if(big) count.dropLast(2) else count,
                                        fontSize=if(big) min(130f,size*1.35f/count.dropLast(2).length.coerceAtLeast(4)).sp
                                            else min(size*.145f,size*1.38f/count.length).coerceAtLeast(15f).sp,
                                        maxLines=2,fontFamily=FontFamily.Serif,textAlign=TextAlign.Center,color=foregroundInk)
                                    if(big) Text(" 天",Modifier.padding(bottom=(size*.06f).dp),fontSize=20.sp,color=foregroundInk)
                                }
                                TextButton(onClick={edit(m)}) {
                                    Text(if(d.phase==Phase.PENDING) "确认、延期或取消  ›" else
                                        listOfNotNull(goal.label.takeIf { goal.first==goal.last },data.tagsById[m.category]?.name,
                                            if(goal.estimate) "预估" else null).joinToString("   ·   ")+"  ›",color=secondaryInk)
                                }
                                if(foreground && i==pager.settledPage && !pager.isScrollInProgress && goal.anniversaryAt(now)
                                    && availablePhotos(m.id,data,home).isNotEmpty()) {
                                    TextButton(onClick={readPhotos(m.id)}) { Text("时光照片  ›",color=secondaryInk) }
                                }
                                if(foreground && home.enabled && i==pager.settledPage && !pager.isScrollInProgress) {
                                    ClockMemory(data,m.id,now.atZone(goal.zone).toLocalDate(),home,vm,night,readingHash) { readingHash=it }
                                }
                            }
                            Column(Modifier.fillMaxWidth().background(Ink.copy(alpha=.85f))) {
                                if (progress>=0) {
                                    Text("已走过 %.1f%%".format(progress*100),color=Paper,fontSize=13.sp)
                                    LinearProgressIndicator(progress={progress.toFloat()},modifier=Modifier.fillMaxWidth().padding(top=8.dp),
                                        color=Color(0xFFFFDBA0),trackColor=Paper.copy(.35f))
                                }
                                ActionRow {
                                    TextButton(onClick={detail(m)}) { Text("事件详情  ›",color=Paper) }
                                    Text("${i+1} / ${items.size}",color=Paper,fontSize=13.sp)
                                    TextButton(onClick={ vm.write { pin(m) } }) { Text(if(m.pinned) "取消置顶" else "置顶",color=Paper) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
