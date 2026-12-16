package org.lifetimer.app

import java.io.DataInputStream
import java.io.File
import java.util.zip.CRC32

internal object RiverArchive {
    const val prefix="人生计时器/私人长河/"
    fun encode(scene:RiverScene):String=with(scene) {
        validate(); pack("river-1",id,kind,title,story,era,origin,sourceId,journal,album,versions,cover,created.toString(),hidden.toString(),ownerId)
    }
    fun read(path:String,text:String):RiverScene=unpack(text,15).let { field ->
        require(field[0]=="river-1" && path=="$prefix${field[1]}.river")
        RiverScene(field[1],field[2],field[3],field[4],field[5],field[6],field[7],field[8],field[9],field[10],field[11],field[12].toLong(),field[13].toBooleanStrict(),field[14]).also { it.validate() }
    }
    fun links(scene:RiverScene,data:Snapshot) {
        require(scene.journal.isEmpty() || data.entries.any { it.id==scene.journal }) { "关联日记缺失" }
        require(when(scene.origin) {
            "entry" -> data.entries.any { it.id==scene.sourceId }
            "dream" -> data.dreams.any { it.id==scene.sourceId }
            else -> scene.sourceId.isEmpty()
        }) { "原始记录缺失" }
    }
    fun media(scene:RiverScene)=scene.photos()+scene.art().map { it.hash }
}

internal fun checkDrawing(file:File,bytes:Int,hash:String) {
    require(bytes in 1..maxDrawingBytes && file.length()==bytes.toLong() && imageHash.matches(hash) && BackupZip.hash(file)==hash) { "成图长度或摘要不符" }
    DataInputStream(file.inputStream().buffered()).use { input ->
        require(input.readLong()==0x89504e470d0a1a0aUL.toLong()) { "不是 PNG 图片" }
        val buffer=ByteArray(8192); var consumed=8; var data=false
        while(true) {
            val length=input.readInt(); val type=ByteArray(4).also(input::readFully); val name=type.decodeToString()
            require(length in 0..(bytes-consumed-12)); val crc=CRC32().apply { update(type) }
            var left=length
            if(consumed==8) {
                require(name=="IHDR" && length==13); input.readFully(buffer,0,13); crc.update(buffer,0,13); left=0
                val header=java.nio.ByteBuffer.wrap(buffer); val width=header.int; val height=header.int
                require(width in 1..16384 && height in 1..16384 && width.toLong()*height<=64_000_000) { "画面尺寸超限" }
            } else require(name!="IHDR")
            while(left>0) { val count=minOf(left,buffer.size); input.readFully(buffer,0,count); crc.update(buffer,0,count); left-=count }
            require(input.readInt()==crc.value.toInt()) { "PNG 校验失败" }; consumed+=length+12
            if(name=="IDAT" && length>0) data=true
            if(name=="IEND") { require(data && length==0 && consumed==bytes); break }
        }
    }
}