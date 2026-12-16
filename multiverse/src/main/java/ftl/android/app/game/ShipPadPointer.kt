package ftl.android.app.game

import android.graphics.*
import android.os.SystemClock
import android.view.*
import android.widget.FrameLayout
import kotlin.math.*

class ShipPadPointer(
    private val surface: (Boolean)->View?,
    private val geometry: (Boolean)->List<PadBox>,
    private val postGame: (()->Unit)->Unit,
    private val settings: () -> CursorSettings,
    private val rightClick: (lower: Boolean, x: Float, y: Float) -> Unit,
    /** The cursor is somewhere new on an upper screen whose buttons show what is under it. */
    private val hover: (x: Float, y: Float) -> Unit = { _, _ -> },
) {
    private var lower = false
    private var host: View? = null
    private var view: View? = null
    private var overlay: FrameLayout? = null
    private var marker: View? = null
    private var focus: String? = null
    private var owner: Any? = null
    private var x = 0f
    private var y = 0f
    private var vx = 0f
    private var vy = 0f
    private var last = 0L
    private var pressed = false
    private var nativeDown = false
    private var start = 0L
    private var sx = 0f
    private var sy = 0f
    private var crewDrag = false
    private var pressedBox: PadBox? = null
    private var leftKey = KeyEvent.KEYCODE_UNKNOWN
    private var rightPressed = false
    private var outline: PadBox? = null
    private data class Position(val x: Float, val y: Float, val focus: String?, val byPad: Boolean, val moved: Boolean = false)
    private val positions = arrayOfNulls<Position>(2)
    private var positionOwner: Any? = null
    private var aim = PadAim.NONE
    private var needsAimPlacement = false
    private var returnToLower = false
    private var nextRoomStep = 0L
    /** L3 put the cursor on the lower screen: the left stick moves it there freely until L3 brings it back up. */
    private var lowerFree = false
    private val visible = Rect()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun bounds(v: View): Rect {
        if (!v.getLocalVisibleRect(visible)) visible.set(0,0,v.width,v.height)
        if (v is SurfaceView) {
            val parentWidth=(v.parent as? View)?.width ?: v.width
            if(parentWidth>0) visible.right=min(visible.right,parentWidth)
        }
        return visible
    }
    private fun drawMarker(c: Canvas) {
        val v=view ?: return
        c.save()
        c.translate(v.left.toFloat(),v.top.toFloat())
        val cursor = settings()
        paint.style=Paint.Style.STROKE
        // as thick as the game's own focus boxes on a 1080 px screen: the 2 px line was hard to find (Claude, 2026-12-16)
        val k = (bounds(v).height() / 1080f).coerceAtLeast(.5f)
        for (outer in listOf(true,false)) {
            paint.strokeWidth=if(outer) 9f*k else 4f*k
            paint.color=if(outer) Color.BLACK else cursor.tint.rgb
            outline?.let { c.drawRect(it.x,it.y,it.x+it.w,it.y+it.h,paint) }
            if (pressed && crewDrag) {
                c.drawRect(min(sx,x)-1,min(sy,y)-1,max(sx,x)+1,max(sy,y)+1,paint)
            }
        }
        c.drawCursorGlyph(x, y, cursor.unit(bounds(v).height()), cursor, paint)
        c.restore()
    }
    fun start() {
        val upper = surface(false) ?: return
        if (host === upper) return
        stop()
        host = upper
        upper.postOnAnimation(tick)
    }
    fun stop() {
        host?.removeCallbacks(tick)
        host = null
        reset()
    }
    fun reset() {
        needsAimPlacement = aim != PadAim.NONE
        detach()
    }
    fun touchInput() {
        if(nativeDown) touch(MotionEvent.ACTION_CANCEL,x,y)
        nativeDown=false; pressed=false; crewDrag=false; rightPressed=false
        leftKey=KeyEvent.KEYCODE_UNKNOWN
        vx=0f; vy=0f; nextRoomStep=0L
        marker?.invalidate()
    }
    private fun detach() {
        if (view != null) positions[if (lower) 1 else 0] = Position(x, y, focus, byPad, stickMoved)
        touchInput()
        hoverX=-1f; hoverY=-1f
        marker?.let { overlay?.removeView(it) }
        marker=null
        view=null; overlay=null; focus=null; outline=null; vx=0f; vy=0f; byPad=false; nextRoomStep=0L; stickMoved=false
    }
    /** The left stick moved the pointer since it was placed: A then clicks where it is. */
    private var stickMoved = false
    private fun claim(deck: Boolean): Boolean {
        val v=surface(deck) ?: return false
        if (!v.isAttachedToWindow || v.width == 0 || v.height == 0) return false
        val parent = v.parent as? FrameLayout ?: return false
        if (v!==view || owner!==PadTargets.frame.owner) {
            detach()
            lower=deck; view=v; owner=PadTargets.frame.owner
            if (positionOwner !== owner && PadTargets.frame.flight) {
                positions.fill(null)
                positionOwner = owner
            }
            val previous = positions[if (deck) 1 else 0]
            val r=bounds(v)
            x=(previous?.x ?: r.exactCenterX()).coerceIn(r.left.toFloat(), max(r.left,r.right-1).toFloat())
            y=(previous?.y ?: r.exactCenterY()).coerceIn(r.top.toFloat(), max(r.top,r.bottom-1).toFloat())
            focus=previous?.focus
            byPad=previous?.byPad == true
            stickMoved=previous?.moved == true
            outline=targets(deck).firstOrNull { it.id==focus }
            // Draw over the SurfaceView and the lower deck as a regular, non-interactive window child.
            overlay=parent
            marker=object: View(parent.context) {
                init { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
                override fun onDraw(canvas: Canvas) = drawMarker(canvas)
            }.also { parent.addView(it, FrameLayout.LayoutParams(-1,-1)) }
            last=SystemClock.uptimeMillis()
        }
        PadTargets.nativeFocus=false
        return true
    }
    private fun syncAim() {
        if (pressed) return
        val next = if (surface(true)?.isAttachedToWindow == true) PadTargets.frame.aim else PadAim.NONE
        if (next != aim) {
            if (aim == PadAim.NONE) returnToLower = view != null && lower
            aim = next
            needsAimPlacement = next != PadAim.NONE
            if (next == PadAim.NONE) {
                if (view != null) claim(returnToLower) else lower = returnToLower
                return
            }
        }
        if (aim == PadAim.NONE) return
        if (!needsAimPlacement && view != null && lower && owner === PadTargets.frame.owner) return
        val rooms = geometry(true).filter { it.kind == "enemy" }
        if (rooms.isEmpty() || !claim(true)) return
        if (aim == PadAim.ROOM || rooms.none { it.contains(x, y) }) {
            val room = rooms.firstOrNull { it.id == focus } ?: rooms.minBy { hypot(x-it.cx,y-it.cy) }
            select(room)
        }
        byPad = aim == PadAim.ROOM
        if (aim == PadAim.BEAM) outline = null
        needsAimPlacement = false
        marker?.invalidate()
    }
    private fun targets(deck: Boolean): List<PadBox> = geometry(deck).let { boxes ->
        if (deck && aim != PadAim.NONE) boxes.filter { it.kind == "enemy" } else boxes
    }
    private fun select(box: PadBox) {
        focus=box.id; outline=box; x=box.cx; y=box.cy
        marker?.invalidate()
    }
    private fun touch(action:Int, px:Float, py:Float) {
        val v=view ?: return
        val e=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,px,py,0)
        e.source=InputDevice.SOURCE_GAMEPAD
        try { v.dispatchTouchEvent(e) } finally { e.recycle() }
    }
    private fun command(id:String, up:Boolean) {
        val scene=owner
        postGame {
            val f=PadTargets.frame
            if(f.owner===scene) f.boxes.find { it.id==id }?.command?.invoke(up)
        }
    }
    private var byPad=false
    fun direction(dx:Int,dy:Int):Boolean {
        if (pressed) return true
        syncAim()
        if (PadTargets.frame.upper) return upperDirection(dx, dy)
        val boxes=targets(true)
        if (boxes.isEmpty() || (PadTargets.frame.modal && boxes.none { it.kind=="power" })) { reset(); PadTargets.nativeFocus=true; return false }
        if (!claim(true)) return false
        byPad=true; vx=0f; vy=0f
        val b=PadTargets.step(boxes,focus,dx,dy) ?: return true
        select(b)
        return true
    }
    private fun upperDirection(dx: Int, dy: Int): Boolean {
        val boxes = targets(false)
        if (boxes.isEmpty()) { reset(); PadTargets.nativeFocus = true; return false }
        if (!claim(false)) return false
        val shown = byPad || outline != null
        byPad = true; vx = 0f; vy = 0f
        if (shown && boxes.any { it.id == focus }) PadTargets.step(boxes, focus, dx, dy)?.let(::select) else selectStart(boxes)
        return true
    }
    private fun selectStart(boxes: List<PadBox>) {
        val start = PadTargets.frame.start
        (boxes.firstOrNull { it.id == start } ?: boxes.minWithOrNull(compareBy({ it.cy }, { it.cx })))?.let(::select)
    }
    private var hoverX = -1f
    private var hoverY = -1f
    fun motion(e:MotionEvent):Boolean {
        if (!e.isFromSource(InputDevice.SOURCE_CLASS_JOYSTICK)) return false
        fun axis(id:Int):Float {
            val a=e.getAxisValue(id)
            return sign(a)*((abs(a)-.17f)/.83f).coerceIn(0f,1f).pow(1.5f)
        }
        val ax=axis(MotionEvent.AXIS_X); val ay=axis(MotionEvent.AXIS_Y)
        if(ax==0f && ay==0f) { vx=0f; vy=0f; nextRoomStep=0L; return false }
        syncAim()
        val deckUp = surface(true)?.isAttachedToWindow == true
        if(!pressed && !claim(aim != PadAim.NONE || lowerFree && deckUp || PadTargets.frame.modal && surface(true)!=null)) return false
        if(pressed && view==null) return false
        val snapToRoom = lower && aim == PadAim.ROOM
        byPad=snapToRoom; vx=ax; vy=ay; stickMoved=true
        if (snapToRoom && !pressed && nextRoomStep == 0L) stepRoom(SystemClock.uptimeMillis())
        return true
    }
    /**
     * L3: move the cursor to the other screen, where it resumes from its last spot there. On the lower screen the
     * left stick then moves it freely (crew aboard the enemy ship, the ability row) until L3 is pressed again. While
     * a weapon or system is being aimed the cursor stays on the lower screen.
     */
    fun swapScreen(): Boolean {
        if (pressed) return true
        syncAim()
        val toLower = !(view != null && lower)
        if (toLower && surface(true)?.isAttachedToWindow != true) return false
        if (!toLower && aim != PadAim.NONE) return true
        if (PadTargets.frame.modal || !PadTargets.frame.flight) return false
        lowerFree = toLower
        if (!claim(toLower)) return false
        byPad = false; vx = 0f; vy = 0f; nextRoomStep = 0L
        marker?.invalidate()
        return true
    }
    private fun stepRoom(now: Long) {
        val horizontal = abs(vx) >= abs(vy)
        val dx = if (horizontal) sign(vx).toInt() else 0
        val dy = if (horizontal) 0 else sign(vy).toInt()
        PadTargets.step(targets(true),focus,dx,dy)?.let(::select)
        nextRoomStep = now + if (nextRoomStep == 0L) 260 else 130
    }
    private val tick=object:Runnable {
        override fun run() {
            host?.postOnAnimation(this) ?: return
            val frame = PadTargets.frame
            if (view != null && (view?.isAttachedToWindow != true || owner !== frame.owner)) {
                // a screen that opened over another one takes the D-pad's highlight along
                val follow = byPad && !lower && frame.upper
                reset()
                PadTargets.nativeFocus = true
                val boxes = if (follow) targets(false) else emptyList()
                if (boxes.isNotEmpty() && claim(false)) { byPad = true; selectStart(boxes) }
            }
            syncAim()
            if (view == null && frame.flight && !frame.modal) {
                if (!claim((aim != PadAim.NONE || lower) && surface(true)?.isAttachedToWindow == true)) return
            }
            val v=view ?: return
            val now=SystemClock.uptimeMillis()
            val dt=(now-last).coerceIn(0,40)/1000f; last=now
            val previousX=x
            val previousY=y
            val previousOutline=outline
            val area=bounds(v)
            if (lower && aim == PadAim.ROOM && !pressed && (vx!=0f || vy!=0f) && now>=nextRoomStep) stepRoom(now)
            val boxes=targets(lower)
            val freeBeam = lower && aim == PadAim.BEAM
            if(byPad) {
                outline=boxes.find { it.id==focus }
                if (outline == null && lower && aim == PadAim.ROOM) {
                    boxes.minByOrNull { hypot(x-it.cx,y-it.cy) }?.let(::select)
                }
                // the button is gone (another page, another ship): the nearest one takes over
                if (outline == null && !lower && frame.upper && !pressed) boxes.minByOrNull { hypot(x-it.cx,y-it.cy) }?.let(::select)
                outline?.let { x=it.cx; y=it.cy }
            } else {
                val moving=vx!=0f || vy!=0f
                val speed=area.width()*dt*.85f*settings().speed
                val nx=x+vx*speed; val ny=y+vy*speed
                val radius=area.height()*.052f
                val b=if (freeBeam) null else boxes.minByOrNull { hypot(nx-it.cx,ny-it.cy) }
                val proximity=if(b==null) 0f else (1f-hypot(nx-b.cx,ny-b.cy)/max(radius,1f)).coerceIn(0f,1f)
                val pull=if(moving && !pressed) proximity*dt*5f else 0f
                x=(nx+(b?.let { it.cx-nx } ?: 0f)*pull).coerceIn(area.left.toFloat(),max(area.left,area.right-1).toFloat())
                y=(ny+(b?.let { it.cy-ny } ?: 0f)*pull).coerceIn(area.top.toFloat(),max(area.top,area.bottom-1).toFloat())
                outline=if (freeBeam) null else {
                    boxes.filter { it.contains(x,y) }.minByOrNull { it.w*it.h }
                        ?: b?.takeIf { hypot(x-it.cx,y-it.cy)<radius*.34f }
                }
                focus=outline?.id
            }
            val moved=x!=previousX || y!=previousY
            if(nativeDown && moved) touch(MotionEvent.ACTION_MOVE,x,y)
            val current=outline
            if (moved || current?.x!=previousOutline?.x || current?.y!=previousOutline?.y ||
                current?.w!=previousOutline?.w || current?.h!=previousOutline?.h) marker?.invalidate()
            if (frame.upper && !lower && !pressed && (x != hoverX || y != hoverY)) { hoverX = x; hoverY = y; hover(x, y) }
        }
    }
    fun key(e:KeyEvent):Boolean {
        val right = e.keyCode == KeyEvent.KEYCODE_BUTTON_A
        val left = e.keyCode == KeyEvent.KEYCODE_BUTTON_B || e.keyCode == KeyEvent.KEYCODE_DPAD_CENTER
        if (!right && !left) return false
        // while an R1 sub-selection is open, A belongs to it (ThorPad turns it into SYSTEM_CANCEL)
        if (right && PadTargets.subMenu && !rightPressed) return false
        // the title screen and the hangar have no right-click: B backs out
        if (right && !rightPressed && !PadTargets.frame.flight && !PadTargets.frame.modal) return false
        if (e.action == KeyEvent.ACTION_DOWN) syncAim()
        // Between fights, A with nothing focused (the pointer unmoved, no D-pad focus) presses the deck's Jump
        // (Claude, 2026-12-16): after an event's last Continue it used to click the middle of the player's ship.
        if (left && e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0 && !pressed && aim == PadAim.NONE &&
            PadTargets.frame.flight && !PadTargets.frame.modal && !stickMoved && outline == null && !byPad &&
            (view == null || !lower)) {
            targets(true).firstOrNull { it.id.startsWith("deck-") }?.let { jump ->
                if (claim(true)) { byPad = true; select(jump) }
            }
        }
        if (view == null) {
            if (e.action != KeyEvent.ACTION_DOWN || !PadTargets.frame.flight || PadTargets.frame.modal ||
                !claim(aim != PadAim.NONE || lowerFree && surface(true)?.isAttachedToWindow == true)) return false
        }
        if(owner!==PadTargets.frame.owner) { reset(); return false }
        if (right) {
            if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0 && !rightPressed) {
                rightPressed = true
                if (!pressed) rightClick(lower, x, y)
            } else if (e.action == KeyEvent.ACTION_UP) {
                rightPressed = false
            }
            return true
        }
        if(e.action==KeyEvent.ACTION_DOWN && e.repeatCount==0 && !pressed) {
            if (lower && aim == PadAim.ROOM && outline == null) return true
            leftKey = e.keyCode
            pressed=true; start=SystemClock.uptimeMillis(); sx=x; sy=y
            pressedBox=if (lower && aim == PadAim.BEAM) null else outline
            crewDrag=!lower && PadTargets.frame.selectCrew != null &&
                (outline==null || outline?.kind in listOf("crew","room","door"))
            if (!crewDrag && pressedBox?.command == null && (!byPad || pressedBox != null || aim == PadAim.BEAM)) {
                nativeDown = true
                touch(MotionEvent.ACTION_DOWN, pressedBox?.cx ?: sx, pressedBox?.cy ?: sy)
            }
            marker?.invalidate()
        } else if(e.action==KeyEvent.ACTION_UP && pressed && leftKey == e.keyCode) {
            val b=pressedBox
            if(nativeDown) {
                val still = x == sx && y == sy
                touch(if(e.isCanceled) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP,
                    if (still) b?.cx ?: x else x, if (still) b?.cy ?: y else y)
            }
            else if(!e.isCanceled) {
                val dragged = crewDrag && hypot(x-sx,y-sy) >= ViewConfiguration.get(view!!.context).scaledTouchSlop
                // One button for crew: drag box-selects, a crew box selects, a room (listed while crew are
                // selected) runs its command, which moves the selected crew there.
                if(dragged) {
                    val ids=geometry(false).filter { it.kind=="crew" &&
                        it.cx in min(sx,x)..max(sx,x) && it.cy in min(sy,y)..max(sy,y) }.map {it.id}.toSet()
                    val scene=owner
                    postGame { PadTargets.frame.takeIf {it.owner===scene}?.selectCrew?.invoke(ids) }
                } else if(b?.command!=null) command(b.id,true)
                else if(!byPad || b!=null) {
                    val px=b?.cx ?: sx; val py=b?.cy ?: sy
                    touch(MotionEvent.ACTION_DOWN,px,py); touch(MotionEvent.ACTION_UP,px,py)
                }
            }
            pressed=false; crewDrag=false; nativeDown=false
            leftKey=KeyEvent.KEYCODE_UNKNOWN
            marker?.invalidate()
        }
        return true
    }
}
