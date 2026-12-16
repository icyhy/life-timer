package org.lifetimer.app

import android.app.DatePickerDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import java.time.*
import java.time.format.DateTimeParseException

@Composable
@OptIn(ExperimentalLayoutApi::class)
fun ActionRow(modifier:Modifier=Modifier,content:@Composable ()->Unit) {
    FlowRow(modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceAround) { content() }
}

@Composable
fun Header(title:String,close:(()->Unit)?=null) {
    Row(Modifier.fillMaxWidth().padding(vertical=8.dp), verticalAlignment=Alignment.CenterVertically) {
        if(close!=null) TextButton(onClick=close) { Text("‹ 返回") }
        Text(title,fontSize=23.sp,fontFamily=FontFamily.Serif,fontWeight=FontWeight.Medium)
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
fun Form(title:String,close:(()->Unit)?=null,body:@Composable ColumnScope.()->Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal=20.dp)) {
        // A landscape keyboard can leave less than a header plus one text field.
        val showHeader = maxHeight >= 152.dp || !WindowInsets.isImeVisible
        Column(Modifier.fillMaxSize()) {
            if (showHeader) Header(title,close)
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom=32.dp),
                verticalArrangement=Arrangement.spacedBy(12.dp),content=body)
        }
    }
}

@Composable
fun Field(label:String,text:String,lines:Int=1,change:(String)->Unit) {
    CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
        OutlinedTextField(value=text,onValueChange=change,label={Text(label)},singleLine=lines==1,
            minLines=lines,modifier=Modifier.fillMaxWidth().testTag(label),shape=MaterialTheme.shapes.medium)
    }
}

@Composable
fun DateField(label:String,value:String,change:(String)->Unit) {
    val context=LocalContext.current
    val date=runCatching { LocalDate.parse(value) }.getOrDefault(LocalWallTime.current.toLocalDate())
    CompositionLocalProvider(LocalSaveableStateRegistry provides null) { OutlinedTextField(value=value,onValueChange=change,label={Text(label)},singleLine=true,
        modifier=Modifier.fillMaxWidth(),shape=MaterialTheme.shapes.medium,trailingIcon={
            TextButton(onClick={
                DatePickerDialog(context,{ _,y,m,d -> change(LocalDate.of(y,m+1,d).toString()) },
                    date.year,date.monthValue-1,date.dayOfMonth).show()
            }) { Text("日历") }
        }) }
}

@Composable
fun Choices(label:String,items:List<String>,selected:String,change:(String)->Unit) {
    Column {
        Text(label,color=Quiet,fontSize=14.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            items.forEach { option -> FilterChip(selected=option==selected,onClick={change(option)},label={Text(option)}) }
        }
    }
}

@Composable
fun Pick(label:String,options:List<Pair<String,String>>,value:String,change:(String)->Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(modifier=Modifier.fillMaxWidth(),onClick={expanded=true}) {
            Text(label+"　"+(options.find { it.first==value }?.second ?: "请选择")+"  ▾")
        }
        DropdownMenu(expanded=expanded,onDismissRequest={expanded=false},modifier=Modifier.heightIn(max=310.dp)) {
            options.forEach { (key,name) ->
                DropdownMenuItem(text={Text(name)},onClick={ change(key);expanded=false })
            }
        }
    }
}

@Composable
fun Save(text:String="保存",content:()->Unit) {
    Button(onClick=content,modifier=Modifier.fillMaxWidth().heightIn(min=50.dp)) { Text(text) }
}

@Composable
fun ProfileForm(source:Profile,vm:LifeViewModel,close:()->Unit) {
    val draft=vm.edits.draft<Profile>() ?: return
    var p by vm.edits.binding(draft)
    val data by vm.snapshot.collectAsStateWithLifecycle()
    val adjusted=p.copy(name=p.name.trim(),birth=p.birth.trim(),retirementAge=draft.age.toIntOrNull()?:0,
        schoolYear=if(p.relation=="孩子") draft.school.toIntOrNull()?:0 else 0)
    val changes=remember(data,adjusted) { runCatching { data.profileChanges(adjusted) }.getOrNull() }
    Form("人物档案",close) {
        Field("昵称（必填）",p.name) { p=p.copy(name=it.take(40)) }
        Choices("与我的关系",listOf("我","孩子","爱人","父亲","母亲","其他"),p.relation) { p=p.copy(relation=it) }
        DateField("出生日期（选填）",p.birth) { p=p.copy(birth=it) }
        Choices("性别",listOf("未填写","女","男","其他"),p.gender) { p=p.copy(gender=it) }
        Field("时区",p.zone) { p=p.copy(zone=it) }
        if(p.relation=="孩子") {
            Field("小学入学年份（可留空）",draft.school) { input -> vm.edits.update(draft) { it.copy(school=input.filter(Char::isDigit).take(4)) } }
            Text("默认按 8 月底前年满 6 岁入学推算。高考等日期仅为预估，可逐项调整。",color=Quiet)
        }
        Field("计划退休年龄（可留空）",draft.age) { input -> vm.edits.update(draft) { it.copy(age=input.filter(Char::isDigit).take(3)) } }
        Text("填写生日后会建立出生、整数年龄等节点。已手动更正或删除的自动事件不会被重新生成。",color=Quiet)
        if(changes!=null && changes.isNotEmpty()) {
            Text("保存将影响 ${changes.size} 个自动节点")
            changes.forEach { Text("${it.after.title}：${it.from} → ${it.to}",color=Quiet) }
        } else if(source.id in data.peopleById) Text(if(changes==null) "请检查日期和时区以预览影响" else "不会改变自动节点",color=Quiet)
        if(vm.edits.error.isNotEmpty()) Text(vm.edits.error,color=Ember)
        Save(if(vm.edits.saving) "保存中" else "确认保存档案") {
            vm.submit {
                val count=saveProfile(adjusted)
                vm.messages.tryEmit("档案已保存，新增 $count 个节点")
            }
        }
    }
}

@Composable
fun EventForm(source:Moment,data:Snapshot,vm:LifeViewModel,close:()->Unit,saved:(Moment)->Unit) {
    val draft=vm.edits.draft<Moment>() ?: return
    var m by vm.edits.binding(draft)
    val existing=source.id in data.byId
    val date=LocalWallTime.current.toLocalDate().toString()
    var cancelling by rememberSaveable { mutableStateOf(false) }
    val auto=remember(data,source) { runCatching { data.autoTime(source) }.getOrNull() }
    Form(if(existing) "校正事件" else "新建事件",close) {
        if(source.template.isNotBlank()) {
            Text(if(m.editedFrom(if(draft.restore && auto!=null) auto else source).corrected) "时间：手动校正" else "时间：随档案自动更新",color=Quiet)
            if(auto!=null) TextButton(onClick={vm.edits.update(draft) { it.copy(value=data.autoTime(it.value),restore=true) }}) {
                Text("恢复自动时间（保存后生效）")
            } else Text("当前档案不再生成此节点，无法恢复自动时间",color=Quiet)
        }
        Field("事件名称",m.title) { m=m.copy(title=it.take(80)) }
        Choices("时间类型",listOf("日期","时刻","月份","年份","年龄","相对","区间"),m.kind) { kind ->
            if(kind!=m.kind) {
                val d=runCatching { data.target(m).first.toString() }.getOrDefault(date)
                val value=when(kind) {
                    "时刻" -> "$d 09:00:00"
                    "月份" -> d.take(7)
                    "年份" -> d.take(4)
                    "年龄" -> "18"
                    "相对" -> "-100"
                    else -> d
                }
                m=m.copy(kind=kind,value=value,extra=if(kind=="区间") d else "",unit="天",
                    anchor="",start="",estimated=kind in listOf("年份","月份","区间"))
            }
        }
        when(m.kind) {
            "日期" -> DateField("目标日期",m.value) { m=m.copy(value=it) }
            "区间" -> {
                DateField("开始日期",m.value) { m=m.copy(value=it) }
                DateField("结束日期",m.extra) { m=m.copy(extra=it) }
            }
            "年龄" -> {
                Field("年满多少岁",m.value) { m=m.copy(value=it) }
                Choices("闰日出生时的非闰年约定",listOf("2 月 28 日","3 月 1 日"),m.extra.ifEmpty { "2 月 28 日" }) {
                    m=m.copy(extra=it)
                }
            }
            "相对" -> {
                Pick("参照事件",data.events.filter { it.id!=m.id && it.state=="active" }.map { it.id to it.title },m.anchor) {
                    m=m.copy(anchor=it)
                }
                Field("偏移天数（之前为负，当天为 0）",m.value) { m=m.copy(value=it) }
            }
            "时刻" -> {
                Field("日期和时刻，如 2027-06-07 09:00:00",m.value) { m=m.copy(value=it) }
                val ambiguous=runCatching {
                    ZoneId.of(m.zone).rules.getValidOffsets(LocalDateTime.parse(m.value.replace(' ','T'))).size>1
                }.getOrDefault(false)
                if(ambiguous) Choices("夏令时重复时刻",listOf("第一次","第二次"),m.extra) { m=m.copy(extra=it) }
            }
            else -> Field(if(m.kind=="月份") "月份，如 2027-06" else "年份，如 2044",m.value) { m=m.copy(value=it) }
        }
        if(m.kind!="相对") Field("时区，如 Asia/Shanghai",m.zone) { m=m.copy(zone=it) }
        if(m.kind !in listOf("年份","月份","区间")) {
            Choices("确定程度",listOf("确定","预估"),if(m.estimated) "预估" else "确定") { m=m.copy(estimated=it=="预估") }
            DateField("进度起点（选填）",m.start) { m=m.copy(start=it) }
            Choices("显示单位",if(m.kind=="时刻") listOf("天","周","年月日","时分秒","小时","秒") else listOf("天","周","年月日"),m.unit) {
                m=m.copy(unit=it)
            }
        } else Text("按预估时间显示，到期后等待你确认实际日期。",color=Quiet)
        if(source.template.isEmpty()) Pick("主要人物",listOf("" to "未关联")+data.people.map { it.id to it.name },m.owner) { m=m.copy(owner=it) }
        else Text("所属人物：${data.peopleById[m.owner]?.name.orEmpty()}",color=Quiet)
        if(data.people.any { it.id!=m.owner }) {
            Text("共同参与",color=Quiet)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                data.people.filterNot { it.id==m.owner }.forEach { p ->
                    val ids=m.others.split(',').filter(String::isNotEmpty).toSet()
                    FilterChip(selected=p.id in ids,onClick={
                        m=m.copy(others=(if(p.id in ids) ids-p.id else ids+p.id).joinToString(","))
                    },label={Text(p.name)})
                    Spacer(Modifier.width(6.dp))
                }
            }
        }
        Pick("分类",listOf("" to "未分类")+data.tags.map { it.id to it.name },m.category) { m=m.copy(category=it) }
        if(m.parent.isNotEmpty()) {
            Text("所属事件　"+data.byId[m.parent]?.title)
            TextButton(onClick={m=m.copy(parent="")}) { Text("转为独立事件") }
        }
        Field("想记住的话",m.note,3) { m=m.copy(note=it) }
        if(vm.edits.error.isNotBlank()) Text(vm.edits.error,color=Ember)
        Save(if(vm.edits.saving) "保存中" else "保存") {
            val next=m.copy(title=m.title.trim(),value=m.value.trim(),extra=m.extra.trim(),zone=m.zone.trim(),
                start=m.start.trim(),others=m.others.split(',').filter { it.isNotBlank() && it!=m.owner }.joinToString(",")).editedFrom(if(draft.restore && auto!=null) auto else source)
            try {
                data.validate(next,data)
                vm.submit {
                    val result=if(draft.restore && !next.corrected) restoreAuto(next) else next.also { saveEvent(it) }
                    saved(result)
                }
            } catch(ex:Exception) {
                vm.edits.failed(when(ex) {
                    is DateTimeParseException -> "请检查日期格式，年月日需要补零"
                    is NumberFormatException -> "请输入整数"
                    is DateTimeException -> "时区或日期无效"
                    else -> ex.message ?: "请检查输入"
                })
            }
        }
        if(existing) TextButton(enabled=!vm.edits.saving,onClick={cancelling=true}) { Text("取消计划，保留原记录",color=Ember) }
    }
    if(cancelling) AlertDialog(onDismissRequest={cancelling=false},title={Text("取消计划？")},
        text={Text("未保存的修改将放弃，原记录可在「我的」中恢复。")},
        confirmButton={TextButton(onClick={cancelling=false;vm.submit { setState(source,"cancelled") }}) { Text("确认取消计划") }},
        dismissButton={TextButton(onClick={cancelling=false}) { Text("继续编辑") }})
}

@Composable
fun EventList(events:List<Dated>,data:Snapshot,close:()->Unit,select:(Moment)->Unit,add:()->Unit) {
    var query by remember { mutableStateOf("") }
    var person by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal=18.dp)) {
        Header("全部事件",close)
        LazyColumn {
            item {
                Field("搜索事件",query) { query=it }
                Pick("",listOf("" to "全部人物")+data.people.map { it.id to it.name },person) { person=it }
                Pick("",listOf("" to "全部分类")+data.tags.map { it.id to it.name },category) { category=it }
                ActionRow {
                    FilterChip(selected=pending,onClick={pending=!pending},label={Text("待确认 · "+events.count { it.phase==CalendarEngine.Phase.PENDING })})
                    TextButton(onClick=add) { Text("＋ 新建") }
                }
            }
            val shown=events.filter { d -> d.moment.title.contains(query,true) &&
                (person.isBlank() || d.moment.involves(person)) &&
                (category.isBlank() || category==d.moment.category) &&
                (!pending || d.phase==CalendarEngine.Phase.PENDING) }.sortedBy { it.target.first }
            if(shown.isEmpty()) item { Text("没有匹配的事件",Modifier.padding(24.dp)) }
            items(shown,key={it.moment.id}) { d ->
                ListItem(headlineContent={Text(d.moment.title)},supportingContent={
                    Text(d.target.label+if(d.target.estimate) " · 预估" else "")
                },modifier=Modifier.clickable { select(d.moment) })
                HorizontalDivider()
            }
        }
    }
}
