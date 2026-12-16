package org.lifetimer.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.ZonedDateTime
import kotlinx.coroutines.delay

@Composable
internal fun FrameArtwork(style: FrameStyle) {
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, style.scene, style.clock) {
        if (style.scene == Scene.AUTO || style.clock) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                now = ZonedDateTime.now()
                delay(60_000L - now.second * 1_000 - now.nano / 1_000_000)
            }
        }
    }
    val scene = style.scene.at(now)
    val harbor = if (style.harbor) HarborFrame(0.18f, scene == Scene.DUSK || scene == Scene.NIGHT) else null
    Box(Modifier.fillMaxSize()) {
        Lake(false, scene, !style.motion, harbor, style.sail)
        if (style.clock) Text(
            "${now.hour.toString().padStart(2, '0')}:${now.minute.toString().padStart(2, '0')}",
            Modifier.align(Alignment.Center),
            color = if (scene == Scene.NIGHT) Color(0xFFFDF1D7) else Color(0xFF193F3B),
            fontSize = 44.sp
        )
    }
}
