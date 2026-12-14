package org.lifetimer.app

import java.time.LocalDate
import java.util.UUID

fun Moment.editedFrom(source:Moment):Moment {
    val changed=kind!=source.kind || value!=source.value || extra!=source.extra || zone!=source.zone ||
        estimated!=source.estimated || anchor!=source.anchor || (kind=="年龄" && owner!=source.owner)
    return copy(corrected=source.corrected || (source.template.isNotEmpty() && changed))
}

private fun Profile.seeds()=CalendarEngine.templates(birth.takeIf(String::isNotBlank)?.let(LocalDate::parse),
    relation=="孩子",retirementAge,schoolYear)

private fun Moment.templateTime(seed:CalendarEngine.Seed,profile:Profile)=copy(kind=seed.kind,
    value=seed.value,zone=profile.zone,extra="",anchor="",estimated=seed.estimate,corrected=false)

fun Snapshot.autoTime(event:Moment):Moment {
    val profile=requireNotNull(peopleById[event.owner]) { "请先恢复关联的人物档案" }
    val seed=requireNotNull(profile.seeds().find { it.key==event.template }) { "当前档案不再生成此节点，请先调整档案" }
    return event.templateTime(seed,profile)
}

data class AutoChange(val before:Moment?,val after:Moment,val from:String,val to:String)

fun Snapshot.profileChanges(profile:Profile):List<AutoChange> {
    val previous=peopleById[profile.id]
    val next=copy(people=people.filterNot { it.id==profile.id }+profile)
    val seeds=profile.seeds().associateBy { it.key }
    val owned=events.filter { it.owner==profile.id }.associateBy { it.template }
    fun Snapshot.label(event:Moment?)=when(event?.state) {
        null -> "未创建"
        "inactive" -> "不适用"
        else -> target(event).label
    }
    return buildList {
        for(seed in seeds.values) {
            val id=UUID.nameUUIDFromBytes("life:${profile.id}:${seed.key}".toByteArray()).toString()
            val old=owned[seed.key]
            require(old!=null || id !in byId) { "自动节点 ID 已被其他事件占用" }
            if(old!=null && (old.corrected || old.state !in listOf("active","inactive"))) continue
            val base=old ?: Moment(id=id,owner=profile.id,template=seed.key,
                category=seed.category.takeIf { it in tagsById }.orEmpty())
            val title=if(old==null || (previous!=null && old.title==previous.name+seed.title)) profile.name+seed.title else old.title
            val updated=base.templateTime(seed,profile).copy(title=title,state="active")
            val from=label(old)
            val to=next.label(updated)
            if(old!=updated || from!=to) add(AutoChange(old,updated,from,to))
        }
        events.filter { it.owner==profile.id && it.template.isNotEmpty() && it.template !in seeds &&
            !it.corrected && it.state=="active" }.forEach {
            add(AutoChange(it,it.copy(state="inactive",pinned=false),label(it),"不适用"))
        }
    }
}
