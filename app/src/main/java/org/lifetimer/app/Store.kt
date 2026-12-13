package org.lifetimer.app

import android.app.Application
import android.content.Intent
import android.net.Uri
import java.io.File
import java.io.Serializable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.*
import java.time.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

fun uid(): String = UUID.randomUUID().toString()
val defaultCategories = listOf("生命","亲情","爱情","教育","事业","健康","财富","旅行","梦想","其他")

@Entity
data class Profile(
    @PrimaryKey val id: String = uid(),
    val name: String = "", val relation: String = "我", val birth: String = "",
    val gender: String = "未填写", val zone: String = ZoneId.systemDefault().id,
    val retirementAge: Int = 0, val schoolYear: Int = 0
):Serializable

@Entity
data class Category(@PrimaryKey val id: String, val name: String, val rank: Int)

@Entity
data class Moment(
    @PrimaryKey val id: String = uid(),
    val title: String = "", val kind: String = "日期", val value: String = LocalDate.now().toString(),
    val extra: String = "", val zone: String = ZoneId.systemDefault().id,
    val estimated: Boolean = false, val unit: String = "天", val start: String = "",
    val category: String = "", val owner: String = "", val others: String = "",
    val anchor: String = "", val note: String = "", val template: String = "",
    val corrected: Boolean = false, val state: String = "active",
    val parent: String = "", val pinned: Boolean = false
):Serializable {
    fun involves(personId: String) = personId == owner || personId in others.split(',')
}

@Entity
data class Entry(
    @PrimaryKey val id: String = uid(), val momentId: String, val date: String,
    val body: String, val picture: String = ""
):Serializable

@Entity
data class Statistic(
    @PrimaryKey val id:String=uid(),
    val personId:String, val name:String="相聚时间", val unit:String="天",
    val formula:String="每年次数 × 年数 × 每次天数",
    val variables:String="每年次数=3\n年数=5\n每次天数=4", val eventId:String=""
):Serializable {
    fun evaluate(days:Long, remaining:Long?):String = Expression.calculate(formula,inputs(days,remaining))
    fun validateFormula() = Expression.validate(formula,inputs(0L,0L))
    private fun inputs(days:Long, remaining:Long?):Map<String,java.math.BigDecimal> {
        val values=mutableMapOf("已过天数" to days.toBigDecimal())
        if (remaining!=null) values["剩余天数"]=remaining.toBigDecimal()
        require(variables.length<=1000) { "参数内容过长" }
        variables.lineSequence().filter(String::isNotBlank).forEach { line ->
            val key=line.substringBefore('=').trim()
            val number=line.substringAfter('=',"").trim()
            require(key.isNotEmpty() && key.first().isLetter() && key.all(Char::isLetterOrDigit)
                && key !in values && key!="剩余天数") { "变量名无效或重复" }
            require(number.matches(Regex("-?[0-9]{1,12}([.][0-9]{1,6})?"))) { "每行输入一个变量，如 年数=5" }
            values[key]=number.toBigDecimal()
        }
        return values
    }
}

@Dao
interface LifeDao {
    @Query("SELECT * FROM Statistic ORDER BY rowid") fun statistics(): Flow<List<Statistic>>
    @Upsert suspend fun write(value:Statistic)
    @Delete suspend fun remove(value:Statistic)
    @Query("SELECT * FROM Profile ORDER BY rowid") fun people(): Flow<List<Profile>>
    @Query("SELECT * FROM Category ORDER BY rank") fun categories(): Flow<List<Category>>
    @Query("SELECT * FROM Moment") fun moments(): Flow<List<Moment>>
    @Query("SELECT * FROM Entry ORDER BY date DESC, rowid DESC") fun entries(): Flow<List<Entry>>
    @Query("SELECT * FROM Moment") suspend fun all(): List<Moment>
    @Query("SELECT * FROM Profile") suspend fun profiles(): List<Profile>
    @Query("SELECT * FROM Category ORDER BY rank") suspend fun tags(): List<Category>
    @Upsert suspend fun write(value: Profile)
    @Upsert suspend fun write(value: Moment)
    @Upsert suspend fun write(value: Category)
    @Upsert suspend fun write(value: Entry)
    @Delete suspend fun remove(value: Entry)
    @Delete suspend fun remove(value: Category)
    @Query("UPDATE Moment SET category='' WHERE category=:id") suspend fun detach(id: String)
    @Query("UPDATE Moment SET pinned=0 WHERE pinned=1") suspend fun unpin()
    @Query("UPDATE Moment SET unit=:unit WHERE id=:id") suspend fun setUnit(id: String, unit: String)
    @Query("SELECT * FROM Entry ORDER BY date DESC, rowid DESC") suspend fun backupEntries(): List<Entry>
    @Query("SELECT * FROM Statistic ORDER BY rowid") suspend fun backupStatistics(): List<Statistic>
}

@Database(entities=[Moment::class,Profile::class,Category::class,Entry::class,Statistic::class], version=1)
abstract class LifeDb: RoomDatabase() {
    abstract fun dao(): LifeDao
}

data class Snapshot(
    val people: List<Profile> = emptyList(),
    val tags: List<Category> = emptyList(),
    val events: List<Moment> = emptyList(),
    val entries: List<Entry> = emptyList(),
    val stats: List<Statistic> = emptyList()
) {
    val byId = events.associateBy { it.id }
    val peopleById = people.associateBy { it.id }
    val tagsById = tags.associateBy { it.id }
    fun target(event: Moment): CalendarEngine.Target {
        val chain = ArrayList<Moment>()
        val seen = hashSetOf<String>()
        var m = event
        while (m.kind == "相对") {
            require(seen.add(m.id)) { "参照事件之间不能循环引用" }
            chain.add(m)
            m = byId[m.anchor] ?: error("请选择参照事件")
        }
        val birth = peopleById[m.owner]?.birth?.takeIf { it.isNotBlank() }?.let { LocalDate.parse(it) }
        var result = CalendarEngine.resolve(m.kind,m.value,m.extra,m.zone,m.estimated,birth,null)
        for (relative in chain.asReversed()) {
            result = CalendarEngine.resolve("相对",relative.value,"",relative.zone,relative.estimated,null,result)
        }
        return result
    }

    fun validate(event: Moment) {
        require(event.title.isNotBlank()) { "请填写事件名称" }
        val visiting=hashSetOf<String>()
        val done=hashSetOf<String>()
        val pending=ArrayDeque<Pair<Moment,Boolean>>()
        pending.addLast(event to false)
        while(pending.isNotEmpty()) {
            val (node,leaving)=pending.removeLast()
            if(leaving) { visiting.remove(node.id); done.add(node.id); continue }
            if(node.id in done) continue
            require(visiting.add(node.id)) { "上级或参照事件不能循环引用" }
            pending.addLast(node to true)
            val links=listOfNotNull(node.parent.takeIf(String::isNotEmpty),node.anchor.takeIf { node.kind=="相对" })
            for(id in links.distinct()) {
                val dependency=if(id==event.id) event else byId[id]
                require(dependency!=null && (node.state!="active" || dependency.state=="active")) { "请先恢复或选择有效的上级、参照事件" }
                pending.addLast(dependency to false)
            }
        }
        val goal = target(event)
        require(goal.first.year in 1..9999 && goal.last.year in 1..9999) { "年份超出范围" }
        if (event.start.isNotBlank()) {
            require(goal.first == goal.last && LocalDate.parse(event.start) < goal.first) {
                "进度需要明确的目标日，且起点要早于目标"
            }
        }
    }

    fun validateActive()=events.filter { it.state=="active" }.forEach {
        try { validate(it) } catch (e:Exception) {
            throw IllegalArgumentException("「${it.title}」：${e.message}",e)
        }
    }
}

class LifeStore(private val db: LifeDb) {
    private val dao = db.dao()
    val state = combine(dao.people(),dao.categories(),dao.moments(),dao.entries(),dao.statistics(),::Snapshot)

    suspend fun initialize() = db.withTransaction {
        if (dao.tags().isEmpty()) defaultCategories.forEachIndexed { i, name ->
            dao.write(Category(name,name,i))
        }
    }

    suspend fun saveProfile(p: Profile): Int = db.withTransaction {
        require(p.name.isNotBlank()) { "请填写昵称" }
        val dob = p.birth.takeIf { it.isNotBlank() }?.let { LocalDate.parse(it) }
        val today = LocalDate.now(ZoneId.of(p.zone))
        require(dob == null || (dob.year in 1..today.year && !dob.isAfter(today))) { "生日不能晚于今天" }
        require(p.retirementAge in 0..120) { "计划退休年龄无效" }
        require(p.schoolYear==0 || (dob!=null && p.schoolYear in (dob.year+1)..(dob.year+25))) { "入学年份与生日不符" }
        val rows = dao.all()
        val before=Snapshot(dao.profiles(),dao.tags(),rows)
        val changes=before.profileChanges(p).associateBy { it.after.id }
        before.copy(people=before.people.filterNot { it.id==p.id }+p,
            events=rows.filterNot { it.id in changes }+changes.values.map { it.after }).validateActive()
        dao.write(p)
        changes.values.forEach { dao.write(it.after) }
        changes.values.count { it.before==null }
    }

    suspend fun saveEvent(m: Moment) { writeEvent(m,false) }

    suspend fun restoreAuto(m:Moment):Moment=writeEvent(m,true)

    private suspend fun writeEvent(m:Moment,restore:Boolean):Moment=db.withTransaction {
        val all=dao.all()
        val before=all.find { it.id==m.id }
        require(m.state=="active" && (before==null || before.state=="active")) { "请先恢复此事件" }
        require(before==null || before.template.isEmpty() || (m.owner==before.owner && m.template==before.template)) { "自动事件不能更换所属人物" }
        val snapshot=Snapshot(people=dao.profiles(),events=all)
        val next=when {
            restore -> snapshot.autoTime(m)
            before!=null -> m.copy(corrected=m.corrected || m.editedFrom(before).corrected)
            else -> m
        }
        snapshot.copy(events=all.filterNot { it.id==m.id }+next).validateActive()
        if(next.pinned) dao.unpin()
        dao.write(next)
        next
    }

    suspend fun dropCategory(tag: Category) = db.withTransaction {
        require(dao.tags().size>1) { "请至少保留一个分类" }
        dao.detach(tag.id)
        dao.remove(tag)
    }

    suspend fun category(tag: Category) = db.withTransaction {
        require(tag.name.isNotBlank()) { "分类名称不能为空" }
        require(dao.tags().none { it.id!=tag.id && it.name==tag.name }) { "已有同名分类" }
        dao.write(tag)
    }

    suspend fun setState(moment: Moment, state: String) = db.withTransaction {
        require(state in listOf("active","cancelled","deleted")) { "无效的事件状态" }
        val snapshot=Snapshot(people=dao.profiles(),events=dao.all())
        val current=requireNotNull(snapshot.byId[moment.id]) { "事件不存在" }
        val base=if(state=="active" && !current.corrected && current.template.isNotEmpty()) snapshot.autoTime(current) else current
        val next=base.copy(state=state,pinned=false)
        snapshot.copy(events=snapshot.events.filterNot { it.id==next.id }+next).validateActive()
        dao.write(next)
    }

    suspend fun switchUnit(m: Moment, unit: String) = dao.setUnit(m.id,unit)
    suspend fun pin(m: Moment) = db.withTransaction {
        val current=requireNotNull(dao.all().find { it.id==m.id && it.state=="active" }) { "请先恢复此事件" }
        dao.unpin()
        dao.write(current.copy(pinned=!current.pinned))
    }
    suspend fun statistic(item: Statistic) = dao.write(item)
    suspend fun removeStatistic(item: Statistic) = dao.remove(item)
    suspend fun record(item: Entry) = dao.write(item)
    suspend fun removeEntry(item: Entry) = dao.remove(item)
}

class LifeViewModel(app: Application): AndroidViewModel(app) {
    val edits=EditSession(File(app.noBackupFilesDir,"edit-drafts")) { uri ->
        runCatching { app.contentResolver.releasePersistableUriPermission(Uri.parse(uri),Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }
    fun submit(action:suspend LifeStore.()->Unit) {
        if(!edits.beginSave()) return
        viewModelScope.launch {
            try { store.action(); edits.finish() }
            catch(e:CancellationException) { throw e }
            catch(e:Exception) { edits.failed(e.localizedMessage ?: "保存失败，请重试") }
        }
    }
    private val db = Room.databaseBuilder(app,LifeDb::class.java,"life-timer.db").build()
    val store = LifeStore(db)
    internal suspend fun restoreBackup(backup:ReadBackup,preview:BackupPreview,photos:File) {
        RestoreRoom.confirm(db,backup,preview,photos)
    }
    val snapshot = flow {
        RestoreRoom.recover(db,File(app.filesDir,"photos"))
        store.initialize()
        emitAll(store.state)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Snapshot())
    val messages = MutableSharedFlow<String>(extraBufferCapacity=8)
    fun write(action: suspend LifeStore.() -> Unit) {
        viewModelScope.launch {
            try { store.action() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { messages.emit(e.message ?: "保存失败，请重试") }
        }
    }
    override fun onCleared() { db.close() }
}
