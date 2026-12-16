package mv.xyz.znix.xftl.game

import ftl.android.app.game.PadBox
import ftl.android.app.game.PadFrame
import ftl.android.app.game.PadTargets
import mv.xyz.znix.xftl.math.ConstPoint
import mv.xyz.znix.xftl.math.IPoint
import mv.xyz.znix.xftl.math.Point
import mv.xyz.znix.xftl.rendering.Graphics
import mv.xyz.znix.xftl.sys.Input
import mv.xyz.znix.xftl.sys.PlatformSpecific
import kotlin.math.roundToInt

abstract class Window {
    open val hasCloseControl: Boolean get() = false

    fun closeControlHit(x: Int, y: Int): Boolean = hasCloseControl &&
        x in position.x + size.x - 110 until position.x + size.x - 10 &&
        y in position.y + size.y - 32 until position.y + size.y - 6

    fun drawCloseControl(g: Graphics, font: mv.xyz.znix.xftl.SILFontLoader) {
        if (!hasCloseControl) return
        val x = position.x + size.x - 110
        val y = position.y + size.y - 32
        g.colour = mv.xyz.znix.xftl.Constants.SECTOR_CUTOUT_TEXT
        Buttons.drawRounded(g, x, y, 100, 26, 4)
        font.drawStringCentred(x.toFloat(), (y + 20).toFloat(), 100f, "BACK", mv.xyz.znix.xftl.Constants.JUMP_DISABLED_TEXT)
    }
    var position: IPoint = ConstPoint.ZERO
        set(value) {
            // Don't run positionUpdated if nothing changed
            if (value == field)
                return

            field = value
            positionUpdated()
        }

    /**
     * This is added to the window's position, after it's position
     * to make it centred was calculated.
     */
    open val windowCentreOffset: IPoint get() = ConstPoint.ZERO

    /** [windowCentreOffset] in the desktop layout, where the touch layout (TouchMode) places the window elsewhere. */
    open val desktopCentreOffset: IPoint get() = windowCentreOffset

    /**
     * The point of the window under ([x], [y]) as it is placed now, where the desktop layout (1280 x 720) has that point
     * of the window: the window moved to its desktop place.
     */
    fun desktopPoint(x: Int, y: Int): IPoint {
        val p = scaleWindowPoint(x, y)
        val d = desktopCentreOffset
        return ConstPoint(p.x - position.x + d.x + (1280 - size.x) / 2, p.y - position.y + d.y + (720 - size.y) / 2)
    }

    /**
     * Touch ergonomics: a scale factor the window is drawn at, anchored
     * at the window's centre. renderSingleMenu places the SCALED window
     * centrally, then scales the drawing about the unscaled window's
     * centre - which maps it exactly onto that rectangle. Hit-testing
     * overrides receiving mouse coordinates convert them with
     * [scaleWindowPoint]; the base [mouseClick]/[updateUI] already do.
     * 1 on vanilla layouts.
     */
    open val renderScale: Float get() = 1f

    /**
     * Convert a screen-space point into this window's unscaled
     * coordinate space (still in absolute screen coordinates, like
     * [position]) - the inverse of drawing at [renderScale] about the
     * window's centre. Identity when [renderScale] is 1.
     */
    fun scaleWindowPoint(x: Int, y: Int): Point {
        if (renderScale == 1f)
            return Point(x, y)

        val centreX = position.x + size.x / 2f
        val centreY = position.y + size.y / 2f
        return Point(
            (centreX + (x - centreX) / renderScale).roundToInt(),
            (centreY + (y - centreY) / renderScale).roundToInt()
        )
    }

    /**
     * Touch ergonomics: when true, a tap on an element first acts as a
     * mouse hover ("arming" it - showing its highlight/tooltip), and only
     * a second tap on the SAME element actually clicks it. Tapping a
     * different element switches the arm/hover across; tapping empty
     * space disarms. Desktop layouts are unaffected: [tapArmGate] passes
     * every click through unless [PlatformSpecific.isTouchUi] is set and
     * this window opts in.
     */
    open val tapToArm: Boolean get() = false

    /** The element armed by the last tap - a [clickTargetAt] result, or null. */
    private var armedTapTarget: Any? = null

    /**
     * Identify the clickable element (button, map beacon, ...) under a
     * window-space point, for [tapArmGate] matching. Buttons are looked
     * up in the CURRENT list so store-style button rebuilds can't break
     * matching; an armed Button reference keeps working after a rebuild
     * because [tapArmGate] compares its (unchanged) rect via contains().
     */
    protected open fun clickTargetAt(x: Int, y: Int): Any? =
        buttons.firstOrNull { it.contains(x, y) }

    /**
     * The tap-to-arm gate for [tapToArm] windows: returns true if this
     * click should proceed, false if it was consumed to (re)arm the
     * element under the tap or to clear the arm. Takes the same raw
     * mouse coordinates as [mouseClick].
     */
    protected fun tapArmGate(button: Int, x: Int, y: Int): Boolean {
        if (controllerClick || !tapToArm || button != Input.MOUSE_LEFT_BUTTON)
            return true
        if (!PlatformSpecific.INSTANCE.isTouchUi)
            return true

        val p = scaleWindowPoint(x, y)
        val target = clickTargetAt(p.x, p.y)

        // Navigation-style buttons (store tabs/pages) click through
        // immediately and clear any arm in progress.
        if (target is Button && target.skipTapToArm) {
            armedTapTarget = null
            return true
        }

        val armed = armedTapTarget
        val confirmed = target != null && armed != null &&
                (target === armed || (armed is Button && armed.contains(p.x, p.y)))
        armedTapTarget = if (confirmed) null else target
        return confirmed
    }

    /**
     * If true, the window applies the background grey-out tint itself.
     *
     * (this is what makes everything in-game darker when a window is open)
     *
     * If not, the tint is applied by [PlayerShipUI] before the window is drawn.
     */
    open val appliesSelfTint: Boolean = false

    abstract val size: IPoint

    val buttons = ArrayList<Button>()

    private var focusPos: Pair<Int,Int>? = null
    protected open val controllerChoices: List<Button> get() = buttons
    fun padGeometry(): List<PadBox> {
        val cx=position.x+size.x/2f
        val cy=position.y+size.y/2f
        return controllerChoices.filterNot { it.disabled }.map { b ->
            PadBox("window-${b.pos.x}-${b.pos.y}",cx+(b.pos.x-cx)*renderScale,cy+(b.pos.y-cy)*renderScale,
                b.size.x*b.renderScale*renderScale,b.size.y*b.renderScale*renderScale)
        }
    }
    open fun controllerTab(direction: Int) {}
    /** The choice the controller starts on (null: the first in reading order). */
    protected open val controllerStart: Button? get() = null
    /** The D-pad pointed past the last choice that way ([key] an arrow): true if the window did something with it. */
    protected open fun controllerEdge(key: Int): Boolean = false
    private var controllerClick = false
    open fun controllerButton(key: Int): Boolean {
        val choices = controllerChoices.filter { !it.disabled && it.size.x > 0 && it.size.y > 0 }
            .sortedWith(compareBy({ it.basePos.y }, { it.basePos.x }))
        if (choices.isEmpty()) return false
        val index = choices.indexOfFirst { it.basePos.x == focusPos?.first && it.basePos.y == focusPos?.second }
        val delta = when(key) {
            Input.KEY_DOWN, Input.KEY_RIGHT -> 1
            Input.KEY_UP, Input.KEY_LEFT -> -1
            Input.KEY_ENTER -> 0
            else -> return false
        }
        // The D-pad moves the way it points (Claude, 2026-12-15): to the nearest choice in that direction, so a grid
        // like the store's goes down into the items instead of along a list sorted by rows. Nothing that way: the list.
        if (index < 0 && key != Input.KEY_ENTER) {
            // The first press shows where the controller is, on the window's natural start.
            val start = controllerStart?.takeIf { it in choices } ?: choices[0]
            focusPos = start.basePos.x to start.basePos.y
            return true
        }
        val toward = if (index < 0 || key == Input.KEY_ENTER) null else {
            val from = choices[index]
            val dx = when (key) { Input.KEY_RIGHT -> 1; Input.KEY_LEFT -> -1; else -> 0 }
            val dy = when (key) { Input.KEY_DOWN -> 1; Input.KEY_UP -> -1; else -> 0 }
            fun cx(b: Button) = b.pos.x + b.size.x * b.renderScale / 2f
            fun cy(b: Button) = b.pos.y + b.size.y * b.renderScale / 2f
            fun ahead(b: Button) = (cx(b) - cx(from)) * dx + (cy(b) - cy(from)) * dy
            fun cross(b: Button) = Math.abs((cx(b) - cx(from)) * dy - (cy(b) - cy(from)) * dx)
            val forward = choices.filter { it !== from && ahead(it) > 4f }
            // Within 45 degrees of the press first; past the window's edge, the window may act (the store turns its
            // page); then anything that way.
            forward.filter { cross(it) <= ahead(it) }.minByOrNull { ahead(it) + 3f * cross(it) }
                ?: if (controllerEdge(key)) return true
                else forward.minByOrNull { ahead(it) + 3f * cross(it) }
        }
        // Nothing that way: the focus stays (Claude, 2026-12-16). It used to wrap through the reading order, so Up from
        // the ship window's tabs landed on ACCEPT at the bottom, and the next A closed the window.
        if (toward == null && key != Input.KEY_ENTER && index >= 0) return true
        val target = toward ?: choices[if (index < 0) 0 else Math.floorMod(index+delta,choices.size)]
        focusPos = target.basePos.x to target.basePos.y
        if (key == Input.KEY_ENTER) {
            val cx = position.x + size.x/2f
            val cy = position.y + size.y/2f
            val x = (cx+(target.pos.x+target.size.x*target.renderScale/2-cx)*renderScale).roundToInt()
            val y = (cy+(target.pos.y+target.size.y*target.renderScale/2-cy)*renderScale).roundToInt()
            updateUI(x,y)
            controllerClick = true
            try {
                mouseClick(Input.MOUSE_LEFT_BUTTON,x,y)
                mouseReleased(Input.MOUSE_LEFT_BUTTON,x,y)
            } finally { controllerClick = false }
        }
        return true
    }
    open fun drawControllerFocus(g: Graphics) {
        if (!ftl.android.app.game.PadTargets.nativeFocus) return
        // Opened with the controller (Claude, 2026-12-16): the focus shows on the window's start at once, instead of
        // after a first press that only revealed it. After a touch the window still opens without the yellow box.
        if (focusPos == null && ftl.android.app.game.PadTargets.lastWasPad) {
            val choices = controllerChoices.filter { !it.disabled && it.size.x > 0 && it.size.y > 0 }
                .sortedWith(compareBy({ it.basePos.y }, { it.basePos.x }))
            (controllerStart?.takeIf { it in choices } ?: choices.firstOrNull())?.let { focusPos = it.basePos.x to it.basePos.y }
        }
        val point = focusPos ?: return
        val target = controllerChoices.firstOrNull { !it.disabled && it.basePos.x == point.first && it.basePos.y == point.second } ?: return
        g.colour = mv.xyz.znix.xftl.rendering.Colour(255,222,66)
        val w = (target.size.x*target.renderScale).toInt()
        val h = (target.size.y*target.renderScale).toInt()
        for (i in 0..2) g.drawRect(target.pos.x-i,target.pos.y-i,w+2*i,h+2*i)   // thick enough to find at a glance
        g.colour = mv.xyz.znix.xftl.rendering.Colour.white
    }

    abstract fun draw(g: Graphics)

    open fun mouseClick(button: Int, x: Int, y: Int) {
        if (button == Input.MOUSE_LEFT_BUTTON && closeControlHit(x, y)) { escapePressed(); return }
        val p = scaleWindowPoint(x, y)

        // Mouse clicking may change the buttons array (eg in the store
        // window when switching tabs), so copy it.
        for (btn in ArrayList(buttons)) {
            btn.mouseDown(button, p.x, p.y)
        }
    }

    /**
     * What a finger taps at ([x], [y]) (TouchRouter.LiftTargets): the close control, or the topmost button that acts on
     * the lift ([Button.touchLift]); null where the finger is the mouse from its press.
     */
    open fun liftTarget(x: Int, y: Int): Any? {
        if (closeControlHit(x, y)) return CLOSE_CONTROL
        val p = scaleWindowPoint(x, y)
        return buttons.lastOrNull { it.contains(p.x, p.y) }?.takeIf { it.touchLift }
    }

    open fun mouseReleased(button: Int, x: Int, y: Int) {
        for (btn in ArrayList(buttons)) btn.mouseReleased(button, x, y)
    }

    open fun mouseScroll(change: Int) {
    }

    /**
     * Called whenever the escape key is pressed.
     *
     * Subclasses should either close the window, or call
     * [PlayerShipUI.showPauseWindow] to overlay the pause menu.
     */
    abstract fun escapePressed()

    protected open fun positionUpdated() {
        for (button in buttons) {
            button.windowOffset = position
        }
    }

    /** True when the mouse is over an active control, which shows the valid pointer. */
    open val cursorValid: Boolean get() = buttons.any { it.hovered && !it.disabled }

    open fun updateUI(x: Int, y: Int) {
        val p = scaleWindowPoint(x, y)

        // Start at the end of the array, so if buttons overlap we only
        // hover the one that's rendered last.
        var anyHovered = false
        for (i in buttons.size - 1 downTo 0) {
            buttons[i].update(p.x, p.y, anyHovered)
            if (buttons[i].hovered)
                anyHovered = true
        }
    }

    /**
     * Called whenever the ship is changed in some way - for example,
     * weapons are added or moved around.
     */
    open fun shipModified() {}

    /**
     * Called when some text is inputted.
     *
     * For actual text input only - don't use it for hotkeys!
     *
     * @return True if the window consumed the key input.
     */
    open fun onTextInput(key: Int, c: Char): Boolean {
        return false
    }

    open fun hotkeyPressed(key: Hotkey) {
    }

    companion object {
        /** [liftTarget] of the close control. */
        val CLOSE_CONTROL = Any()
    }
}
