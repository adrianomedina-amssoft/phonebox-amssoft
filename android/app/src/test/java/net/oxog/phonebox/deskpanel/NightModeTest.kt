package net.oxog.phonebox.deskpanel

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class NightModeTest {
    @Test fun usesLocalTenMinuteSlotsUntilSix() {
        assertEquals(-1, nightSlot(23, 59))
        assertEquals(0, nightSlot(0, 0))
        assertEquals(0, nightSlot(0, 9))
        assertEquals(1, nightSlot(0, 10))
        assertEquals(35, nightSlot(5, 59))
        assertEquals(-1, nightSlot(6, 0))
    }

    @Test fun nextCheckUsesLocalMidnightAndTenMinuteBoundaries() {
        assertEquals(5_000L, nextNightCheck(at(23, 59, 55)))
        assertEquals(10_000L, nextNightCheck(at(5, 59, 50)))
        assertEquals(18 * 3_600_000L, nextNightCheck(at(6, 0)))
    }

    @Test fun onlyThePanelBridgeKeyCanAccessTheNightMode() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        try {
            val activity = controller.get()
            val bridge = activity.Bridge()
            val key = MainActivity::class.java.getDeclaredField("bridgeKey")
                .apply { isAccessible = true }.get(activity) as String
            assertFalse(bridge.hasNightMode(""))
            assertFalse(bridge.isM7Build("untrusted-widget"))
            assertEquals(BuildConfig.M7, bridge.hasNightMode(key))
        } finally {
            controller.destroy()
        }
    }

    @Test fun resumingWithTheDisplayOffLeavesTheMorningAlarmArmed() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        val activity = controller.get()
        val mode = NightMode(activity) { at(4, 0) }
        val prefs = activity.getSharedPreferences("night-mode", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("enabled", true).putBoolean("sleeping", true).commit()

        val power = requireNotNull(activity.getSystemService(PowerManager::class.java))
        shadowOf(power).setIsInteractive(false)
        val alarms = requireNotNull(activity.getSystemService(AlarmManager::class.java))
        val wake = PendingIntent.getBroadcast(activity, 0,
            Intent(activity, NightAlarm::class.java).setAction("net.oxog.phonebox.NIGHT_WAKE"),
            PendingIntent.FLAG_IMMUTABLE)
        alarms.set(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 60_000, wake)
        try {
            mode.resume()
            assertTrue(prefs.getBoolean("sleeping", false))
            assertNotNull(shadowOf(alarms).peekNextScheduledAlarm())
        } finally {
            mode.pause()
            controller.destroy()
        }
    }

    private fun at(hour: Int, minute: Int, second: Int = 0): Calendar =
        Calendar.getInstance(TimeZone.getTimeZone("America/Porto_Velho")).apply {
            clear()
            set(2026, Calendar.DECEMBER, 9, hour, minute, second)
        }
}
