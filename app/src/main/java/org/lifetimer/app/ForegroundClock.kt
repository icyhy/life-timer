package org.lifetimer.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import java.time.ZonedDateTime

internal val LocalWallTime=compositionLocalOf { ZonedDateTime.now() }

internal class ForegroundClock(private val context:Context,private val sample:()->ZonedDateTime={ ZonedDateTime.now() }):DefaultLifecycleObserver {
    var time by mutableStateOf(sample()); private set
    fun refresh() { time=sample() }
    private val receiver=object:BroadcastReceiver() {
        override fun onReceive(context:Context,intent:Intent) { refresh() }
    }
    override fun onStart(owner:LifecycleOwner) {
        val filter=IntentFilter().apply {
            addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED); addAction(Intent.ACTION_TIME_TICK)
        }
        // Only protected system time broadcasts. Pre-33 has no native NOT_EXPORTED flag.
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            ContextCompat.registerReceiver(context,receiver,filter,ContextCompat.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver,filter)
        }
        refresh()
    }
    override fun onResume(owner:LifecycleOwner) { refresh() }
    override fun onStop(owner:LifecycleOwner) { context.unregisterReceiver(receiver) }
}
