package org.lifetimer.app

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
private fun RiverLandscape() {
    Box(Modifier.fillMaxWidth().height(146.dp).clip(RoundedCornerShape(24.dp)).background(Brush.verticalGradient(listOf(Color(0xffb6d9d2),Color(0xffffe7b7))))) {
        Canvas(Modifier.fillMaxSize()) {
            val width=size.width; val height=size.height
            drawCircle(Color(0xfffff2c8),height*.14f,Offset(width*.79f,height*.26f))
            fun bank(color:Color,level:Float,bend:Float) {
                val path=Path().apply { moveTo(0f,height*level); cubicTo(width*.32f,height*(level-bend),width*.54f,height*(level+bend),width,height*(level-.03f)); lineTo(width,height); lineTo(0f,height); close() }; drawPath(path,color)
            }
            bank(Color(0xff93b6a9),.54f,.43f); bank(Color(0xff60877a),.64f,.25f); bank(Color(0xff9bcac1),.74f,.21f)
            repeat(13) { index -> val left=(index*137%100)/100f*width; val top=height*(.80f+(index%4)*.045f); drawLine(Color(0xffdbebd0),Offset(left,top),Offset(left+width*.06f,top),2f) }
        }
        Column(Modifier.padding(20.dp)) { Text("个人手记   /   RIVER",color=Ink,style=MaterialTheme.typography.labelMedium); Text("我的时光长河",color=Ink,style=MaterialTheme.typography.headlineMedium) }
    }
}

@Composable
internal fun RiverScreen(
    data:Snapshot,vm:LifeViewModel,close:()->Unit,
    calendar:@Composable (back:()->Unit, scenes:List<RiverScene>, open:(String)->Unit)->Unit,
    example:@Composable (back:()->Unit)->Unit,
    originals:@Composable (back:()->Unit, dreams:List<Dream>, title:String)->Unit
) {
    var page by rememberSaveable { mutableStateOf("river") }; var chosen by rememberSaveable { mutableStateOf("") }
    var newKind by rememberSaveable { mutableStateOf("回忆") }; var initialEra by rememberSaveable { mutableStateOf("") }
    val records=remember(data) { data.river() }; val scene=records.find { it.id==chosen }
    val listState=rememberLazyListState(); var filter by rememberSaveable { mutableStateOf("全部") }
    var version by rememberSaveable { mutableStateOf("") }
    var fromCalendar by rememberSaveable { mutableStateOf(false) }
    val source=if(scene?.origin=="dream") data.dreams.find { it.id==scene.sourceId && !it.deleted } else null
    val detached=remember(data) {
        val hidden=data.scenes.filter { it.origin=="dream" && it.hidden }.map { it.sourceId }.toSet()
        data.dreams.filter { !it.deleted && it.id in hidden }
    }
    fun back() { when(page) {
        "river" -> close()
        "edit","studio","share","direct","original" -> page=if(scene==null) "river" else "detail"
        "detail" -> page=if(fromCalendar) "calendar" else "river"
        else -> page="river"
    } }
    BackHandler { back() }
    fun create(kind:String,era:String) { fromCalendar=false; chosen=uid(); newKind=kind; initialEra=era; page="new" }
    when {
        page=="calendar" -> calendar(::back,records) { fromCalendar=true; chosen=it; page="detail" }
        page=="example" -> example(::back)
        page=="bin" -> originals(::back,data.dreams.filter { it.deleted },"回收站")
        page=="detached" -> originals(::back,detached,"已移出长河的原稿")
        page=="original" && source!=null -> originals(::back,listOf(source),"梦想原稿")
        page=="original" -> LaunchedEffect(chosen) { page="river" }
        page=="new" || page=="edit" && scene!=null -> key(chosen) { RiverEditor(if(page=="new") null else scene,chosen,newKind,initialEra,data,vm,{back()}) { page="detail" } }
        page=="studio" && scene!=null -> key(chosen) { DrawingStudio(scene,vm) { back() } }
        page=="family" -> FamilyScreen(null,null,::back)
        page=="share" && scene!=null -> FamilyScreen(scene,scene.art().find { it.version==version },::back)
        page=="direct" && scene!=null && scene.ownerId=="self" && !scene.hidden -> DirectFrameScreen(scene,scene.art().find { it.version==version },::back)
        page=="detail" && scene!=null -> key(chosen) { RiverDetail(scene,data,vm,{back()},{page="edit"},{page="studio"},{page="river"},{version=it;page="share"},{version=it;page="direct"},if(source==null) null else ({page="original"})) }
        page!="river" -> Form("场景",{page="river"}) { Text("正在读取，或这段时光已移除。") }
        else -> LazyColumn(state=listState,contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            item { Header("时光漫游",close); RiverLandscape() }
            item { ActionRow {
                OutlinedButton(onClick={page="calendar"}) { Text("日历") }
                OutlinedButton(onClick={page="family"}) { Text("那时的我们") }
            } }
            item { Text("从一处渡口开始。回忆与梦想，都可以停在同一年。",color=Quiet); Text("仅自己可见 · 可导出私人 ZIP，不发布到同步目录",style=MaterialTheme.typography.labelMedium,color=Quiet) }
            item { ActionRow { Button(onClick={create("回忆","")}) { Text("写回忆") }; OutlinedButton(onClick={create("梦想","")}) { Text("添梦想") } }; Choices("沿河拾取",listOf("全部","回忆","梦想"),filter) { filter=it } }
            if(filter=="梦想") item { ActionRow {
                TextButton(onClick={page="example"}) { Text("湖边示例") }
                if(detached.isNotEmpty()) TextButton(onClick={page="detached"}) { Text("已移出长河的原稿") }
                TextButton(onClick={page="bin"}) { Text("回收站") }
            } }
            val groups=records.filter { filter=="全部" || it.kind==filter }.groupBy { if(it.era.take(4).toIntOrNull()!=null) it.era.take(4)+" 年" else it.era.ifEmpty { "时间未定" } }
            if(groups.isEmpty()) item { Text("河面还很安静。写下第一段时光，不必记得确切日期。",Modifier.padding(16.dp),color=Quiet) }
            for((year,group) in groups) {
                item(key="year:$year") { Row(verticalAlignment=Alignment.CenterVertically) { Text("◉  $year",Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,color=Ink); TextButton(onClick={create(if(filter=="梦想") "梦想" else "回忆",group.first().era.takeIf { it.take(4).toIntOrNull()==null } ?: group.first().era.take(4))}) { Text("在此添一笔") } } }
                items(group,key={it.id}) { row -> Card(onClick={fromCalendar=false;chosen=row.id;page="detail"},modifier=Modifier.fillMaxWidth().padding(start=14.dp),colors=CardDefaults.cardColors(containerColor=if(row.kind=="回忆") Mist else Color(0xfff4e8da))) {
                    Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                        row.art().find { it.version==row.cover }?.let { PhotoBitmap(it.hash,"AI 生成封面",null,false) }
                        Text("${row.kind}  /  ${row.era.ifEmpty { "时间未定" }}",style=MaterialTheme.typography.labelMedium,color=Quiet); Text(row.title,style=MaterialTheme.typography.titleLarge); Text(row.story,maxLines=2,color=Quiet)
                    }
                } }
            }
        }
    }
}

@Composable
private fun RiverEditor(source:RiverScene?,id:String,kind:String,era:String,data:Snapshot,vm:LifeViewModel,back:()->Unit,saved:()->Unit) {
    val original=remember(id) { source }; val base=remember(id) { original ?: RiverScene(id=id,kind=kind,era=era) }
    var title by rememberSaveable { mutableStateOf(base.title) }; var story by rememberSaveable { mutableStateOf(base.story) }; var whenText by rememberSaveable { mutableStateOf(base.era) }
    var type by rememberSaveable { mutableStateOf(base.kind) }; var journal by rememberSaveable { mutableStateOf(base.journal) }
    var retained by rememberSaveable { mutableStateOf(ArrayList(base.photos())) }; var picked by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var busy by remember { mutableStateOf(false) }; var error by remember { mutableStateOf("") }; val scope=rememberCoroutineScope()
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if(uris.isNotEmpty()) picked=ArrayList((picked+uris.map(Uri::toString)).distinct()) }
    Form(if(original==null) "在河边写一笔" else "编辑这段时光",back) {
        Choices("记录类型",listOf("回忆","梦想"),type) { type=it }; Field("标题",title) { title=it.take(256) }; Field("这段时光",story,3) { story=it.take(64000) }
        Field("年代或阶段（选填）",whenText) { whenText=it }; Text("如 1998、1998–2001、1998 年夏、1998-07、1998-07-12 或「小学时」。留空放入时间未定。",color=Quiet)
        Pick("关联本地日记",listOf("" to "不关联")+data.entries.filter { !it.deleted || it.id==journal }.map { it.id to "${it.date} · ${it.body.take(20)}" },journal) { journal=it }
        for(photo in retained) { PhotoBitmap(photo,"原照",null,false); TextButton(onClick={retained=ArrayList(retained-photo)}) { Text("取消关联此照片") } }
        OutlinedButton(onClick={try { picker.launch(arrayOf("image/*")) } catch(_:android.content.ActivityNotFoundException) { error="无法打开系统照片选择器" }}) { Text("添加本机照片") }
        if(picked.isNotEmpty()) TextButton(onClick={picked=arrayListOf()}) { Text("待保存 ${picked.size} 张 · 撤销选择") }
        Text("长河中的修改仅保存在私人记录里，不改写原始手记或梦境。",color=Quiet)
        if(error.isNotEmpty()) Text(error,color=Ember)
        Button(enabled=!busy && title.isNotBlank() && validEra(whenText.trim()),onClick={ busy=true; scope.launch { try {
            vm.riverDrawing.save(original,base.copy(kind=type,title=title.trim(),story=story,era=whenText.trim(),journal=journal,album=retained.joinToString(",")),picked.map(Uri::parse)); saved()
        } catch(ex:CancellationException) { throw ex } catch(ex:Exception) { error=ex.message ?: "保存失败" } finally { busy=false } } }) { Text("保存到长河") }
    }
}

@Composable
private fun RiverDetail(scene:RiverScene,data:Snapshot,vm:LifeViewModel,back:()->Unit,edit:()->Unit,draw:()->Unit,removed:()->Unit,share:(String)->Unit,direct:(String)->Unit,original:(()->Unit)?) {
    var deleting by remember { mutableStateOf(false) }; var history by rememberSaveable { mutableStateOf(false) }
    fun save(next:RiverScene,done:()->Unit={})=vm.write { vm.riverDrawing.save(scene,next); done() }
    Form("拾起一段时光",back) {
        Text("${scene.era.ifEmpty { "时间未定" }}   /   ${scene.kind}   ·   ${if(scene.ownerId=="self") "仅自己可见" else "归属未知"}",color=Quiet); Text(scene.title,style=MaterialTheme.typography.headlineMedium)
        scene.art().find { it.version==scene.cover }?.let { PhotoBitmap(it.hash,"AI 生成封面",null,false,true); Text("AI 生成 · 场景封面",color=Quiet) }; Text(scene.story)
        ActionRow { Button(onClick=draw) { Text("画出来") }; OutlinedButton(onClick=edit) { Text("编辑场景") } }
        if(original!=null) OutlinedButton(onClick=original) { Text("查看梦想原稿") }
        data.entries.find { !it.deleted && it.id==scene.journal }?.let { Text("日记摘录 · ${it.date}",color=Quiet); Text(it.body) }
        scene.photos().forEach { PhotoBitmap(it,"关联原照",null,false,true); Text("原照 · 未发送",color=Quiet) }
        if(scene.art().isNotEmpty()) {
            OutlinedButton(onClick={history=!history}) { Text("画面版本（${scene.art().size}）") }
            if(history) for((index,work) in scene.art().withIndex().reversed()) {
                Text("第 ${index+1} 版 · AI 生成",style=MaterialTheme.typography.titleMedium); PhotoBitmap(work.hash,"AI 生成版本",null,false,true)
                Text("${work.agent} · ${work.provider}\n生成时的描述：${work.prompt}",color=Quiet)
                if(scene.ownerId=="self") OutlinedButton(onClick={share(work.version)}) { Text("分享这一版给家人") }
                if(scene.ownerId=="self" && !scene.hidden) OutlinedButton(onClick={direct(work.version)}) { Text("在我的相框展示这一版") }
                if(work.version!=scene.cover) Button(onClick={save(scene.copy(cover=work.version))}) { Text("留下这幅 · 设为封面") }
                else TextButton(onClick={save(scene.copy(cover=""))}) { Text("暂不采用 · 移下封面") }
                TextButton(onClick=draw) { Text("再画一版") }
            }
        }
        TextButton(onClick={deleting=true}) { Text("从长河移除",color=Ember) }
    }
    if(deleting) AlertDialog(onDismissRequest={deleting=false},title={Text("移除这段时光？")},text={Text("原始手记、梦想和照片不会被改写。未完成的绘图不会再从这里查询。")},confirmButton={TextButton(onClick={deleting=false;save(scene.copy(hidden=true),removed)}) { Text("确认移除") }},dismissButton={TextButton(onClick={deleting=false}) { Text("保留") }})
}