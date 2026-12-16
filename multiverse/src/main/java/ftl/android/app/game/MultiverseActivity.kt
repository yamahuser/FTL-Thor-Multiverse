package ftl.android.app.game

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.SystemClock
import android.util.AtomicFile
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.*
import ftl.android.*
import ftl.android.audio.AudioMixer
import ftl.browser.BrowserEngine
import java.io.File
import kotlin.concurrent.thread

class MultiverseActivity : Activity() {
    private lateinit var frame: FrameLayout
    private lateinit var status: TextView
    private val dir by lazy { File(filesDir, "multiverse-551").apply { mkdirs() } }
    private val preferences by lazy { getSharedPreferences("mv-addons", MODE_PRIVATE) }
    private val dat by lazy { File(requireNotNull(intent.getStringExtra("gameData"))) }
    private val personal by lazy { personalPacks(dir) }
    private val fullSelection by lazy {
        Selection(addonCatalog.filter { it.id != "mine" || personal.isNotEmpty() }.map { it.id }.toSet(), personal)
    }
    private var preparingStack = false
    private var activeProfileKey = ""
    private var launchStarted = 0L
    private var playDefault = false

    private data class Selection(val ids: Set<String>, val personal: List<Pack>) {
        val addons = addonPacks(ids, personal)
        // Any stack with the personal mods keeps one save, as the PC does with hs_mv_prof.sav: adding or removing a
        // mod must not open an empty profile. Catalogue-only combinations keep their separate saves.
        val profileKey = if ("mine" in ids) PERSONAL_PROFILE else addonProfileKey(addons)
    }

    /** Play follows the personal load order, including its compatibility patches. */
    private val defaultSelection by lazy {
        if (File(dir, "personal/order.txt").isFile) Selection(setOf("mine"), personal) else fullSelection
    }

    private fun Selection.modStack() = MultiverseModStack(dat, dir, addons, addons == defaultSelection.addons)

    private fun manageAddons() {
        // The personal order is the whole stack (its archives include the catalogue's add-ons): start from what Play uses.
        if (defaultSelection.ids == setOf("mine")) return chooseAddons(personal, defaultSelection.ids, personal)
        val ids = preferences.getStringSet("enabled", null).orEmpty().toSet()
        val chosen = preferences.getStringSet("personal", null)
        chooseAddons(personal, if (preferences.contains("enabled")) ids else fullSelection.ids,
            personal.filter { chosen == null || it.name in chosen })
    }

    private fun profileDirectory(key: String) = if (key.isEmpty()) dir else File(dir, "profiles/$key")
    private val profileDir: File get() = profileDirectory(activeProfileKey).apply { mkdirs() }

    private var view: GameView? = null
    private var deck: TargetDeck? = null
    private var resourcesForRun: MultiverseFiles? = null
    private var closing = false
    private var ready=false
    private var picking=0

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        ftl.browser.BrowserHsScan.cacheDir = cacheDir
        window.decorView.systemUiVisibility=5894
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        frame=FrameLayout(this)
        status=TextView(this).apply { gravity=17; textSize=19f }
        frame.addView(status,FrameLayout.LayoutParams(-1,-1))
        setContentView(frame)
        picking=state?.getInt("picker",-1) ?: -1
        playDefault = state?.getBoolean("playDefault") ?: intent.getBooleanExtra(EXTRA_PLAY_DEFAULT, false)
        if(picking<0) setup()
    }
    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("picker", picking)
        out.putBoolean("playDefault", playDefault)
    }
    private fun setup() {
        val missing=packs.filterNot { File(dir,it.name).isFile }
        if (missing.isEmpty()) {
            if (playDefault) {
                launchSelected(defaultSelection, fromPicker = false)
            } else manageAddons()
            return
        }
        status.visibility = View.VISIBLE
        val next=missing.first()
        status.text="Multiverse 5.5.1"
        AlertDialog.Builder(this).setTitle("Multiverse setup")
            .setMessage("Files still needed:\n"+missing.joinToString("\n") { "${it.title} ${it.version}" }+
                "\n\nChoose ${next.title} locally, or download the missing packs from the official releases."+
                if(packs[1] in missing) " The assets download is 712 MB." else "")
            .setPositiveButton("Choose file") { _,_ ->
                picking=packs.indexOf(next)
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE);type="*/*" },72)
            }.setNeutralButton("Download missing") { _,_ -> work {
                missing.forEach(::download)
            } }.setNegativeButton("Back") { _,_->goBack() }.setOnCancelListener { goBack() }.show()
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun chooseAddons(personal: List<Pack>, ids: Set<String>, lastPersonal: List<Pack>) {
        status.visibility = View.GONE
        val controls = ContextThemeWrapper(this, android.R.style.Theme_Material)
        val selected = requiredAddons(ids).toMutableSet()
        var chosenPersonal = lastPersonal.map { it.name }.toSet()
        val boxes = mutableMapOf<String, CheckBox>()
        val summary = TextView(controls).apply {
            textSize = 16f
            minHeight = dp(48)
            gravity = android.view.Gravity.CENTER_VERTICAL
            setTextColor(0xffbcd9d6.toInt())
        }
        val personalButton = addonButton(controls)
        val playButton = addonButton(controls, primary = true)
        val allButton = addonButton(controls)
        val allIds = addonCatalog.filter { it.id != "mine" || personal.isNotEmpty() }.map { it.id }.toSet()
        fun chosenPacks() = personal.filter { it.name in chosenPersonal }
        fun refresh() {
            if (chosenPersonal.isEmpty()) selected.remove("mine")
            boxes.forEach { (id, box) -> box.isChecked = id in selected }
            val selection = Selection(selected.toSet(), chosenPacks())
            val key = selection.profileKey
            val run = File(profileDirectory(key), "run.xml")
            val missing = selection.addons.filterNot { File(dir, it.name).isFile }
            val missingBytes = missing.sumOf { it.maxBytes }
            val prepared = missing.isEmpty() && selection.modStack().isPrepared()
            val stack = if (selected.isEmpty()) "Base Multiverse" else {
                val count = selected.count { it != "mine" }
                val catalogue = "$count add-on${if (count == 1) "" else "s"}"
                if ("mine" in selected) "$catalogue · ${chosenPersonal.size} personal" else catalogue
            }
            val profile = when {
                run.isFile -> "Saved run available"
                key.isEmpty() -> "Base Multiverse profile"
                key == PERSONAL_PROFILE -> "Your save · no run in progress"
                File(profileDirectory(key), "profile.xml").isFile -> "Separate profile · no saved run"
                else -> "New profile for this combination"
            }
            summary.text = "$stack · $profile" + when {
                missing.any { it.url.isEmpty() } -> "\nPersonal archives missing"
                missingBytes != 0L -> "\nDownload: ${sizeLabel(missingBytes)}"
                prepared -> "\nReady to play"
                else -> "\nThe first launch builds the cache"
            }
            personalButton.text = if (personal.isEmpty()) "My mods (add)" else "My mods (${chosenPersonal.size})"
            playButton.text = when {
                run.isFile -> "Open saved stack"
                else -> "Play selected"
            }
            allButton.text = if (selected == allIds) "Clear all" else "Select all"
        }

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), 0, dp(20), dp(8))
            addView(summary)
        }
        val catalogueRows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(catalogueRows) }
        body.addView(scroll, LinearLayout.LayoutParams(-1, dp(190)))
        for (pair in addonCatalog.chunked(2)) {
            val row = LinearLayout(this)
            for (addon in pair) {
                val needed = addonPacks(setOf(addon.id)).filterNot { File(dir, it.name).isFile }.sumOf { it.maxBytes }
                val name = addon.main.title
                val checkbox = CheckBox(controls).apply {
                    text = if (needed == 0L) name else "$name · ${sizeLabel(needed)}"
                    textSize = 16f
                    buttonTintList = ColorStateList(
                        arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_checked), intArrayOf()),
                        intArrayOf(0xff526467.toInt(), 0xff9ceac4.toInt(), 0xff92aaaa.toInt())
                    )
                    minHeight = dp(46)
                    isEnabled = addon.id in allIds
                    setOnClickListener {
                        if (isChecked) {
                            if (addon.id == "mine" && chosenPersonal.isEmpty()) chosenPersonal = personal.map { it.name }.toSet()
                            selected.add(addon.id)
                            selected.addAll(requiredAddons(selected))
                        } else {
                            selected.remove(addon.id)
                            if (addon.id == "trc") selected.remove("fr")
                        }
                        refresh()
                    }
                }
                boxes[addon.id] = checkbox
                row.addView(checkbox, LinearLayout.LayoutParams(0, -2, 1f))
            }
            if (pair.size == 1) row.addView(Space(this), LinearLayout.LayoutParams(0, 0, 1f))
            catalogueRows.addView(row)
        }
        fun toolbar(vararg buttons: Button) = LinearLayout(this).apply {
            for (button in buttons) {
                addView(button, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    topMargin = dp(5)
                    marginEnd = if (button === buttons.last()) 0 else dp(7)
                })
            }
        }
        val modPages = addonButton(controls).apply { text = "Mod pages"; setOnClickListener { showModPages() } }
        val back = addonButton(controls).apply { text = "Back" }
        body.addView(toolbar(allButton, personalButton, modPages))
        body.addView(toolbar(back, playButton))
        val dialog = AlertDialog.Builder(this).setTitle("Multiverse add-ons").setView(body)
            .setOnCancelListener { goBack() }.create()
        back.setOnClickListener { dialog.dismiss(); goBack() }
        allButton.setOnClickListener {
            if (selected == allIds) selected.clear() else {
                selected.addAll(allIds)
                chosenPersonal = personal.map { it.name }.toSet()
            }
            refresh()
        }
        personalButton.setOnClickListener { dialog.dismiss(); myMods() }
        playButton.setOnClickListener {
            dialog.dismiss()
            launchSelected(Selection(selected.toSet(), chosenPacks()), fromPicker = true)
        }
        refresh()
        dialog.show()
    }

    private fun addonButton(context: ContextThemeWrapper, primary: Boolean = false) = Button(context).apply {
        isAllCaps = false
        textSize = 15f
        setTextColor(if (primary) 0xff101c1d.toInt() else 0xffe3f0ec.toInt())
        setPadding(dp(5), 0, dp(5), 0)
        val shape = GradientDrawable().apply {
            cornerRadius = dp(6).toFloat()
            setColor(if (primary) 0xff9ceac4.toInt() else 0xff203038.toInt())
            setStroke(dp(1), 0xff86a7aa.toInt())
        }
        background = RippleDrawable(ColorStateList.valueOf(0x328fc9c4), shape, null)
    }

    // ---- THOR-PERSONAL (Claude, 2026-12-15): My mods. Switch personal mods on and off, change their load order, import a
    // folder of archives, download the listed mods that have direct links. Changes are written to personal/order.txt,
    // then the add-on screen opens again so every list is read afresh (Play loads exactly the mods switched on). ----
    private fun myMods() {
        val controls = ContextThemeWrapper(this, android.R.style.Theme_Material)
        val known = MyMods.known(this)
        val entries = MyMods.read(dir, known).toMutableList()
        val original = entries.map { it.file to it.enabled }
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val heading = TextView(controls).apply {
            textSize = 15f
            setTextColor(0xffbcd9d6.toInt())
            setPadding(0, dp(4), 0, dp(6))
        }
        fun render() {
            rows.removeAllViews()
            heading.text = if (entries.isEmpty()) "No mods yet. Import a folder of mod archives, or download the listed mods." else
                "${entries.count { it.enabled }} of ${entries.size} on. Top loads first; ▲ ▼ move a mod. Patches marked LAST stay at the bottom."
            for ((i, e) in entries.withIndex()) {
                val row = LinearLayout(this).apply { gravity = android.view.Gravity.CENTER_VERTICAL }
                val box = CheckBox(controls).apply {
                    text = "${i + 1}. ${e.title}"
                    textSize = 15f
                    isChecked = e.enabled
                    buttonTintList = ColorStateList.valueOf(0xff9ceac4.toInt())
                    setOnCheckedChangeListener { _, on -> e.enabled = on; heading.text = "${entries.count { it.enabled }} of ${entries.size} on." }
                }
                row.addView(box, LinearLayout.LayoutParams(0, -2, 1f))
                for ((label, step) in listOf("▲" to -1, "▼" to 1)) {
                    row.addView(addonButton(controls).apply {
                        text = label
                        isEnabled = i + step in entries.indices
                        setOnClickListener {
                            java.util.Collections.swap(entries, i, i + step)
                            render()
                            rows.getChildAt(i + step)?.let { (it as LinearLayout).getChildAt(if (step < 0) 1 else 2).requestFocus() }
                        }
                    }, LinearLayout.LayoutParams(dp(52), dp(42)).apply { marginStart = dp(6) })
                }
                rows.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
            }
        }
        render()
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), 0, dp(20), dp(8))
            addView(heading)
            addView(ScrollView(context).apply { addView(rows) }, LinearLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels - dp(260)).coerceIn(dp(120), dp(250))))
        }
        val all = addonButton(controls).apply { text = "All on / off" }
        val import = addonButton(controls).apply { text = "Import from folder" }
        val get = addonButton(controls).apply { text = "Download listed" }
        val cancel = addonButton(controls).apply { text = "Cancel" }
        val save = addonButton(controls, primary = true).apply { text = "Save" }
        fun toolbar(vararg buttons: Button) = LinearLayout(this).apply {
            for (button in buttons) addView(button, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                topMargin = dp(5); marginEnd = if (button === buttons.last()) 0 else dp(7)
            })
        }
        body.addView(toolbar(all, import, get))
        body.addView(toolbar(cancel, save))
        val dialog = AlertDialog.Builder(this).setTitle("My mods · load order").setView(body)
            .setOnCancelListener { manageAddons() }.create()
        fun changed() = entries.map { it.file to it.enabled } != original
        all.setOnClickListener {
            val on = entries.any { !it.enabled }
            entries.forEach { it.enabled = on }
            render()
        }
        cancel.setOnClickListener { dialog.dismiss(); manageAddons() }
        save.setOnClickListener {
            dialog.dismiss()
            if (changed()) { MyMods.write(dir, entries); reopenAddons() } else manageAddons()
        }
        import.setOnClickListener {
            if (changed()) MyMods.write(dir, entries)
            dialog.dismiss()
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 73)
        }
        get.setOnClickListener {
            if (changed()) MyMods.write(dir, entries)
            dialog.dismiss()
            downloadListed(known)
        }
        dialog.show()
    }

    /** Opens the add-on screen in a fresh activity, so the personal list and the default stack are read again. */
    private fun reopenAddons() = toAddonPicker()

    private fun downloadListed(known: List<MyMods.Known>) {
        val offer = MyMods.downloadable(dir, known)
        val manual = known.filter { it.url == null && !File(MyMods.folder(dir), it.file).isFile }
        if (offer.isEmpty()) {
            AlertDialog.Builder(this).setTitle("Download listed mods")
                .setMessage("Every listed mod with a direct download is already here." +
                    if (manual.isEmpty()) "" else "\n\n${manual.size} come only from their pages (Mod pages): download them on a computer with tools/ftl-mods.py, then Import from folder.")
                .setPositiveButton("OK") { _, _ -> myMods() }.setOnCancelListener { myMods() }.show()
            return
        }
        val checked = BooleanArray(offer.size) { true }
        AlertDialog.Builder(this).setTitle("Download from the authors' releases")
            .setMultiChoiceItems(offer.map { "${it.name} ${it.version} · ${sizeLabel(it.size)}" }.toTypedArray(), checked) { _, i, on -> checked[i] = on }
            .setNegativeButton("Back") { _, _ -> myMods() }
            .setPositiveButton("Download") { _, _ ->
                val chosen = offer.filterIndexed { i, _ -> checked[i] }
                status.visibility = View.VISIBLE
                thread {
                    try {
                        MyMods.download(dir, known, chosen) { m, bytes -> runOnUiThread { status.text = "${m.name} · ${bytes / 1_000_000} MB" } }
                        runOnUiThread {
                            Toast.makeText(this, "Downloaded ${chosen.size} mod${if (chosen.size == 1) "" else "s"}" +
                                if (manual.isEmpty()) "" else ". ${manual.size} more come from their pages (Mod pages).", Toast.LENGTH_LONG).show()
                            reopenAddons()
                        }
                    } catch (e: Exception) { errorScreen(e, true) }
                }
            }.setOnCancelListener { myMods() }.show()
    }

    private fun choosePersonal(packs: List<Pack>, current: Set<String>, apply: (Set<String>) -> Unit) {
        val checked = current.toMutableSet()
        val dialog = AlertDialog.Builder(this).setTitle("Personal mods · load order")
            .setMultiChoiceItems(packs.map { "${it.title} · ${sizeLabel(it.maxBytes)}" }.toTypedArray(),
                packs.map { it.name in checked }.toBooleanArray()) { _, index, on ->
                if (on) checked.add(packs[index].name) else checked.remove(packs[index].name)
            }.setNegativeButton("Cancel", null)
            .setNeutralButton("Clear all", null)
            .setPositiveButton("Apply") { _, _ -> apply(checked) }.create()
        dialog.setOnShowListener {
            val toggle = dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
            fun label() { toggle.text = if (checked.isEmpty()) "Select all" else "Clear all" }
            label()
            dialog.listView.setOnItemClickListener { _, _, index, _ ->
                val name = packs[index].name
                if (dialog.listView.isItemChecked(index)) checked.add(name) else checked.remove(name)
                label()
            }
            toggle.setOnClickListener {
                val selectAll = checked.isEmpty()
                for ((index, pack) in packs.withIndex()) {
                    dialog.listView.setItemChecked(index, selectAll)
                    if (selectAll) checked.add(pack.name) else checked.remove(pack.name)
                }
                label()
            }
        }
        dialog.show()
    }

    private fun sizeLabel(bytes: Long) = if (bytes < 1_000_000L) "${(bytes + 999) / 1000} kB" else "${(bytes + 999_999) / 1_000_000} MB"

    private fun showModPages() {
        val pages = addonCatalog.filter { it.id != "mine" }.map { "${it.main.title} ${it.main.version}" to it.page } +
            MyMods.known(this).map { "${it.name} ${it.version}" + (if (it.url == null) " · from its page" else "") to it.page }
        AlertDialog.Builder(this).setTitle("Mod pages")
            .setItems(pages.map { it.first }.toTypedArray()) { _, index ->
                val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(pages[index].second))
                try { startActivity(intent) } catch (_: android.content.ActivityNotFoundException) {
                    Toast.makeText(this, "A browser is needed to open mod pages.", Toast.LENGTH_SHORT).show()
                }
            }.setNegativeButton("Back", null).show()
    }

    private fun rememberSelection(selection: Selection) {
        preferences.edit().putStringSet("enabled", selection.ids)
            .putStringSet("personal", selection.personal.map { it.name }.toSet())
            .putString("profileKey", selection.profileKey).apply()
    }

    private fun download(p: Pack) = downloadPack(dir, p, progressFor(p))
    private fun install(p: Pack, input: java.io.InputStream) = installPack(dir, p, input, progressFor(p))
    private fun progressFor(p: Pack): (Long) -> Unit {
        var shown=-1L
        return { bytes ->
            val mb=bytes/1000000
            if(mb!=shown) { shown=mb; runOnUiThread { status.text="${p.title} · $mb MB" } }
        }
    }
    private fun work(op:()->Unit) {
        thread { try { op();runOnUiThread { if(!isFinishing && !isDestroyed) setup() } } catch(e:Exception){ errorScreen(e,true) } }
    }
    override fun onActivityResult(code:Int,result:Int,data:Intent?) {
        super.onActivityResult(code,result,data)
        if (code == 73) {
            val tree = data?.data
            if (result != RESULT_OK || tree == null) { myMods(); return }
            status.visibility = View.VISIBLE
            thread {
                try {
                    val copied = MyMods.importTree(this, dir, tree, MyMods.known(this)) { name -> runOnUiThread { status.text = "Importing $name" } }
                    runOnUiThread {
                        Toast.makeText(this, if (copied.isEmpty()) "No .zip or .ftl mods in that folder." else "Imported ${copied.size} mod${if (copied.size == 1) "" else "s"}.", Toast.LENGTH_LONG).show()
                        if (copied.isEmpty()) myMods() else reopenAddons()
                    }
                } catch (e: Exception) { errorScreen(e, true) }
            }
            return
        }
        if(code!=72) return
        val p=packs.getOrNull(picking)
        picking=-1
        val uri=data?.data
        if(result!=RESULT_OK || uri==null || p==null){setup();return}
        work { requireNotNull(contentResolver.openInputStream(uri)).use { install(p,it) } }
    }
    private fun errorScreen(e:Throwable,retry:Boolean=false) = runOnUiThread {
        android.util.Log.e("FTL-MV","Multiverse",e)
        if(!isFinishing && !isDestroyed) AlertDialog.Builder(this).setTitle("Multiverse could not continue")
            .setMessage(e.message ?: e.javaClass.simpleName).setPositiveButton(if(retry) "Try again" else "Close") { _,_->if(retry) setup() else toLauncher() }
            .setOnCancelListener { toLauncher() }.show()
    }
    private fun launchSelected(selection: Selection, fromPicker: Boolean) {
        if (preparingStack) return
        preparingStack = true
        launchStarted = SystemClock.elapsedRealtime()
        activeProfileKey = selection.profileKey
        status.visibility = View.VISIBLE
        status.text = "Loading prepared mods…"
        thread {
            try {
                val missing = selection.addons.filterNot { File(dir, it.name).isFile }
                val missingPersonal = missing.filter { it.url.isEmpty() }
                if (missingPersonal.isNotEmpty()) {
                    throw java.io.IOException("Missing files in personal/order.txt:\n" + missingPersonal.joinToString("\n") { it.name })
                }
                missing.forEach(::download)
                // Fingerprint after any downloads so one launch can prepare and open the same stack.
                val stack = selection.modStack()
                val gameFiles = try {
                    stack.open(assets, selection.ids, activeProfileKey)
                } catch (_: ModsNeedPreparation) {
                    runOnUiThread { status.text = "Preparing mod data…" }
                    stack.prepare { message -> runOnUiThread { status.text = message } }
                    stack.open(assets, selection.ids, activeProfileKey)
                }
                resourcesForRun = gameFiles
                if (activeProfileKey.isNotEmpty()) seedProfile()
                if (fromPicker) rememberSelection(selection)
                Log.i("FTL-MV-Load", "Prepared mod files opened in ${SystemClock.elapsedRealtime() - launchStarted} ms")
                GameFiles.install(gameFiles)
                ModSession.current = gameFiles.session
                LuaLibs.current = LuaLibs(File(profileDir, "lua").apply { mkdirs() }.path, false, profileDir.path, emptyList())
                runOnUiThread {
                    preparingStack = false
                    if (!isFinishing && !isDestroyed) {
                        status.text = "Starting Multiverse…"
                        play()
                    }
                }
            } catch (e: Throwable) {
                runOnUiThread { preparingStack = false }
                errorScreen(e, retry = !fromPicker)
            }
        }
    }

    private fun seedProfile() {
        val target = saved("profile")
        try {
            target.openRead().use { return }
        } catch (_: java.io.FileNotFoundException) {
            // First launch of this combination.
        }
        val source = try { AtomicFile(File(dir, "profile.xml")).openRead() }
            catch (_: java.io.FileNotFoundException) { return }
        source.use { input ->
            val out = target.startWrite()
            try {
                input.copyTo(out)
                target.finishWrite(out)
            } catch (e: Exception) {
                target.failWrite(out)
                throw e
            }
        }
    }
    private fun saved(kind:String)=AtomicFile(File(profileDir,"$kind.xml"))
    private fun read(kind:String)=try { saved(kind).openRead().bufferedReader().use { it.readText() } } catch(_:java.io.FileNotFoundException){null}
    private fun play() {
        val restored = SaveBackups.applyPending(profileDir)
        if (restored.isNotEmpty()) Toast.makeText(this, "Restored: " + restored.joinToString(" and "), Toast.LENGTH_LONG).show()
        AndroidHost.set(object:AndroidHost {
            override fun onSave(kind:String, xml:String?) {
                if(kind !in setOf("settings","profile","run"))return
                val file=saved(kind)
                if(xml==null){SaveBackups.deleting(profileDir,kind);file.delete();return}
                val bytes=xml.toByteArray()
                val output=file.startWrite()
                try { output.write(bytes);file.finishWrite(output) } catch(e:Exception){ file.failWrite(output);throw e }
                SaveBackups.saved(profileDir,kind,bytes)
            }
            override fun exit()=runOnUiThread { finish() }
            override fun luaExit(source:String)=exit()
            override fun luaLog(kind:Int,text:String){android.util.Log.println(if(kind>=3) 6 else 4,"FTL-MV-Lua",text)}
        })
        val renderer=GameRenderer(ScreenFit(),resources.displayMetrics.heightPixels,
            start={BrowserEngine.start(true,read("run"),read("profile"),read("settings"))
                ready=true
                val errors=BrowserEngine.hsErrorBoxes().toList()
                if(errors.isNotEmpty()) runOnUiThread { HsErrorBox.showAll(this,errors) {} }
            },
            onReady={runOnUiThread {
                status.visibility=View.GONE
                Log.i("FTL-MV-Load", "First game frame in ${SystemClock.elapsedRealtime() - launchStarted} ms")
            }},onError={errorScreen(it)},
            onKeyboard={show,y->runOnUiThread {view?.showKeyboard(show,y)}},
            onDropped={items->runOnUiThread {Toast.makeText(this,"Missing saved content: "+items.joinToString(),Toast.LENGTH_LONG).show()} },
            combatAutoPause = intent.getBooleanExtra(CombatStartPause.EXTRA_ENABLED, CombatStartPause.enabled(this)))
        val second=getSystemService(DisplayManager::class.java).getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull { it.displayId!=windowManager.defaultDisplay.displayId }
        renderer.dual = second != null
        val game=GameView(this,renderer)
        val input=Input(renderer)
        val outline=ShipDragOutline(frame)
        game.input=input
        game.setOnTouchListener { _,e->
            outline.track(e,renderer.dual && renderer.page in 1..2 && !renderer.armed)
            input.onTouch(e)
        }
        view=game
        frame.addView(game,0,FrameLayout.LayoutParams(-1,-1))
        game.requestFocus()
        if (second != null) {
            fun resize() { if (frame.width > 0 && game.layoutParams.width != frame.width*3)
                game.layoutParams = FrameLayout.LayoutParams(frame.width*3,-1,android.view.Gravity.LEFT) }
            frame.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> resize() }
            resize()
        }
        AudioMixer.get().start()
        game.onResume()

        if(second!=null) deck=TargetDeck(this,second,game,renderer).also { it.show() }
        pointer.start()
        // THOR-PERSONAL: test hook. Lines in <profile dir>/console.txt run as Hyperspace console commands once a run
        // is open (e.g. "SYS dd_corruptor"), then the file is deleted. Used to check layouts without editing saves.
        thread(isDaemon = true) {
            val file = File(profileDir, "console.txt")
            while (!closing && !isDestroyed) {
                Thread.sleep(2000)
                if (!file.isFile) continue
                val lines = file.readLines().map { it.trim() }.filter { it.isNotEmpty() }
                game.queueEvent {
                    val state = BrowserEngine.getGame().currentState as? mv.xyz.znix.xftl.game.InGameState
                    if (state != null) {
                        for (l in lines) { android.util.Log.i("FTL-MV", "console: $l"); mv.xyz.znix.xftl.hs.render.HsConsole.run(state, l) }
                        file.delete()
                    }
                }
            }
        }
    }
    internal fun controllerTouchInput() { ftl.android.app.game.PadTargets.lastWasPad = false; pointer.touchInput() }
    private fun displayBoxes(lower: Boolean):List<ftl.android.app.game.PadBox> {
        if (lower) return deck?.padBoxes().orEmpty()
        val frame=ftl.android.app.game.PadTargets.frame
        val t=GameRenderer.active ?: return emptyList()
        val ox=t.frameLeft; val oy=t.frameTop; val kx=t.frameScaleX; val ky=t.frameScaleY
        return frame.boxes.filter { it.kind !in listOf("enemy","roster","boarder") &&
            (!frame.flight || GameRenderer.active?.page==2 || deck==null || it.kind in listOf("crew","door","room")) }.map { b ->
            b.copy(x=ox+b.x*kx,y=oy+b.y*ky,w=b.w*kx,h=b.h*ky)
        }
    }
    private var cursorCache: CursorSettings? = null
    private val cursorSettings: CursorSettings get() = cursorCache ?: CursorSettings.read(this).also { cursorCache = it }

    /** Title-screen options panel (lower screen): leave the game for the add-on picker or the launcher menu. */
    internal fun toAddonPicker() { setResult(RESULT_ADDONS); finish() }
    internal fun toLauncher() { setResult(RESULT_LAUNCHER); finish() }
    /** Saves screen (lower screen): the copies of this profile's saves and the saves of older mod lists. */
    internal fun saveEntries() = SaveBackups.list(profileDir, File(dir, "profiles"))
    /** Restores [entry] when the game starts again (leaving the game saves it once more), then restarts it. */
    internal fun restoreSave(entry: SaveBackups.Entry) {
        SaveBackups.stage(profileDir, entry)
        setResult(RESULT_PLAY); finish()
    }
    // THOR-PERSONAL: Back out of a menu: to the game when the picker was opened from its title panel, else the launcher.
    private fun goBack() { setResult(if (fromGame) RESULT_PLAY else RESULT_LAUNCHER); finish() }
    private val fromGame get() = intent.getBooleanExtra(EXTRA_FROM_GAME, false)
    internal fun openCursorSettings() = runOnUiThread { showCursorSettings(this, { cursorCache = it }, {}) }
    private val pointer=ftl.android.app.game.ShipPadPointer(
        { lower -> if(lower) deck?.pointerSurface else view },::displayBoxes,
        { command -> view?.queueEvent { command() } }, { cursorSettings },
        { lower, x, y ->
            if (lower) deck?.controllerRightClick(x, y)
            else GameRenderer.active?.let { it.controllerRightClick(it.gameX(x), it.gameY(y)) }
        },
        { x, y -> GameRenderer.active?.let { r -> r.events.add(Runnable {
            if (BrowserEngine.running()) BrowserEngine.mouse(r.gameX(x), r.gameY(y), 0, 0)
        }) } })
    private val pad=ftl.android.app.game.ThorPad({ PadTargets.frame.flight && !PadTargets.frame.modal }) { action ->
        val direction=when(action.name) {
            "LEFT" -> -1 to 0
            "RIGHT" -> 1 to 0
            "UP" -> 0 to -1
            "DOWN" -> 0 to 1
            else -> null
        }
        if (direction!=null && pointer.direction(direction.first,direction.second)) return@ThorPad
        if (action == ThorPad.Action.SWAP_SCREEN) { pointer.swapScreen(); return@ThorPad }
        if(action.name=="BACK" || action.name=="MENU") pointer.reset()
        if (action.hotkey == null && !action.deck && action != ThorPad.Action.PAUSE) PadTargets.nativeFocus=true
        view?.queueEvent {
            if (!BrowserEngine.running()) return@queueEvent
            val state=BrowserEngine.getGame().currentState as? mv.xyz.znix.xftl.game.InGameState
            if (state?.shipUI?.controlDeck(action) == true) return@queueEvent
            val menu = BrowserEngine.getGame().currentState as? mv.xyz.znix.xftl.game.MainMenuState
            if (menu?.controllerMenu(action) == true) return@queueEvent
            // Ship select (Claude, 2026-12-02): L1 / R1 cycle the ships, L2 / R2 their layouts (A/B/C).
            val hangar = BrowserEngine.getGame().currentState as? mv.xyz.znix.xftl.hangar.SelectShipState
            if (hangar?.controllerList(action) == true) return@queueEvent
            if (hangar != null && hangar.padCycles) when (action) {
                ThorPad.Action.PREVIOUS -> { hangar.selectNextShip(-1); return@queueEvent }
                ThorPad.Action.NEXT -> { hangar.selectNextShip(1); return@queueEvent }
                ThorPad.Action.CARGO -> { hangar.cycleShipVariant(-1); return@queueEvent }
                ThorPad.Action.UPGRADES -> { hangar.cycleShipVariant(1); return@queueEvent }
                else -> Unit
            }
            when(action) {
                ThorPad.Action.BACK -> BrowserEngine.menuCancel()
                ThorPad.Action.UP -> view?.input?.pressed(265)
                ThorPad.Action.DOWN -> view?.input?.pressed(264)
                ThorPad.Action.LEFT -> view?.input?.pressed(263)
                ThorPad.Action.RIGHT -> view?.input?.pressed(262)
                ThorPad.Action.ACCEPT -> view?.input?.pressed(257)
                else -> Unit
            }
        }
    }
    internal fun controllerKey(event: android.view.KeyEvent) = (ready && (pointer.key(event) || pad.key(event)))
        .also { if (it) ftl.android.app.game.PadTargets.lastWasPad = true }
    internal fun controllerMotion(event: android.view.MotionEvent) = (ready && (pad.motion(event) or pointer.motion(event)))
        .also { if (it) ftl.android.app.game.PadTargets.lastWasPad = true }
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN) controllerTouchInput()
        return super.dispatchTouchEvent(event)
    }
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        ftl.android.app.game.FaceButtons.swap(event).let { controllerKey(it) || super.dispatchKeyEvent(it) }

    // The game view holds the focus from the start (Claude, 2026-12-16): with nothing focused, Android spends the first
    // D-pad press after a touch on leaving touch mode and focusing a view, and the game only saw that press's release.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && view?.hasFocus() == false) view?.requestFocus()
    }
    override fun dispatchGenericMotionEvent(event: android.view.MotionEvent): Boolean =
        controllerMotion(event) || super.dispatchGenericMotionEvent(event)

    override fun onPause(){
        view?.let { g ->g.queueEvent { if(ready && BrowserEngine.running()){ BrowserEngine.resetInput();BrowserEngine.focusChanged(false);BrowserEngine.save() } };g.onPause() }
        AudioMixer.get().setPaused(true);pointer.stop();pad.reset();super.onPause()
    }
    override fun onResume(){super.onResume();view?.onResume();pointer.start();view?.queueEvent { if(ready) BrowserEngine.focusChanged(true) };AudioMixer.get().setPaused(false)}
    override fun onBackPressed() {
        if (preparingStack) return
        if (view == null) super.onBackPressed() else view?.queueEvent { if (ready) BrowserEngine.menuCancel() }
    }
    override fun finish() {
        val gameView = view
        if (gameView == null) {
            super.finish()
            return
        }
        if (closing) return
        closing = true
        gameView.onPause()
        gameView.queueEvent {
            if (ready && BrowserEngine.running()) {
                BrowserEngine.save()
                BrowserEngine.shutdown()
            }
        }
        thread {
            gameView.shutdownAndWait()
            runOnUiThread {
                // Android gives Multiverse its own process. Release native Lua, GL and the
                // previous pack's registries before the launcher offers another selection.
                super.finish()
                android.os.Process.killProcess(android.os.Process.myPid())
            }
        }
    }
    companion object {
        /** Save folder (and the mod-set name stored in the saves) of the personal stack. */
        private const val PERSONAL_PROFILE = "personal"
        const val EXTRA_PLAY_DEFAULT = "playDefaultMultiverse"
        /** Results for the launcher: open the add-on picker, or the launcher menu (vanilla, ftl.dat, ...). */
        const val RESULT_ADDONS = RESULT_FIRST_USER + 1
        const val RESULT_LAUNCHER = RESULT_FIRST_USER + 2
        /** Relaunch the default stack (Back from the picker opened in-game). */
        const val RESULT_PLAY = RESULT_FIRST_USER + 3
        const val EXTRA_FROM_GAME = "addonsFromGame"
    }

    override fun onDestroy(){
        deck?.dismiss()
        view?.queueEvent { if(ready && BrowserEngine.running()){ BrowserEngine.save();BrowserEngine.shutdown() } }
        view?.shutdown();AudioMixer.get().stop();resourcesForRun?.close();AndroidHost.set(null)
        super.onDestroy()
    }
}
