package ftl.android.app.game

import android.util.AtomicFile
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * THOR-PERSONAL (Claude, 2026-12-15): copies of the profile and the run, kept in `<profile>/backups/`.
 *
 * Every save of `run.xml` or `profile.xml` leaves a dated copy (at most one a minute, none when nothing changed),
 * and a run that is about to be deleted (game over, a new game over a saved one) is always copied first.
 * The last [KEEP_RECENT] copies of each kind stay, plus the first of each day for [KEEP_DAYS] days.
 *
 * A restore cannot overwrite the files while the game runs, because leaving the game saves it again. It is staged
 * in `<profile>/restore/` instead and moved into place by [applyPending] when the game starts next.
 */
object SaveBackups {
    const val KEEP_RECENT = 12
    const val KEEP_DAYS = 14
    private const val MIN_GAP_MS = 60_000L
    private val KINDS = setOf("run", "profile")
    private val stamp get() = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)

    class Entry(val file: File, val kind: String, val time: Long, val title: String, val detail: String)

    private fun folder(profile: File) = File(profile, "backups")

    /** Called after [kind] was saved as [bytes]. */
    fun saved(profile: File, kind: String, bytes: ByteArray) {
        if (kind !in KINDS) return
        try {
            val last = latest(profile, kind)
            if (last != null && last.length() == bytes.size.toLong() && last.readBytes().contentEquals(bytes)) return
            if (last != null && System.currentTimeMillis() - last.lastModified() < MIN_GAP_MS) {
                // Keep the newest state, not one a minute old: replace the latest copy.
                write(last, bytes)
                return
            }
            write(File(folder(profile), "$kind-${stamp.format(Date())}.xml"), bytes)
            prune(profile, kind)
        } catch (e: Exception) {
            android.util.Log.w("FTL-MV-Saves", "Backup of $kind failed", e)
        }
    }

    /** Called before [kind] is deleted: the copy is kept even if another was made a moment ago. */
    fun deleting(profile: File, kind: String, reason: String = "ended") {
        if (kind !in KINDS) return
        val current = File(profile, "$kind.xml")
        try {
            val bytes = AtomicFile(current).readFully()
            write(File(folder(profile), "$kind-${stamp.format(Date())}-$reason.xml"), bytes)
            prune(profile, kind)
        } catch (_: java.io.FileNotFoundException) {
        } catch (e: Exception) {
            android.util.Log.w("FTL-MV-Saves", "Backup of $kind before deleting failed", e)
        }
    }

    private fun write(file: File, bytes: ByteArray) {
        file.parentFile?.mkdirs()
        val atomic = AtomicFile(file)
        val out = atomic.startWrite()
        try { out.write(bytes); atomic.finishWrite(out) } catch (e: Exception) { atomic.failWrite(out); throw e }
    }

    private fun copies(profile: File, kind: String) =
        (folder(profile).listFiles() ?: emptyArray()).filter { it.isFile && it.name.startsWith("$kind-") && it.name.endsWith(".xml") }
            .sortedByDescending { it.name }

    private fun latest(profile: File, kind: String) = copies(profile, kind).firstOrNull { !it.name.contains("-ended") && !it.name.contains("-before") }

    private fun prune(profile: File, kind: String) {
        val all = copies(profile, kind)
        val days = HashSet<String>()
        val oldest = System.currentTimeMillis() - KEEP_DAYS * 86_400_000L
        // walk oldest first so the first copy of each day is the one kept
        val keep = HashSet<File>(all.take(KEEP_RECENT))
        for (f in all.reversed()) {
            val day = f.name.removePrefix("$kind-").take(8)
            if (f.lastModified() >= oldest && days.add(day)) keep.add(f)
        }
        for (f in all) if (f !in keep) f.delete()
    }

    /** Copies in this profile, newest first, then the saves left in other profile folders. */
    fun list(profile: File, profilesRoot: File): List<Entry> {
        val result = ArrayList<Entry>()
        for (f in (folder(profile).listFiles() ?: emptyArray()).filter { it.isFile && it.name.endsWith(".xml") }.sortedByDescending { it.lastModified() }) {
            val kind = KINDS.firstOrNull { f.name.startsWith("$it-") } ?: continue
            val note = when {
                f.name.contains("-ended") -> " (before it was deleted)"
                f.name.contains("-before") -> " (before a restore)"
                else -> ""
            }
            result.add(describe(f, kind, when (kind) { "run" -> "Run"; else -> "Profile" } + note))
        }
        for (other in (profilesRoot.listFiles() ?: emptyArray()).filter { it.isDirectory && it.canonicalPath != profile.canonicalPath }.sortedByDescending { it.lastModified() }) {
            for (kind in listOf("run", "profile")) {
                val f = File(other, "$kind.xml")
                if (f.isFile) result.add(describe(f, kind, (if (kind == "run") "Run" else "Profile") + " from an older mod list"))
            }
        }
        return result
    }

    private val when_ get() = SimpleDateFormat("MMM d, HH:mm", Locale.US)

    private fun attr(text: String, tag: String, name: String): String? {
        val start = text.indexOf("<$tag ")
        if (start < 0) return null
        val end = text.indexOf('>', start)
        val element = text.substring(start, if (end < 0) text.length else end)
        return Regex("\\b$name=\"([^\"]*)\"").find(element)?.groupValues?.get(1)
    }

    private fun describe(f: File, kind: String, what: String): Entry {
        val head = try { f.readText() } catch (_: Exception) { "" }
        val detail = if (kind == "run") {
            val ship = attr(head, "browserProgress", "title") ?: attr(head, "browserProgress", "ship") ?: "?"
            val sector = attr(head, "browserProgress", "sector")?.toIntOrNull()?.let { "sector ${it + 1}" }
            val beacons = attr(head, "browserProgress", "beacons")?.let { "$it beacons" }
            val scrap = attr(head, "resources", "SCRAP")?.let { "$it scrap" }
            val diff = attr(head, "browserProgress", "difficulty")?.lowercase()?.replaceFirstChar { it.uppercase() }
            listOfNotNull(ship, sector, beacons, scrap, diff).joinToString(" · ")
        } else {
            val games = attr(head, "browserStats", "games")
            val wins = attr(head, "browserStats", "wins")
            val achievements = Regex("<ach ").findAll(head).count()
            listOfNotNull(games?.let { "$it games" }, wins?.let { "$it wins" }, "$achievements achievements").joinToString(" · ")
        }
        return Entry(f, kind, f.lastModified(), "$what · ${when_.format(Date(f.lastModified()))}", detail)
    }

    /** Stages [entry] to replace its kind when the game starts next. */
    fun stage(profile: File, entry: Entry) {
        write(File(File(profile, "restore"), "${entry.kind}.xml"), AtomicFile(entry.file).readFully())
    }

    /** Moves staged restores into place, keeping a copy of what they replace. Returns the kinds restored. */
    fun applyPending(profile: File): List<String> {
        val staged = File(profile, "restore")
        val done = ArrayList<String>()
        for (kind in KINDS) {
            val f = File(staged, "$kind.xml")
            if (!f.isFile) continue
            try {
                deleting(profile, kind, "before-restore")
                write(File(profile, "$kind.xml"), f.readBytes())
                done.add(kind)
            } catch (e: Exception) {
                android.util.Log.w("FTL-MV-Saves", "Restoring $kind failed", e)
            }
            f.delete()
        }
        staged.delete()
        if (done.isNotEmpty()) android.util.Log.i("FTL-MV-Saves", "Restored ${done.joinToString()}")
        return done
    }
}
