package org.lifetimer.app

import java.util.Base64
import java.io.File

internal const val albumLimitMessage="每条手记的照片合计不能超过 ${BackupZip.albumLimit/BackupZip.mib} MiB，请减少照片"

internal fun remainingAlbumBytes(images:List<AlbumImage>,fileFor:(String)->File):Long {
    var remaining=BackupZip.albumLimit
    for(image in images) {
        val file=fileFor(image.id)
        val size=file.length()
        require(file.isFile && size in 1..BackupZip.photoLimit) { "照片缺失或大小无效：${image.id}" }
        require(size<=remaining) { albumLimitMessage }
        remaining-=size
    }
    return remaining
}

internal data class AlbumImage(val id:String,val caption:String="") {
    init {
        require(id.matches(Regex("[a-f0-9-]{1,128}"))) { "照片标识无效" }
        require(caption.length<=256) { "照片说明最多 256 字" }
    }
}

internal fun List<AlbumImage>.encoded():String {
    require(size<=32 && distinctBy { it.id }.size==size) { "每条手记最多 32 张照片，标识不能重复" }
    return joinToString(";") { it.id+":"+Base64.getUrlEncoder().withoutPadding().encodeToString(it.caption.toByteArray()) }
}

internal fun Entry.images():List<AlbumImage> {
    if(album.isEmpty()) return if(picture.isEmpty()) emptyList() else listOf(AlbumImage(picture))
    require(picture.isEmpty() && album.length<=60000) { "照片清单无效" }
    return album.split(';').map { field ->
        AlbumImage(field.substringBefore(':'),Base64.getUrlDecoder().decode(field.substringAfter(':')).decodeToString(throwOnInvalidSequence=true))
    }.also { require(it.encoded()==album) { "照片清单不是规范格式" } }
}

internal fun albumLinks(files:List<String>)=files.mapIndexed { index,file -> "\n\n![照片 ${index+1}](../附件/$file)" }.joinToString("")
