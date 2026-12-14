package org.lifetimer.app

import java.time.LocalDate

internal data class MemorySource(val id:String,val owner:String,val kind:String,val date:LocalDate,
    val title:String,val body:String,val ref:MemoryRef)

internal fun Moment.revision()=token(id,title,kind,value,extra,zone,estimated.toString(),start,category,owner,
    others,anchor,note,template,corrected.toString(),state,parent,cover)

internal fun Snapshot.dependencies(event:Moment,eventType:String="event"):Set<String> = buildSet {
    var current=event
    while(add(token(eventType,current.id))) {
        if(current.kind=="年龄") add(token("birth",current.owner))
        if(current.kind!="相对") break
        current=byId[current.anchor] ?: break
    }
}

internal fun Snapshot.memories(owner:String,day:LocalDate):List<MemorySource> = buildList {
    val parent=byId[owner]?.takeIf { it.state=="active" } ?: return@buildList
    val midnight=day.atStartOfDay(target(parent).zone).toInstant()
    val watch=dependencies(parent); val parentHash=parent.revision()
    for(entry in entries) {
        if(entry.momentId!=owner || entry.deleted || entry.body.isBlank()) continue
        val date=runCatching { LocalDate.parse(entry.date) }.getOrNull() ?: continue
        if(!date.isBefore(day)) continue
        val key=token("entry",entry.id)
        val ref=MemoryRef(key,token(key,parentHash,entry.date,entry.body,entry.picture,entry.album),watch+key)
        add(MemorySource(entry.id,owner,"手记",date,parent.title,entry.body,ref))
    }
    for(child in events) {
        if(child.parent!=owner || child.state!="active" || child.title.isBlank()) continue
        val goal=runCatching { target(child) }.getOrNull() ?: continue
        if(goal.estimate || goal.first!=goal.last || !goal.first.isBefore(day) || goal.phase(midnight)!=CalendarEngine.Phase.PAST) continue
        val ref=MemoryRef(token("event",child.id),token(parentHash,child.revision(),goal.first.toString()),watch+dependencies(child))
        add(MemorySource(child.id,owner,"里程碑",goal.first,child.title,child.note,ref))
    }
}

internal class HomeDao(private val raw:LifeDao,private val home:HomeFile):LifeDao by raw {
    private suspend fun revoke(type:String,id:String,changed:suspend ()->Boolean) {
        if(home.state.value.grants.isEmpty()) return
        val key=token(type,id)
        if(home.state.value.grants.values.any { key in it.ref.watches } && changed()) home.update { it.invalidate(key) }
    }
    override suspend fun write(value:Entry) {
        revoke("entry",value.id) { raw.entry(value.id)!=value }; raw.write(value)
    }
    override suspend fun markEntry(id:String,deleted:Boolean) {
        revoke("entry",id) { true }; raw.markEntry(id,deleted)
    }
    override suspend fun write(value:Moment) {
        revoke("event",value.id) { raw.all().find { it.id==value.id }?.copy(pinned=value.pinned,unit=value.unit)!=value }
        revoke("photo-event",value.id) { raw.all().find { it.id==value.id }?.copy(pinned=value.pinned,unit=value.unit,cover=value.cover)!=value }
        raw.write(value)
    }
    override suspend fun write(value:Profile) {
        revoke("birth",value.id) { raw.profiles().find { it.id==value.id }?.birth!=value.birth }; raw.write(value)
    }
    override suspend fun detach(id:String) {
        if(home.state.value.grants.isNotEmpty()) raw.all().filter { it.category==id }.forEach {
            revoke("event",it.id) { true }; revoke("photo-event",it.id) { true }
        }
        raw.detach(id)
    }
}
