package ftl.android.app.game

import android.os.Build
import android.system.Os
import android.util.AtomicFile
import android.util.Log
import ftl.mods.ArchiveRef
import ftl.mods.FTLMAN_VERSION
import ftl.mods.LuaStats
import ftl.mods.MergeResult
import ftl.mods.Zip
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.IdentityHashMap

/** A merged file inside the mapped cache file. */
internal class MappedEntry(private val map: java.nio.ByteBuffer, private val at: Int, private val size: Int) {
    fun read(): ByteArray = ByteArray(size).also { (map.duplicate().position(at) as java.nio.ByteBuffer).get(it) }
}

/** Counts the bytes taken from [input], so an entry's offset in the file is known. */
private class Counted(input: java.io.InputStream) : java.io.FilterInputStream(input) {
    var position = 0L
    override fun read(): Int = super.read().also { if (it >= 0) position++ }
    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) position += it }
    override fun skip(n: Long): Long = super.skip(n).also { position += it }
}

/** Cache the patched overlay. Images and audio stay in the original archives and are still loaded on demand. */
internal class ModMergeCache(private val dir: File, private val keep: Int, private val sources: List<File>) {
    private fun fingerprint(): String? = try {
        val metadata = buildString {
            appendLine("$FORMAT:$FTLMAN_VERSION")
            for (file in sources) {
                val stat = Os.stat(file.path)
                appendLine(file.canonicalPath)
                appendLine("${stat.st_dev}:${stat.st_ino}:${stat.st_size}:${file.lastModified()}:${stat.st_ctime}")
                if (Build.VERSION.SDK_INT >= 27) appendLine("${stat.st_mtim.tv_nsec}:${stat.st_ctim.tv_nsec}")
            }
        }
        MessageDigest.getInstance("SHA-256").digest(metadata.toByteArray()).joinToString("") { "%02x".format(it) }
    } catch (e: Exception) {
        Log.w("FTL-MV", "Could not fingerprint mod files", e)
        null
    }

    private val sourceKey = fingerprint()

    fun exists(): Boolean = sourceKey?.let { cacheFile(it).isFile } == true

    private fun cacheFile(key: String) = File(dir, "$key.bin")

    fun read(archives: List<Zip>): MergeResult? {
        val key = sourceKey?.takeIf { it == fingerprint() } ?: return null
        val file = cacheFile(key)
        if (!file.isFile) return null
        val cache = AtomicFile(file)
        return try {
            if (file.length() > MAX_BYTES) throw IOException("Oversized mod cache")
            // The merged files stay in the cache file, mapped outside the Java heap, and are copied out when read
            // (Claude, 2026-12-01): held as byte arrays they took about 58 MB of the 512 MB heap for the whole session.
            val counted = Counted(cache.openRead().buffered())  // first: it puts back a leftover backup file
            val map = java.io.RandomAccessFile(file, "r").use { it.channel.map(java.nio.channels.FileChannel.MapMode.READ_ONLY, 0, it.length()) }
            val result = DataInputStream(counted).use { input ->
                check(input.readInt() == FORMAT && input.readUTF() == key)
                val files = LinkedHashMap<String, Any>()
                repeat(input.count()) {
                    val name = input.readUTF()
                    val archive = input.readInt()
                    files[name] = if (archive == -1) {
                        val size = input.readInt()
                        check(size in 0..MAX_ENTRY_BYTES)
                        val at = counted.position
                        check(input.skipBytes(size) == size)
                        MappedEntry(map, at.toInt(), size)
                    } else ArchiveRef(archive, archives[archive].entries[input.readInt()])
                }
                val removed = LinkedHashSet<String>()
                repeat(input.count()) { removed.add(input.readUTF()) }
                check(input.read() == -1)
                MergeResult(files, removed, emptyList(), LuaStats())
            }
            if (fingerprint() == key) result.also { file.setLastModified(System.currentTimeMillis()) } else null
        } catch (e: Exception) {
            Log.w("FTL-MV", "Discarding unreadable prepared mod data", e)
            cache.delete()
            null
        }
    }

    fun write(archives: List<Zip>, result: MergeResult) {
        val key = sourceKey?.takeIf { it == fingerprint() }
            ?: throw IOException("Mod files changed during preparation. Prepare the stack again.")
        val data = result.files.values.filterIsInstance<ByteArray>()
        if (data.any { it.size > MAX_ENTRY_BYTES } || data.sumOf { it.size.toLong() } > MAX_BYTES / 2 ||
            result.files.size > MAX_ENTRIES || result.removed.size > MAX_ENTRIES) {
            throw IOException("This mod stack is too large to prepare.")
        }
        val file = cacheFile(key)
        val cache = AtomicFile(file)
        val indices = archives.map { zip ->
            IdentityHashMap<ftl.mods.ZipEntry, Int>().apply { zip.entries.forEachIndexed { i, entry -> put(entry, i) } }
        }
        val stream = cache.startWrite()
        try {
            val out = DataOutputStream(stream.buffered())
            out.writeInt(FORMAT)
            out.writeUTF(key)
            out.writeInt(result.files.size)
            for ((name, value) in result.files) {
                out.writeUTF(name)
                when (value) {
                    is ByteArray -> {
                        out.writeInt(-1)
                        out.writeInt(value.size)
                        out.write(value)
                    }
                    is ArchiveRef -> {
                        out.writeInt(value.archive)
                        out.writeInt(indices[value.archive].getValue(value.entry))
                    }
                    else -> error("Unknown cached overlay entry")
                }
            }
            out.writeInt(result.removed.size)
            result.removed.forEach(out::writeUTF)
            out.flush()
            if (stream.channel.size() > MAX_BYTES) throw IOException("This mod stack is too large to prepare.")
            cache.finishWrite(stream)
            if (!file.isFile) throw IOException("Could not save prepared mod data.")
        } catch (e: Throwable) {
            cache.failWrite(stream)
            throw e
        }
        dir.listFiles { old -> old.extension == "bin" && old != file }?.sortedByDescending { it.lastModified() }
            ?.drop(keep - 1)?.forEach { it.delete() }
    }

    private fun DataInputStream.count(): Int = readInt().also { check(it in 0..MAX_ENTRIES) }

    private companion object {
        // Bump when the file layout or patch results change. UI-only app updates can keep prepared stacks.
        const val FORMAT = 2
        const val MAX_ENTRIES = 250_000
        const val MAX_ENTRY_BYTES = 32 * 1024 * 1024
        const val MAX_BYTES = 128L * 1024 * 1024
    }
}
