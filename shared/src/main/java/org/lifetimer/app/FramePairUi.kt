package org.lifetimer.app

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun FrameDigitsField(value: String, label: String, enabled: Boolean = true, change: (String) -> Unit) {
    OutlinedTextField(value, { change(it.replace(" ", "")) }, modifier = Modifier.fillMaxWidth(),
        label = { Text(label) }, enabled = enabled, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

@Composable
internal fun FrameUnlinkDialog(message: String, cancel: () -> Unit, confirm: () -> Unit) {
    AlertDialog(onDismissRequest = cancel, title = { Text("解除配对？") }, text = { Text(message) },
        dismissButton = { TextButton(onClick = cancel) { Text("取消") } },
        confirmButton = { TextButton(onClick = confirm) { Text("确认解除") } })
}

internal fun FramePairCode.Receipt.summary(): String {
    val local = Instant.ofEpochSecond(epochMinute * 60).atZone(ZoneId.systemDefault())
    return "第 ${ticket.revision} 组设置 · 相框 $version · ${local.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))}（本地时间）"
}