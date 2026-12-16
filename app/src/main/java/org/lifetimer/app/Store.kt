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
    val parent: String = "", val pinned: Boolean = false,
    @ColumnInfo(defaultValue="''") val cover:String=""
):Serializable {
    private companion object { private const val serialVersionUID=-2056375439699619535L }
    private fun readResolve():Any=copy(cover=cover.orEmpty())
    fun involves(personId: String) = personId == owner || personId in others.split(',')
}

@Entity
data class Entry(
    @PrimaryKey val id: String = uid(), val momentId: String, val date: String,
    val body: String, val picture: String = "",
    @ColumnInfo(defaultValue="''") val album:String="",
    @ColumnInfo(defaultValue="0") val deleted:Boolean=false
):Serializable {
    private companion object { private const val serialVersionUID=5380367129382477025L }
    private fun readResolve():Any=copy(album=album.orEmpty())
}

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
    @Query("SELECT * FROM RiverScene ORDER BY rowid") fun scenes():Flow<List<RiverScene>>
    @Query("SELECT * FROM RiverScene ORDER BY rowid") suspend fun backupScenes():List<RiverScene>
    @Upsert suspend fun write(value:RiverScene)
    @Query("SELECT * FROM Dream ORDER BY rowid") fun dreams():Flow<List<Dream>>
    @Query("SELECT * FROM Dream ORDER BY rowid") suspend fun backupDreams():List<Dream>
    @Upsert suspend fun write(value:Dream)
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
    @Query("UPDATE Entry SET deleted=:deleted WHERE id=:id") suspend fun markEntry(id:String,deleted:Boolean)
    @Query("SELECT * FROM Entry WHERE id=:id") suspend fun entry(id:String):Entry?
    @Delete suspend fun remove(value: Category)
    @Query("UPDATE Moment SET category='' WHERE category=:id") suspend fun detach(id: String)
    @Query("UPDATE Moment SET pinned=0 WHERE pinned=1") suspend fun unpin()
    @Query("UPDATE Moment SET unit=:unit WHERE id=:id") suspend fun setUnit(id: String, unit: String)
    @Query("SELECT * FROM Entry ORDER BY date DESC, rowid DESC") suspend fun backupEntries(): List<Entry>
    @Query("SELECT * FROM Statistic ORDER BY rowid") suspend fun backupStatistics(): List<Statistic>
}

val MIGRATION_1_2=object:androidx.room.migration.Migration(1,2) {
    override fun migrate(db:androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Moment ADD COLUMN cover TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE Entry ADD COLUMN album TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE Entry ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_2_3=object:androidx.room.migration.Migration(2,3) {
    override fun migrate(db:androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE Dream (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, date TEXT NOT NULL, diary TEXT NOT NULL, eventId TEXT NOT NULL, deleted INTEGER NOT NULL, style TEXT NOT NULL, light TEXT NOT NULL, still INTEGER NOT NULL, album TEXT NOT NULL, source TEXT NOT NULL, contentType TEXT NOT NULL, generationNote TEXT NOT NULL)")
    }
}

val MIGRATION_3_4=object:androidx.room.migration.Migration(3,4) {
    override fun migrate(db:androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE RiverScene (id TEXT NOT NULL PRIMARY KEY, kind TEXT NOT NULL, title TEXT NOT NULL, story TEXT NOT NULL, era TEXT NOT NULL, origin TEXT NOT NULL, sourceId TEXT NOT NULL, journal TEXT NOT NULL, album TEXT NOT NULL, versions TEXT NOT NULL, cover TEXT NOT NULL, created INTEGER NOT NULL, hidden INTEGER NOT NULL, ownerId TEXT NOT NULL)")
    }
}

@Database(entities=[Moment::class,Profile::class,Category::class,Entry::class,Statistic::class,Dream::class,RiverScene::class], version=4)
abstract class LifeDb: RoomDatabase() {
    abstract fun rawDao(): LifeDao
    internal var homeDao:LifeDao?=null
    fun dao():LifeDao=homeDao ?: rawDao()
}

data class Snapshot(
    val people: List<Profile> = emptyList(),
    val tags: List<Category> = emptyList(),
    val events: List<Moment> = emptyList(),
    val entries: List<Entry> = emptyList(),
    val stats: List<Statistic> = emptyList(),
    val dreams:List<Dream> = emptyList(), val scenes:List<RiverScene> = emptyList()
) {
    val byId = events.associateBy { it.id }
    val peopleById = people.associateBy { it.id }
    val tagsById = tags.associateBy { it.id }
    fun target(event: Moment): CalendarEngine.Target = requireNotNull(resolve(event,false))
    private fun resolve(event:Moment,allowDormant:Boolean):CalendarEngine.Target? {
        val chain = ArrayList<Moment>()
        val seen = hashSetOf<String>()
        var m = event
        while (m.kind == "相对") {
            require(seen.add(m.id)) { "参照事件之间不能循环引用" }
            chain.add(m)
            m = byId[m.anchor] ?: error("请选择参照事件")
        }
        val birth = peopleById[m.owner]?.birth?.takeIf { it.isNotBlank() }?.let { LocalDate.parse(it) }
        if(allowDormant && event.state!="active" && m.state!="active" && m.kind=="年龄" && !m.corrected &&
            peopleById[m.owner]?.birth=="" && m.template in listOf("age:${m.value}","retirement")) {
            CalendarEngine.ageYears(m.value)
            chain.forEach { CalendarEngine.offsetDays(it.value) }
            return null
        }
        var result = CalendarEngine.resolve(m.kind,m.value,m.extra,m.zone,m.estimated,birth,null)
        for (relative in chain.asReversed()) {
            result = CalendarEngine.resolve("相对",relative.value,"",relative.zone,relative.estimated,null,result)
        }
        return result
    }

    private fun height(event:Moment):Int {
        val stack=ArrayDeque<Pair<Moment,Boolean>>()
        val path=hashSetOf<String>(); val heights=mutableMapOf<String,Int>()
        stack.addLast(event to false)
        while(stack.isNotEmpty()) {
            val (node,exit)=stack.removeLast()
            val links=listOfNotNull(node.parent.takeIf(String::isNotEmpty),node.anchor.takeIf { node.kind=="相对" }).distinct()
            if(exit) {
                heights[node.id]=1+(links.maxOfOrNull { heights.getValue(it) } ?: 0)
                path.remove(node.id); continue
            }
            if(node.id in heights) continue
            require(path.add(node.id)) { "上级或参照事件不能循环引用" }
            stack.addLast(node to true)
            for(id in links) {
                val dependency=if(id==event.id) event else byId[id]
                require(dependency!=null && (node.state!="active" || dependency.state=="active")) { "请先恢复或选择有效的上级、参照事件" }
                stack.addLast(dependency to false)
            }
        }
        return heights.getValue(event.id)
    }
    fun validateLinks(event:Moment) = checkDepth(event,null)
    private fun checkDepth(event:Moment,previous:Snapshot?) {
        val depth=height(event)
        if(depth<=64) return
        val old=previous?.byId?.get(event.id)
        require(previous!=null && old!=null && old.anchor==event.anchor && depth<=previous.height(old)) { "事件关联超过 64 层，请缩短后再导出" }
    }
    fun validate(event: Moment,previous:Snapshot?=null) {
        require(event.title.isNotBlank()) { "请填写事件名称" }
        checkDepth(event,previous)
        val goal=resolve(event,true) ?: run {
            if(event.start.isNotBlank()) LocalDate.parse(event.start)
            return
        }
        require(goal.first.year in 1..9999 && goal.last.year in 1..9999) { "年份超出范围" }
        if (event.start.isNotBlank()) {
            require(goal.first == goal.last && LocalDate.parse(event.start) < goal.first) {
                "进度需要明确的目标日，且起点要早于目标"
            }
        }
    }

    fun validateActive(previous:Snapshot?=null)=events.forEach {
        try { if(it.state=="active") validate(it,previous) else checkDepth(it,previous) } catch (e:Exception) {
            throw IllegalArgumentException("「${it.title}」：${e.message}",e)
        }
    }
}

class LifeStore(private val db: LifeDb) {
    private val dao = db.dao()
    val state = combine(dao.people(),dao.categories(),dao.moments(),dao.entries(),dao.statistics()) { people,tags,events,entries,stats ->
        Snapshot(people,tags,events,entries,stats)
    }.combine(dao.dreams()) { data,dreams -> data.copy(dreams=dreams) }
        .combine(dao.scenes()) { data,scenes -> data.copy(scenes=scenes) }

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
        val next=before.copy(people=before.people.filterNot { it.id==p.id }+p,
            events=rows.filterNot { it.id in changes }+changes.values.map { it.after })
        next.validateActive(before)
        if(dob==null && !before.peopleById[p.id]?.birth.isNullOrBlank()) {
            for(event in next.events) if(event.owner==p.id && event.kind=="年龄" && event.state!="active") next.validate(event,before)
        }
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
        snapshot.copy(events=all.filterNot { it.id==m.id }+next).validateActive(snapshot)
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
        snapshot.copy(events=snapshot.events.filterNot { it.id==next.id }+next).validateActive(snapshot)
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
    suspend fun record(item:Entry):Unit = db.withTransaction {
        val event=dao.all().single { it.id==item.momentId }
        val previous=dao.entry(item.id)
        require(!item.deleted && previous?.deleted!=true && (previous==null || previous.momentId==event.id)) { "请先恢复手记" }
        require(event.state=="active" || previous!=null) { "请先恢复事件" }
        require(LocalDate.parse(item.date).year in 1..9999) { "手记日期无效" }
        val images=item.images()
        require(item.body.isNotBlank() || images.isNotEmpty()) { "请填写文字或添加照片" }
        dao.write(item)
        if(event.cover.isNotEmpty() && previous?.images()?.any { it.id==event.cover }==true &&
            dao.backupEntries().none { it.momentId==event.id && it.images().any { photo -> photo.id==event.cover } }) dao.write(event.copy(cover=""))
    }
    suspend fun removeEntry(item:Entry)=db.withTransaction { dao.markEntry(item.id,true) }
    suspend fun restoreEntry(item:Entry)=db.withTransaction { dao.markEntry(item.id,false) }
    suspend fun setCover(momentId:String,id:String)=db.withTransaction {
        val event=dao.all().single { it.id==momentId && it.state=="active" }
        require(id.isEmpty() || dao.backupEntries().any { !it.deleted && it.momentId==momentId && it.images().any { photo -> photo.id==id } }) { "请选择本事件相册中的照片" }
        dao.write(event.copy(cover=id))
    }

    suspend fun recycleEvent(id:String,withChildren:Boolean):Unit=db.withTransaction {
        val before=RestoreRoom.snapshot(dao)
        require(before.byId[id]?.state=="active") { "事件已移除" }
        val affected=mutableSetOf(id)
        if(withChildren) {
            val children=before.events.filter { it.state=="active" }.groupBy { it.parent }
            val pending=ArrayDeque<String>(); pending.add(id)
            while(pending.isNotEmpty()) for(child in children[pending.removeFirst()].orEmpty()) {
                if(affected.add(child.id)) pending.addLast(child.id)
            }
        }
        val updated=before.events.map { event -> when {
            event.id in affected -> event.copy(state="deleted",pinned=false)
            event.state!="active" -> event
            event.kind=="相对" && event.anchor in affected -> {
                require(event.parent in affected) { "「${event.title}」仍以此事件为参照，请先调整该事件再回收" }
                val target=before.target(event)
                event.copy(kind=if(target.first==target.last) "日期" else "区间",value=target.first.toString(),
                    extra=if(target.first==target.last) "" else target.last.toString(),estimated=target.estimate,zone=target.zone.id,
                    parent=event.parent.takeUnless { it in affected }.orEmpty(),anchor="",corrected=true)
            }
            event.parent in affected -> event.copy(parent="")
            else -> event
        } }
        before.copy(events=updated).validateActive(before)
        for(event in updated) if(event!=before.byId[event.id]) dao.write(event)
        if(withChildren) before.entries.filter { it.momentId in affected }.forEach { dao.markEntry(it.id,true) }
    }
}

class LifeViewModel(app: Application): AndroidViewModel(app) {
    private companion object {
        private var sharedHome:HomeFile?=null
        @Synchronized fun homeFile(app:Application)=sharedHome ?: HomeFile(File(app.noBackupFilesDir,"clock-home")).also { sharedHome=it }
        var cleaned=false
        @Synchronized fun draftDirectory(app:Application)=File(app.noBackupFilesDir,"edit-drafts").also {
            if(!cleaned) { EditSession.cleanUncheckpointedPhotos(it); cleaned=true }
        }
    }
    val edits=EditSession(draftDirectory(app)) { uri ->
        runCatching { app.contentResolver.releasePersistableUriPermission(Uri.parse(uri),Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }
    fun selectPhoto(draft:EditDraft<Entry>,uri:Uri) {
        if(edits.current?.original!=draft.original || !edits.beginSave()) return
        viewModelScope.launch {
            var staged:File?=null
            try {
                val dest=edits.newPhoto(); staged=dest
                withContext(Dispatchers.IO) {
                    val app=getApplication<Application>()
                    copyPhoto(app,app.pickedDocument(uri),dest)
                }
                edits.failed("")
                edits.update(draft) { it.copy(photo=dest.name) }
                if(edits.current?.photo==dest.name) staged=null
            } catch(ex:CancellationException) { throw ex }
            catch(ex:Exception) { edits.failed("照片未添加：${ex.message.orEmpty()}，请重新选择") }
            finally { staged?.delete() }
        }
    }
    fun appendPhotos(draft:EditDraft<Entry>,uris:List<Uri>) {
        if(uris.isEmpty() || edits.current?.original!=draft.original || !edits.beginSave()) return
        viewModelScope.launch {
            val staged=mutableListOf<File>()
            try {
                val existing=draft.value.images()
                require(draft.photo.isEmpty()) { "请先保存或撤销上次选择的照片，再继续添加" }
                require(existing.size+uris.size<=32) { "每条手记最多 32 张照片" }
                withContext(Dispatchers.IO) {
                    val app=getApplication<Application>()
                    val photos=File(app.filesDir,"photos")
                    var remaining=remainingAlbumBytes(existing) { id -> edits.stagedPhoto(id) ?: File(photos,id) }
                    for(uri in uris) {
                        val file=edits.newPhoto(); staged+=file
                        copyPhoto(app,app.pickedDocument(uri),file,remaining)
                        remaining-=file.length()
                    }
                }
                val album=(existing+staged.map { AlbumImage(it.name) }).encoded()
                edits.failed(""); edits.update(draft) { it.copy(value=it.value.copy(picture="",album=album)) }; staged.clear()
            } catch(ex:CancellationException) { throw ex }
            catch(ex:Exception) { edits.failed("未添加照片：${ex.message}，请重选") }
            finally { staged.forEach { it.delete() } }
        }
    }

    fun saveJournal(draft:EditDraft<Entry>)=submit {
        val app=getApplication<Application>()
        val item=draft.value
        val staged=item.images().mapNotNull { image ->
            edits.stagedPhoto(image.id)?.let { image.id to it }
        }.toMap(mutableMapOf())
        val legacy=draft.photo.takeIf(String::isNotEmpty)?.let { name ->
            val file=if(name.startsWith("content://")) edits.newPhoto().also {
                withContext(Dispatchers.IO) { copyPhoto(app,app.pickedDocument(Uri.parse(name)),it) }
            } else edits.photoFile(name)
            staged[file.name]=file; file.name
        }
        val next=if(legacy==null) item else item.copy(picture="",album=(item.images().filterNot { it.id==item.picture }+AlbumImage(legacy)).encoded())
        RestoreRoom.record(this@LifeViewModel.db,File(app.filesDir,"photos"),staged,next)
    }
    fun submit(action:suspend LifeStore.()->Unit) {
        if(!edits.beginSave()) return
        viewModelScope.launch {
            try { store.action(); edits.finish() }
            catch(e:CancellationException) { throw e }
            catch(e:Exception) { edits.failed(e.localizedMessage ?: "保存失败，请重试") }
        }
    }
    internal val home=homeFile(app)
    internal fun changeHome(change:(HomePrefs)->HomePrefs) {
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { home.update(change) } }
            catch(ex:java.io.IOException) { messages.emit("未能保存首页设置，请重试。") }
        }
    }
    internal fun allowMemory(source:MemorySource,allow:Boolean) {
        if(!allow) { changeHome { it.permit(source.ref,false) }; return }
        viewModelScope.launch {
            try {
                db.withTransaction {
                    val latest=RestoreRoom.snapshot(db.dao())
                    val parent=latest.byId[source.owner] ?: error("记录已变化")
                    val day=LocalDate.now(latest.target(parent).zone)
                    check(latest.memories(parent.id,day).any { it.ref==source.ref })
                    home.update { it.permit(source.ref,true) }
                }
            } catch(ex:CancellationException) { throw ex }
            catch(ex:Exception) { messages.emit("未能选入，请检查记录后重试。") }
        }
    }
    internal suspend fun saveAnniversary(owner:String,on:Boolean,selected:Set<MemoryRef>,original:Set<MemoryRef>) {
        db.withTransaction {
            val latest=RestoreRoom.snapshot(db.dao())
            check(latest.byId[owner]?.state=="active") { "事件已变化" }
            val pool=latest.anniversaryPhotos(owner)
            home.update {
                check(it.photoGrants(owner)==original) { "照片许可已变化，请重新选择" }
                it.replacePhotos(owner,on,selected,pool)
            }
        }
    }
    private val db = Room.databaseBuilder(app,LifeDb::class.java,"life-timer.db").addMigrations(MIGRATION_1_2,MIGRATION_2_3,MIGRATION_3_4).build().also {
        it.homeDao=HomeDao(it.rawDao(),home)
    }
    val store = LifeStore(db)
    internal val riverDrawing=RiverDrawing(app,db)
    suspend fun saveDream(dream:Dream, additions:List<Uri> = emptyList()):Unit =
        RestoreRoom.saveDream(getApplication<Application>(),db,dream,additions)
    internal val syncBinding=SyncBinding(app,db)
    private val receipts=app.getSharedPreferences("backup",0)
    val backupProblem=androidx.compose.runtime.mutableStateOf<String?>(null)
    val lastExport=MutableStateFlow(receipts.getLong("exportedAt",0L))
    internal suspend fun exportBackup(uri:Uri)=withContext(Dispatchers.IO) {
        val app=getApplication<Application>()
        val data=db.withTransaction { RestoreRoom.snapshot(db.dao()) }
        val target=app.pickedDocument(uri)
        val photos=File(app.filesDir,"photos")
        val staged=File.createTempFile("checked-", ".zip", app.cacheDir)
        try {
            staged.outputStream().use { Archive.write(data,photos,it) }
            staged.inputStream().use { input -> BackupZip.read(input,app.cacheDir) }.use { backup ->
                val preview=BackupPreview.compare(data,backup,photos)
                val errors=preview.errors+RestoreImages.errors(backup)
                check(backup.verified && errors.isEmpty() && preview.conflictIds.isEmpty() && backup.scan.data.dreams==data.dreams && backup.scan.data.scenes==data.scenes) { errors.firstOrNull() ?: "导出校验失败" }
            }
            requireNotNull(app.contentResolver.openOutputStream(target,"wt")) { "目标文件无法打开" }.use { output ->
                staged.inputStream().use { it.copyTo(output) }
            }
            val time=System.currentTimeMillis()
            check(receipts.edit().putLong("exportedAt",time).commit()) { "ZIP 已关闭，但未能记录导出时间" }
            lastExport.value=time
        } finally { staged.delete() }
    }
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