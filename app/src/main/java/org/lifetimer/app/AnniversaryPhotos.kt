package org.lifetimer.app

internal data class AnniversaryPhoto(val owner:String,val entryId:String,val date:String,val image:AlbumImage,val ref:MemoryRef)

internal fun photoSwitch(owner:String):MemoryRef {
    val key=token("anniversary",owner)
    return MemoryRef(key,key,setOf(key,token("photo-event",owner)))
}

internal fun Snapshot.anniversaryPhotos(owner:String):List<AnniversaryPhoto> = buildList {
    val parent=byId[owner]?.takeIf { it.state=="active" } ?: return@buildList
    val goal=runCatching { target(parent) }.getOrNull() ?: return@buildList
    var anchor=parent
    while(anchor.kind=="相对") anchor=byId[anchor.anchor]?.takeIf { it.state=="active" } ?: return@buildList
    val group=photoSwitch(owner).key
    val watches=dependencies(parent,"photo-event")+group
    val revision=token(parent.copy(cover="").revision(),goal.first.toString(),goal.last.toString(),goal.zone.id,goal.estimate.toString())
    for(entry in entries) {
        if(entry.deleted || entry.momentId!=owner) continue
        val images=entry.images(); if(images.isEmpty()) continue
        val entryWatch=token("entry",entry.id)
        val hash=token(revision,entryWatch,entry.date,entry.body,entry.picture,entry.album)
        for(image in images) {
            val key=token("anniversary-photo",owner,entry.id,image.id)
            add(AnniversaryPhoto(owner,entry.id,entry.date,image,MemoryRef(key,token(key,hash),watches+entryWatch+key)))
        }
    }
}

internal fun HomePrefs.photoGrants(owner:String):Set<MemoryRef> {
    val group=photoSwitch(owner).key
    return grants.values.map { it.ref }.filter { group in it.watches }.toSet()
}

internal fun HomePrefs.readablePhotos(owner:String,pool:List<AnniversaryPhoto>) =
    if(allowed(photoSwitch(owner))) pool.filter { it.owner==owner && allowed(it.ref) } else emptyList()

internal fun HomePrefs.replacePhotos(owner:String,on:Boolean,selected:Set<MemoryRef>,pool:List<AnniversaryPhoto>):HomePrefs {
    check(pool.filter { it.owner==owner }.map { it.ref }.containsAll(selected)) { "照片来源已变化，请重新选择" }
    val toggle=photoSwitch(owner)
    val base=invalidate(toggle.key).permit(toggle,on)
    return base.copy(grants=base.grants+selected.associate { it.key to Grant(it) })
}
