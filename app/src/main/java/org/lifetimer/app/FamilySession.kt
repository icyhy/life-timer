package org.lifetimer.app

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.runtime.*
import kotlinx.coroutines.*

internal fun familyDeadline(started:Long)=started+30_000L
internal data class FamilyGrant(val state:FamilyState,val until:Long) {
    fun permits(link:String,work:FamilyWork,own:Boolean,now:Long)=now<until && state.status=="paired" && state.link==link && work in (if(own) state.sent else state.received)
}
internal data class FamilyPictureKey(val workId:String,val own:Boolean,val detail:Boolean)
internal class FamilySession(val store:FamilyStore,private val gateway:(FamilyAccount)->FamilyGateway={ FamilyGateway(it.base,it.token) },
    private val now:()->Long={ SystemClock.elapsedRealtime() },private val direct:Boolean=false) {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    var snapshot by mutableStateOf<FamilyGrant?>(null); private set
    var directState by mutableStateOf<DirectState?>(null); private set
    private var validUntil=0L
    var account by mutableStateOf<FamilyAccount?>(null); private set
    var pending by mutableStateOf<FamilyDraft?>(null); private set
    private var directRefreshError by mutableStateOf<String?>(null)
    private var operationMessage by mutableStateOf("")
    var message: String
        get() = directRefreshError ?: operationMessage
        private set(value) { operationMessage=value }
    var busy by mutableStateOf(false); private set
    var ready by mutableStateOf(false); private set
    val images=mutableStateMapOf<FamilyPictureKey,Bitmap>()
    val failed=mutableStateListOf<FamilyPictureKey>()
    private val pictures=mutableMapOf<FamilyPictureKey,Job>()
    private var poll:Job?=null; private var expiry:Job?=null; private var operation:Job?=null
    private fun clearPictures() { pictures.values.forEach { it.cancel() }; pictures.clear(); images.clear(); failed.clear() }
    private fun clear() { expiry?.cancel(); snapshot=null; directState=null; validUntil=0; clearPictures() }
    fun close() { scope.cancel(); clear(); pending=null; account=null; directRefreshError=null; message="" }
    fun cancelRequest() {
        operation?.cancel(); operation=null; busy=false; message="已停止等待；已送达的操作无法取消。正在核对状态。"; refresh()
    }

    fun refresh() { if(!busy) { poll?.cancel(); clear(); watch(explicitRefresh=true) } }
    private fun watch(explicitRefresh:Boolean=false) {
        poll=scope.launch {
            try {
                val current=withContext(Dispatchers.IO) { store.account() }; account=current; ready=true
                if(current==null) return@launch
                val api=gateway(current)
                while(isActive) {
                    val started=now(); val until=familyDeadline(started)
                    if(direct) {
                        val fresh=api.directState(); ensureActive(); require(now()<until) { "授权已到期，请重试" }
                        directState=fresh
                        directRefreshError=null
                        // Preserve the operation receipt during automatic polling.
                        if(explicitRefresh) operationMessage=""
                    } else {
                        val fresh=api.state(); ensureActive(); require(now()<until) { "授权已到期，请重试" }
                        val (next,confirmed)=withContext(Dispatchers.IO) {
                            val draft=store.pending(current)
                            when(draft?.status(fresh)) {
                                null -> null to false
                                PendingStatus.OBSOLETE -> { store.discard(current,draft); null to false }
                                PendingStatus.CONFIRMED -> { store.acknowledged(current,draft); null to true }
                                PendingStatus.RETRY -> draft to false
                            }
                        }
                        ensureActive(); require(now()<until) { "授权已到期，请重试" }; clearPictures()
                        pending=next; if(confirmed) message="已核对原操作 · 已分享"
                        snapshot=FamilyGrant(fresh,until)
                    }
                    validUntil=until; expiry?.cancel()
                    expiry=scope.launch { delay((until-now()).coerceAtLeast(0)); if(validUntil==until) clear() }
                    delay((started+18_000-now()).coerceAtLeast(500))
                }
            } catch(ex:CancellationException) { throw ex } catch(ex:Exception) {
                if(isActive) {
                    clear(); ready=true
                    if(direct) directRefreshError=failure(ex) else message=failure(ex)
                }
            }
        }
    }
    private fun failure(ex:Exception)=when(ex) {
        is java.io.IOException -> "连接未完成，请联网后刷新状态。未自动重发。"
        is IllegalStateException,is IllegalArgumentException -> ex.message?.takeIf { it.firstOrNull()?.code in 0x3400..0x9fff } ?: "无法核验网关数据，请刷新状态"
        else -> "无法读取网关数据，请检查授权并重试"
    }
    fun local(success:String,block:suspend ()->Unit) {
        if(busy || !scope.isActive) return
        busy=true; poll?.cancel(); clear(); directRefreshError=null; message=""
        operation=scope.launch {
            try { block(); ensureActive(); message=success }
            catch(ex:CancellationException) { throw ex } catch(ex:Exception) { if(isActive) message=failure(ex) }
            finally { if(isActive) { busy=false; watch() } }
        }
    }
    fun act(expected:FamilyState,success:String,block:suspend (FamilyGateway,FamilyAccount)->Unit) {
        val grant=snapshot ?: return; val current=account ?: return
        if(grant.state.link!=expected.link || grant.state.status!=expected.status || now()>=grant.until) { refresh(); return }
        local(success) { block(gateway(current),current) }
    }
    fun actDirect(expected:DirectState,success:String,block:suspend (FamilyGateway)->Unit) {
        val current=account ?: return
        if(directState!=expected || now()>=validUntil) { refresh(); return }
        local(success) {
            try { block(gateway(current)) }
            catch(ex:java.io.IOException) {
                throw IllegalStateException("上次操作未收到回执，请核对相框状态。未自动重发。",ex)
            }
        }
    }
    fun send(expected:FamilyState,draft:FamilyDraft) {
        if(expected.status!="paired" || draft.link!=expected.link) return
        act(expected,"已分享 · 网关已确认") { api,current ->
            withContext(Dispatchers.IO) { store.persistPending(current,draft) }
            api.share(draft.body()); withContext(Dispatchers.IO) { store.acknowledged(current,draft) }
        }
    }
    fun release(key:FamilyPictureKey) { pictures.remove(key)?.cancel(); images.remove(key); failed.remove(key) }
    fun picture(grant:FamilyGrant,work:FamilyWork,key:FamilyPictureKey) {
        release(key); val current=account ?: return; val link=grant.state.link
        if(snapshot!==grant || !grant.permits(link,work,key.own,now())) return
        pictures[key]=scope.launch {
            try {
                val started=now(); val bitmap=if(key.own) withContext(Dispatchers.IO) {
                    val receipt=store.receipt(current,link,work.id) ?: error("本机没有此版本"); store.ownBitmap(receipt.first(),!key.detail)
                } else {
                    val reply=gateway(current).image(link,work.id)
                    withContext(Dispatchers.Default) { familyReceived(reply,work.sha256,!key.detail) }
                }
                val until=minOf(grant.until,familyDeadline(started)); ensureActive()
                if(snapshot!==grant || now()>=until) return@launch
                images[key]=bitmap; delay(until-now()); images.remove(key)
            } catch(ex:CancellationException) { throw ex } catch(ex:Exception) {
                if(isActive && snapshot===grant) { images.remove(key); failed.add(key) }
            }
        }
    }
}
