package org.lifetimer.app

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

internal fun gatewayBase(value:String,probe:Boolean=BuildConfig.LOCAL_PROBE):String {
    val uri=URI(value.trim()); require(uri.scheme=="https" || probe && uri.scheme=="http" && uri.host=="10.0.2.2") { "需要 HTTPS 网关地址" }
    require(uri.host!=null && uri.rawUserInfo==null && uri.rawQuery==null && uri.rawFragment==null && uri.port in -1..65535 && uri.port!=0 &&
        uri.rawPath.matches(Regex("(/[a-zA-Z0-9._~-]+)*/?")) && uri.normalize()==uri) { "网关地址不能含凭据、查询或不明确的路径" }
    return uri.toASCIIString().trimEnd('/')
}
internal fun JSONObject.string(key:String):String=(get(key) as? String)?.takeIf { it.isNotBlank() && it.length<=4096 } ?: error("无效字段：$key")
internal data class DrawingInfo(val agent:String,val provider:String,val cost:String,val retention:String,val policy:String) {
    fun encoded()=pack(agent,provider,cost,retention,policy)
    companion object { fun read(value:String)=unpack(value,5).let { DrawingInfo(it[0],it[1],it[2],it[3],it[4]) } }
}
internal fun drawingPrompt(text:String,refine:String,era:String)=listOf(text.trim(),refine.trim().takeIf { it.isNotEmpty() }?.let { "画面调整：$it" },
    era.takeIf { it.isNotEmpty() }?.let { "场景年代：$it" }).filterNotNull().filter(String::isNotEmpty).joinToString("\n")
internal data class DrawingRequest(val requestId:String,val prompt:String,val style:String,val aspect:String,val view:String,val policy:String) {
    init { require(riverId.matches(requestId) && prompt.isNotBlank() && prompt.codePointCount(0,prompt.length)<=3000 && policy.isNotBlank() &&
        style in listOf("healing","minimal") && aspect in listOf("landscape","portrait") && view in listOf("first","wide")) { "描述需为 1–3000 字，且须选择有效画面参数" } }
    fun json()=JSONObject().put("request_id",requestId).put("prompt",prompt).put("style",style).put("aspect",aspect).put("view",view).put("policy",policy).toString()
    companion object { fun read(json:String)=JSONObject(json).let { DrawingRequest(it.string("request_id"),it.get("prompt") as String,it.string("style"),it.string("aspect"),it.string("view"),it.string("policy")) } }
}
internal val remoteId=Regex("[0-9a-f]{32}")
internal data class DrawStatus(val id:String,val status:String,val bytes:Int=0,val hash:String="") {
    companion object { fun read(json:JSONObject,expected:String?=null):DrawStatus {
        val id=json.string("id"); require(remoteId.matches(id) && (expected==null || expected==id)); val state=json.string("status")
        require(state in listOf("queued","running","ready","failed","expired"))
        if(state!="ready") return DrawStatus(id,state)
        val count=json.get("bytes"); require(count is Int && count in 1..maxDrawingBytes && json.string("mime")=="image/png")
        return DrawStatus(id,state,count,json.string("sha256").also { require(imageHash.matches(it)) })
    } }
}
internal class DrawingGateway(base:String,private val token:String) {
    private val root=gatewayBase(base)+"/v1/drawings"
    init { require(token.length in 1..4096 && token.all { it.code in 33..126 }) { "绘图凭据无效" } }
    private fun <T> call(path:String,body:String?,image:Boolean=false,accept:Set<Int>,read:(HttpURLConnection)->T):T {
        val conn=URL(root+path).openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects=false; conn.useCaches=false; conn.connectTimeout=12000; conn.readTimeout=30000
            conn.setRequestProperty("Authorization","Bearer $token"); conn.setRequestProperty("Accept",if(image) "image/png" else "application/json")
            conn.setRequestProperty("Accept-Encoding","identity")
            if(body!=null) { val bytes=body.toByteArray(); conn.requestMethod="POST"; conn.doOutput=true; conn.setFixedLengthStreamingMode(bytes.size)
                conn.setRequestProperty("Content-Type","application/json; charset=utf-8"); conn.outputStream.use { it.write(bytes) } }
            val code=conn.responseCode; require(code in accept) { "绘图网关返回 HTTP $code" }; return read(conn)
        } finally { conn.disconnect() }
    }
    private fun json(path:String,body:String?=null,accept:Set<Int> = setOf(200))=call(path,body,accept=accept) { conn ->
        val out=ByteArrayOutputStream(); conn.inputStream.use { BackupZip.transfer(it,out,65536) }; JSONObject(out.toByteArray().decodeToString(throwOnInvalidSequence=true))
    }
    fun info()=json("/info").let { DrawingInfo(it.string("agent"),it.string("provider"),it.string("cost"),it.string("retention"),it.string("policy")) }
    fun submit(request:DrawingRequest)=DrawStatus.read(json("",request.json(),setOf(200,202)))
    fun status(id:String):DrawStatus { require(remoteId.matches(id)); return DrawStatus.read(json("/$id",accept=setOf(200,202)),id) }
    fun image(ready:DrawStatus,dest:File) {
        require(ready.status=="ready" && remoteId.matches(ready.id) && ready.bytes in 1..maxDrawingBytes)
        call("/${ready.id}/image",null,true,setOf(200)) { conn ->
            require(conn.contentType?.substringBefore(';')?.trim()?.lowercase()=="image/png") { "网关返回的不是 PNG" }
            dest.outputStream().use { out -> conn.inputStream.use { BackupZip.transfer(it,out,ready.bytes.toLong()) } }
        }
        checkDrawing(dest,ready.bytes,ready.hash); RestoreImages.check(dest)
    }
}
