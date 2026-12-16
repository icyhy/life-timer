package org.lifetimer.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal fun familyJson(vararg fields:Pair<String,Any>)=JSONObject().apply { fields.forEach { (key,value)->put(key,value) } }
internal fun shareBody(link:String,work:FamilyWork,png:String):JSONObject {
    return familyJson("link" to link,"id" to work.id,"title" to work.title,"kind" to work.kind,"when" to work.whenText,
        "start" to work.start,"end" to work.end,"sha256" to work.sha256,"png" to png)
}
internal data class FamilyState(val status:String,val link:String,val peer:String,val code:String,val sent:List<FamilyWork>,val received:List<FamilyWork>,val displayed:Set<String>?=null)
internal data class DirectItem(val id:String,val title:String,val sha256:String)
internal data class DirectState(val status:String,val items:List<DirectItem>)
internal data class DirectDraft(val item:DirectItem,val png:String) {
    fun body()=familyJson("id" to item.id,"title" to item.title,"sha256" to item.sha256,"png" to png)
}
internal fun parseDirectState(reply:JSONObject):DirectState {
    val status=reply.string("status"); val rows=reply.getJSONArray("items")
    require(status in setOf("unbound","occupied","bound") && (status=="bound" || rows.length()==0))
    val items=List(rows.length()) { index -> rows.getJSONObject(index).let {
        DirectItem(it.string("id"),it.string("title"),it.string("sha256"))
    }.also { require(imageHash.matches(it.sha256) && familyText(it.title,60)) } }
    require(items.distinctBy { it.id }.size==items.size)
    return DirectState(status,items)
}
internal fun parseFamilyWork(json:JSONObject)=FamilyWork(json.string("id"),json.string("title"),json.string("kind"),json.string("when"),
    json.get("start") as Int,json.get("end") as Int,json.string("sha256")).also {
    require(it.kind in setOf("dream","memory") && imageHash.matches(it.sha256) && familyText(it.title,60) && familyText(it.whenText,40))
    require(it.start==0 && it.end==0 || it.start in 1..it.end && it.end<=9999)
}
internal fun parseFamilyState(json:JSONObject):FamilyState {
    fun entries(name:String)=json.getJSONArray(name).let { array -> List(array.length()) { parseFamilyWork(array.getJSONObject(it)) } }.also { rows -> require(rows.distinctBy { it.id }.size==rows.size) }
    return FamilyState(json.string("status"),json.get("link") as String,json.get("peer") as String,json.get("code") as String,entries("sent"),entries("received"),
        json.optJSONArray("displayed")?.let { ids -> List(ids.length()) { ids.getString(it) }.toSet() }).also {
        require(it.status in setOf("none","invited","waiting","review","paired") && (it.status=="none" || it.link.isNotBlank()))
        require(it.status=="paired" || it.sent.isEmpty() && it.received.isEmpty()); require(it.status=="invited" || it.code.isEmpty())
    }
}

private class FamilyPost(base:String,private val token:String) {
    private val root=gatewayBase(base)+"/v1/family/"
    init { require(token.length in 1..4096 && token.all { it.code in 33..126 }) { "网关设备凭据无效" } }

    suspend fun request(action:String,body:JSONObject)=withContext(Dispatchers.IO) {
        suspendCancellableCoroutine<JSONObject> { result ->
            val conn=URL(root+action).openConnection() as HttpURLConnection
            result.invokeOnCancellation { Dispatchers.IO.dispatch(EmptyCoroutineContext,Runnable { conn.disconnect() }) }
            try {
                if(!result.isActive) return@suspendCancellableCoroutine
                conn.instanceFollowRedirects=false; conn.useCaches=false; conn.connectTimeout=8000; conn.readTimeout=12000
                conn.requestMethod="POST"; conn.doOutput=true; conn.setRequestProperty("Authorization","Bearer $token")
                conn.setRequestProperty("Content-Type","application/json; charset=utf-8"); conn.setRequestProperty("Cache-Control","no-store")
                conn.setRequestProperty("Accept-Encoding","identity"); val bytes=body.toString().toByteArray()
                if(!result.isActive) return@suspendCancellableCoroutine
                conn.setFixedLengthStreamingMode(bytes.size); conn.outputStream.use { if(result.isActive) it.write(bytes) }
                val code=conn.responseCode
                if(code!=200) error(when(code) { 401,403 -> "设备授权无效或已收回"; 404,410 -> "短码或作品已失效"; 409 -> "关系或操作已变化，请刷新"; else -> "网关未确认（HTTP $code）" })
                val out=ByteArrayOutputStream(); conn.inputStream.use { BackupZip.transfer(it,out,if(action=="image") 2800000L else 4194304L) }
                val reply=JSONObject(out.toByteArray().decodeToString(throwOnInvalidSequence=true))
                result.resume(reply)
            } catch(ex:Exception) { result.resumeWithException(ex) } finally { conn.disconnect() }
        }
    }
}
internal class FamilyGateway(private val post:suspend (String,JSONObject)->JSONObject) {
    constructor(base:String,token:String):this(FamilyPost(base,token)::request)
    suspend fun directState()=parseDirectState(post("frame_direct_state",familyJson()))
    suspend fun bindFrame(code:String) { require(directPairCode.matches(code)); call("frame_bind",familyJson("code" to code)) }
    suspend fun addDirect(draft:DirectDraft)=call("frame_direct_add",draft.body())
    suspend fun removeDirect(id:String)=call("frame_direct_remove",familyJson("id" to id))
    suspend fun unbindFrame()=call("frame_unbind",familyJson())
    private suspend fun call(action:String,body:JSONObject)=post(action,body).also { reply ->
        if(action!="state" && action!="image") require(reply.get("ok")==true) { "未收到确认回执" }
    }
    suspend fun invite(name:String)=call("invite",familyJson("name" to name)).string("code")
    suspend fun accept(code:String,name:String)=call("accept",familyJson("code" to code,"name" to name))
    suspend fun confirm(link:String)=call("confirm",familyJson("link" to link))
    suspend fun disconnect(link:String)=call("disconnect",familyJson("link" to link))
    suspend fun state()=parseFamilyState(call("state",familyJson()))
    suspend fun share(body:JSONObject)=call("share",body)
    suspend fun image(link:String,id:String)=call("image",familyJson("link" to link,"id" to id))
    suspend fun display(link:String,id:String,enabled:Boolean)=call("display",familyJson("link" to link,"id" to id,"enabled" to enabled))
    suspend fun revoke(link:String,id:String)=call("revoke",familyJson("link" to link,"id" to id))
}
