package com.pocketwormhole.android

import xyz.znix.xftl.hangar.EditorTools
import android.app.Presentation
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View

/** Fits live HUD regions to the touch display and maps gestures back into game coordinates. */
class FlightDeck(private val owner: MainActivity, display: Display, private val game: GameSurfaceView) :
    Presentation(owner, display) {
    private val handler = Handler(Looper.getMainLooper())
    internal fun padBoxes(): List<ftl.android.app.game.PadBox> {
        val frame=ftl.android.app.game.PadTargets.frame
        if (!frame.flight && !frame.modal) return emptyList()
        val result=ArrayList<ftl.android.app.game.PadBox>()
        for (b in frame.boxes) {
            if (b.kind in listOf("door","crew","room")) continue
            val box=android.graphics.RectF(b.x,b.y,b.x+b.w,b.y+b.h)
            val region=regions.lastOrNull { (src,dst) ->
                !src.isEmpty && !dst.isEmpty && src.contains(b.cx.toInt(),b.cy.toInt()) &&
                    ((b.kind=="enemy") == (enemyRegion?.first === src))
            } ?: continue
            val matrix=Matrix()
            if (b.kind=="enemy") { if(enemyInverse?.invert(matrix)!=true) continue }
            else matrix.setRectToRect(RectF(region.first),region.second,Matrix.ScaleToFit.FILL)
            matrix.mapRect(box)
            if (!box.intersect(region.second)) continue
            result.add(b.copy(x=box.left,y=box.top,w=box.width(),h=box.height()))
        }
        return result
    }
    internal val pointerSurface: View get() = panel
    internal fun controllerRightClick(x: Float, y: Float) {
        if (crop.isEmpty || game.container.jumpProgress >= 0f || capturedJump >= 0f) return
        val region = regions.lastOrNull { it.second.contains(x, y) }
            ?: enemyRegion?.takeIf { ftl.android.app.game.PadTargets.frame.aim != ftl.android.app.game.PadAim.NONE }
            ?: return
        val inverse = if (region === enemyRegion) enemyInverse else null
        val point = floatArrayOf(x, y)
        deckInputTransform(region, inverse).mapPoints(point)
        game.controllerRightClick(point[0], point[1], region === enemyRegion)
    }
    private val panel = object : View(this.context) {
        override fun onDraw(c: Canvas) {
            val jump=game.container.jumpProgress
            if (jump>=0f || capturedJump>=0f) {
                regions.clear();popupRegions.clear()
                jumpStars.draw(c,width,height,if(jump>=0f) jump else capturedJump)
                postInvalidateOnAnimation()
                return
            }
            val frame = current ?: return
            regions.clear()
            popupRegions.clear()
            enemyRegion = null
            enemyInverse = null
            val deck = capturedLayout ?: return
            val modal = deck.windowCrop
            val enemy = deck.enemyFrame
            val combat = deck.enemyLeft >= 0
            val console = deck.frontPage.isEmpty() && deck.inFlight && modal == null && !combat
            c.drawBitmap(if (console) consoleBackground(deck.shipTrim,deck.shipAccent) else starBack, null, Rect(0,0,width,height), paint)
            fun draw(src: Rect, l: Float, t: Float, r: Float, b: Float,
                     fill: Boolean = false, ink: Paint = if(console) consoleInk else paint,
                     interactive: Boolean = true, overlayLayer: Boolean = false,
                     popup: Boolean = false) {
                if (src.isEmpty) return
                val dst = RectF(width*l,height*t,width*r,height*b)
                val transform = Matrix()
                transform.setRectToRect(RectF(src), dst, if(fill) Matrix.ScaleToFit.FILL else Matrix.ScaleToFit.CENTER)
                transform.mapRect(dst, RectF(src))
                val pixels = sourcePixels(src, overlayLayer)
                c.save()
                if (!popup) {
                    // These drawers are copied once at their own readable size.
                    // Remove even a partial overlap from every underlying crop.
                    for (excluded in listOfNotNull(deck.inspector, if(console) deck.crewStats else null)) {
                        val cut = RectF(excluded)
                        transform.mapRect(cut)
                        c.clipOutRect(cut)
                    }
                }
                c.drawBitmap(frame,pixels,dst,ink)
                c.restore()
                if (interactive) regions.add(src to dst)
                if (popup && !overlayLayer) popupRegions.add(dst)
            }
            editorTools.clear()
            if (deck.frontPage == "editor") {
                val spec = EditorTools
                val src = Rect(spec.left-8, spec.top-8, spec.left+spec.width+8, spec.top+spec.height+8)
                draw(src, 0f, 0f, 1f, 1f, ink=consoleInk, interactive=false)
                val matrix = Matrix().apply {
                    setRectToRect(RectF(src), RectF(0f,0f,width.toFloat(),height.toFloat()), Matrix.ScaleToFit.CENTER)
                }
                for ((i,key) in spec.keys.withIndex()) {
                    val y = spec.rowTop(i).toFloat()
                    val hit = RectF(spec.left+40f,y,spec.left+spec.width-40f,y+54)
                    matrix.mapRect(hit)
                    editorTools.add(hit to key)
                }
                return
            }
            if (deck.frontPage == "title") {
                val tick = android.os.SystemClock.uptimeMillis()/900.0
                for (i in 0 until 38) {
                    val glow = ((1+kotlin.math.sin(tick+i*2.34))*88+42).toInt()
                    starPaint.color = android.graphics.Color.rgb(glow,glow, minOf(255,glow+20))
                    c.drawCircle(width*((i*71+33)%101)/101f,height*((i*53+17)%103)/103f,1.3f,starPaint)
                }
                draw(Rect(265,170,1015,550),.05f,.16f,.95f,.84f,ink=consoleInk,interactive=false)
                return
            }
            fun overlay(src: Rect?, l: Float,t: Float,r: Float,b: Float, tooltip: Boolean = false) {
                if(src == null) return
                val clip = Rect(src)
                if(clip.intersect(0,0,1280,720))
                    draw(clip,l,t,r,b,ink=paint,interactive=false,overlayLayer=tooltip,popup=true)
            }
            fun tips() {
                deck.inspector?.let {
                    if (modal != null) {
                        val l = if(deck.inspectOnLeft) .015f else .50f
                        overlay(it,l,.13f,l+.485f,.87f)
                    }
                }
                deck.tooltipFrame?.takeUnless { it.isEmpty }?.let { tip ->
                    val scale = minOf(width*.90f/tip.width(),height*.549f/tip.height(),width/640f)
                    val tw = tip.width()*scale
                    val th = tip.height()*scale
                    val mx = deck.mouseX
                    val my = deck.mouseY
                    val anchor = regions.lastOrNull { it.first.contains(mx,my) }
                    val ax = anchor?.let { (s,d) -> d.left+(mx-s.left)*d.width()/s.width() } ?: width*.5f
                    val ay = anchor?.let { (s,d) -> d.top+(my-s.top)*d.height()/s.height() } ?: height*.8f
                    val left = (ax-tw/2).coerceIn(width*.025f,width*.975f-tw)
                    val top = (if(ay-th-16 >= height*.025f) ay-th-16 else ay+16)
                        .coerceIn(height*.025f,height*.975f-th)
                    overlay(tip,left/width,top/height,(left+tw)/width,(top+th)/height,tooltip=true)
                }
            }
            if (!console) {
                when {
                    deck.frontPage == "hangar" -> draw(Rect(191,163,1089,557),0f,0f,1f,1f,interactive=false)
                    !deck.inFlight -> draw(Rect(0,0,1280,720),0f,0f,1f,1f)
                    modal != null -> {
                        if (deck.powerBox != null)
                            regions.add(Rect(0,0,1,1) to RectF(0f,0f,width.toFloat(),height.toFloat()))
                        draw(modal,0f,0f,1f,1f,fill=deck.stretchWindow)
                        tips()
                    }
                    combat && !enemy.isEmpty -> {
                        val header = Rect(enemy.left,enemy.top,enemy.right,minOf(enemy.bottom,enemy.top+132))
                        val footer = Rect(enemy.left,maxOf(enemy.top,enemy.bottom-88),enemy.right,enemy.bottom)
                        val src = deck.targetHull
                        if (!src.isEmpty) {
                            val viewport = RectF(width * .015f, height * .16f, width * .985f, height * .90f)
                            val field = Rect(minOf(enemy.right, src.left), 0, 1280, 720)
                            val pixels = sourcePixels(field)
                            val transform = ftl.android.app.game.ThorShipLayout.target(src, viewport)
                            enemyInverse = Matrix().also { check(transform.invert(it)) }
                            c.save()
                            c.clipRect(viewport)
                            c.concat(transform)
                            c.drawBitmap(frame,pixels,RectF(field),consoleInk)
                            c.restore()
                            val dst = RectF(src).also { transform.mapRect(it) }
                            enemyRegion = src to dst
                            regions.add(enemyRegion!!)
                        }
                        draw(header,0f,0f,1f,.16f,ink=consoleInk,interactive=false)
                        draw(footer,0f,.90f,1f,1f,ink=consoleInk,interactive=false)
                        tips()
                    }
                }
                return
            }
            // Reference rectangles are in the engine's native 1280 by 720 touch space.
            draw(Rect(0,0,516,89), .012f,.006f,.988f,.194f)
            draw(Rect(0,89,113,148), .015f,.198f,.292f,.293f)
            val crew = Rect(4,150,135,deck.crewEnd.coerceIn(205,535))
            // Keep the roster in one place. Its skill drawer uses the selected row as its anchor.
            val stats = deck.crewStats
            if (stats != null) crew.right = 99
            val rosterArea = RectF(width*.012f,height*.292f,width*.316f,height*.664f)
            val fit = Matrix().apply { setRectToRect(RectF(4f,150f,135f,crew.bottom.toFloat()),rosterArea,Matrix.ScaleToFit.CENTER) }
            val roster = RectF(crew)
            fit.mapRect(roster)
            draw(crew,roster.left/width,roster.top/height,roster.right/width,roster.bottom/height)

            draw(Rect(559,17,688,134), .323f,.234f,.651f,.543f)
            draw(Rect(682,17,777,91), .657f,.220f,.846f,.402f)
            val wrenchX = if (deck.hasStore) 904 else 777
            draw(Rect(wrenchX,17,wrenchX+76,91), .845f,.222f,.987f,.402f)
            val repairs = RectF(width*.690f,height*.393f,width*.960f,height*.489f)
            val buttonPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            buttonPaint.color = if (deck.hasStore) 0xffadc5bc.toInt() else 0xff64716e.toInt()
            c.drawRoundRect(repairs,5f,5f,buttonPaint)
            val inset = RectF(repairs).apply { inset(2.5f,2.5f) }
            buttonPaint.color = 0xff182426.toInt()
            c.drawRoundRect(inset,4f,4f,buttonPaint)
            buttonPaint.color = if (deck.hasStore) 0xffdeeedf.toInt() else 0xff899492.toInt()
            buttonPaint.typeface = android.graphics.Typeface.create("sans-serif-condensed",android.graphics.Typeface.BOLD)
            buttonPaint.textSize = minOf(repairs.height()*.52f, repairs.width()*.17f)
            buttonPaint.textAlign = Paint.Align.CENTER
            c.drawText("REPAIRS",repairs.centerX(),repairs.centerY()-(buttonPaint.ascent()+buttonPaint.descent())/2,buttonPaint)
            // At a store, map the whole shortcut inside the native Store button.
            if (deck.hasStore) regions.add(Rect(794,37,876,69) to repairs)
            draw(deck.subsystemFrame,.34f,.528f,.986f,.692f)

            val end = deck.stripEnd
            val split = deck.weaponStart.coerceIn(1,end)
            draw(Rect(0,537,split,720), .009f,.719f,if(split<end) .444f else .989f,.997f)
            if (split<end) draw(Rect(split,537,end,720),.444f,.719f,.995f,.997f)
            if (stats != null && deck.powerBox == null) {
                val row = floatArrayOf(stats.left.toFloat(),stats.top.toFloat())
                fit.mapPoints(row)
                val k = minOf(roster.width()/crew.width(),width*.15f/stats.width(),height*.23f/stats.height())
                val y = row[1].coerceAtMost(height*.70f-stats.height()*k)
                val dest = RectF(row[0],y,row[0]+stats.width()*k,y+stats.height()*k)
                c.drawRect(dest,drawerPaint)
                draw(stats,dest.left/width,dest.top/height,dest.right/width,dest.bottom/height,ink=consoleInk,interactive=false,popup=true)
            }
            tips()
        }
    }

    private val drawerPaint = Paint().apply { color = 0xff15232a.toInt() }
    private var enemyRegion: Pair<Rect,RectF>? = null
    private var enemyGesture = false
    private var enemyInverse: Matrix? = null
    private var gestureInverse: Matrix? = null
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
            plate(4f,4f,796f,154f)
            plate(4f,159f,252f,565f)
            plate(257f,159f,519f,405f)
            plate(524f,159f,796f,405f)
            plate(257f,410f,796f,565f)
            plate(4f,570f,796f,796f)
            consoleBack = image
        }
    }
    private val paint = Paint().apply { isFilterBitmap=false }
    private val regions = mutableListOf<Pair<Rect,RectF>>()
    private val popupRegions = mutableListOf<RectF>()
    private var popupGesture = false
    private var capturedLayout: AndroidGameContainer.DeckLayout? = null
    private var current: Bitmap? = null
    private var gesture: Pair<Rect,RectF>? = null
    private val crop = Rect()
    private var tileWidth = 0
    private fun sourcePixels(src: Rect, overlay: Boolean = false): Rect {
        val offset = if (overlay) tileWidth else 0
        return Rect(offset + crop.left + src.left*crop.width()/1280,
            crop.top + src.top*crop.height()/720,
            offset + crop.left + (src.right*crop.width()+1279)/1280,
            crop.top + (src.bottom*crop.height()+719)/720)
    }
    private var buffers = emptyArray<Bitmap>()
    private var next = 0
    private var running = false
    private val refresh = Runnable { capture() }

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

    override fun onCreate(state: Bundle?) {
        super.onCreate(state);setCancelable(false)
        window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        
        window?.decorView?.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.BLACK))
        window?.navigationBarColor = android.graphics.Color.BLACK
        if (android.os.Build.VERSION.SDK_INT >= 29) window?.isNavigationBarContrastEnforced = false
        panel.setDefaultFocusHighlightEnabled(false)
        setContentView(panel)
        panel.setOnTouchListener { _, event -> forward(event) }
    }

    override fun onStart() {
        super.onStart()
        running = true
        handler.post(refresh)
    }

    override fun onStop() {
        running = false
        handler.removeCallbacks(refresh)
        super.onStop()
    }

    private fun capture() {
        if (!running) return
        val scale = minOf(game.container.surfaceW / 1280f, game.height / 720f)
        if (scale <= 0 || !game.holder.surface.isValid) {
            handler.postDelayed(refresh, 200)
            return
        }
        val left = ((game.container.surfaceW - 1280 * scale) / 2).toInt()
        val top = ((game.height - 720 * scale) / 2).toInt()
        val offset = game.container.surfaceW
        val viewport = Rect(left,top,left+(1280*scale).toInt(),top+(720*scale).toInt())
        // Copy both hidden tiles together: clean base and isolated tooltip.
        val source = Rect(offset,0,offset*3,game.height)
        if (buffers.firstOrNull()?.width != source.width() || buffers[0].height != source.height())
            buffers = Array(2) { Bitmap.createBitmap(source.width(),source.height(),Bitmap.Config.ARGB_8888) }
        val bitmap = buffers[next]
        try {
            PixelCopy.request(game, source, bitmap, { result ->
                if (running) {
                    val layout = if (result == PixelCopy.SUCCESS) game.container.deckFrames.resolve(bitmap) else null
                    if (layout != null) {
                        capturedLayout=layout
                        capturedJump=layout.jumpProgress
                        current = bitmap
                        panel.invalidate()
                        crop.set(viewport)
                        tileWidth = offset
                        next = 1 - next
                    }
                    handler.postDelayed(refresh, 40)
                }
            }, handler)
        } catch (_: IllegalArgumentException) {
            handler.postDelayed(refresh, 200)
        }
    }

    private val editorTools = mutableListOf<Pair<RectF, Int>>()
    private var pressedTool: Int? = null
    private fun forward(event: MotionEvent): Boolean {
        if (game.container.frontPage == "editor") {
            val key = editorTools.firstOrNull { it.first.contains(event.x, event.y) }?.second
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> pressedTool = key
                MotionEvent.ACTION_MOVE -> if (key != pressedTool) pressedTool = null
                MotionEvent.ACTION_UP -> {
                    if (key != null && key == pressedTool) game.queueEvent { game.container.editorTool(key) }
                    pressedTool = null
                }
                MotionEvent.ACTION_CANCEL -> pressedTool = null
            }
            return true
        }
        pressedTool = null
        if (game.container.jumpProgress>=0f || capturedJump>=0f) { gesture=null;return true }
        if (crop.isEmpty) return false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            popupGesture = popupRegions.any { it.contains(event.x,event.y) }
            if (popupGesture) { gesture = null; return true }
            gesture = regions.lastOrNull { it.second.contains(event.x,event.y) }
            enemyGesture = gesture != null && gesture === enemyRegion
            // Freeze the exact inverse used to draw this hull for the entire
            // drag, including beam endpoints outside the initial hit region.
            gestureInverse = if (enemyGesture) enemyInverse?.let { Matrix(it) } else null
        }
        if (popupGesture) return true
        val region = gesture ?: return false
        val inverse = if (enemyGesture) gestureInverse ?: return false else null
        val matrix = deckInputTransform(region, inverse)
        val mapped = MotionEvent.obtain(event)
        try {
            mapped.transform(matrix)
            return game.deckTouch(mapped, true)
        } finally {
            mapped.recycle()
        }
    }

    private fun deckInputTransform(region: Pair<Rect, RectF>, inverse: Matrix?) = Matrix().apply {
        if (inverse != null) set(inverse)
        else setRectToRect(region.second, RectF(region.first), Matrix.ScaleToFit.FILL)
        postScale(crop.width()/1280f,crop.height()/720f)
        postTranslate(crop.left.toFloat(),crop.top.toFloat())
    }
}
