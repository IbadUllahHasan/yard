package yard.drone.app.ui

import android.app.Application
import android.content.SharedPreferences
import yard.drone.app.physics.ParamId
import yard.drone.app.physics.PhysicsMode
import yard.drone.app.physics.StickFeel
import yard.drone.app.physics.Wind
import yard.drone.app.sim.SpeedMode
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlightSettingsTest {
    private val store = HashMap<String, Any?>()

    private fun yard() = YardViewModel(object : Application() {
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = MapPrefs(store)
    })

    @Test
    fun oldSliderValuesAreClearedAndDoNotFly() {
        store["ph_wind"] = 12f
        store["ph_vmax"] = 2f
        store["phys_unlock"] = true
        val model = yard()
        model.openFlight()
        model.takeOff()
        repeat(600) { model.frame(0.033f, it * 33L) }
        assertEquals(1.2f, model.aircraft.y, 0.1f)
        assertEquals(0f, hypot(model.aircraft.x, model.aircraft.z), 0.01f)
        assertEquals(10.0, model.physicsParams.get(ParamId.VMAX), 0.0)
        assertTrue(store.keys.none { it.startsWith("ph_") || it == "phys_unlock" })
    }

    @Test
    fun choicesAreRememberedAndSurviveAModeChange() {
        yard().apply {
            selectWind(Wind.GUSTY)
            selectStickFeel(StickFeel.SOFT)
            selectUnits(Units.IMPERIAL)
            selectStickSize(StickSize.LARGE)
        }
        val model = yard()
        assertEquals(Wind.GUSTY, model.wind)
        assertEquals(StickFeel.SOFT, model.stickFeel)
        assertEquals(Units.IMPERIAL, model.units)
        assertEquals(StickSize.LARGE, model.stickSize)
        model.selectMode(SpeedMode.SPORT)
        assertEquals(7.0, model.physicsParams.get(ParamId.WIND_SPEED), 0.0)
        assertEquals(0.4, model.physicsParams.get(ParamId.EXPO), 1e-9)
        assertEquals(16.0, model.physicsParams.get(ParamId.VMAX), 0.0)
    }

    @Test
    fun leavingAttiGoesBackToTheChosenMode() {
        val model = yard()
        model.selectMode(SpeedMode.CINE)
        model.allowCoasting(true)
        assertEquals(PhysicsMode.ATTI, model.physicsMode)
        model.allowCoasting(false)
        assertEquals(PhysicsMode.CINE, model.physicsMode)
    }

    @Test
    fun theWindReadingFollowsTheWind() {
        val model = yard()
        model.openFlight()
        model.frame(0.033f, 0L)
        assertEquals(0f, model.windSpeed, 0f)
        model.selectWind(Wind.BREEZE)
        repeat(30) { model.frame(0.033f, it * 33L) }
        assertTrue("${model.windSpeed}", model.windSpeed in 1f..8f)
        assertTrue("${model.windTowardDeg}", model.windTowardDeg in 0f..120f)
    }

    @Test
    fun unitsConvertHeightAndSpeed() {
        assertEquals("10.0 m", Units.METRIC.distance(10f))
        assertEquals("32.8 ft", Units.IMPERIAL.distance(10f))
        assertEquals("22.4 mph", Units.IMPERIAL.speed(10f))
    }

    internal class MapPrefs(private val map: MutableMap<String, Any?>) : SharedPreferences, SharedPreferences.Editor {
        override fun getAll(): Map<String, *> = map
        override fun contains(key: String) = key in map
        override fun getBoolean(key: String, def: Boolean) = map[key] as? Boolean ?: def
        override fun getString(key: String, def: String?) = map[key] as? String ?: def
        override fun getFloat(key: String, def: Float) = map[key] as? Float ?: def
        override fun getInt(key: String, def: Int) = map[key] as? Int ?: def
        override fun getLong(key: String, def: Long) = map[key] as? Long ?: def
        override fun getStringSet(key: String, def: Set<String>?): Set<String>? = def
        override fun edit(): SharedPreferences.Editor = this
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        private fun put(key: String, value: Any?) = apply { map[key] = value }
        override fun putString(key: String, value: String?) = put(key, value)
        override fun putStringSet(key: String, value: Set<String>?) = put(key, value)
        override fun putInt(key: String, value: Int) = put(key, value)
        override fun putLong(key: String, value: Long) = put(key, value)
        override fun putFloat(key: String, value: Float) = put(key, value)
        override fun putBoolean(key: String, value: Boolean) = put(key, value)
        override fun remove(key: String) = apply { map.remove(key) }
        override fun clear() = apply { map.clear() }
        override fun commit() = true
        override fun apply() = Unit
    }
}
