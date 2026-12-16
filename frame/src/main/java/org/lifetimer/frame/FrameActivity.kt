package org.lifetimer.frame

import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lifetimer.app.*
import kotlin.random.Random

class FrameActivity : ComponentActivity() {
    private val slides by lazy { FrameSlideshow(lifecycleScope) }
    private var paused by mutableStateOf(false)
    override fun onResume() {
        super.onResume()
        slides.start(noBackupFilesDir, paused)
    }
    override fun onPause() {
        slides.stop()
        super.onPause()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settings = getSharedPreferences("frame", MODE_PRIVATE)
        paused = settings.getBoolean("pauseFamily", false)
        val version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF193F3B))) {
                var frame by remember { mutableStateOf(FrameReceiver.restore(settings.getString("style", null), settings.getString("pair", null))) }
                var open by rememberSaveable { mutableStateOf(false) }
                var input by rememberSaveable { mutableStateOf("") }
                var previewCode by rememberSaveable { mutableStateOf<String?>(null) }
                var error by rememberSaveable { mutableStateOf<String?>(null) }
                var busy by remember { mutableStateOf(false) }
                var unlink by rememberSaveable { mutableStateOf(false) }
                val scope = rememberCoroutineScope()
                fun preview(code: String) {
                    error = if (code.length == 5) {
                        if (FrameStyle.decode(code) == null) "五位设置码有误，请核对数字" else null
                    } else frame.preview(code, System.currentTimeMillis()).exceptionOrNull()?.message
                    previewCode = code.takeIf { error == null }
                }
                fun save(next: FrameReceiver, reset: Boolean = false, closeAfterSave: Boolean = false) {
                    busy = true
                    scope.launch {
                        val saved = withContext(Dispatchers.IO) {
                            val editor = settings.edit().putString("pair", next.record())
                            if (reset) editor.remove("style") else if (next.style != frame.style) editor.putString("style", next.style.code())
                            editor.commit()
                        }
                        busy = false
                        if (saved) {
                            frame = next
                            previewCode = null
                            input = ""
                            error = null
                            if (closeAfterSave) open = false
                        } else error = "未能保存，请重试"
                    }
                }
                val picker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
                    if (uri != null) {
                        busy = true
                        scope.launch {
                            val code = withContext(Dispatchers.IO) {
                                try {
                                    contentResolver.openInputStream(uri)?.use { stream ->
                                        val bytes = ByteArray(5)
                                        for (index in bytes.indices) {
                                            val value = stream.read()
                                            if (value !in 48..57) return@use null
                                            bytes[index] = value.toByte()
                                        }
                                        if (stream.read() == -1) String(bytes, Charsets.US_ASCII) else null
                                    }
                                } catch (_: IOException) { null }
                                  catch (_: SecurityException) { null }
                            }
                            busy = false
                            preview(code.orEmpty())
                        }
                    }
                }
                Box(Modifier.fillMaxSize()) {
                    SideEffect { window.decorView.keepScreenOn = slides.configured && !paused }
                    val image = slides.photo
                    if (image == null) FrameArtwork(frame.style)
                    else Image(image.bitmap.asImageBitmap(), "相框画作", Modifier.fillMaxSize().background(Color(0xFF102021)), contentScale = ContentScale.Fit)
                    Button(
                        onClick = { open = true },
                        modifier = Modifier.align(Alignment.BottomEnd).safeDrawingPadding().padding(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF264843))
                    ) { Text("相框设置") }
                }
                if (unlink) FrameUnlinkDialog("清除本机配对、同步码和回执，恢复默认风景。手机需另行解除。",
                    cancel = { unlink = false }, confirm = { unlink = false; save(frame.unlink(), reset = true) })
                if (open && !unlink) AlertDialog(
                    onDismissRequest = { if (!busy) { open = false; previewCode = null; error = null } },
                    title = { Text(if (previewCode == null) "相框设置" else "预览风景") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val draft = previewCode?.let { FrameStyle.decode(it) ?: FramePairCode.parseTicket(it)?.style }
                            if (draft != null) {
                                Box(Modifier.fillMaxWidth().height(136.dp).clipToBounds()) { FrameArtwork(draft) }
                                val ticket = previewCode?.let(FramePairCode::parseTicket)
                                Text(if (ticket != null) "第 ${ticket.revision} 组设置，应用后可查看回执。" else "手动外观设置，不生成回执。")
                            } else {
                                Text("网关相框 · ${slides.status}")
                                if (slides.configured) FrameBindingControls(noBackupFilesDir) { slides.start(noBackupFilesDir,paused) }
                                else Text("直连功能需先为相框配置独立网关凭据。")
                                if (slides.configured) OutlinedButton(onClick = {
                                    paused = !paused
                                    settings.edit().putBoolean("pauseFamily",paused).apply()
                                    slides.start(noBackupFilesDir,paused)
                                }) { Text(if (paused) "恢复轮播" else "暂停轮播") }
                                Text("手动同步只改变风景外观，与直连码和画作授权分开。")
                                if (!frame.linked) {
                                    val offer = frame
                                    var active by remember(offer) { mutableStateOf(offer.offerValid(System.currentTimeMillis())) }
                                    LaunchedEffect(offer) {
                                        val now = System.currentTimeMillis()
                                        if (offer.offerValid(now)) delay(offer.offeredAt + 600_000L - now)
                                        active = false
                                    }
                                    if (frame.pair != null) Text(if (active) "配对码 ${frame.pair}，请在生成后 10 分钟内首次应用同步码。" else "配对码已失效")
                                    OutlinedButton(enabled = !busy, onClick = {
                                        var number = Random.nextInt(100_000)
                                        if (FramePairCode.pairCode(number) == frame.pair) number = (number + 1) % 100_000
                                        save(frame.offer(number, System.currentTimeMillis()))
                                    }) { Text(if (frame.pair == null) "生成配对码" else "换配对码（旧码失效）") }
                                } else {
                                    Text("已配对 ${frame.pair} · 最近应用第 ${frame.revision} 组设置")
                                    if (frame.receipt == null) Text("本机外观已更改，原回执已失效。请在手机重新生成同步码。")
                                }
                                frame.receipt?.let { receipt ->
                                    Text("请在手机输入以下回执，遗失可在此重查。")
                                    SelectionContainer { Text(FramePairCode.grouped(receipt)) }
                                    FramePairCode.parseReceipt(receipt)?.let { Text(it.summary()) }
                                }
                                if (frame.pair != null) TextButton(enabled = !busy, onClick = { unlink = true }) { Text("解除配对") }
                                Text("当前五位设置码 ${frame.style.code()}")
                                FrameDigitsField(input, "12 位同步码或旧五位设置码", !busy) { input = it; error = null }
                                OutlinedButton(enabled = !busy, onClick = {
                                    try { picker.launch(arrayOf("text/plain")) }
                                    catch (_: android.content.ActivityNotFoundException) { error = "找不到文件选择器" }
                                }) { Text("导入设置文件") }
                                TextButton(enabled = !busy, onClick = { preview(FrameStyle().code()) }) { Text("恢复默认") }
                            }
                            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        }
                    },
                    dismissButton = { TextButton(enabled = !busy, onClick = {
                        if (previewCode == null) open = false
                        previewCode = null
                        error = null
                    }) { Text("取消") } },
                    confirmButton = {
                        val code = previewCode
                        TextButton(enabled = !busy && (code != null || input.isNotEmpty()), onClick = {
                            if (code == null) preview(input) else {
                                val legacy = FrameStyle.decode(code)
                                if (legacy != null) save(frame.legacy(legacy), closeAfterSave = true) else {
                                    frame.applyTicket(code, System.currentTimeMillis(), version).fold(
                                        onSuccess = { save(it) }, onFailure = { previewCode = null; error = it.message })
                                }
                            }
                        }) { Text(if (code != null) "应用" else "预览") }
                    }
                )
            }
        }
    }
}
