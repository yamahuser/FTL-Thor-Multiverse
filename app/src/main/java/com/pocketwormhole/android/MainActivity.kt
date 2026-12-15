package com.pocketwormhole.android

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.opengl.EGL14
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import ftl.android.app.game.CombatStartPause
import xyz.znix.xftl.game.MainGame
import xyz.znix.xftl.sys.PlatformSpecific
import xyz.znix.xftl.sys.XftlResources
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlin.concurrent.thread

class MainActivity : Activity() {

    private lateinit var root: FrameLayout
    private lateinit var statusText: TextView
    private var surfaceView: GameSurfaceView? = null
    private var container: AndroidGameContainer? = null
    private lateinit var input: AndroidInput

    private var flightDeck: FlightDeck? = null

    private var awaitingPicker = false
    private var gameStarted = false

    @SuppressLint("SetTextI18n")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Capture any future crash to storage before the process dies,
        // and tee the app's logcat to session files for post-mortem debugging
        CrashCatcher.install(applicationContext)
        LogTee.start(applicationContext)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Audio debug dumps (enabled by marker file via adb)
        org.lwjgl.openal.SoftAL.dumpDir = filesDir

        val baseDir: Path = filesDir.toPath()
        PlatformSpecific.setBaseDir(baseDir)

        // Route engine resource loads to the APK assets
        XftlResources.opener = { path ->
            try {
                assets.open("resources/$path")
            } catch (e: Exception) {
                null
            }
        }

        input = AndroidInput()
        input.stallMarkerDir = filesDir
        input.debugInputHooks =
            (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0

        root = FrameLayout(this)
        statusText = TextView(this).apply {
            text = "FTL\n\nChecking for game data..."
            textSize = 20f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = android.view.Gravity.CENTER
            setPadding(32, 32, 32, 32)
        }
        root.addView(statusText)
        setContentView(root)

        hideSystemUi()

        // Try to start the game; if there's no ftl.dat yet, ask for it.
        val datPath = checkForFtlDat()
        if (datPath != null) {
            // Boot straight into Multiverse with the saved mod stack (prepared on first launch). The old menu's
            // options live on the lower screen's title page; "Launcher" there brings this menu back.
            startMultiverse(playDefault = true)
        } else {
            requestGameFile("Choose ftl.dat from your PC installation of FTL: Faster Than Light.")
        }
    }

    private fun requestGameFile(message: String) {
        statusText.visibility = View.VISIBLE
        statusText.text = "$message\n\nTap to choose ftl.dat."
        root.isFocusable = true
        root.setOnClickListener { if (!awaitingPicker) launchPicker() }
        root.requestFocus()
    }

    private fun validateGameFile(file: File) {
        val entries = ftl.android.app.data.DatFile.index(file)
        require(listOf("data/blueprints.xml", "data/bosses.xml").all { (entries[it]?.length ?: 0) > 0 }) {
            "The archive is missing required FTL game data."
        }
    }

    private fun chooseMode() {
        root.setOnClickListener(null)
        val autoPause = CombatStartPause.enabled(this)
        val pauseLabel = if (autoPause) "On" else "Off"
        android.app.AlertDialog.Builder(this)
            .setTitle("FTL Thor")
            .setItems(arrayOf("Play Multiverse", "Multiverse add-ons", "Vanilla", "Controller cursor",
                "Combat auto-pause ($pauseLabel)", "Choose another ftl.dat", "Controller bindings")) { _, mode ->
                when (mode) {
                    2 -> startGame()
                    3 -> ftl.android.app.game.showCursorSettings(this, { cursorSettings = it }, ::chooseMode)
                    4 -> chooseCombatAutoPause(autoPause)
                    5 -> launchPicker()
                    6 -> android.app.AlertDialog.Builder(this).setTitle("Controller bindings")
                        .setMessage(ftl.android.app.game.ThorPad.bindings.joinToString("\n\n"))
                        .setPositiveButton("Close", null).create().apply {
                            setOnDismissListener { chooseMode() }
                        }.show()
                    else -> startMultiverse(playDefault = mode == 0)
                }
            }.setOnCancelListener { finish() }.show()
    }

    /** Multiverse in its own process; it reads combat auto-pause itself (this process may hold a stale copy). */
    private fun startMultiverse(playDefault: Boolean, fromGame: Boolean = false) {
        val dat = checkForFtlDat()?.toString()
        if (dat == null) {
            requestGameFile("Choose ftl.dat from your PC installation of FTL: Faster Than Light.")
            return
        }
        statusText.visibility = View.GONE
        val target = ftl.android.app.game.MultiverseActivity::class.java
        startActivityForResult(Intent(this, target).putExtra("gameData", dat)
            .putExtra(ftl.android.app.game.MultiverseActivity.EXTRA_PLAY_DEFAULT, playDefault)
            .putExtra(ftl.android.app.game.MultiverseActivity.EXTRA_FROM_GAME, fromGame), 551)
    }

    private fun chooseCombatAutoPause(enabled: Boolean) {
        android.app.AlertDialog.Builder(this)
            .setTitle("Combat auto-pause")
            .setSingleChoiceItems(arrayOf("On", "Off"), if (enabled) 0 else 1) { dialog, option ->
                CombatStartPause.setEnabled(this, option == 0)
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .create()
            .apply { setOnDismissListener { chooseMode() } }
            .show()
    }

    private fun checkForFtlDat(): Path? {
        return try {
            MainGame.findFtlDat()?.also { validateGameFile(it.toFile()) }
        } catch (e: Exception) {
            android.util.Log.e(TAG, "ftl.dat check failed", e)
            null
        }
    }

    private fun launchPicker() {
        awaitingPicker = true
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("*/*"))
        }
        startActivityForResult(intent, PICK_FTL_DAT)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == 551) {
            when (resultCode) {
                ftl.android.app.game.MultiverseActivity.RESULT_ADDONS -> startMultiverse(playDefault = false, fromGame = true)
                ftl.android.app.game.MultiverseActivity.RESULT_PLAY -> startMultiverse(playDefault = true)
                ftl.android.app.game.MultiverseActivity.RESULT_LAUNCHER -> chooseMode()
                else -> finish() // quit from the game: close the app
            }
            return
        }
        if (requestCode == REQUEST_EXPORT_SAVE || requestCode == REQUEST_IMPORT_SAVE) {
            handleSaveTransferResult(requestCode, resultCode, data)
            return
        }
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PICK_FTL_DAT) return
        awaitingPicker = false

        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) {
            if (checkForFtlDat() != null) chooseMode() else requestGameFile("No game file selected.")
            return
        }

        root.setOnClickListener(null)
        statusText.visibility = View.VISIBLE
        statusText.text = "Checking game data…"
        thread {
            var pending: File? = null
            try {
                val outFile = File(filesDir, "ftl.dat")
                val copy = File.createTempFile("ftl-import-", ".tmp", filesDir)
                pending = copy
                contentResolver.openInputStream(uri)?.use { ins ->
                    copy.outputStream().use { outs -> ins.copyTo(outs, 1 shl 16) }
                } ?: error("Could not open the selected file")
                validateGameFile(copy)
                android.system.Os.rename(copy.absolutePath, outFile.absolutePath)

                // Write the path file for the engine
                val saveDir = filesDir.toPath().resolve("ProjectWormhole")
                Files.createDirectories(saveDir)
                Files.write(
                    saveDir.resolve("ftl-path.txt"),
                    outFile.absolutePath.toByteArray(StandardCharsets.UTF_8)
                )

                runOnUiThread {
                    statusText.visibility = View.GONE
                    chooseMode()
                }
            } catch (e: Exception) {
                android.util.Log.e(TAG, "Copy of ftl.dat failed", e)
                runOnUiThread {
                    requestGameFile("Could not import this file. ${e.message}")
                }
            } finally { pending?.delete() }
        }
    }

    @SuppressLint("SetTextI18n")
    private fun startGame() {
        if (gameStarted) return
        gameStarted = true

        statusText.visibility = View.GONE

        val game = MainGame(MainGame.CommandLineArgs())
        val container = AndroidGameContainer(game, input, CombatStartPause.enabled(this)) { finish() }
        this.container = container

        root.setDefaultFocusHighlightEnabled(false)
        val view = GameSurfaceView(this, container, input)
        surfaceView = view
        xyz.znix.xftl.sys.AndroidPlatform.saveTransfer = saveTransfer
        root.addView(view, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        val displays = getSystemService(android.hardware.display.DisplayManager::class.java)
        val second = displays.getDisplays(android.hardware.display.DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
            .firstOrNull { it.displayId != view.display?.displayId && it.displayId != windowManager.defaultDisplay.displayId }
        if (second != null) {
            val panel = FlightDeck(this, second, view)
            try {
                container.dual = true
                fun resizeDeck() {
                    if (root.width > 0 && view.layoutParams.width != root.width * 3)
                        view.layoutParams = FrameLayout.LayoutParams(root.width * 3, FrameLayout.LayoutParams.MATCH_PARENT, android.view.Gravity.LEFT)
                }
                resizeDeck()
                root.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> if(container.dual) resizeDeck() }
                panel.setOnDismissListener {
                    container.dual = false
                    view.layoutParams = FrameLayout.LayoutParams(-1,-1)
                }
                panel.show()
                flightDeck = panel
            } catch (_: WindowManager.InvalidDisplayException) {
                panel.dismiss()
            }
        }
        root.requestFocus()
        pointer.start()
    }

    override fun onDestroy() {
        flightDeck?.dismiss()
        super.onDestroy()
    }

    override fun onPause() {
        surfaceView?.queueEvent { container?.editorStick(0f, 0f) }
        pointer.stop();pad.reset();super.onPause()

        // GitHub issues #96/#94: losing focus must never leave an unpaused
        // battlefield, nor a mixer running into static. Request the pause
        // menu first (the in-flight frame picks the flag up), mute SoftAL
        // so the mixer can't underrun the starved music stream, then
        // properly suspend the render thread.
        container?.autoPauseRequested = true
        org.lwjgl.openal.SoftAL.get().pauseOutput()
        surfaceView?.onPause()
    }

    override fun onResume() {
        super.onResume()
        pointer.start()

        surfaceView?.onResume()
        org.lwjgl.openal.SoftAL.get().resumeOutput()
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        // Handled in onKeyDown; keep the override to prevent default (exit)
        // behaviour when the game is running.
        if (surfaceView == null) {
            super.onBackPressed()
        }
    }

    internal fun controllerTouchInput() = pointer.touchInput()
    private fun displayBoxes(lower: Boolean):List<ftl.android.app.game.PadBox> {
        if (lower) return flightDeck?.padBoxes().orEmpty()
        val frame=ftl.android.app.game.PadTargets.frame
        val t=input.viewTransform
        val ox=t.offX; val oy=t.offY; val kx=1f/t.scaleX; val ky=1f/t.scaleY
        return frame.boxes.filter { it.kind !in listOf("enemy","roster") &&
            (!frame.flight || container?.enemyLeft?.let { it>=0 }==true || flightDeck==null || it.kind in listOf("crew","door","room")) }.map { b ->
            b.copy(x=ox+b.x*kx,y=oy+b.y*ky,w=b.w*kx,h=b.h*ky)
        }
    }
    private var cursorSettings: ftl.android.app.game.CursorSettings? = null
    private val pointer=ftl.android.app.game.ShipPadPointer(
        { lower -> if(lower) flightDeck?.pointerSurface else surfaceView },::displayBoxes,
        { command -> surfaceView?.queueEvent { command() } },
        { cursorSettings ?: ftl.android.app.game.CursorSettings.read(this).also { cursorSettings = it } },
        { lower, x, y ->
            if (lower) flightDeck?.controllerRightClick(x, y)
            else surfaceView?.controllerRightClick(x, y, false)
        })
    private val pad=ftl.android.app.game.ThorPad({
        ftl.android.app.game.PadTargets.frame.flight && !ftl.android.app.game.PadTargets.frame.modal
    }) { action ->
        val direction=when(action.name) {
            "LEFT" -> -1 to 0
            "RIGHT" -> 1 to 0
            "UP" -> 0 to -1
            "DOWN" -> 0 to 1
            else -> null
        }
        if (direction!=null && pointer.direction(direction.first,direction.second)) return@ThorPad
        if (action == ftl.android.app.game.ThorPad.Action.SWAP_SCREEN) { pointer.swapScreen(); return@ThorPad }
        if(action.name=="BACK" || action.name=="MENU") pointer.reset()
        if (action.hotkey == null && !action.deck && action != ftl.android.app.game.ThorPad.Action.PAUSE)
            ftl.android.app.game.PadTargets.nativeFocus=true
        surfaceView?.queueEvent { container?.controller(action) }
    }
    internal fun controllerKey(event: android.view.KeyEvent): Boolean {
        if (container?.frontPage=="editor" && event.keyCode in listOf(android.view.KeyEvent.KEYCODE_BUTTON_B,android.view.KeyEvent.KEYCODE_DPAD_CENTER)) {
            if(event.repeatCount==0) {
                val down=event.action==android.view.KeyEvent.ACTION_DOWN
                val time=event.eventTime
                val cancelled=event.isCanceled
                surfaceView?.queueEvent { container?.editorPress(down,time,cancelled) }
            }
            return true
        }
        if (container?.frontPage == "editor" && event.keyCode == android.view.KeyEvent.KEYCODE_BUTTON_X) {
            if (event.action == android.view.KeyEvent.ACTION_DOWN && event.repeatCount == 0)
                surfaceView?.queueEvent { container?.editorTool(xyz.znix.xftl.sys.Input.KEY_DELETE) }
            return true
        }
        return surfaceView != null && ((container?.frontPage != "editor" && pointer.key(event)) || pad.key(event))
    }

    internal fun controllerMotion(event: android.view.MotionEvent): Boolean {
        val hat = surfaceView != null && pad.motion(event)
        if (container?.frontPage != "editor") return if (surfaceView != null) pointer.motion(event) || hat else hat
        if ( !event.isFromSource(android.view.InputDevice.SOURCE_CLASS_JOYSTICK)) return hat
        fun axis(id: Int): Float {
            val raw = event.getAxisValue(id)
            val magnitude = ((kotlin.math.abs(raw) - .18f) / .82f).coerceIn(0f,1f)
            return kotlin.math.sign(raw) * magnitude * magnitude
        }
        val x = axis(android.view.MotionEvent.AXIS_X)
        val y = axis(android.view.MotionEvent.AXIS_Y)
        surfaceView?.queueEvent { container?.editorStick(x,y) }
        return true
    }
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN) controllerTouchInput()
        return super.dispatchTouchEvent(event)
    }
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        ftl.android.app.game.FaceButtons.swap(event).let { controllerKey(it) || super.dispatchKeyEvent(it) }
    override fun dispatchGenericMotionEvent(event: android.view.MotionEvent): Boolean =
        controllerMotion(event) || super.dispatchGenericMotionEvent(event)

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        val sv = surfaceView
        if (sv != null) {
            val mapped = when (keyCode) {
                android.view.KeyEvent.KEYCODE_BUTTON_START, android.view.KeyEvent.KEYCODE_BACK -> xyz.znix.xftl.sys.Input.KEY_ESCAPE
                android.view.KeyEvent.KEYCODE_DEL -> xyz.znix.xftl.sys.Input.KEY_BACK
                android.view.KeyEvent.KEYCODE_FORWARD_DEL -> xyz.znix.xftl.sys.Input.KEY_DELETE
                android.view.KeyEvent.KEYCODE_ESCAPE -> xyz.znix.xftl.sys.Input.KEY_ESCAPE
                android.view.KeyEvent.KEYCODE_BUTTON_L1, android.view.KeyEvent.KEYCODE_SPACE -> xyz.znix.xftl.sys.Input.KEY_SPACE
                android.view.KeyEvent.KEYCODE_BUTTON_B, android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER, android.view.KeyEvent.KEYCODE_NUMPAD_ENTER -> xyz.znix.xftl.sys.Input.KEY_ENTER
                android.view.KeyEvent.KEYCODE_DPAD_UP -> xyz.znix.xftl.sys.Input.KEY_UP
                android.view.KeyEvent.KEYCODE_DPAD_DOWN -> xyz.znix.xftl.sys.Input.KEY_DOWN
                android.view.KeyEvent.KEYCODE_DPAD_LEFT -> xyz.znix.xftl.sys.Input.KEY_LEFT
                android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> xyz.znix.xftl.sys.Input.KEY_RIGHT
                android.view.KeyEvent.KEYCODE_TAB -> xyz.znix.xftl.sys.Input.KEY_TAB
                android.view.KeyEvent.KEYCODE_GRAVE -> xyz.znix.xftl.sys.Input.KEY_GRAVE
                in android.view.KeyEvent.KEYCODE_A..android.view.KeyEvent.KEYCODE_Z ->
                    xyz.znix.xftl.sys.Input.KEY_A + (keyCode - android.view.KeyEvent.KEYCODE_A)
                in android.view.KeyEvent.KEYCODE_0..android.view.KeyEvent.KEYCODE_9 ->
                    xyz.znix.xftl.sys.Input.KEY_0 + (keyCode - android.view.KeyEvent.KEYCODE_0)
                else -> -1
            }
            if (mapped != -1) {
                // Letters and symbols carry the character they type, so
                // text-entry UIs (the debug console) work over adb keyboards.
                val typed = when (keyCode) {
                    android.view.KeyEvent.KEYCODE_GRAVE -> '`'
                    android.view.KeyEvent.KEYCODE_SPACE -> ' '
                    in android.view.KeyEvent.KEYCODE_A..android.view.KeyEvent.KEYCODE_Z ->
                        'a' + (keyCode - android.view.KeyEvent.KEYCODE_A)
                    in android.view.KeyEvent.KEYCODE_0..android.view.KeyEvent.KEYCODE_9 ->
                        '0' + (keyCode - android.view.KeyEvent.KEYCODE_0)
                    else -> 0.toChar()
                }
                if (event?.repeatCount == 0 || keyCode != android.view.KeyEvent.KEYCODE_BUTTON_A)
                    sv.queueEvent { input.injectKeyPress(mapped, typed) }
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun hideSystemUi() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        or View.SYSTEM_UI_FLAG_FULLSCREEN
                        or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                )
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUi()
    }

    private var pendingExportBytes: ByteArray? = null
    private var importSaveCallback: ((ByteArray?) -> Unit)? = null

    /**
     * Save-file transfer via the Storage Access Framework, offered to the
     * engine through AndroidPlatform.saveTransfer (the pause menu's
     * EXPORT SAVE / IMPORT SAVE buttons).
     */
    private val saveTransfer = object : xyz.znix.xftl.sys.PlatformSpecific.SaveTransfer {
        override fun exportSave(bytes: ByteArray) {
            pendingExportBytes = bytes
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_TITLE, "continue.sav")
            }
            runOnUiThread { startActivityForResult(intent, REQUEST_EXPORT_SAVE) }
        }

        override fun importSave(onResult: (ByteArray?) -> Unit) {
            importSaveCallback = onResult
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            runOnUiThread { startActivityForResult(intent, REQUEST_IMPORT_SAVE) }
        }
    }

    private fun handleSaveTransferResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data
        if (requestCode == REQUEST_EXPORT_SAVE) {
            val bytes = pendingExportBytes
            pendingExportBytes = null
            if (resultCode == RESULT_OK && uri != null && bytes != null) {
                thread {
                    try {
                        contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
                        android.util.Log.i(TAG, "Save exported to $uri")
                    } catch (e: Exception) {
                        android.util.Log.e(TAG, "Save export failed", e)
                    }
                }
            }
            return
        }
        // REQUEST_IMPORT_SAVE
        val callback = importSaveCallback
        importSaveCallback = null
        if (resultCode == RESULT_OK && uri != null && callback != null) {
            thread {
                val bytes = try {
                    contentResolver.openInputStream(uri)?.use { it.readBytes() }
                } catch (e: Exception) {
                    android.util.Log.e(TAG, "Save import read failed", e)
                    null
                }
                // Hand the bytes to the game thread.
                surfaceView?.queueEvent { callback(bytes) } ?: callback(null)
            }
        } else {
            callback?.invoke(null)
        }
    }

    companion object {
        private const val TAG = "XFTL"
        private const val PICK_FTL_DAT = 4242
        private const val REQUEST_EXPORT_SAVE = 4243
        private const val REQUEST_IMPORT_SAVE = 4244
    }
}

/**
 * The GL surface. Renders the game and feeds touch input to the AndroidInput.
 */
class GameSurfaceView(
    activity: MainActivity,
    val container: AndroidGameContainer,
    private val input: AndroidInput
) : GLSurfaceView(activity) {

    init {
        setDefaultFocusHighlightEnabled(false)
        setEGLContextClientVersion(3)
        preserveEGLContextOnPause = true
        setEGLConfigChooser(FallbackConfigChooser())
        setRenderer(container.renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    /**
     * Tries increasingly modest EGL configs until the driver provides one.
     *
     * The engine renders every frame into its own offscreen FBO with a
     * guaranteed 24-bit depth + 8-bit stencil attachment, so the window
     * surface doesn't need them - this keeps older GLES stacks (API 26
     * emulators, old devices) from rejecting the surface outright.
     */
    private class FallbackConfigChooser : EGLConfigChooser {
        // Colour/depth/stencil combos, tried in decreasing strictness.
        private val combos = arrayOf(
            intArrayOf(8, 8, 8, 8, 24, 8),
            intArrayOf(8, 8, 8, 8, 24, 0),
            intArrayOf(8, 8, 8, 8, 16, 8),
            intArrayOf(8, 8, 8, 8, 16, 0),
            intArrayOf(5, 6, 5, 0, 24, 8),
            intArrayOf(5, 6, 5, 0, 16, 8),
            intArrayOf(5, 6, 5, 0, 16, 0)
        )

        // Some stacks (API 26 emulator images) only allow creating a GLES 3.0
        // context on a config that advertises ES3 support, so the ES3
        // renderable type is tried before the plain ES2 one.
        private val renderableTypes = intArrayOf(
            0x40, // EGL_OPENGL_ES3_BIT (not exposed by android.opengl.EGL14)
            EGL14.EGL_OPENGL_ES2_BIT
        )

        override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
            for (rt in renderableTypes) {
                for (c in combos) {
                    val attribs = intArrayOf(
                        EGL10.EGL_RED_SIZE, c[0],
                        EGL10.EGL_GREEN_SIZE, c[1],
                        EGL10.EGL_BLUE_SIZE, c[2],
                        EGL10.EGL_ALPHA_SIZE, c[3],
                        EGL10.EGL_DEPTH_SIZE, c[4],
                        EGL10.EGL_STENCIL_SIZE, c[5],
                        EGL10.EGL_RENDERABLE_TYPE, rt,
                        EGL10.EGL_NONE
                    )
                    val num = IntArray(1)
                    if (egl.eglChooseConfig(display, attribs, null, 0, num) && num[0] > 0) {
                        val configs = arrayOfNulls<EGLConfig>(num[0])
                        if (egl.eglChooseConfig(display, attribs, configs, num[0], num) && num[0] > 0) {
                            return configs[0]!!
                        }
                    }
                }
            }

            throw IllegalArgumentException("eglChooseConfig failed: no supported EGL config")
        }
    }

    // The letterbox button currently pressed (its action + pointer id), or null.
    private val shipOutline by lazy { ftl.android.app.game.ShipDragOutline(parent as View) }
    private var pressAction: LetterboxAction? = null
    private var pressPointerId = -1

    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        shipOutline.track(event,container.dual && container.inFlight && container.windowCrop == null)
        if (container.dual && container.inFlight && container.windowCrop != null) return true
        return deckTouch(event, false)
    }

    fun deckTouch(event: android.view.MotionEvent, fromDeck: Boolean): Boolean {
        if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN)
            container.enemyTouch = fromDeck && container.enemyLeft >= 0 && container.windowCrop == null
        if (handleLetterboxTouch(event)) {
            performClick()
            return true
        }
        input.onTouchEvent(event)
        performClick()
        return true
    }

    fun controllerRightClick(x: Float, y: Float, enemy: Boolean) {
        container.enemyTouch = enemy
        input.controllerRightClick(x, y)
    }

    /**
     * Intercepts touches on the letterbox buttons before they can reach
     * the game input. Returns true while the event belongs to a button
     * (including whole gestures that started on one), so a button tap can
     * never click through to the game.
     */
    private fun handleLetterboxTouch(event: android.view.MotionEvent): Boolean {
        val buttons = container.letterboxButtons
        if (buttons.isEmpty() && pressAction == null)
            return false

        when (event.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                val hit = buttons.firstOrNull { it.rect.contains(event.x, event.y) }
                if (hit != null) {
                    pressAction = hit.action
                    pressPointerId = event.getPointerId(0)
                    performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                    return true
                }
                return false
            }
            android.view.MotionEvent.ACTION_MOVE -> {
                val action = pressAction ?: return false
                val i = event.findPointerIndex(pressPointerId)
                val button = buttons.firstOrNull { it.action == action }
                if (i >= 0 && (button == null || !button.rect.contains(event.getX(i), event.getY(i)))) {
                    // Slid off the button: cancel the press; later events
                    // fall through to the game input again.
                    pressAction = null
                    pressPointerId = -1
                }
                return true
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                val action = pressAction
                val wasOurs = action != null
                if (action != null) {
                    val i = event.findPointerIndex(pressPointerId)
                    val button = buttons.firstOrNull { it.action == action }
                    if (event.actionMasked == android.view.MotionEvent.ACTION_UP &&
                        i >= 0 && button != null && button.rect.contains(event.getX(i), event.getY(i))
                    ) {
                        android.util.Log.i("XFTL", "Letterbox button tapped: $action")
                        container.requestLetterboxAction(action)
                    }
                    pressAction = null
                    pressPointerId = -1
                }
                return wasOurs
            }
        }
        // Other events of a gesture we own (a second finger etc.) are
        // swallowed so they can't confuse the game input mid-press.
        return pressAction != null
    }

    override fun onPause() {
        super.onPause()

        // Flush the input flight recorder: a user reporting "taps don't
        // register" usually backgrounds the app right afterwards, so the
        // ring (with the failing taps) lands in the log-session file they
        // send us.
        input.dumpFlightLog("activity paused")
    }

    @Suppress("UNUSED_PARAMETER")
    override fun performClick(): Boolean {
        return super.performClick()
    }
}
