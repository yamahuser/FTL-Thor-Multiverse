package ftl.android.app.game

import android.util.Log
import mv.xyz.znix.xftl.hs.lua.LuaJs
import org.json.JSONObject

/**
 * Which mod callbacks cost the frame time, in the log. Off unless asked for over USB (works in release builds too):
 * `adb shell setprop log.tag.FTL-MV-Prof DEBUG`, then `adb logcat -s FTL-MV-Prof`.
 */
internal object LuaProfileLog {
    private const val TAG = "FTL-MV-Prof"
    private const val EVERY = 200
    private var frames = 0

    private const val SHIPS = "FTL-MV-Ships"
    private var shipsChecked = false

    /** `setprop log.tag.FTL-MV-Ships DEBUG`, then the hangar: loads every player ship once and names the broken ones. */
    private fun checkShips() {
        val hangar = ftl.browser.BrowserEngine.getGame().currentState as? mv.xyz.znix.xftl.hangar.SelectShipState ?: return
        shipsChecked = true
        val ids = hangar.hangarFamilies.flatMap { it.ships }.toSet()
        val known = hangar.catalogShips.associateBy { it.name }
        val missing = ids.filter { it !in known }
        var broken = 0
        for (id in ids) {
            val ship = known[id] ?: continue
            try {
                ship.real
                if (!ship.hasLayout) Log.d(SHIPS, "$id has no layout")
            } catch (e: Throwable) { broken++; Log.d(SHIPS, "$id: $e") }
        }
        Log.d(SHIPS, "${ids.size} ships listed, $broken broken, ${missing.size} without a blueprint $missing")
    }

    fun frame() {
        if (++frames < EVERY) return
        frames = 0
        if (!shipsChecked && Log.isLoggable(SHIPS, Log.DEBUG)) checkShips()
        val on = Log.isLoggable(TAG, Log.DEBUG)
        LuaJs.setProfiling(on)
        if (!on) return
        val list = JSONObject(LuaJs.profile(true)).getJSONArray("callbacks")
        val all = (0 until list.length()).map { list.getJSONObject(it) }.filter { it.getLong("calls") > 0 }
        Log.d(TAG, "== %.2f ms a frame in %d callbacks (nested ones count twice)".format(all.sumOf { it.getDouble("ms") } / EVERY, all.size))
        for (c in all.sortedByDescending { it.getDouble("ms") }.take(40)) {
            Log.d(TAG, "%7.3f ms %8.1f calls %8.0f instr  %s %s p%d".format(c.getDouble("ms") / EVERY, c.getDouble("calls") / EVERY,
                c.getDouble("instructions") / EVERY, c.getString("source"), c.getString("event"), c.getInt("priority")))
        }
    }
}
