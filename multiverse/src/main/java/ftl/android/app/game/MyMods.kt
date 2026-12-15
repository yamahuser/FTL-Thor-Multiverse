package ftl.android.app.game

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File

/**
 * THOR-PERSONAL (Claude, 2026-12-15): the player's own mods in `multiverse-551/personal/`.
 *
 * `order.txt` lists the archives in load order, one per line. A line starting with `#` that names an archive in the
 * folder is a mod that is there but switched off; other `#` lines are comments and are kept as they are.
 * Archives in the folder that the file does not mention count as switched off, at the end.
 *
 * `modlist.json` (from the repository's `mods/` folder, packed as an asset) describes known mods: their names,
 * official pages, and where a direct download exists, its URL and SHA-256.
 */
internal object MyMods {
    class Known(val file: String, val name: String, val version: String, val author: String, val page: String,
                val url: String?, val sha256: String, val size: Long, val description: String, val notes: String)

    class Entry(val file: String, var enabled: Boolean, val known: Known?) {
        val title get() = known?.let { "${it.name} ${it.version}".trim() } ?: file.substringBeforeLast('.')
    }

    fun known(context: Context): List<Known> = try {
        val text = context.assets.open("modlist.json").bufferedReader().use { it.readText() }
        val mods = org.json.JSONObject(text).getJSONArray("mods")
        (0 until mods.length()).map { i ->
            val m = mods.getJSONObject(i)
            Known(m.getString("file"), m.getString("name"), m.optString("version"), m.optString("author"),
                m.optString("page"), m.optString("url").ifEmpty { null }, m.optString("sha256"), m.optLong("size"),
                m.optString("description"), m.optString("notes"))
        }
    } catch (e: Exception) {
        android.util.Log.w("FTL-MV", "modlist.json", e)
        emptyList()
    }

    private val archive = Regex("(?i).+\\.(zip|ftl)$")
    fun folder(dir: File) = File(dir, "personal")
    private fun orderFile(dir: File) = File(folder(dir), "order.txt")

    /** Every archive in the folder, in load order, with its on/off state. */
    fun read(dir: File, known: List<Known>): List<Entry> {
        val present = (folder(dir).listFiles() ?: emptyArray()).filter { it.isFile && archive.matches(it.name) }.map { it.name }.toSet()
        val byFile = known.associateBy { it.file }
        val result = ArrayList<Entry>()
        val seen = HashSet<String>()
        val lines = orderFile(dir).takeIf { it.isFile }?.readLines().orEmpty()
        for (raw in lines) {
            val line = raw.trim()
            val off = line.startsWith("#")
            val name = line.removePrefix("#").trim()
            if (name in present && seen.add(name)) result.add(Entry(name, !off, byFile[name]))
        }
        for (name in present.sorted()) if (seen.add(name)) result.add(Entry(name, false, byFile[name]))
        return result
    }

    /** Writes [entries] back, keeping the comment lines at the top of the old file. */
    fun write(dir: File, entries: List<Entry>) {
        val file = orderFile(dir)
        val names = entries.map { it.file }.toSet()
        val header = file.takeIf { it.isFile }?.readLines().orEmpty()
            .takeWhile { it.trim().startsWith("#") && it.trim().removePrefix("#").trim() !in names }
            .ifEmpty { listOf("# FTL Thor personal mods, in load order. A line starting with # is switched off.") }
        folder(dir).mkdirs()
        val tmp = File(file.parentFile, "order.txt.part")
        tmp.writeText((header + entries.map { (if (it.enabled) "" else "#") + it.file }).joinToString("\n") + "\n")
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    /** Files that must load after everything else (their names say so, or the mod list does). */
    fun loadsLast(file: String, known: Known?) =
        Regex("(?i)patch[_-]?last|patch_after_all").containsMatchIn(file) || known?.notes?.contains("load last", true) == true

    /** Adds newly arrived [files] to the order: enabled, in the mod list's order, before the "load last" patches. */
    fun add(dir: File, known: List<Known>, files: List<String>, ordered: List<String>? = null) {
        val entries = read(dir, known).toMutableList()
        val incoming = (ordered ?: files.sortedBy { f -> known.indexOfFirst { it.file == f }.let { if (it < 0) Int.MAX_VALUE else it } })
            .filter { it in files }
        for (f in incoming) {
            entries.removeAll { it.file == f }
            val entry = Entry(f, true, known.firstOrNull { it.file == f })
            val at = if (loadsLast(f, entry.known)) entries.size
                else entries.indexOfFirst { loadsLast(it.file, it.known) }.let { if (it < 0) entries.size else it }
            entries.add(at, entry)
        }
        write(dir, entries)
    }

    /**
     * Copies every .zip / .ftl archive in the chosen folder [tree] into the personal folder. If the folder has an
     * `order.txt`, its order is used for those files. Returns the names copied.
     */
    fun importTree(context: Context, dir: File, tree: Uri, known: List<Known>, progress: (String) -> Unit): List<String> {
        val resolver = context.contentResolver
        val root = DocumentsContract.getTreeDocumentId(tree)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, root)
        val docs = ArrayList<Pair<String, String>>() // name, document id
        resolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) continue
                docs.add(c.getString(1) to c.getString(0))
            }
        }
        val target = folder(dir).apply { mkdirs() }
        var order: List<String>? = null
        val copied = ArrayList<String>()
        for ((name, id) in docs) {
            val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
            if (name.equals("order.txt", true)) {
                order = resolver.openInputStream(uri)?.bufferedReader()?.use { r ->
                    r.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
                }
                continue
            }
            if (!archive.matches(name) || name.contains('/')) continue
            progress(name)
            val part = File(target, "$name.part")
            resolver.openInputStream(uri)?.use { input -> part.outputStream().use { input.copyTo(it, 256 * 1024) } } ?: continue
            val dest = File(target, name)
            dest.delete()
            if (!part.renameTo(dest)) throw java.io.IOException("Could not store $name")
            copied.add(name)
        }
        if (copied.isNotEmpty()) add(dir, known, copied, order?.filter { it in copied }?.plus(copied.filter { c -> order?.contains(c) != true }))
        return copied
    }

    /** The known mods with a direct download that are not in the folder yet. */
    fun downloadable(dir: File, known: List<Known>) = known.filter { it.url != null && !File(folder(dir), it.file).isFile }

    /** Downloads [mods] (each checked against its SHA-256) and switches them on. */
    fun download(dir: File, known: List<Known>, mods: List<Known>, progress: (Known, Long) -> Unit) {
        val done = ArrayList<String>()
        try {
            for (m in mods) {
                downloadPack(dir, Pack(m.name, m.version, "personal/${m.file}", m.sha256, m.url!!, m.size + 1)) { progress(m, it) }
                done.add(m.file)
            }
        } finally {
            if (done.isNotEmpty()) add(dir, known, done)
        }
    }
}
