package org.lifetimer.frame

import android.os.SystemClock
import androidx.compose.runtime.*
import java.io.File
import kotlinx.coroutines.*

internal class FrameSlideshow(private val scope: CoroutineScope) {
    companion object {
        const val INTERVAL = 15_000L
        const val LEASE = 30_000L
    }
    private val io = Dispatchers.IO
    private fun now() = SystemClock.elapsedRealtime()
    private var loadJob: Job? = null
    private var playJob: Job? = null
    private var expireJob: Job? = null
    private var expiresAt = 0L
    var photo by mutableStateOf<FramePhoto?>(null)
        private set
    var status by mutableStateOf("未连接")
        private set
    var configured by mutableStateOf(false)
        private set

    private fun clear(label:String) {
        expireJob?.cancel()
        photo = null
        expiresAt = 0L
        status = label
    }
    fun stop() {
        loadJob?.cancel()
        playJob?.cancel()
        clear("已暂停")
    }
    fun start(dir:File, paused:Boolean) {
        stop()
        loadJob = scope.launch {
            val feed = try { withContext(io) { FrameFeed.load(dir) } }
                catch (cancelled:CancellationException) { throw cancelled }
                catch (_:Exception) { status="配置无效"; return@launch }
            configured = feed != null
            if (feed == null) { status="未配置"; return@launch }
            if (paused) return@launch
            status="连接中"
            playJob = scope.launch { play(feed) }
        }
    }
    private suspend fun play(feed:FrameFeed) {
        while (currentCoroutineContext().isActive) {
            val started = now()
            val deadline = started + LEASE
            val after = photo?.sha.orEmpty()
            try {
                val result = withContext(io) {
                    when (val reply = FrameReply.parse(feed.request(after, deadline), after)) {
                        is FrameReply.Photo -> FramePhoto.decode(reply)
                        FrameReply.Renew -> true
                        FrameReply.Clear -> null
                    }
                }
                currentCoroutineContext().ensureActive()
                check(now() < deadline)
                when (result) {
                    null -> clear("已连接 · 等待获准的画作")
                    else -> {
                        if (result is FramePhoto) photo = result
                        else check(now() < expiresAt && photo?.sha == after)
                        expiresAt = deadline
                        status="已连接 · 正在展示"
                        expireJob?.cancel()
                        expireJob = scope.launch {
                            delay(deadline - now())
                            if (expiresAt == deadline) clear("授权过期 · 等待更新")
                        }
                    }
                }
            } catch (cancelled:CancellationException) { throw cancelled }
            catch (_:Exception) { clear("暂时无法展示 · 自动重试中") }
            delay(started + INTERVAL - now())
        }
    }
}
