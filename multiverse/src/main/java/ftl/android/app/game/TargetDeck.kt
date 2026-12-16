package ftl.android.app.game

import android.app.Presentation
import android.content.Context
import android.graphics.*
import android.os.*
import android.text.TextUtils
import android.view.*
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import ftl.browser.BrowserEngine
import mv.xyz.znix.xftl.game.HostileShipUI
import mv.xyz.znix.xftl.game.InGameState
import mv.xyz.znix.xftl.game.PlayerShipUI

internal class TargetDeck(private val owner: MultiverseActivity,display: Display,private val game: GameView,private val renderer: GameRenderer): Presentation(owner,display) {
    private val handler=Handler(Looper.getMainLooper())
    private var live=false
    private var image: Bitmap?=null
    private var spare: Bitmap?=null
    private var console:GameRenderer.Console?=null
    private var windowBox:Rect?=null
    private val multiverseLogo by lazy {
        ftl.android.GameFiles.current().read("img/main_menus/main_base2_hyperspace.png")?.let { bytes ->
            BitmapFactory.decodeByteArray(bytes,0,bytes.size)?.let { title ->
                val src=Rect(title.width*839/1280,title.height*12/720,title.width*1238/1280,title.height*259/720)
                Bitmap.createBitmap(title,src.left,src.top,src.width(),src.height()).copy(Bitmap.Config.ARGB_8888,true).also { logo ->
                    val pixels=IntArray(logo.width*logo.height)
                    logo.getPixels(pixels,0,logo.width,0,0,logo.width,logo.height)
                    for(i in pixels.indices) {
                        val alpha=((Color.blue(pixels[i])-42)*4).coerceIn(0,255)
                        pixels[i]=(pixels[i] and 0xffffff) or (alpha shl 24)
                    }
                    logo.setPixels(pixels,0,logo.width,0,0,logo.width,logo.height)
                    title.recycle()
                }
            }
        }
    }
    private var inspector:Rect?=null
    private val inspectDest=RectF()
    private var anchorX=.5f
    private var tip:Rect?=null
    private val pressPaint=Paint(Paint.ANTI_ALIAS_FLAG)
    private var anchorY=1f
    private var targeting: PlayerShipUI.DeckTargeting? = null
    private var aimRoom: RectF? = null
    private var aimPoint: PointF? = null
    private var page=0
    private var hull: Rect?=null
    private var combatReadouts: HostileShipUI.DeckReadouts? = null
    /** The other ship is not hostile: drawn narrower, with the travel buttons beside it. */
    private var peaceful = false
    private val ink=Paint().apply { isFilterBitmap=false }
    /** [clamp] (game pixels): a tap anywhere in [box] lands inside it, so a small button can own a big cell. */
    private data class Region(val box: RectF,val inverse: Matrix,val enemy: Boolean,val clamp: RectF?=null) {
        fun toGame(xy: FloatArray) {
            inverse.mapPoints(xy)
            // well inside the art: a button's outline and glow are not part of its hit box
            clamp?.let {
                val ix=minOf(8f,it.width()*.2f); val iy=minOf(8f,it.height()*.2f)
                xy[0]=xy[0].coerceIn(it.left+ix,it.right-ix); xy[1]=xy[1].coerceIn(it.top+iy,it.bottom-iy)
            }
        }
    }
    private val areas=mutableListOf<Region>()
    private var gesture: Region?=null
    private var targetingGesture: PlayerShipUI.DeckTargeting? = null
    private var gesturePointer = -1
    private var gesturePage=0
    private val tick=Runnable { capture() }
    internal fun padBoxes(): List<ftl.android.app.game.PadBox> {
        val frame=ftl.android.app.game.PadTargets.frame
        if (!frame.flight && !frame.modal) return emptyList()
        val result=ArrayList<ftl.android.app.game.PadBox>()
        for (b in frame.boxes) {
            if (b.kind in listOf("door","crew","room")) continue
            val box=android.graphics.RectF(b.x,b.y,b.x+b.w,b.y+b.h)
            val region=areas.lastOrNull { region ->
                if (region.enemy != (b.kind=="enemy" || b.kind=="boarder")) false else {
                    val dst=android.graphics.RectF(box)
                    val matrix=Matrix()
                    region.inverse.invert(matrix)
                    matrix.mapRect(dst)
                    region.box.contains(dst.centerX(),dst.centerY())
                }
            } ?: continue
            val matrix=Matrix()
            region.inverse.invert(matrix)
            matrix.mapRect(box)
            if (!box.intersect(region.box)) continue
            result.add(b.copy(x=box.left,y=box.top,w=box.width(),h=box.height()))
        }
        // the ability row: B presses it like a tap (see abilityTouch)
        for ((id, r) in abilityRects) result.add(ftl.android.app.game.PadBox(id, r.left, r.top, r.width(), r.height(), "ability"))
        if (!frame.modal) for (b in padDeckButtons)
            result.add(ftl.android.app.game.PadBox("deck-${b.text}", b.left.toFloat(), b.top.toFloat(), b.width.toFloat(), b.height.toFloat(), "button"))
        return result
    }

    // ---- THOR-PERSONAL: crew ability row (Hyperspace powers), drawn on the lower screen in flight ----
    private val abilityRects = ArrayList<Pair<String, RectF>>()
    private var abilityPress: String? = null
    private val abilityPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Lays out and draws one button per ability inside [band] (screen pixels), left to right. */
    private fun drawAbilities(c: Canvas, band: RectF, list: List<PadAbility>) {
        abilityRects.clear()
        if (list.isEmpty()) return
        val gap = band.height() * .12f
        val p = abilityPaint
        fun title(a: PadAbility) = if (a.charges != null) "${a.crew}  ${a.charges}" else a.crew
        // As wide as the names need; when the row is too long, the widest give way first.
        val widths = FloatArray(list.size) { i ->
            p.typeface = Typeface.DEFAULT_BOLD
            p.textSize = band.height() * .34f
            val label = p.measureText(list[i].label)
            p.typeface = Typeface.DEFAULT
            p.textSize = band.height() * .27f
            maxOf(maxOf(label, p.measureText(title(list[i]))) / .9f, band.height() * .9f)
        }
        val room = band.width() - gap * (list.size - 1)
        var most = room
        if (widths.sum() > room) {
            var left = room
            for ((taken, w) in widths.sorted().withIndex()) {
                most = left / (list.size - taken)
                if (w > most) break
                left -= w
            }
        }
        var x = band.left
        list.forEachIndexed { i, a ->
            val w = minOf(widths[i], most)
            val r = RectF(x, band.top, x + w, band.bottom)
            x += w + gap
            abilityRects += a.id to r
            val radius = band.height() * .12f
            p.style = Paint.Style.FILL
            p.color = 0xf01b303a.toInt()
            c.drawRoundRect(r, radius, radius, p)
            // cooldown (or a running power) fills from the bottom
            if (!a.ready || a.active) {
                p.color = if (a.active) 0x66ffd75a else 0x5590a4a8
                c.save(); c.clipRect(r.left, r.bottom - r.height() * a.fill, r.right, r.bottom)
                c.drawRoundRect(r, radius, radius, p); c.restore()
            }
            p.style = Paint.Style.STROKE
            p.strokeWidth = band.height() * .06f
            p.color = when { a.active -> 0xffffd75a.toInt(); a.ready -> 0xff7cef98.toInt(); else -> 0xff6c7f84.toInt() }
            c.drawRoundRect(r, radius, radius, p)
            p.style = Paint.Style.FILL
            p.textAlign = Paint.Align.CENTER
            p.typeface = Typeface.DEFAULT
            p.textSize = band.height() * .27f
            p.color = 0xffb9c9cc.toInt()
            c.drawText(TextUtils.ellipsize(title(a), android.text.TextPaint(p), r.width() * .92f, TextUtils.TruncateAt.END).toString(),
                r.centerX(), r.top + band.height() * .36f, p)
            p.typeface = Typeface.DEFAULT_BOLD
            p.textSize = band.height() * .34f
            p.color = if (a.ready || a.active) 0xffffffff.toInt() else 0xff9aaaae.toInt()
            c.drawText(TextUtils.ellipsize(a.label, android.text.TextPaint(p), r.width() * .92f, TextUtils.TruncateAt.END).toString(),
                r.centerX(), r.top + band.height() * .8f, p)
        }
    }

    /** A tap (or the controller's B) on an ability button uses that power on the game thread. */
    private fun abilityTouch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                abilityPress = abilityRects.firstOrNull { it.second.contains(e.x, e.y) }?.first
                return abilityPress != null
            }
            MotionEvent.ACTION_UP -> {
                val id = abilityPress ?: return false
                abilityPress = null
                if (abilityRects.any { it.first == id && it.second.contains(e.x, e.y) }) renderer.events.add(Runnable {
                    PadTargets.abilities.firstOrNull { it.id == id }?.takeIf { it.ready }?.use?.invoke()
                })
                return true
            }
            MotionEvent.ACTION_CANCEL -> { val had = abilityPress != null; abilityPress = null; return had }
        }
        return abilityPress != null
    }
    // ---- THOR-PERSONAL (Claude, 2026-12-02): trim a captured button to the pixels actually drawn in it ----
    private val trimCache = HashMap<Rect, Rect>()
    private var trimRow = IntArray(0)

    /** [src] (game pixels) cut to the area with visible art; grows only, so a changing label does not jitter. */
    private fun trimmed(bitmap: Bitmap, src: Rect): Rect {
        if (src.isEmpty) return src
        val sx = bitmap.width / 2560f; val sy = bitmap.height / 720f
        val l = (src.left * sx).toInt().coerceIn(0, bitmap.width - 1)
        val t = (src.top * sy).toInt().coerceIn(0, bitmap.height - 1)
        val r = (src.right * sx).toInt().coerceIn(l + 1, bitmap.width)
        val b = (src.bottom * sy).toInt().coerceIn(t + 1, bitmap.height)
        val w = r - l
        if (trimRow.size < w) trimRow = IntArray(w)
        var minX = Int.MAX_VALUE; var minY = Int.MAX_VALUE; var maxX = -1; var maxY = -1
        for (y in t until b) {
            bitmap.getPixels(trimRow, 0, w, l, y, w, 1)
            for (x in 0 until w) {
                val p = trimRow[x]
                if (((p shr 16) and 255) > 48 || ((p shr 8) and 255) > 48 || (p and 255) > 48) {
                    if (x < minX) minX = x; if (x > maxX) maxX = x
                    if (y < minY) minY = y; if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < 0) return trimCache[src] ?: src
        val found = Rect(Math.floor((l + minX) / sx.toDouble()).toInt() - 1, Math.floor(minY / sy.toDouble()).toInt() - 1,
            Math.ceil((l + maxX + 1) / sx.toDouble()).toInt() + 1, Math.ceil((maxY + 1) / sy.toDouble()).toInt() + 1)
        found.intersect(src)
        val key = Rect(src)
        val grown = trimCache[key]?.let { Rect(it).apply { union(found) } } ?: found
        if (trimCache.size > 64) trimCache.clear()
        trimCache[key] = grown
        return grown
    }

    internal val pointerSurface: View get() = panel
    internal fun controllerRightClick(x: Float, y: Float) {
        val region = areas.lastOrNull { it.box.contains(x, y) }
            ?: areas.lastOrNull { it.enemy && PadTargets.frame.aim != PadAim.NONE } ?: return
        val point = floatArrayOf(x, y)
        region.toGame(point)
        renderer.controllerRightClick(point[0].toInt(), point[1].toInt())
    }

    private val panel=object:View(this.context) {
        override fun onDraw(c:Canvas) {
            val jump=renderer.jumpProgress
            if (jump>=0f || capturedJump>=0f) {
                areas.clear();inspectDest.setEmpty()
                jumpStars.draw(c,width,height,if(jump>=0f) jump else capturedJump)
                postInvalidateOnAnimation()
                return
            }
            abilityRects.clear()
            val bitmap=image ?: return
            val abilities = if (page in 1..2) PadTargets.abilities else emptyList()
            fun pixels(src: Rect): Rect {
                val sx=bitmap.width/2560f
                val sy=bitmap.height/720f
                return Rect(Math.round(src.left*sx),Math.round(src.top*sy),Math.round(src.right*sx),Math.round(src.bottom*sy))
            }
            areas.clear()
            c.drawBitmap(starBack,null,Rect(0,0,width,height),null)
            fun draw(src:Rect,l:Float,t:Float,r:Float,b:Float,active:Boolean=true,enemy:Boolean=false,alignX:Float=.5f,wholeCell:Boolean=false,stretch:Float=1f) {
                if(src.isEmpty)return
                val dest=RectF(l*width,t*height,r*width,b*height)
                val matrix = if (enemy) ThorShipLayout.target(src, dest) else Matrix().apply {
                    // uniform fit, then either axis up to [stretch] times longer where the cell has room
                    val s=minOf(dest.width()/src.width(),dest.height()/src.height())
                    val sx=minOf(dest.width()/src.width(),s*stretch)
                    val sy=minOf(dest.height()/src.height(),s*stretch)
                    setScale(sx,sy)
                    postTranslate(dest.centerX()-src.exactCenterX()*sx,dest.centerY()-src.exactCenterY()*sy)
                }
                val actual=RectF(src);matrix.mapRect(actual)
                if (alignX != .5f) {
                    val shift = dest.left + (dest.width() - actual.width()) * alignX - actual.left
                    matrix.postTranslate(shift, 0f)
                    actual.offset(shift, 0f)
                }
                val art = if (enemy) Rect(0, 0, 720, 720) else src
                c.save()
                // The enemy is not clipped to its cell (Claude, 2026-12-15): the ship fills the cell and its shield
                // bubble reaches past it, which a clip cut off flat at the top and bottom. The layer is transparent
                // around the ship, and the readouts, abilities and buttons are drawn over it afterwards.
                c.concat(matrix)
                if (page == 3) inspector?.let { c.clipOutRect(it) }
                c.drawBitmap(bitmap, pixels(art), RectF(art), if (page in 1..2) consoleInk else ink)
                c.restore()
                if (active) areas.add(if (wholeCell) Region(dest, Matrix().also { matrix.invert(it) }, enemy, RectF(src))
                    else Region(actual, Matrix().also { matrix.invert(it) }, enemy))
            }
            inspectDest.setEmpty()
            when(page) {
                // Between fights (Claude, 2026-12-15): the upper screen already shows the whole HUD, so the lower
                // screen no longer repeats its panels, zoomed. It looks like a fight: the starfield, the pause button,
                // the clock and the crew abilities; Jump, Ship, Store and Menu are buttons on top (updateDeckButtons).
                1 -> drawAbilities(c, RectF(width*.025f,height*.802f,width*.975f,height*.868f), abilities)
                2 -> {
                    val readouts = combatReadouts
                    hull?.let { draw(it,.015f,.16f,if (peaceful) .775f else .985f,if (abilities.isEmpty()) .87f else .795f,enemy=true) }
                    drawAbilities(c, RectF(width*.025f,height*.802f,width*.975f,height*.868f), abilities)
                    readouts?.let {
                        draw(it.vitals,.27f,.004f,if (targeting == null) .79f else .675f,.156f,active=false,alignX=0f)
                        draw(it.status,.79f,.005f,.988f,.058f,active=false,alignX=1f)
                        it.systems?.let { systems ->
                            draw(systems,.025f,.875f,.75f,.985f,active=false,alignX=0f)
                        }
                    }
                }
                3 -> {
                    draw(windowBox ?: Rect(0,0,1280,720),0f,0f,1f,1f)
                    inspector?.takeIf { !it.isEmpty }?.let { src ->
                        val k=minOf(width*.51f/src.width(),height*.87f/src.height())
                        val w=k*src.width();val h=k*src.height()
                        val l=if(anchorX>.5f) width*.015f else width*.985f-w
                        inspectDest.set(l,(height-h)/2,l+w,(height+h)/2)
                        c.drawBitmap(bitmap,pixels(src),inspectDest,ink)
                    }
                }
                5 -> {
                    multiverseLogo?.let { logo ->
                        val k=minOf(width*.62f/logo.width,height*.34f/logo.height)
                        val w=logo.width*k;val h=logo.height*k
                        val cy=height*.21f
                        c.drawBitmap(logo,null,RectF((width-w)/2,cy-h/2,(width+w)/2,cy+h/2),ink)
                    }
                    // the options panel's plate (buttons are views on top of it)
                    pressPaint.style=Paint.Style.FILL; pressPaint.color=0xcc0d1a20.toInt()
                    val plate=RectF(width*.06f,height*.415f,width*.94f,height*.965f)
                    c.drawRoundRect(plate,width*.012f,width*.012f,pressPaint)
                    pressPaint.style=Paint.Style.STROKE; pressPaint.strokeWidth=width*.003f; pressPaint.color=0xff9cb8bc.toInt()
                    c.drawRoundRect(plate,width*.012f,width*.012f,pressPaint)
                    pressPaint.style=Paint.Style.FILL; pressPaint.color=0xffbcd9d6.toInt(); pressPaint.textSize=height*.034f
                    pressPaint.textAlign=Paint.Align.CENTER
                    c.drawText("OPTIONS",width/2f,height*.47f,pressPaint)
                    pressPaint.textAlign=Paint.Align.LEFT
                }
                4 -> draw(Rect(180,158,1100,562),0f,0f,1f,1f,false)
                else -> draw(Rect(0,0,1280,720),0f,0f,1f,1f)
            }
            if (page == 2) {
                val room = aimRoom
                val point = aimPoint
                pressPaint.style = Paint.Style.STROKE
                for (outer in listOf(true, false)) {
                    pressPaint.strokeWidth = width * if (outer) .005f else .0025f
                    pressPaint.color = if (outer) Color.BLACK else 0xffffcf66.toInt()
                    room?.let { c.drawRect(it, pressPaint) }
                    if (point != null) {
                        val size = width * .013f
                        c.drawCircle(point.x, point.y, size, pressPaint)
                        c.drawLine(point.x - size / 2, point.y, point.x + size / 2, point.y, pressPaint)
                        c.drawLine(point.x, point.y - size / 2, point.x, point.y + size / 2, pressPaint)
                    }
                }
                pressPaint.style = Paint.Style.FILL
            }
            tip?.takeIf { !it.isEmpty }?.let { src ->
                val k=minOf(width*.91f/src.width(),height*.48f/src.height(),width/620f)
                val w=k*src.width();val h=k*src.height()
                val top = if (page in 1..2) {
                    if (anchorY > .5f) height * .16f else height * .865f - h
                } else if (anchorY > .5f) height * .02f else height * .98f - h
                val tipPixels=Rect(src).apply { offset(1280,0) }
                c.drawBitmap(bitmap,pixels(tipPixels),RectF((width-w)/2,top,(width+w)/2,top+h),ink)
            }
        }
        override fun onTouchEvent(e:MotionEvent):Boolean {
            if (renderer.jumpProgress >= 0f || capturedJump >= 0f || e.actionMasked == MotionEvent.ACTION_CANCEL) {
                clearGesture()
                return true
            }
            if (abilityTouch(e)) return true
            if (deckButtonTouch(e)) return true
            val action = when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> 1
                MotionEvent.ACTION_MOVE -> 2
                MotionEvent.ACTION_UP -> 3
                MotionEvent.ACTION_POINTER_UP -> {
                    if (e.getPointerId(e.actionIndex) == gesturePointer) clearGesture()
                    return true
                }
                else -> return true
            }
            if (action == 1) {
                clearGesture()
                if (inspectDest.contains(e.x, e.y)) return true
                anchorX = e.x / width
                anchorY = e.y / height
                gesturePage = page
                gesture = areas.lastOrNull { it.box.contains(e.x, e.y) }
                gesturePointer = e.getPointerId(0)
                if (gesture?.enemy == true) {
                    val controller = e.isFromSource(InputDevice.SOURCE_GAMEPAD)
                    targetingGesture = targeting?.takeUnless { controller && it.boarders.isNotEmpty() }
                }
            }
            val target=gesture ?: return true
            val pointer = e.findPointerIndex(gesturePointer)
            if (pointer < 0) {
                clearGesture()
                return true
            }
            val x = e.getX(pointer)
            val y = e.getY(pointer)
            val xy = floatArrayOf(x, y)
            target.toGame(xy)
            val gameX = kotlin.math.floor(xy[0]).toInt()
            val gameY = kotlin.math.floor(xy[1]).toInt()
            val expected=gesturePage
            if (target.enemy) {
                val session = targetingGesture
                val room = session?.rooms?.firstOrNull { it.contains(gameX, gameY) }
                if (action < 3) {
                    val forward = Matrix()
                    aimRoom = room?.let { RectF(it).also { box ->
                        if (target.inverse.invert(forward)) forward.mapRect(box)
                    } }
                    aimPoint = when {
                        session?.beam == true && (action == 2 || room != null) && target.box.contains(x, y) -> PointF(x, y)
                        aimRoom != null -> PointF(aimRoom!!.centerX(), aimRoom!!.centerY())
                        else -> null
                    }
                }
                if (session != null && (session.beam || action == 3 && room != null)) {
                    queueTarget(session, action, gameX, gameY)
                }
            } else {
                renderer.events.add(Runnable {
                    if (BrowserEngine.deckPage() == expected) BrowserEngine.deckInput(action, gameX, gameY, false)
                })
            }
            if (action == 3) clearGesture(cancel = false) else invalidate()
            return true
        }
    }

    private fun queueTarget(session: PlayerShipUI.DeckTargeting, action: Int, x: Int, y: Int) {
        renderer.events.add(Runnable {
            val state = BrowserEngine.getGame()?.currentState as? InGameState
            if (state?.shipUI === session.ui) session.ui.applyDeckTargeting(session, action, x, y)
        })
    }

    private fun clearGesture(cancel: Boolean = true) {
        val session = targetingGesture
        if (cancel && session?.beam == true) queueTarget(session, 4, 0, 0)
        if (cancel && gesture?.enemy == false) {
            val expected = gesturePage
            renderer.events.add(Runnable { if (BrowserEngine.deckPage() == expected) BrowserEngine.deckInput(4, 0, 0, false) })
        }
        gesture = null
        targetingGesture = null
        gesturePointer = -1
        aimRoom = null
        aimPoint = null
        panel.invalidate()
    }

    /** What each deck button does, without the touch bookkeeping a finger needs (the D-pad presses them too). */
    private val deckActions = HashMap<View, () -> Unit>()

    private fun deckButton(label: String, action: (InGameState, Int) -> Unit) = Button(context).apply {
        visibility = View.GONE
        text = label
        textSize = 16f
        isFocusable = false
        setTextColor(0xffe5f5f1.toInt())
        setPadding(0, 0, 0, 0)
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(0xff1b303a.toInt())
            setStroke((2 * resources.displayMetrics.density).toInt(), 0xff9cb8bc.toInt())
            cornerRadius = 6 * resources.displayMetrics.density
        }
        val run = {
            game.queueEvent {
                val state = BrowserEngine.getGame()?.currentState as? InGameState
                val currentPage = BrowserEngine.deckPage()
                if (state != null && currentPage in 1..2 && renderer.jumpProgress < 0f) {
                    action(state, currentPage)
                }
            }
        }
        deckActions[this] = run
        setOnClickListener {
            owner.controllerTouchInput()
            run()
        }
    }

    /** Between fights the D-pad reaches Jump, Ship and Store too (Claude, 2026-12-16); before, the map needed the
     *  cursor on the upper screen's small FTL button. */
    private val padDeckButtons get() = listOf(jumpButton, shipButton, storeButton).filter { it.visibility == View.VISIBLE && it.width > 0 }
    private var deckPress: View? = null

    /** The pad pointer's press on a deck button (a finger reaches the button itself). */
    private fun deckButtonTouch(e: MotionEvent): Boolean {
        if (!e.isFromSource(InputDevice.SOURCE_GAMEPAD)) return false
        fun hit() = padDeckButtons.firstOrNull { e.x >= it.left && e.x < it.right && e.y >= it.top && e.y < it.bottom }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { deckPress = hit(); deckPress?.isPressed = true; return deckPress != null }
            MotionEvent.ACTION_UP -> {
                val b = deckPress ?: return false
                deckPress = null
                b.isPressed = false
                if (hit() === b) deckActions[b]?.invoke()
                return true
            }
            MotionEvent.ACTION_CANCEL -> { val had = deckPress; deckPress = null; had?.isPressed = false; return had != null }
        }
        return deckPress != null
    }
    private val pauseButton = deckButton("Pause") { state, _ -> state.toggleQuickPause() }
    private val menuButton = deckButton("Menu") { state, page ->
        if (page in 1..2 && !state.shipUI.thorAiming()) state.shipUI.showPauseWindow()
    }
    // with a ship here that is not hostile too (page 2): a store's trader, a neutral event ship
    private val jumpButton = deckButton("Jump") { state, page -> if (page == 1 || !state.isEnemyHostile) state.shipUI.openJumpMap() }.apply { textSize = 30f }
    private val shipButton = deckButton("Ship") { state, page -> if (page == 1 || !state.isEnemyHostile) state.shipUI.openUpgrades() }
    private val storeButton = deckButton("Store") { state, page -> if (page == 1 || !state.isEnemyHostile) state.shipUI.openStore() }
    private val travelButtons get() = listOf(jumpButton, shipButton, storeButton)
    private val cancelButton = deckButton("Cancel aim") { state, page ->
        if (page == 2) state.shipUI.cancelDeckTargeting()
    }
    /** Title-screen options (Claude, 2026-12-03): what the launcher's menu offered, shown only on the title page. */
    private fun titleButton(label: String, action: (Button) -> Unit): Button = Button(context).apply {
        visibility = View.GONE
        text = label
        textSize = 17f
        isAllCaps = false
        isFocusable = false
        setTextColor(0xffe5f5f1.toInt())
        setPadding(0, 0, 0, 0)
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(0xff1b303a.toInt())
            setStroke((2 * resources.displayMetrics.density).toInt(), 0xff9cb8bc.toInt())
            cornerRadius = 6 * resources.displayMetrics.density
        }
        setOnClickListener { owner.controllerTouchInput(); action(this) }
    }
    private fun autoPauseLabel() = "Combat auto-pause: " + if (renderer.combatAutoPause) "On" else "Off"
    private val titleOptions = listOf(
        titleButton("Mod add-ons") { owner.toAddonPicker() },
        titleButton("Controller cursor") { owner.openCursorSettings() },
        titleButton(autoPauseLabel()) { b ->
            val on = !renderer.combatAutoPause
            renderer.combatAutoPause = on
            CombatStartPause.setEnabled(context, on)
            b.text = autoPauseLabel()
        },
        titleButton("Controller bindings") { showBindings(true) },
        titleButton("Saves and backups") { showSaves(true) },
        titleButton("Launcher (vanilla, ftl.dat)") { owner.toLauncher() },
    )
    // ---- THOR-PERSONAL (Claude, 2026-12-15): Saves screen. Lists SaveBackups' copies; a save is restored on a second tap. ----
    private val savesList = android.widget.LinearLayout(context).apply { orientation = android.widget.LinearLayout.VERTICAL }
    private val savesView = android.widget.ScrollView(context).apply {
        visibility = View.GONE
        setBackgroundColor(0xf20d1a20.toInt())
        isVerticalScrollBarEnabled = true
        addView(savesList, FrameLayout.LayoutParams(-1, -2))
    }
    private var armedSave: SaveBackups.Entry? = null
    private fun saveRow(text: CharSequence, height: Int, action: (Button) -> Unit) = Button(context).apply {
        this.text = text
        textSize = 14f
        isAllCaps = false
        isFocusable = false
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        val d = resources.displayMetrics.density
        setPadding((14 * d).toInt(), 0, (14 * d).toInt(), 0)
        setTextColor(0xffe5f5f1.toInt())
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(0xff1b303a.toInt())
            setStroke((2 * d).toInt(), 0xff9cb8bc.toInt())
            cornerRadius = 6 * d
        }
        layoutParams = android.widget.LinearLayout.LayoutParams(-1, (height * d).toInt()).apply { setMargins(0, (6 * d).toInt(), 0, 0) }
        setOnClickListener { owner.controllerTouchInput(); action(this) }
    }
    private fun fillSaves() {
        savesList.removeAllViews()
        val d = resources.displayMetrics.density
        val pad = (14 * d).toInt()
        savesList.setPadding(pad, pad, pad, pad)
        savesList.addView(TextView(context).apply {
            textSize = 14f
            setTextColor(0xffe5f5f1.toInt())
            text = "Saves and backups\n\nA copy of your run and profile is kept every time the game saves, and before a run is " +
                "deleted. Tap a save twice to restore it; the game restarts with it, and what it replaces is kept as a copy."
        })
        savesList.addView(saveRow("Close", 52) { showSaves(false) })
        val entries = try { owner.saveEntries() } catch (e: Exception) { emptyList() }
        if (entries.isEmpty()) savesList.addView(TextView(context).apply { setTextColor(0xffffe3a5.toInt()); text = "\nNo copies yet." })
        for (entry in entries) {
            val label = android.text.SpannableStringBuilder(entry.title + "\n").apply {
                val start = length
                append(entry.detail)
                setSpan(android.text.style.ForegroundColorSpan(0xff9cb8bc.toInt()), start, length, 0)
            }
            savesList.addView(saveRow(label, 64) { b ->
                if (armedSave === entry) {
                    b.text = "Restoring…"
                    owner.restoreSave(entry)
                } else {
                    armedSave = entry
                    fillSavesArmed(b, entry)
                }
            })
        }
    }
    private fun fillSavesArmed(armed: Button, entry: SaveBackups.Entry) {
        // put the other rows back, then mark this one
        for (i in 0 until savesList.childCount) {
            val v = savesList.getChildAt(i)
            if (v is Button && v !== armed && v.tag != null) { v.text = v.tag as CharSequence; v.setTextColor(0xffe5f5f1.toInt()) }
        }
        if (armed.tag == null) armed.tag = armed.text
        armed.text = "Tap again to restore: " + entry.title
        armed.setTextColor(0xffffe3a5.toInt())
    }
    private fun showSaves(show: Boolean) {
        armedSave = null
        if (show) fillSaves()
        savesView.visibility = if (show) View.VISIBLE else View.GONE
        if (show) savesView.scrollTo(0, 0)
        for (b in titleOptions) if (b.visibility != View.GONE) b.visibility = if (show) View.INVISIBLE else View.VISIBLE
    }
    private val bindingsView = TextView(context).apply {
        visibility = View.GONE
        textSize = 14f
        setTextColor(0xffe5f5f1.toInt())
        setBackgroundColor(0xf20d1a20.toInt())
        val pad = (16 * resources.displayMetrics.density).toInt()
        setPadding(pad, pad, pad, pad)
        text = "Controller bindings   (tap to close)\n\n" + ThorPad.bindings.joinToString("\n\n")
        movementMethod = android.text.method.ScrollingMovementMethod()
        setOnClickListener { showBindings(false) }
    }
    private fun showBindings(show: Boolean) {
        bindingsView.visibility = if (show) View.VISIBLE else View.GONE
        if (show) bindingsView.scrollTo(0, 0)
        // buttons sit on a raised layer: hide them while the sheet is open
        for (b in titleOptions) if (b.visibility != View.GONE || !show) b.visibility = if (show) View.INVISIBLE else b.visibility
        if (!show) for (b in titleOptions) if (b.visibility == View.INVISIBLE) b.visibility = View.VISIBLE
    }
    private fun updateTitleOptions(page: Int, jump: Float) {
        val title = page == 5 && jump < 0f
        if (!title) { showBindings(false); if (savesView.visibility != View.GONE) showSaves(false) }
        val sheet = bindingsView.visibility == View.VISIBLE || savesView.visibility == View.VISIBLE
        for ((i, b) in titleOptions.withIndex()) {
            b.visibility = if (!title) View.GONE else if (sheet) View.INVISIBLE else View.VISIBLE
            if (!title) continue
            // two columns; an odd last button takes the full width
            val row = i / 2
            val last = i == titleOptions.lastIndex && titleOptions.size % 2 == 1
            val x = if (last) .1f else if (i % 2 == 0) .1f else .51f
            val w = if (last) .8f else .39f
            placeDeckControl(b, x, .5f + row * .148f, w, .118f)
        }
        if (title) placeDeckControl(bindingsView, .06f, .04f, .88f, .92f)
        if (title) placeDeckControl(savesView, .06f, .04f, .88f, .92f)
    }

    private val targetingHint = TextView(context).apply {
        visibility = View.GONE
        gravity = Gravity.CENTER
        textSize = 12f
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        setTextColor(0xffffe3a5.toInt())
        setBackgroundColor(0xe51b303a.toInt())
    }
    /** Clock and battery beside the pause button (Claude, 2026-12-15): the game hides the status bar on both screens. */
    private val statusLine = TextView(context).apply {
        visibility = View.GONE
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        textSize = 13f
        maxLines = 1
        isFocusable = false
        setTextColor(0xffb8c7c3.toInt())
        setShadowLayer(3f, 0f, 1f, 0xff000000.toInt())
    }
    private val statusTick = object : Runnable {
        override fun run() {
            val battery = context.getSystemService(BatteryManager::class.java)
            val level = battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            val charging = battery?.isCharging == true
            val time = android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date())
            val text = if (level in 0..100) "$time   ${if (charging) "⚡" else ""}$level%" else time
            if (statusLine.text != text) statusLine.text = text
            statusLine.setTextColor(if (level in 0..15 && !charging) 0xffff8a7a.toInt() else 0xffb8c7c3.toInt())
            handler.removeCallbacks(this)
            handler.postDelayed(this, 60_000L - System.currentTimeMillis() % 60_000L + 200L)
        }
    }
    private val deckRoot = FrameLayout(context).apply {
        addView(panel, FrameLayout.LayoutParams(-1, -1))
        addView(statusLine, FrameLayout.LayoutParams(1, 1))
        addView(pauseButton, FrameLayout.LayoutParams(1, 1))
        addView(menuButton, FrameLayout.LayoutParams(1, 1))
        for (b in travelButtons) addView(b, FrameLayout.LayoutParams(1, 1))
        addView(cancelButton, FrameLayout.LayoutParams(1, 1))
        addView(targetingHint, FrameLayout.LayoutParams(1, 1))
        for (b in titleOptions) addView(b, FrameLayout.LayoutParams(1, 1))
        addView(bindingsView, FrameLayout.LayoutParams(1, 1))
        addView(savesView, FrameLayout.LayoutParams(1, 1))
    }

    private fun updateDeckButtons(layout: GameRenderer.DeckLayout) {
        updateTitleOptions(layout.page, layout.jumpProgress)
        val visible = layout.page in 1..2 && layout.jumpProgress < 0f
        val combat = layout.page == 2
        val aiming = layout.armed || layout.targeting?.boarders?.isNotEmpty() == true
        pauseButton.visibility = if (visible) View.VISIBLE else View.GONE
        if ((statusLine.visibility == View.VISIBLE) != visible) {
            statusLine.visibility = if (visible) View.VISIBLE else View.GONE
            if (visible) statusTick.run() else handler.removeCallbacks(statusTick)
        }
        menuButton.visibility = if (visible && !aiming) View.VISIBLE else View.GONE
        // Between fights, and beside a ship that is not hostile (Claude, 2026-12-16): before, a store's trader turned the
        // screen into the fight layout and Jump, Ship and Store were only the upper screen's small buttons.
        val travel = visible && (!combat || layout.peaceful)
        val store = travel && layout.store
        jumpButton.visibility = if (travel) View.VISIBLE else View.GONE
        shipButton.visibility = jumpButton.visibility
        storeButton.visibility = if (store) View.VISIBLE else View.GONE
        cancelButton.visibility = if (visible && combat && aiming) View.VISIBLE else View.GONE
        targetingHint.visibility = if (visible && combat && aiming) View.VISIBLE else View.GONE
        if (!visible) return
        // a small icon square (❚❚ / ▶); the word stays in contentDescription for probes and accessibility
        val label = if (layout.playerPaused) "Resume" else "Pause"
        if (pauseButton.contentDescription != label) {
            pauseButton.contentDescription = label
            pauseButton.text = if (layout.playerPaused) "▶" else "❚❚"
            pauseButton.textSize = 26f
        }
        placeDeckControl(pauseButton, .015f, .025f, .113f, .13f)
        // under the pause button: beside it, the enemy's hull and shields can start (they are left-aligned at x .27)
        placeDeckControl(statusLine, .015f, .157f, .3f, .04f)
        placeDeckControl(menuButton, .772f, .879f, .203f, .106f)
        if (travel) {
            val ready = layout.ftlReady
            val label = if (ready) "Jump" else "FTL charging"
            if (jumpButton.text != label) {
                jumpButton.text = label
                jumpButton.textSize = if (ready) 30f else 22f
                jumpButton.alpha = if (ready) 1f else .55f
            }
            if (combat) {
                // a column right of the other ship, which is drawn narrower (see the page-2 drawing)
                placeDeckControl(jumpButton, .79f, .29f, .195f, .14f)
                placeDeckControl(shipButton, .79f, .45f, .195f, .1f)
                placeDeckControl(storeButton, .79f, .57f, .195f, .1f)
            } else {
                placeDeckControl(jumpButton, .28f, .33f, .44f, .17f)
                if (store) {
                    placeDeckControl(shipButton, .28f, .53f, .212f, .11f)
                    placeDeckControl(storeButton, .508f, .53f, .212f, .11f)
                } else placeDeckControl(shipButton, .38f, .53f, .24f, .11f)
            }
        }
        if (combat) {
            placeDeckControl(cancelButton, .772f, .879f, .203f, .106f)
            placeDeckControl(targetingHint, .685f, .062f, .294f, .09f)
            val mode = layout.targeting
            val pad = PadTargets.lastWasPad
            val hint = if (mode == null) "Aiming" else mode.label + "\n" + when {
                pad && mode.beam -> "Hold A, move, let go · B cancels"
                pad -> "D-pad picks a room · A fires"
                mode.beam -> "Drag beam, then release"
                else -> "Slide, then release"
            }
            if (targetingHint.text != hint) targetingHint.text = hint
        }
    }

    private fun placeDeckControl(button: View, x: Float, y: Float, width: Float, height: Float) {
        val left = (deckRoot.width * x).toInt()
        val top = (deckRoot.height * y).toInt()
        val buttonWidth = (deckRoot.width * width).toInt()
        val buttonHeight = (deckRoot.height * height).toInt()
        val params = button.layoutParams as FrameLayout.LayoutParams
        if (params.leftMargin != left || params.topMargin != top || params.width != buttonWidth || params.height != buttonHeight) {
            button.layoutParams = FrameLayout.LayoutParams(buttonWidth, buttonHeight, Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = left
                topMargin = top
            }
        }
    }

    private val jumpStars=ftl.android.app.game.BeaconFlight()
    private var capturedJump=-1f
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN) owner.controllerTouchInput()
        return super.dispatchTouchEvent(event)
    }
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        ftl.android.app.game.FaceButtons.swap(event).let { owner.controllerKey(it) || super.dispatchKeyEvent(it) }
    override fun dispatchGenericMotionEvent(event: android.view.MotionEvent): Boolean =
        owner.controllerMotion(event) || super.dispatchGenericMotionEvent(event)

    override fun onCreate(state:Bundle?){super.onCreate(state);setCancelable(false)
        // Focusable (Claude, 2026-12-16): a tap here makes this the focused display, and a window there that took no
        // keys lost the controller's next press (the first D-pad press after tapping Ship or Store did nothing). Keys
        // that reach this window go to the game like the upper screen's (dispatchKeyEvent).
        window?.decorView?.systemUiVisibility=5894
        window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.BLACK))
        window?.navigationBarColor = android.graphics.Color.BLACK
        if (android.os.Build.VERSION.SDK_INT >= 29) window?.isNavigationBarContrastEnforced = false
        panel.setDefaultFocusHighlightEnabled(false)
        // holds the focus here, so the first D-pad press after a touch is not spent on focusing a view (see the activity)
        panel.isFocusableInTouchMode = true
        setContentView(deckRoot)
        panel.requestFocus()
    }
    /**
     * Testing aid (Claude, 2026-12-15): `adb shell setprop log.tag.FTL-MV-Shot DEBUG` writes this screen to
     * files/lower-shot.png (once; set it back to INFO for the next). The emulator's second display is virtual, which
     * screencap cannot capture.
     */
    private var lastShot = false
    private val shotTick = object : Runnable { override fun run() {
        if (!live) return
        val v = android.util.Log.isLoggable("FTL-MV-Shot", android.util.Log.DEBUG)
        if (v != lastShot) {
            lastShot = v
            if (v) {
            val root = window?.decorView
            if (root != null && root.width > 0) try {
                val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                root.draw(android.graphics.Canvas(bmp))
                java.io.File(context.filesDir, "lower-shot.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bmp.recycle()
            } catch (e: Throwable) { android.util.Log.w("FTL-MV-Shot", e) }
            }
        }
        handler.postDelayed(this, 300)
    } }
    override fun onStart(){super.onStart();live=true;handler.post(tick);handler.post(shotTick)}
    override fun onStop(){live=false;handler.removeCallbacks(tick);handler.removeCallbacks(shotTick);handler.removeCallbacks(statusTick);statusLine.visibility=View.GONE;clearGesture();super.onStop()}
    private fun capture(){
        if(!live)return
        if(!game.holder.surface.isValid || game.width<2){handler.postDelayed(tick,80);return}
        val tile=game.width/3
        val rect=Rect(tile,0,3*tile,game.height)
        val dest=spare?.takeIf { it.width==rect.width() && it.height==rect.height() } ?: Bitmap.createBitmap(rect.width(),rect.height(),Bitmap.Config.ARGB_8888)
        try { PixelCopy.request(game,rect,dest,{ result->
            val layout = if (live && result == PixelCopy.SUCCESS) renderer.deckFrames.resolve(dest) else null
            if (layout != null) {
                capturedJump=layout.jumpProgress
                spare=image
                image=dest
                if (page != layout.page || layout.jumpProgress >= 0f ||
                    targetingGesture?.let { it.enemy !== layout.targeting?.enemy } == true) clearGesture()
                page=layout.page
                targeting=layout.targeting
                tip=layout.tip
                inspector=layout.inspector
                windowBox=layout.modal
                console=layout.console
                hull=layout.deckHull
                combatReadouts=layout.combatReadouts
                peaceful=layout.peaceful
                updateDeckButtons(layout)
                panel.invalidate()
            }
            if(live)handler.postDelayed(tick,33)
        },handler) } catch(_:IllegalArgumentException){handler.postDelayed(tick,80)}
    }
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val consoleInk = Paint().apply {
        isFilterBitmap = false
        xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SCREEN)
    }
    private val starBack by lazy {
        Bitmap.createBitmap(768,768,Bitmap.Config.ARGB_8888).also { image ->
            val c = Canvas(image)
            c.drawColor(android.graphics.Color.BLACK)
            val brush = Paint(Paint.ANTI_ALIAS_FLAG)
            val random = java.util.Random(87)
            repeat(450) {
                val glow = 42 + random.nextInt(143)
                brush.color = android.graphics.Color.rgb(glow,glow+5,glow+17)
                c.drawCircle(random.nextFloat()*768,random.nextFloat()*768,
                    .35f + random.nextFloat()*1.1f,brush)
            }
        }
    }
    private var previousAccent = 0
    private var previousTrim = 0
    private var consoleBack: Bitmap? = null
    private fun consoleBackground(trim: Int, accent: Int): Bitmap {
        consoleBack?.let { if(previousTrim==trim && previousAccent==accent) return it }
        previousAccent = accent
        previousTrim = trim
        val red = android.graphics.Color.red(trim)
        val green = android.graphics.Color.green(trim)
        val blue = android.graphics.Color.blue(trim)
        fun tinted(base: Int, fraction: Float) = android.graphics.Color.rgb(
            (base+red*fraction).toInt(),(base+green*fraction).toInt(),(base+blue*fraction).toInt())
        return Bitmap.createBitmap(800,800,Bitmap.Config.ARGB_8888).also { image ->
            val c = Canvas(image)
            c.drawColor(0xff0a1014.toInt())
            val brush = Paint(Paint.ANTI_ALIAS_FLAG)
            fun plate(l: Float,t: Float,r: Float,b: Float) {
                val path = android.graphics.Path().apply {
                    moveTo(l+12,t); lineTo(r-8,t); lineTo(r,t+8); lineTo(r,b-14)
                    lineTo(r-14,b); lineTo(l+6,b); lineTo(l,b-6); lineTo(l,t+12); close()
                }
                brush.style=Paint.Style.FILL
                brush.shader=android.graphics.LinearGradient(l,t,r,b,tinted(20,.32f),tinted(10,.13f),android.graphics.Shader.TileMode.CLAMP)
                c.drawPath(path,brush)
                brush.shader=null
                brush.style=Paint.Style.STROKE
                brush.strokeWidth=5f
                brush.color=tinted(42,.70f)
                c.drawPath(path,brush)
                brush.style=Paint.Style.FILL
                brush.color=accent
                c.drawRect(l+18,t+4,l+48,t+7,brush)
                for (x in listOf(l+9,r-10)) {
                    brush.color=0xff0d171b.toInt(); c.drawCircle(x,b-9,3.5f,brush)
                    brush.color=0xff687779.toInt(); c.drawLine(x-2,b-8,x+2,b-10,brush)
                }
            }
            plate(104f,4f,796f,196f)
            plate(4f,206f,524f,564f)
            plate(530f,206f,796f,564f)
            plate(4f,570f,796f,796f)
            consoleBack = image
        }
    }
}
