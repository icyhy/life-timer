package org.lifetimer.app

import android.content.Context
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.font.FontFamily

internal class FramePhoneStore(context: Context) {
    private val prefs = context.getSharedPreferences("frame_pair", Context.MODE_PRIVATE)
    var sender by mutableStateOf(FrameSender.restore(prefs.getString("draft", null)))
        private set

    fun save(next: FrameSender) {
        prefs.edit().putString("draft", next.record()).apply()
        sender = next
    }
}

@Composable
internal fun FramePhonePair(store: FramePhoneStore) {
    val sender = store.sender
    var input by rememberSaveable(sender.pair, sender.ticket?.code()) { mutableStateOf("") }
    var error by rememberSaveable(sender.pair, sender.ticket?.code()) { mutableStateOf<String?>(null) }
    var unlink by rememberSaveable { mutableStateOf(false) }
    HorizontalDivider()
    Text("单台相框 · 离线手动设置", style = MaterialTheme.typography.titleMedium)
    Text("仅传递外观，不含个人内容。配对码仅用于区分相框。")
    if (sender.pair == null) {
        FrameDigitsField(input, "输入相框生成的 6 位配对码") { input = it; error = null }
        OutlinedButton(enabled = input.isNotEmpty(), onClick = {
            val linked = sender.link(input)
            if (linked == null) error = "配对码有误，请核对数字" else store.save(linked)
        }) { Text("使用此配对码") }
    } else {
        val confirmation = sender.confirmation
        Text("相框 ${sender.pair} · " + if (confirmation == null) "等待同步" else "已生效（按回执）")
        confirmation?.let { Text(it.summary()) }
        val ticket = sender.ticket
        OutlinedButton(onClick = {
            val next = sender.issue()
            if (next == null) error = "序号已用完，请在两端解除配对后重新开始" else store.save(next)
        }) { Text(if (ticket == null) "生成同步码" else "重新生成同步码（新序号）") }
        if (ticket != null) {
            Text("在相框输入第 ${ticket.revision} 组同步码，预览后点「应用」。")
            SelectionContainer { Text(FramePairCode.grouped(ticket.code()), fontFamily = FontFamily.Monospace) }
            if (confirmation == null) {
                Text("在相框设置中查看回执。可以重查，无需重新生成同步码。")
                FrameDigitsField(input, "输入相框回执") { input = it; error = null }
                OutlinedButton(enabled = input.isNotEmpty(), onClick = {
                    val confirmed = sender.confirm(input)
                    if (confirmed == null) error = "回执有误或不属于当前同步码，请在相框核对" else {
                        store.save(confirmed); input = ""; error = null
                    }
                }) { Text("核对回执") }
            }
        }
        TextButton(onClick = { unlink = true }) { Text("解除配对") }
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (unlink) FrameUnlinkDialog("清除手机上的配对和回执。离线相框不会自动改变，请也在相框端解除以恢复默认风景。",
        cancel = { unlink = false }, confirm = { unlink = false; store.save(sender.unlink()) })
    HorizontalDivider()
}