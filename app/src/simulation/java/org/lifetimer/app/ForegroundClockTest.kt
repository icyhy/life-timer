package org.lifetimer.app

import android.content.Intent
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class ForegroundClockTest {
    @Test fun resumedClockResamplesSystemZoneAndForegroundBroadcastsWithoutRoomWrites() {
        val context=RuntimeEnvironment.getApplication()
        val owner=object:LifecycleOwner {
            override val lifecycle=LifecycleRegistry(this)
        }
        var sample=Instant.parse("2026-03-08T04:59:59Z").atZone(ZoneId.of("America/New_York"))
        val clock=ForegroundClock(context) { sample }; owner.lifecycle.addObserver(clock)
        owner.lifecycle.currentState=Lifecycle.State.RESUMED
        fun changed(action:String) { context.sendBroadcast(Intent(action)); shadowOf(Looper.getMainLooper()).idle() }
        sample=sample.plusSeconds(1); changed(Intent.ACTION_DATE_CHANGED)
        assertEquals("2026-03-08",clock.time.toLocalDate().toString())
        sample=sample.plusHours(2); changed(Intent.ACTION_TIME_CHANGED)
        assertEquals(3,clock.time.hour)
        sample=sample.withZoneSameInstant(ZoneId.of("America/Los_Angeles")); changed(Intent.ACTION_TIMEZONE_CHANGED)
        assertEquals("2026-03-07",clock.time.toLocalDate().toString())
        owner.lifecycle.currentState=Lifecycle.State.STARTED
        sample=sample.plusMinutes(1); changed(Intent.ACTION_TIME_TICK)
        assertEquals(sample,clock.time)
        sample=sample.plusSeconds(1); owner.lifecycle.currentState=Lifecycle.State.RESUMED
        assertEquals(sample,clock.time)
        owner.lifecycle.currentState=Lifecycle.State.CREATED
        val stopped=clock.time; sample=sample.plusHours(1); changed(Intent.ACTION_TIME_CHANGED)
        assertEquals(stopped,clock.time)
        sample=sample.plusDays(1); owner.lifecycle.currentState=Lifecycle.State.RESUMED
        assertEquals(sample,clock.time); owner.lifecycle.currentState=Lifecycle.State.DESTROYED
    }
}
