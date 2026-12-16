package org.lifetimer.app

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.view.ViewGroup
import android.webkit.*
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat.Type
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import org.json.JSONObject

@Composable
internal fun DreamLake(dream: Dream, reduceMotion: Boolean, onChange: (Dream) -> Unit, onExit: () -> Unit) {
    BackHandler(onBack = onExit)
    val window = LocalActivity.current?.window
    val view = LocalView.current
    DisposableEffect(window, view) {
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        val insets = ViewCompat.getRootWindowInsets(view)
        val behavior = bars?.systemBarsBehavior
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(Type.systemBars())
        onDispose {
            if (behavior != null) bars?.systemBarsBehavior = behavior
            for (type in listOf(Type.statusBars(), Type.navigationBars())) {
                if (insets?.isVisible(type) != false) bars?.show(type)
            }
        }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val current by rememberUpdatedState(dream)
    val change by rememberUpdatedState(onChange)
    val reduced = reduceMotion || rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor == 0f
    val accessibility = LocalAccessibilityManager.current
    key(dream.id, lifecycle) {
        var interaction by remember { mutableIntStateOf(0) }
        var visible by remember { mutableStateOf(true) }
        var focused by remember { mutableStateOf(false) }
        fun reveal() { visible = true; interaction++ }
        LaunchedEffect(interaction, focused, accessibility) {
            if (!focused) {
                delay(accessibility?.calculateRecommendedTimeoutMillis(4200L, containsText = true, containsControls = true) ?: 4200L)
                visible = false
            }
        }
        Box(Modifier.fillMaxSize().onPreviewKeyEvent { reveal(); false }.pointerInput(Unit) {
            awaitEachGesture { awaitFirstDown(false, PointerEventPass.Initial); reveal() }
        }) {
            AndroidView(
                factory = { LakeView(it, lifecycle, { current }, { updated -> change(updated) }) },
                modifier = Modifier.fillMaxSize(),
                onReset = null,
                update = { it.updateMotion(reduced) },
                onRelease = { it.release() }
            )
            AnimatedVisibility(visible, Modifier.align(Alignment.TopEnd).displayCutoutPadding().padding(12.dp),
                enter = if (reduced) EnterTransition.None else fadeIn(),
                exit = if (reduced) ExitTransition.None else fadeOut()) {
                Button(onClick = onExit, modifier = Modifier.onFocusChanged { focused = it.isFocused }) { Text("返回") }
            }
        }
    }
}

private const val LAKE_ORIGIN = "https://lake.invalid/"
private val visualSettings = Regex("(paint|flat):(day|auto|dawn|dusk|night):(true|false)")

@SuppressLint("SetJavaScriptEnabled")
private class LakeView(context: Context, private val lifecycle: Lifecycle, private val current: () -> Dream,
                       private val change: (Dream) -> Unit) : WebView(context), LifecycleEventObserver {
    private var channel: WebMessagePort? = null
    private var reduced = false
    private var released = false

    init {
        settings.apply {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
            domStorageEnabled = false
            databaseEnabled = false
            cacheMode = WebSettings.LOAD_NO_CACHE
            setGeolocationEnabled(false)
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
                if (request.isForMainFrame && request.method == "GET" && request.url.toString() == LAKE_ORIGIN) {
                    WebResourceResponse("text/html", "UTF-8", context.assets.open("lake.html"))
                } else WebResourceResponse("text/plain", "UTF-8", null)

            override fun onPageFinished(view: WebView, url: String) {
                if (url != LAKE_ORIGIN || released || channel != null) return
                val (local, page) = createWebMessageChannel()
                channel = local
                local.setWebMessageCallback(object : WebMessagePort.WebMessageCallback() {
                    override fun onMessage(port: WebMessagePort, message: WebMessage) {
                        if (released) return
                        val fields = visualSettings.matchEntire(message.data.orEmpty())?.destructured ?: return
                        val (style, light, still) = fields
                        val dream = current()
                        change(dream.copy(style = style, light = light, still = still == "true"))
                    }
                })
                val dream = current()
                val initial = environment().put("title", dream.title).put("style", dream.style)
                    .put("light", dream.light).put("still", dream.still)
                postWebMessage(WebMessage(initial.toString(), arrayOf(page)), Uri.parse(LAKE_ORIGIN))
            }
        }
        // Resolve only this exact local document. WebView 91 also intercepts loadDataWithBaseURL.
        loadUrl(LAKE_ORIGIN)
        lifecycle.addObserver(this)
    }

    private fun environment() = JSONObject().put("reduced", reduced).put("active",
        isShown && windowVisibility == VISIBLE && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))

    private fun sync() { channel?.postMessage(WebMessage(environment().toString())) }

    fun updateMotion(value: Boolean) {
        if (reduced != value) { reduced = value; sync() }
    }

    override fun onVisibilityChanged(changedView: android.view.View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        sync()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        sync()
    }

    override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
        when (event) {
            Lifecycle.Event.ON_RESUME -> { onResume(); sync() }
            Lifecycle.Event.ON_PAUSE -> { sync(); onPause() }
            else -> Unit
        }
    }

    fun release() {
        released = true
        lifecycle.removeObserver(this)
        channel?.close()
        channel = null
        stopLoading()
        onPause()
        (parent as? ViewGroup)?.removeView(this)
        destroy()
    }
}
