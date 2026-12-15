package ftl.android.app.game

import android.content.Context
import android.os.Build
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.text.InputType
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowInsets
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager

/**
 * The game's surface and its own GL thread. GLSurfaceView's thread has the default 1 MiB stack, and Hyperspace's Lua
 * runs on the game thread: deep C-level recursion inside Lua (nested string.gsub, for example) needs about 2 MiB
 * before Lua's own limit stops it. This thread has [STACK] bytes. Its EGL context lives as long as the view, with a
 * 1×1 pbuffer while there is no window, so the engine keeps its textures across pauses and queued work (the save on
 * pause) runs without a window.
 */
class GameView(context: Context, private val renderer: GameRenderer) : SurfaceView(context), SurfaceHolder.Callback {
    private val lock = Object()
    private val queue = ArrayDeque<Runnable>()
    private var surface: Surface? = null
    private var surfaceChanged = false
    private var width = 0
    private var height = 0
    private var paused = true
    private var quit = false
    private var windowReleased = true
    private val thread = Thread(null, ::run, "FTL-Game", STACK)

    /** Where the on-screen keyboard's text goes. */
    var input: Input? = null

    init {
        holder.addCallback(this)
        isFocusable = true
        isFocusableInTouchMode = true
        setDefaultFocusHighlightEnabled(false)
        if (Build.VERSION.SDK_INT >= 30) setOnApplyWindowInsetsListener { _, insets ->
            keyboardHeight = insets.getInsets(WindowInsets.Type.ime()).bottom
            placeOverKeyboard()
            insets
        }
        thread.start()
    }

    private var keyboardHeight = 0
    private var keyboardFocusY = 0

    /** The game moves up as far as it takes to keep the name being typed above the keyboard. */
    private fun placeOverKeyboard() {
        val focus = top + keyboardFocusY * height / 768 + height / 40
        val above = (parent as? android.view.View)?.height ?: height
        translationY = if (keyboardHeight > 0 && keyboardFocusY > 0) -(focus - (above - keyboardHeight)).coerceAtLeast(0).toFloat() else 0f
        // where the keyboard begins on the canvas: the full-screen debug console fits its content above it
        mv.xyz.znix.xftl.game.TouchMode.keyboardTop = if (keyboardHeight > 0 && height > 0)
            ((above - keyboardHeight - top - translationY) * 768 / height).toInt().coerceIn(0, 768) else 768
    }

    /**
     * The view is a text editor only while the game takes text (a name, the debug console). Otherwise the system's
     * keyboard would stay attached to it, and a key from a keyboard Android does not count as a physical one (adb's,
     * some Bluetooth key pads) would bring it up over the game, where nothing takes text.
     */
    private var editing = false

    override fun onCheckIsTextEditor() = editing

    // Character by character: the game's name fields take keys, so the keyboard must not hold back words to compose.
    override fun onCreateInputConnection(out: EditorInfo): InputConnection? {
        if (!editing) {
            out.inputType = InputType.TYPE_NULL
            return null
        }
        out.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        out.imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
        return object : BaseInputConnection(this, false) {
            override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
                input?.typed(text.toString())
                return true
            }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                repeat(beforeLength.coerceAtMost(64)) { input?.pressed(259) }
                return true
            }

            override fun performEditorAction(actionCode: Int): Boolean {
                input?.pressed(257)
                return true
            }
        }
    }

    fun showKeyboard(show: Boolean, focusY: Int) {
        keyboardFocusY = focusY
        placeOverKeyboard()
        // as asked already, unless the keyboard went its own way (put away by the player, or brought up by the system):
        // the debug console asks again for the one it needs
        if (show == keyboardShown && (keyboardHeight > 0) == show) return
        keyboardShown = show
        val ime = context.getSystemService(InputMethodManager::class.java)
        if (show) {
            editing = true
            requestFocus()
            ime.restartInput(this)
            ime.showSoftInput(this, 0)
        } else {
            ime.hideSoftInputFromWindow(windowToken, 0)
            editing = false
            ime.restartInput(this)
        }
    }

    private var keyboardShown = false

    fun queueEvent(r: Runnable) = synchronized(lock) { queue.addLast(r); lock.notifyAll() }

    fun onResume() = synchronized(lock) { paused = false; lock.notifyAll() }
    fun onPause() = synchronized(lock) { paused = true; lock.notifyAll() }

    /** Ends the thread after the queued work; waits for it at most two seconds. */
    fun shutdown() {
        synchronized(lock) { quit = true; lock.notifyAll() }
        thread.join(2000)
    }

    /** Called off the UI thread when finishing a session, so the final save can drain. */
    fun shutdownAndWait() {
        synchronized(lock) { quit = true; lock.notifyAll() }
        thread.join()
    }

    override fun surfaceCreated(holder: SurfaceHolder) {}

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) = synchronized(lock) {
        surface = holder.surface
        width = w
        height = h
        surfaceChanged = true
        windowReleased = false
        lock.notifyAll()
    }

    // The window surface must be released before this returns.
    override fun surfaceDestroyed(holder: SurfaceHolder) = synchronized(lock) {
        surface = null
        surfaceChanged = true
        lock.notifyAll()
        val until = System.nanoTime() + 2_000_000_000L
        while (!windowReleased && thread.isAlive && System.nanoTime() < until) lock.wait(100)
    }

    private lateinit var display: EGLDisplay
    private lateinit var config: EGLConfig
    private lateinit var eglContext: EGLContext
    private lateinit var pbuffer: EGLSurface
    private var window: EGLSurface = EGL14.EGL_NO_SURFACE

    private fun egl(what: String): Nothing = throw IllegalStateException("$what failed: EGL error 0x${Integer.toHexString(EGL14.eglGetError())}")

    private fun initEgl() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) egl("eglInitialize")
        val attribs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        if (!EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, count, 0) || count[0] < 1) egl("eglChooseConfig")
        config = configs[0]!!
        eglContext = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        if (eglContext == EGL14.EGL_NO_CONTEXT) egl("eglCreateContext")
        pbuffer = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        if (pbuffer == EGL14.EGL_NO_SURFACE) egl("eglCreatePbufferSurface")
        if (!EGL14.eglMakeCurrent(display, pbuffer, pbuffer, eglContext)) egl("eglMakeCurrent")
    }

    private fun releaseWindow() {
        if (window != EGL14.EGL_NO_SURFACE) {
            EGL14.eglMakeCurrent(display, pbuffer, pbuffer, eglContext)
            EGL14.eglDestroySurface(display, window)
            window = EGL14.EGL_NO_SURFACE
        }
    }

    private fun run() {
        try {
            initEgl()
            renderer.onContextCreated()
            loop()
        } catch (e: Throwable) {
            Log.e("FTL", "Game thread stopped", e)
            renderer.onFatal(e)
        } finally {
            synchronized(lock) {
                if (::display.isInitialized) {
                    releaseWindow()
                    EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                    if (::eglContext.isInitialized) EGL14.eglDestroyContext(display, eglContext)
                    if (::pbuffer.isInitialized) EGL14.eglDestroySurface(display, pbuffer)
                    EGL14.eglReleaseThread()
                }
                windowReleased = true
                lock.notifyAll()
            }
        }
    }

    private fun loop() {
        while (true) {
            var task: Runnable? = null
            var draw = false
            synchronized(lock) {
                while (true) {
                    if (surfaceChanged) {
                        surfaceChanged = false
                        releaseWindow()
                        val s = surface
                        if (s != null && s.isValid) {
                            window = EGL14.eglCreateWindowSurface(display, config, s, intArrayOf(EGL14.EGL_NONE), 0)
                            if (window == EGL14.EGL_NO_SURFACE) egl("eglCreateWindowSurface")
                            if (!EGL14.eglMakeCurrent(display, window, window, eglContext)) egl("eglMakeCurrent")
                            renderer.onSurfaceChanged(width, height)
                        } else {
                            windowReleased = true
                            lock.notifyAll()
                        }
                    }
                    task = queue.removeFirstOrNull()
                    if (task != null) break
                    if (quit) return
                    if (!paused && window != EGL14.EGL_NO_SURFACE) { draw = true; break }
                    lock.wait()
                }
            }
            if (task != null) { runTask(task!!); continue }
            if (draw) {
                renderer.onDrawFrame()
                if (!EGL14.eglSwapBuffers(display, window)) {
                    val error = EGL14.eglGetError()
                    if (error == EGL14.EGL_CONTEXT_LOST) throw IllegalStateException("The GL context was lost")
                    // The window went away under us; surfaceDestroyed follows.
                    Log.w("FTL", "eglSwapBuffers: EGL error 0x${Integer.toHexString(error)}")
                }
            }
        }
    }

    private fun runTask(r: Runnable) {
        try { r.run() } catch (e: Throwable) {
            Log.e("FTL", "Game thread task failed", e)
            if (e is OutOfMemoryError) renderer.onFatal(e)
        }
    }

    companion object {
        /** The game thread's stack: Lua's 200 nested C calls need about 2 MiB; the rest is headroom. */
        const val STACK = 16L shl 20
    }
}

/** Finger feedback composited on the visible Android window above the three-tile game surface. */
class ShipDragOutline(private val host: android.view.View): android.graphics.drawable.Drawable() {
    private val rect=android.graphics.RectF()
    private val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val slop=android.view.ViewConfiguration.get(host.context).scaledTouchSlop
    private var pointer=-1
    private var startX=0f
    private var startY=0f
    private var visibleBox=false

    fun track(e: android.view.MotionEvent, enabled: Boolean) {
        when {
            !enabled || e.actionMasked==android.view.MotionEvent.ACTION_CANCEL ||
                e.actionMasked==android.view.MotionEvent.ACTION_UP ||
                (e.actionMasked==android.view.MotionEvent.ACTION_POINTER_UP && e.getPointerId(e.actionIndex)==pointer) -> {
                host.overlay.remove(this)
                visibleBox=false
                pointer=-1
            }
            e.actionMasked==android.view.MotionEvent.ACTION_DOWN -> {
                host.overlay.remove(this)
                visibleBox=false
                startX=e.x
                startY=e.y
                pointer=e.getPointerId(0)
            }
            e.actionMasked==android.view.MotionEvent.ACTION_MOVE && pointer>=0 -> {
                val i=e.findPointerIndex(pointer)
                if(i<0) return
                val x=e.getX(i)
                val y=e.getY(i)
                if (!visibleBox && kotlin.math.abs(x-startX)<slop && kotlin.math.abs(y-startY)<slop) return
                rect.set(minOf(startX,x),minOf(startY,y),maxOf(startX,x),maxOf(startY,y))
                setBounds(0,0,host.width,host.height)
                if (!visibleBox) { visibleBox=true; host.overlay.add(this) }
                invalidateSelf()
            }
        }
    }
    override fun draw(canvas: android.graphics.Canvas) {
        paint.style=android.graphics.Paint.Style.FILL
        paint.color=0x447cef98
        canvas.drawRect(rect,paint)
        paint.style=android.graphics.Paint.Style.STROKE
        paint.strokeWidth=5f
        paint.color=0xff162d24.toInt()
        canvas.drawRect(rect,paint)
        paint.strokeWidth=2.5f
        paint.color=0xffb5ff95.toInt()
        canvas.drawRect(rect,paint)
    }
    override fun setAlpha(alpha:Int) {}
    override fun setColorFilter(filter:android.graphics.ColorFilter?) {}
    @Deprecated("Drawable opacity") override fun getOpacity()=android.graphics.PixelFormat.TRANSLUCENT
}

/** Decode the physical controller in either display window. Hat and key reports share edge state. */
class ThorPad(private val allowShortcuts: () -> Boolean, private val send: (Action)->Unit) {
    /** [deck] actions are handled by the ship UI itself and leave the cursor where it is. */
    enum class Action(val hotkey: String? = null, val deck: Boolean = false) {
        UP, DOWN, LEFT, RIGHT, ACCEPT, BACK, MENU, PAUSE, PREVIOUS, NEXT,
        RETURN_STATIONS("load_crew_pos"), SAVE_STATIONS("save_crew_pos"),
        SELECT_CREW("select_crew_all"), AUTOFIRE("weapon_autofire_toggle"),
        // L3: the cursor changes screens (handled by the activity's pointer); L1 + R3: the selected crew's abilities
        SWAP_SCREEN, CREW_ABILITY("lockdown_activate"),
        WEAPON_1("weapon_slot_1"), WEAPON_2("weapon_slot_2"),
        WEAPON_3("weapon_slot_3"), WEAPON_4("weapon_slot_4"),
        CARGO("ship_inventory", true), UPGRADES("ship_upgrades", true),
        // right stick: step the highlighted system, add or remove its power (or pick a button in a sub-selection)
        SYSTEM_PREVIOUS(deck = true), SYSTEM_NEXT(deck = true),
        SYSTEM_POWER_UP(deck = true), SYSTEM_POWER_DOWN(deck = true),
        // R1: press the highlighted system's button, or open / confirm its sub-selection; A backs out of it
        SYSTEM_ACTIVATE(deck = true), SYSTEM_CANCEL(deck = true)
    }
    private var hat: Action? = null
    private val held = mutableSetOf<Int>()
    private var leftTrigger = false
    private var rightTrigger = false
    private var cargoDown = false
    private var upgradesDown = false
    private var stick: Action? = null
    private val repeat = android.os.Handler(android.os.Looper.getMainLooper())
    private val repeatStick = object : Runnable {
        override fun run() {
            val a = stick ?: return
            if (!allowShortcuts()) { stick = null; return }
            send(a)
            repeat.postDelayed(this, if (a == Action.SYSTEM_POWER_UP || a == Action.SYSTEM_POWER_DOWN) 160L else 220L)
        }
    }

    /** L2 / R2 open cargo / upgrades on the press, whether the trigger reports as a key or an axis. */
    private fun triggers() {
        val cargo = leftTrigger || KeyEvent.KEYCODE_BUTTON_L2 in held
        val upgrades = rightTrigger || KeyEvent.KEYCODE_BUTTON_R2 in held
        if (cargo && !cargoDown) send(Action.CARGO)
        if (upgrades && !upgradesDown) send(Action.UPGRADES)
        cargoDown = cargo
        upgradesDown = upgrades
    }

    /** The right stick as four buttons with hysteresis; holding one repeats it. */
    private fun rightStick(x: Float, y: Float) {
        val current = stick
        val still = when (current) {
            Action.SYSTEM_PREVIOUS -> x < -.35f
            Action.SYSTEM_NEXT -> x > .35f
            Action.SYSTEM_POWER_UP -> y < -.35f
            Action.SYSTEM_POWER_DOWN -> y > .35f
            else -> false
        }
        if (still) return
        val next = when {
            kotlin.math.abs(x) < .6f && kotlin.math.abs(y) < .6f -> null
            kotlin.math.abs(x) >= kotlin.math.abs(y) ->if (x < 0) Action.SYSTEM_PREVIOUS else Action.SYSTEM_NEXT
            else -> if (y < 0) Action.SYSTEM_POWER_UP else Action.SYSTEM_POWER_DOWN
        }
        if (next == current) return
        repeat.removeCallbacks(repeatStick)
        stick = next
        if (next != null && allowShortcuts()) {
            send(next)
            repeat.postDelayed(repeatStick, 380L)
        }
    }

    private fun directional(action: Action): Action {
        if (!allowShortcuts()) return action
        val index = when (action) {
            Action.UP -> 0
            Action.RIGHT -> 1
            Action.DOWN -> 2
            Action.LEFT -> 3
            else -> return action
        }
        return if (KeyEvent.KEYCODE_BUTTON_L1 in held) weapons[index] else action
    }

    private fun directionKey(action: Action): Int = when (action) {
        Action.UP -> KeyEvent.KEYCODE_DPAD_UP
        Action.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
        Action.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
        Action.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
        else -> KeyEvent.KEYCODE_UNKNOWN
    }

    fun key(event: android.view.KeyEvent): Boolean {
        val action = when (event.keyCode) {
            android.view.KeyEvent.KEYCODE_BUTTON_SELECT -> Action.PAUSE
            android.view.KeyEvent.KEYCODE_BUTTON_L1 -> Action.PREVIOUS
            // in flight R1 presses the highlighted system; in windows it still turns tabs
            android.view.KeyEvent.KEYCODE_BUTTON_R1 -> if (allowShortcuts()) Action.SYSTEM_ACTIVATE else Action.NEXT
            android.view.KeyEvent.KEYCODE_BUTTON_L2, android.view.KeyEvent.KEYCODE_BUTTON_R2 -> {
                if (event.action == KeyEvent.ACTION_DOWN) held.add(event.keyCode)
                else if (event.action == KeyEvent.ACTION_UP) held.remove(event.keyCode)
                triggers()
                return true
            }
            android.view.KeyEvent.KEYCODE_BUTTON_X -> Action.PAUSE
            android.view.KeyEvent.KEYCODE_BUTTON_Y -> when {
                allowShortcuts() && KeyEvent.KEYCODE_BUTTON_L1 in held -> Action.SAVE_STATIONS
                else -> Action.RETURN_STATIONS
            }
            android.view.KeyEvent.KEYCODE_BUTTON_THUMBL ->
                if (allowShortcuts() && KeyEvent.KEYCODE_BUTTON_L1 !in held) Action.SWAP_SCREEN else Action.SELECT_CREW
            android.view.KeyEvent.KEYCODE_BUTTON_THUMBR ->
                if (allowShortcuts() && KeyEvent.KEYCODE_BUTTON_L1 in held) Action.CREW_ABILITY else Action.AUTOFIRE
            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> Action.LEFT
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> Action.RIGHT
            android.view.KeyEvent.KEYCODE_DPAD_UP -> Action.UP
            android.view.KeyEvent.KEYCODE_DPAD_DOWN -> Action.DOWN
            android.view.KeyEvent.KEYCODE_BUTTON_B, android.view.KeyEvent.KEYCODE_DPAD_CENTER -> Action.ACCEPT
            android.view.KeyEvent.KEYCODE_BUTTON_A, android.view.KeyEvent.KEYCODE_BACK ->
                if (PadTargets.subMenu && allowShortcuts()) Action.SYSTEM_CANCEL else Action.BACK
            android.view.KeyEvent.KEYCODE_BUTTON_START -> Action.MENU
            else -> return false
        }
        when (event.action) {
            android.view.KeyEvent.ACTION_DOWN -> if (held.add(event.keyCode) && event.repeatCount==0 && hat!=action) {
                if (!allowShortcuts() || action != Action.PREVIOUS && action != Action.NEXT) send(directional(action))
            }
            android.view.KeyEvent.ACTION_UP -> held.remove(event.keyCode)
        }
        return true
    }

    fun motion(e: android.view.MotionEvent): Boolean {
        if (!e.isFromSource(android.view.InputDevice.SOURCE_CLASS_JOYSTICK)) return false
        leftTrigger = maxOf(e.getAxisValue(MotionEvent.AXIS_LTRIGGER),e.getAxisValue(MotionEvent.AXIS_BRAKE)) > .5f
        rightTrigger = maxOf(e.getAxisValue(MotionEvent.AXIS_RTRIGGER),e.getAxisValue(MotionEvent.AXIS_GAS)) > .5f
        triggers()
        rightStick(e.getAxisValue(MotionEvent.AXIS_Z), e.getAxisValue(MotionEvent.AXIS_RZ))
        val y=e.getAxisValue(android.view.MotionEvent.AXIS_HAT_Y)
        val x=e.getAxisValue(android.view.MotionEvent.AXIS_HAT_X)
        val next=when { x < -.5f -> Action.LEFT; x > .5f -> Action.RIGHT; y < -.5f -> Action.UP; y > .5f -> Action.DOWN; else -> null }
        if (next==null && hat==null) return false
        if (next!=hat && next!=null && directionKey(next) !in held) send(directional(next))
        hat=next
        return true
    }

    fun reset() {
        held.clear(); hat=null; leftTrigger=false; rightTrigger=false
        cargoDown=false; upgradesDown=false; stick=null; repeat.removeCallbacks(repeatStick)
    }

    companion object {
        private val weapons = listOf(Action.WEAPON_1, Action.WEAPON_2, Action.WEAPON_3, Action.WEAPON_4)

        val bindings = listOf(
            "A · Select crew, then A on a room to move them there; press and drag to box select; aim and fire",
            "B · Right-click (move crew to the exact spot, remove power, cancel aiming)",
            "X · Pause / resume",
            "Y · Return crew to stations",
            "L1 + Y · Save crew stations",
            "L1 + ↑ → ↓ ← · Weapons 1, 2, 3, 4",
            "Right stick ← → · Highlight the previous / next system, then each weapon and drone",
            "Right stick ↑ ↓ · Add / remove power from the highlighted system, weapon or drone",
            "R1 · Press the highlighted system's button, select a weapon to fire, or deploy / recall a drone; " +
                "on teleporter or temporal R1 opens a choice: right stick ↑ ↓ to pick, R1 to press, " +
                "B or right stick ← → to back out",
            "L2 · Cargo",
            "R2 · Upgrades",
            "L3 · Move the cursor to the other screen (the left stick then drives it there)",
            "L1 + L3 · Select all crew",
            "R3 · Toggle autofire",
            "L1 + R3 · Use the selected crew's abilities (or A on an ability in the lower screen's ability row)",
            "Start · Menu",
            "D-pad · Lower-screen target selection"
        )
    }
}

/** Deterministic star streaks and one broad white-blue pulse at the beacon change. */
class BeaconFlight {
    private val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val stars=java.util.Random(5731).let { rng -> Array(150) {
        val angle=rng.nextDouble()*Math.PI*2
        floatArrayOf(kotlin.math.cos(angle).toFloat(),kotlin.math.sin(angle).toFloat(),rng.nextFloat())
    } }
    fun draw(c: android.graphics.Canvas, w:Int,h:Int, progress:Float) {
        val p=progress.coerceIn(0f,1f)
        val energy=kotlin.math.sin(Math.PI*p).toFloat()
        val span=kotlin.math.hypot(w.toFloat(),h.toFloat())*.55f
        c.drawColor(0xff020914.toInt())
        for (s in stars) {
            val phase=(s[2]+p*p*(3f-2*p)*1.7f)%1f
            val dist=span*phase*phase
            val tail=dist*(1f-.38f*energy)
            paint.color=android.graphics.Color.rgb((130+125*phase).toInt(),(161+94*phase).toInt(),255)
            paint.strokeWidth=1f+phase*2f
            c.drawLine(w*.5f+s[0]*tail,h*.5f+s[1]*tail,w*.5f+s[0]*dist,h*.5f+s[1]*dist,paint)
        }
        val pulse=(1f-kotlin.math.abs(p-.5f)/.19f).coerceAtLeast(0f)
        c.drawColor(android.graphics.Color.argb((230*pulse*pulse).toInt(),219,244,255))
    }
}
