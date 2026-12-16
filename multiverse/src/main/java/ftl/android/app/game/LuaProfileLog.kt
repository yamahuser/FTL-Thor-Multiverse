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

    private const val SPIKE = "FTL-MV-Spike"
    private var spikeOn = false
    private var spikeCheck = 0

    /**
     * `setprop log.tag.FTL-MV-Spike DEBUG`: every frame over 25 ms is logged with its update and draw times and the
     * mod callbacks that ran in it (Claude, 2026-12-15). Costs a little every frame while on.
     */
    private var lastKiB = 0
    private var lastState = 7
    private var lastTune = ""

    fun spike(updateNs: Long, drawNs: Long) {
        if (++spikeCheck >= 60) {
            spikeCheck = 0
            val on = Log.isLoggable(SPIKE, Log.DEBUG)
            if (on != spikeOn) { spikeOn = on; LuaJs.setProfiling(on || Log.isLoggable(TAG, Log.DEBUG)) }
            // `setprop debug.ftl.gc pause,stepmul` while the spike log is on: the collector's settings for an experiment.
            val tune = if (!on) "" else try {
                Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, "debug.ftl.gc") as String
            } catch (e: Throwable) { Log.d(SPIKE, "collector settings unreadable: $e"); "" }
            if (tune != lastTune && mv.xyz.znix.xftl.hs.HS.luaActive) {
                lastTune = tune
                val p = tune.split(",").mapNotNull { it.trim().toIntOrNull() }
                if (p.size == 2) { LuaJs.gcTune(p[0], p[1]); Log.d(SPIKE, "collector pause ${p[0]}, stepmul ${p[1]}") }
            }
        }
        if (!spikeOn) return
        val json = LuaJs.profile(true)
        val kib = LuaJs.gcKiB()
        val before = lastKiB
        lastKiB = kib
        val state = LuaJs.gcState()
        val stateBefore = lastState
        lastState = state
        val total = (updateNs + drawNs) / 1e6
        if (total < 25) return
        Log.d(SPIKE, "Lua heap %d -> %d KiB, collector phase %d -> %d".format(before, kib, stateBefore, state))
        val list = JSONObject(json).getJSONArray("callbacks")
        val all = (0 until list.length()).map { list.getJSONObject(it) }.filter { it.getLong("calls") > 0 }
        val lua = all.sumOf { it.getDouble("ms") }
        Log.d(SPIKE, "%.1f ms: update %.1f, draw %.1f, Lua %.1f in %d callbacks".format(total, updateNs / 1e6, drawNs / 1e6, lua, all.size))
        for (c in all.sortedByDescending { it.getDouble("ms") }.take(6))
            Log.d(SPIKE, "   %6.2f ms %4d calls  %s %s".format(c.getDouble("ms"), c.getLong("calls"), c.getString("source"), c.getString("event")))
    }

    fun frame() {
        if (++frames < EVERY) return
        frames = 0
        if (!shipsChecked && Log.isLoggable(SHIPS, Log.DEBUG)) checkShips()
        val on = Log.isLoggable(TAG, Log.DEBUG)
        LuaJs.setProfiling(on || spikeOn)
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
