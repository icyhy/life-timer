package org.lifetimer.app

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import androidx.room.withTransaction
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class DrawingVault(context:Context,private val domain:String="drawing") {
    init { require(domain in setOf("drawing","family")) }
    private val dir=File(context.noBackupFilesDir,"$domain-v1")
    private fun key():SecretKey {
        val alias="lifetimer.$domain.v1"; val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey(alias,null) as? SecretKey ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()); generateKey()
        }
    }
    private fun file(name:String):AtomicFile { require(name=="account" || riverId.matches(name)); return AtomicFile(File(dir,name)) }
    fun read(name:String):String? {
        val bytes=try { file(name).readFully() } catch(_:FileNotFoundException) { return null }
        val cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes,0,12)); cipher.updateAAD(name.toByteArray())
        return cipher.doFinal(bytes,12,bytes.size-12).decodeToString(throwOnInvalidSequence=true)
    }
    fun write(name:String,value:String?) {
        val target=file(name); if(value==null) { target.delete(); return }; check(dir.isDirectory || dir.mkdirs())
        val cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE,key()); cipher.updateAAD(name.toByteArray())
        require(cipher.iv.size==12); val bytes=cipher.iv+cipher.doFinal(value.toByteArray()); val out=target.startWrite()
        try { out.write(bytes); target.finishWrite(out) } catch(ex:Throwable) { target.failWrite(out); throw ex }
    }
}
internal data class DrawingTask(val account:String,val request:DrawingRequest,val info:DrawingInfo,val remote:String="",val state:String="unknown") {
    fun encoded()=pack(account,request.json(),info.encoded(),remote,state)
    companion object { fun read(text:String)=unpack(text,5).let { DrawingTask(it[0],DrawingRequest.read(it[1]),DrawingInfo.read(it[2]),it[3],it[4]) } }
}
internal data class DrawingConsent(val account:String,val base:String,val request:DrawingRequest,val info:DrawingInfo)
internal class RiverDrawing(private val app:Context,private val db:LifeDb) {
    private val vault=DrawingVault(app); private val lock=Mutex(); private val photos=File(app.filesDir,"photos")
    private suspend fun <T> locked(block:suspend ()->T)=withContext(Dispatchers.IO) { lock.withLock { block() } }
    private fun account()=vault.read("account")?.let { unpack(it,3) } ?: error("请先设置专用绘图网关")
    suspend fun configure(base:String,token:String)=locked {
        val normalized=gatewayBase(base); DrawingGateway(normalized,token)
        val old=vault.read("account")?.let { unpack(it,3) }; if(old==null || old[1]!=normalized || old[2]!=token) vault.write("account",pack(uid(),normalized,token))
    }
    suspend fun forgetAccount()=locked { vault.write("account",null) }
    suspend fun currentBase()=locked { vault.read("account")?.let { unpack(it,3)[1] }.orEmpty() }
    private fun task(id:String)=vault.read(id)?.let(DrawingTask::read)
    private fun saveTask(id:String,task:DrawingTask)=vault.write(id,task.encoded())
    suspend fun pending(id:String)=locked { task(id) }
    suspend fun abandon(id:String)=locked { vault.write(id,null) }
    private suspend fun current(id:String)=RestoreRoom.snapshot(db.dao()).river().find { it.id==id } ?: error("场景已移除")
    suspend fun preview(scene:RiverScene,prompt:String,style:String,aspect:String,view:String):DrawingConsent=locked {
        current(scene.id).validate()
        val account=account(); val old=task(scene.id)
        require(old==null || old.remote.isEmpty() && old.account==account[0]) { "请先处理原任务" }
        val info=DrawingGateway(account[1],account[2]).info()
        val request=old?.request ?: DrawingRequest(uid(),prompt,style,aspect,view,info.policy)
        require(old==null || old.info==info) { "服务说明已变化，不能重发原申请" }
        DrawingConsent(account[0],account[1],request,info)
    }
    suspend fun submit(scene:RiverScene,consent:DrawingConsent)=locked {
        val fresh=current(scene.id)
        fresh.validate()
        require(fresh.art().size<32 && fresh.art().none { it.version==consent.request.requestId }) { "版本已保存或已满" }
        val account=account(); require(account[0]==consent.account) { "网关已变化，请重新预览" }
        val old=task(scene.id); val task=DrawingTask(account[0],consent.request,consent.info)
        require(old==null || old==task) { "已有任务，请查看进度" }; val gateway=DrawingGateway(account[1],account[2]); saveTask(scene.id,task)
        val reply=gateway.submit(task.request); saveTask(scene.id,task.copy(remote=reply.id,state=reply.status))
    }
    suspend fun refresh(id:String)=locked {
        val task=task(id) ?: error("没有待查任务"); val scene=current(id)
        if(scene.art().any { it.version==task.request.requestId }) { vault.write(id,null); return@locked }
        val account=account(); require(task.account==account[0] && task.remote.isNotEmpty()) { "请使用原授权，或核对原申请" }
        val gateway=DrawingGateway(account[1],account[2]); val reply=gateway.status(task.remote); saveTask(id,task.copy(state=reply.status))
        if(reply.status!="ready") return@locked
        val temp=File.createTempFile("river-",".part",app.cacheDir)
        try {
            gateway.image(reply,temp); val req=task.request
            val art=RiverArt(req.requestId,reply.hash,reply.bytes,req.prompt,task.info.agent,task.info.provider,req.style,req.aspect,req.view,req.policy)
            change { files -> val latest=current(id); val next=latest.copy(versions=(latest.art()+art).joinToString("\n") { it.encoded() }); next.validate()
                files.install(reply.hash,BackupPhoto(temp,reply.hash)); db.dao().write(next) }
            vault.write(id,null)
        } finally { temp.delete() }
    }
    private suspend fun change(block:suspend (BackupFiles)->Unit)=RestoreRoom.restoring.withLock {
        val files=BackupFiles(photos)
        try { db.withTransaction { block(files) }; files.committed() } catch(ex:Throwable) { files.rollback(); throw ex }
    }
    suspend fun save(original:RiverScene?,next:RiverScene,picked:List<Uri> = emptyList())=locked {
        next.validate(); val retained=next.photos(); require(retained.size+picked.size<=32)
        val staged=mutableMapOf<String,File>()
        try {
            var left=remainingAlbumBytes(retained.map { AlbumImage(it) }) { File(photos,it) }
            for(uri in picked) { val file=File.createTempFile("river-photo-",".part",app.cacheDir); staged[uid()]=file
                copyPhoto(app,app.pickedDocument(uri),file,left); RestoreImages.check(file); left-=file.length() }
            change { files -> val data=RestoreRoom.snapshot(db.dao()); val actual=data.river().find { it.id==next.id }
                require(actual==original && (actual!=null || data.scenes.none { it.id==next.id })) { "场景已变化，请返回重开" }
                require(retained.all { it in original?.photos().orEmpty() }); RiverArchive.links(next,data)
                for((id,file) in staged) files.install(id,BackupPhoto(file,BackupZip.hash(file)))
                db.dao().write(next.copy(album=(retained+staged.keys).joinToString(","))) }
            if(next.hidden) vault.write(next.id,null)
        } finally { staged.values.forEach { it.delete() } }
    }
}
