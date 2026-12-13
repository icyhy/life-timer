package org.lifetimer.app

import android.app.Application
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
)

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
) {
    fun involves(personId: String) = personId == owner || personId in others.split(',')
}

@Entity
data class Entry(
    @PrimaryKey val id: String = uid(), val momentId: String, val date: String,
    val body: String, val picture: String = ""
)

@Entity
data class Statistic(
    @PrimaryKey val id:String=uid(),
    val personId:String, val name:String="相聚时间", val unit:String="天",
    val formula:String="每年次数 × 年数 × 每次天数",
    val variables:String="每年次数=3\n年数=5\n每次天数=4", val eventId:String=""
) {
    fun evaluate(days:Long, remaining:Long?):String {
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
        return Expression.calculate(formula,values)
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
        val goal = target(event)
        require(goal.first.year in 1..9999 && goal.last.year in 1..9999) { "年份超出范围" }
        if (event.start.isNotBlank()) {
            require(goal.first == goal.last && LocalDate.parse(event.start) < goal.first) {
                "进度需要明确的目标日，且起点要早于目标"
            }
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
        val existing = rows.filter { it.owner == p.id }
        require(dob != null || existing.none { it.kind == "年龄" && (it.template.isEmpty() || it.corrected) }) {
            "已有年龄事件依赖生日，请先改为固定日期"
        }
        dao.write(p)
        val tags = dao.tags().map { it.id }.toSet()
        val seeds = CalendarEngine.templates(dob,p.relation=="孩子",p.retirementAge,p.schoolYear)
        val old = existing.filter { it.template.isNotEmpty() && !it.corrected }.associateBy { it.template }
        val keys = seeds.map { it.key }.toSet()
        for ((key, event) in old) {
            if (key !in keys && event.state=="active") {
                require(rows.none { it.state=="active" && (it.anchor==event.id || it.parent==event.id) }) {
                    "请先处理与「${event.title}」关联的子事件或相对时间"
                }
                dao.write(event.copy(state="inactive",pinned=false))
            }
        }
        var added=0
        for (seed in seeds) {
            val stable = UUID.nameUUIDFromBytes("life:${p.id}:${seed.key}".toByteArray()).toString()
            val before = rows.find { it.id == stable }
            if (!CalendarEngine.shouldRefresh(before != null, before?.corrected==true,
                    before != null && before.state !in setOf("active","inactive"))) continue
            val moment = before ?: Moment(id=stable,owner=p.id,template=seed.key,
                category=seed.category.takeIf { it in tags }.orEmpty())
            if (before==null) added++
            dao.write(moment.copy(title=p.name+seed.title,kind=seed.kind,value=seed.value,
                zone=p.zone,estimated=seed.estimate,state="active"))
        }
        added
    }

    suspend fun saveEvent(m: Moment) = db.withTransaction {
        val all=dao.all()
        val snapshot=Snapshot(people=dao.profiles(),events=all.filter { it.id!=m.id } + m)
        snapshot.validate(m)
        for (other in all) {
            if (other.state=="active" && other.kind=="相对" && other.id!=m.id) {
                require(runCatching { snapshot.validate(other) }.isSuccess) {
                    "修改会使「${other.title}」的进度或日期无效，请先调整关联"
                }
            }
        }
        if (m.pinned) dao.unpin()
        dao.write(m)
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
        if (state!="active") {
            require(dao.all().none { it.state=="active" && (it.anchor==moment.id || it.parent==moment.id) }) {
                "其他事件仍引用此事件，请先调整关联"
            }
        } else {
            val active=dao.all().filter { it.state=="active" }
            require(listOf(moment.parent,moment.anchor).all { id -> id.isEmpty() || active.any { it.id==id } }) {
                "请先恢复关联的上级事件或参照事件"
            }
            Snapshot(people=dao.profiles(), events=active).validate(moment)
        }
        dao.write(moment.copy(state=state,pinned=false))
    }

    suspend fun switchUnit(m: Moment, unit: String) = dao.setUnit(m.id,unit)
    suspend fun pin(m: Moment) = db.withTransaction {
        dao.unpin()
        dao.write(m.copy(pinned=!m.pinned))
    }
    suspend fun statistic(item: Statistic) = dao.write(item)
    suspend fun removeStatistic(item: Statistic) = dao.remove(item)
    suspend fun record(item: Entry) = dao.write(item)
    suspend fun removeEntry(item: Entry) = dao.remove(item)
}

class LifeViewModel(app: Application): AndroidViewModel(app) {
    private val db = Room.databaseBuilder(app,LifeDb::class.java,"life-timer.db").build()
    val store = LifeStore(db)
    val snapshot = flow {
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
