package yard.drone.app.ui

import android.app.Application
import android.content.SharedPreferences
import yard.drone.app.protocol.Axes
import yard.drone.app.usb.LinkPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Older versions had a joystick menu that saved these keys. The menu is gone, so they must do nothing. */
class OldStickSettingsTest {
    private val oldKeys = listOf("ilx", "ily", "irx", "iry", "iw", "sl", "sr", "ss")
    private val sticks = Axes(leftX = 0.3f, leftY = 0.5f, rightX = -0.4f, rightY = 0.8f, wheel = -0.6f)

    @Test
    fun eachOldSettingLeavesTheRemoteFlightUnchanged() {
        val clean = flyRemote(emptyMap())
        assertNotEquals(clean.aircraft, yard(emptyMap()).aircraft)
        assertEquals(sticks, clean.shown)
        for (key in oldKeys) assertSameFlight(key, clean, flyRemote(mapOf(key to true)))
        assertSameFlight("all", clean, flyRemote(oldKeys.associateWith { true }))
    }

    @Test
    fun oldSettingsLeaveTheOnScreenFlightUnchanged() {
        assertSameFlight("all", flyTouch(emptyMap()), flyTouch(oldKeys.associateWith { true }))
    }

    private fun assertSameFlight(label: String, expected: YardViewModel, actual: YardViewModel) {
        assertEquals(label, expected.shown, actual.shown)
        assertEquals(label, expected.sticksOnScreen(), actual.sticksOnScreen())
        assertEquals(label, expected.aircraft, actual.aircraft)
    }

    private fun flyRemote(saved: Map<String, Any>): YardViewModel = yard(saved).also { model ->
        for (i in 1..60) {
            val now = 1_000L + i * 33L
            model.onLink(LinkPhase.Connected, sticks, now)
            model.frame(0.033f, now)
        }
    }

    private fun flyTouch(saved: Map<String, Any>): YardViewModel = yard(saved).also { model ->
        model.onTouch(sticks)
        for (i in 1..60) model.frame(0.033f, 1_000L + i * 33L)
    }

    private fun yard(saved: Map<String, Any>) = YardViewModel(SavedApp(SavedPrefs(saved))).also {
        it.openFlight()
        it.takeOff()
        for (i in 1..30) it.frame(0.033f, i * 33L)
    }

    private class SavedApp(private val prefs: SharedPreferences) : Application() {
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs
    }

    /** Read-only: flying never writes settings. */
    private class SavedPrefs(private val saved: Map<String, Any>) : SharedPreferences {
        override fun getAll(): Map<String, *> = saved
        override fun contains(key: String?) = key in saved
        override fun getBoolean(key: String?, defValue: Boolean) = saved[key] as? Boolean ?: defValue
        override fun getString(key: String?, defValue: String?) = saved[key] as? String ?: defValue
        override fun getFloat(key: String?, defValue: Float) = saved[key] as? Float ?: defValue
        override fun getInt(key: String?, defValue: Int) = saved[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long) = saved[key] as? Long ?: defValue
        override fun getStringSet(key: String?, defValues: Set<String>?): Set<String>? = defValues
        override fun edit(): SharedPreferences.Editor = error("Flying must not write settings")
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    }
}
