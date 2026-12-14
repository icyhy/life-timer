package org.lifetimer.app

import androidx.compose.runtime.*
import java.io.*
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

private fun Int.input()=takeIf { it>0 }?.toString().orEmpty()

data class EditDraft<T:Serializable>(val original:T,val value:T=original,val photo:String="",
    val restore:Boolean=false,val age:String=(original as? Profile)?.retirementAge?.input().orEmpty(),
    val school:String=(original as? Profile)?.schoolYear?.input().orEmpty()):Serializable {
    val dirty get()=this!=EditDraft(original)
}

class EditSession(private val directory:File,private val releasePhoto:(String)->Unit) {
    companion object {
        internal fun cleanUncheckpointedPhotos(directory:File) {
            for(photos in directory.listFiles().orEmpty()) {
                if(!photos.name.endsWith(".photos") || !photos.isDirectory) continue
                val token=photos.name.removeSuffix(".photos")
                if(runCatching { UUID.fromString(token).toString() }.getOrNull()==token && !File(directory,token).exists())
                    photos.deleteRecursively()
            }
        }
    }
    var current by mutableStateOf<EditDraft<*>?>(null); private set
    var saving by mutableStateOf(false); private set
    var discarding by mutableStateOf(false); private set
    var error by mutableStateOf(""); private set
    private var token=uid()

    fun <T:Serializable> open(source:T) {
        if(current==null) { current=EditDraft(source); error="" }
    }
    @Suppress("UNCHECKED_CAST")
    inline fun <reified T:Serializable> draft():EditDraft<T>?=
        current?.takeIf { it.original is T } as? EditDraft<T>

    fun change(next:EditDraft<*>) {
        if(!saving && current?.original==next.original) {
            releaseUnless(next.photo)
            current=next; error=""
        }
    }
    @Suppress("UNCHECKED_CAST")
    private fun <T:Serializable> latest(draft:EditDraft<T>)=
        current?.takeIf { it.original==draft.original } as? EditDraft<T>
    fun <T:Serializable> update(draft:EditDraft<T>,edit:(EditDraft<T>)->EditDraft<T>) {
        latest(draft)?.let { change(edit(it)) }
    }
    fun <T:Serializable> binding(draft:EditDraft<T>)=object:ReadWriteProperty<Any?,T> {
        override fun getValue(thisRef:Any?,property:KProperty<*>)=(latest(draft) ?: draft).value
        override fun setValue(thisRef:Any?,property:KProperty<*>,value:T)=update(draft) { it.copy(value=value) }
    }
    fun requestClose() {
        if(!saving) { if(current?.dirty==true) discarding=true else finish() }
    }
    fun keepEditing() { discarding=false }
    fun beginSave():Boolean {
        if(saving || discarding || current==null) return false
        saving=true; error=""; return true
    }
    fun failed(message:String) { saving=false; error=message }
    fun finish() {
        releaseUnless("")
        photoDir().deleteRecursively()
        file().delete(); token=uid()
        current=null; saving=false; discarding=false; error=""
    }
    private fun releaseUnless(keep:String) {
        current?.photo?.takeIf { it.isNotEmpty() && it!=keep }?.let {
            if(it.startsWith("content://")) releasePhoto(it) else photoFile(it).delete()
        }
    }
    private fun photoDir()=File(directory,"$token.photos")
    fun photoFile(name:String):File {
        require(runCatching { UUID.fromString(name).toString() }.getOrNull()==name) { "草稿照片无效，请重新选择" }
        return File(photoDir(),name)
    }
    fun newPhoto():File { photoDir().mkdirs(); return photoFile(uid()) }
    internal fun stagedPhoto(id:String)=runCatching { photoFile(id) }.getOrNull()?.takeIf(File::isFile)
    private fun file()=File(directory,token)
    fun checkpoint():String? {
        val snapshot=current ?: return null
        directory.mkdirs()
        val temp=File.createTempFile("draft-",".tmp",directory)
        try {
            ObjectOutputStream(temp.outputStream().buffered()).use { it.writeObject(snapshot); it.writeBoolean(discarding) }
            Files.move(temp.toPath(),file().toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
        } finally { temp.delete() }
        return token
    }
    fun recover(saved:String?) {
        if(current!=null || saved==null || runCatching { UUID.fromString(saved).toString() }.getOrNull()!=saved) return
        token=saved
        if(!file().exists()) return
        val stream=object:ObjectInputStream(file().inputStream().buffered()) {
            override fun readClassDescriptor():ObjectStreamClass {
                val saved=super.readClassDescriptor()
                val type=when(saved.serialVersionUID) {
                    5462658797113530143L -> Moment::class.java
                    38150927159906127L -> Entry::class.java
                    else -> return saved
                }
                val local=ObjectStreamClass.lookup(type)
                val fields=saved.fields; val expected=local.fields
                return if(saved.name==local.name && fields.size==expected.size && fields.indices.all { index ->
                    val field=fields[index]; val other=expected[index]
                    field.name==other.name && field.typeCode==other.typeCode && field.typeString==other.typeString
                }) local else saved
            }
        }
        stream.use {
            val loaded=it.readObject() as EditDraft<*>
            discarding=it.readBoolean(); current=loaded
        }
    }
}
