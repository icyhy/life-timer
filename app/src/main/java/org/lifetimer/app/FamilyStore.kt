package org.lifetimer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.Base64

internal const val familyImageLimit=2*1024*1024
internal fun familyText(value:String,max:Int)=value.isNotBlank() && value.codePointCount(0,value.length)<=max
internal fun familyHash(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

internal fun familyBitmap(bytes:ByteArray,limit:Int,target:Int):Bitmap {
    val options=BitmapFactory.Options().apply { inJustDecodeBounds=true }; BitmapFactory.decodeByteArray(bytes,0,bytes.size,options)
    require(options.outMimeType=="image/png" && options.outWidth in 1..limit && options.outHeight in 1..limit) { "画作格式或尺寸无效" }
    options.inJustDecodeBounds=false; options.inSampleSize=1
    while(maxOf(options.outWidth,options.outHeight)/options.inSampleSize>=2*target) options.inSampleSize*=2
    options.inPreferredColorSpace=ColorSpace.get(ColorSpace.Named.SRGB)
    return BitmapFactory.decodeByteArray(bytes,0,bytes.size,options) ?: error("画作无法读取")
}
internal fun familyReceived(reply:JSONObject,expected:String,thumb:Boolean):Bitmap {
    require(reply.string("sha256")==expected); val png=reply.get("png") as String; require(png.length<=(familyImageLimit+2)/3*4)
    val bytes=Base64.getDecoder().decode(png); require(bytes.size in 1..familyImageLimit && familyHash(bytes)==expected) { "画作校验失败" }
    val target=if(thumb) 360 else 2048; return familyScaled(familyBitmap(bytes,2048,target),target)
}
private fun familyScaled(bitmap:Bitmap,limit:Int):Bitmap {
    val largest=maxOf(bitmap.width,bitmap.height); if(largest<=limit) return bitmap
    return Bitmap.createScaledBitmap(bitmap,maxOf(1,bitmap.width*limit/largest),maxOf(1,bitmap.height*limit/largest),true).also { bitmap.recycle() }
}

internal data class FamilyAccount(val key:String,val base:String,val token:String)
internal enum class PendingStatus { RETRY,CONFIRMED,OBSOLETE }
internal data class FamilyDraft(val link:String,val work:FamilyWork,val png:String,val version:String,val number:Int,val originalHash:String) {
    fun body()=shareBody(link,work,png)
    fun status(state:FamilyState):PendingStatus {
        if(link!=state.link || state.status!="paired") return PendingStatus.OBSOLETE
        val receipt=state.sent.find { it.id==work.id } ?: return PendingStatus.RETRY
        require(receipt==work) { "原操作的回执不匹配" }; return PendingStatus.CONFIRMED
    }
}
internal class FamilyStore(context:Context) {
    private companion object { val lock=Any() }
    private val vault=DrawingVault(context,"family"); private val photos=File(context.filesDir,"photos")
    fun account()=synchronized(lock) { vault.read("account")?.let { unpack(it,3) }?.let { FamilyAccount(it[0],it[1],it[2]) } }
    fun configure(address:String,token:String)=synchronized(lock) {
        val base=gatewayBase(address); FamilyGateway(base,token); val old=account()
        if(old?.base!=base || old.token!=token) { vault.write("account",pack(uid(),base,token)); old?.let { vault.write(it.key,null) } }; Unit
    }
    fun forget()=synchronized(lock) { val old=account(); vault.write("account",null); old?.let { vault.write(it.key,null) }; Unit }
    private fun selected(hash:String):ByteArray {
        require(imageHash.matches(hash)); val file=File(photos,hash); require(file.length() in 1L..maxDrawingBytes.toLong()) { "本机未找到原画" }
        val bytes=file.readBytes(); require(familyHash(bytes)==hash); return bytes
    }
    private fun strippedPng(scene:RiverScene,art:RiverArt):ByteArray {
        require(scene.ownerId=="self" && !scene.hidden && art in scene.art())
        var bitmap=familyScaled(familyBitmap(selected(art.hash),16384,2048),2048)
        return try { val out=ByteArrayOutputStream(); while(true) {
            out.reset(); check(bitmap.compress(Bitmap.CompressFormat.PNG,100,out)); if(out.size()<=familyImageLimit) break
            bitmap=familyScaled(bitmap,maxOf(bitmap.width,bitmap.height)*3/4)
        }; out.toByteArray() } finally { bitmap.recycle() }
    }
    fun prepareDirect(account:FamilyAccount,scene:RiverScene,art:RiverArt,title:String):DirectDraft {
        require(familyText(title,60)); val png=strippedPng(scene,art); val hash=familyHash(png)
        // Freeze the grant for retries of this preview only. Removed grants cannot be reused.
        val id=uid()
        return DirectDraft(DirectItem(id,title,hash),Base64.getEncoder().encodeToString(png))
    }
    fun prepare(scene:RiverScene,art:RiverArt,link:String,title:String,label:String,start:Int,end:Int):FamilyDraft {
        require(link.isNotBlank() && familyText(title,60) && familyText(label,40))
        require(start==0 && end==0 || start in 1..end && end<=9999)
        val png=strippedPng(scene,art)
        return FamilyDraft(link,FamilyWork(uid(),title,if(scene.kind=="梦想") "dream" else "memory",label,start,end,familyHash(png)),
            Base64.getEncoder().encodeToString(png),art.version,scene.art().indexOf(art)+1,art.hash)
    }
    fun persistPending(account:FamilyAccount,draft:FamilyDraft)=synchronized(lock) {
        require(account==account()) { "家庭身份已变化，请重新预览" }
        val old=pending(account); require(old==null || old==draft) { "请先处理上一笔分享" }
        vault.write(account.key,JSONObject().put("body",draft.body()).put("version",draft.version).put("number",draft.number).put("source",draft.originalHash).toString())
    }
    fun pending(account:FamilyAccount)=synchronized(lock) { vault.read(account.key)?.let(::JSONObject)?.let { saved ->
        val body=saved.getJSONObject("body"); FamilyDraft(body.string("link"),parseFamilyWork(body),body.getString("png"),saved.string("version"),saved.getInt("number"),saved.string("source"))
    } }
    private fun receiptKey(account:FamilyAccount,link:String,id:String)=sourceKey("family-receipt",pack(account.key,link,id))
    fun acknowledged(account:FamilyAccount,draft:FamilyDraft)=synchronized(lock) {
        if(account==account()) { vault.write(receiptKey(account,draft.link,draft.work.id),pack(draft.originalHash,draft.number.toString())); discard(account,draft) }
    }
    fun discard(account:FamilyAccount,draft:FamilyDraft)=synchronized(lock) { if(pending(account)?.work?.id==draft.work.id) vault.write(account.key,null) }
    fun receipt(account:FamilyAccount,link:String,id:String)=vault.read(receiptKey(account,link,id))?.let { unpack(it,2) }
    fun ownBitmap(hash:String,thumb:Boolean):Bitmap { val target=if(thumb) 360 else 2048; return familyScaled(familyBitmap(selected(hash),16384,target),target) }
}
