package ftl.android.app.game

import kotlin.math.*

/** Game-thread geometry in logical canvas units. Commands only run on the game thread. */
data class PadBox(val id: String, val x: Float, val y: Float, val w: Float, val h: Float,
                  val kind: String = "button", val command: ((Boolean)->Unit)? = null) {
    val cx get() = x+w/2
    val cy get() = y+h/2
    fun contains(px: Float, py: Float) = px in x..x+w && py in y..y+h
}
enum class PadAim { NONE, POINT, BEAM, ROOM }

/**
 * A crew member's active ability, for the lower screen's ability row. [fill] is how far the cooldown (or a running
 * temporary power) has come, 0..1. [use] runs on the game thread and only acts when the power is ready.
 */
class PadAbility(val id: String, val crew: String, val label: String, val ready: Boolean, val fill: Float,
                 val active: Boolean, val charges: String?, val use: () -> Unit)

class PadFrame(val owner: Any, val boxes: List<PadBox>, val flight: Boolean = false,
               val modal: Boolean = false, val selectCrew: ((Set<String>)->Unit)? = null,
               val aim: PadAim = PadAim.NONE,
               /** The D-pad steps between [boxes] on the upper screen (the hangar), from [start]. */
               val upper: Boolean = false, val start: String? = null)
object PadTargets {
    @Volatile var frame = PadFrame(Unit, emptyList())
    @Volatile var nativeFocus = true
    /** The last input was the controller (true) or a touch (false): hints name buttons or gestures to match. */
    @Volatile var lastWasPad = false
    /** An R1 sub-selection is open on the systems bar: A cancels it instead of right-clicking. */
    @Volatile var subMenu = false
    /** The player crew's usable abilities (Hyperspace), left to right; empty when none or a window is open. */
    @Volatile var abilities: List<PadAbility> = emptyList()
    fun step(boxes: List<PadBox>, current: String?, dx: Int, dy: Int): PadBox? {
        val from = boxes.find { it.id == current } ?: return boxes.minWithOrNull(compareBy({it.cy},{it.cx}))
        fun ahead(b: PadBox) = (b.cx-from.cx)*dx+(b.cy-from.cy)*dy
        return boxes.filter { ahead(it)>1f }.minByOrNull {
            val cross = abs((it.cx-from.cx)*dy-(it.cy-from.cy)*dx)
            ahead(it)+cross*3f
        } ?: from
    }
}
