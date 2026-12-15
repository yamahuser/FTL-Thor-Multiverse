package ftl.android.app.game

import android.content.res.AssetManager
import ftl.android.GameFiles
import ftl.android.ModSession
import ftl.android.app.data.DatFile
import ftl.android.app.data.isAudio
import ftl.android.app.mods.FtlmanLua
import ftl.mods.*
import java.io.File
import java.io.InputStream
import java.io.IOException
import java.security.MessageDigest
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipFile

internal data class Pack(val title: String, val version: String, val name: String, val sha: String, val url: String, val maxBytes: Long = 20_000_000L)
internal val packs = listOf(
    Pack("Hyperspace","1.23.2","Hyperspace.ftl","fa8205d5be603a4f01e1fc081097d1cb24b5a13588e403e65e6ff3a4f5173fa8","https://github.com/FTL-Hyperspace/FTL-Hyperspace/releases/download/v1.23.2/FTL.Hyperspace.1.23.2-Windows.zip"),
    Pack("Multiverse Assets","5.5","Assets.zip","0b7a1ba4e04838b0b4e46b0c3a1624ecce4fc405a8ae5d7bb35267a0f30843cf","https://github.com/FTL-Multiverse-Team/FTL-Multiverse-Releases/releases/download/v5.5/Multiverse.5.5.-.Assets.Patch.above.Data.zip",711632934L),
    Pack("Multiverse Data","5.5.1","Data.zip","487f7e198bb12818e655597a55b71a4d7ed1cd5a41f8d31cc270c801b72c68b0","https://github.com/FTL-Multiverse-Team/FTL-Multiverse-Releases/releases/download/v5.5.1/Multiverse.5.5.1.-.Data.zip")
)

internal fun downloadPack(dir: File, pack: Pack, progress: (Long) -> Unit) {
    val connection = java.net.URL(pack.url).openConnection() as java.net.HttpURLConnection
    connection.connectTimeout = 20_000
    connection.readTimeout = 60_000
    try {
        connection.inputStream.use { installPack(dir, pack, it, progress) }
    } finally {
        connection.disconnect()
    }
}

internal fun installPack(dir: File, pack: Pack, stream: InputStream, progress: (Long)->Unit) {
    val tmp = File.createTempFile("import-", ".part", dir)
    val inner = File.createTempFile("inner-", ".part", dir)
    fun copy(input: InputStream, dest: File, max: Long): String {
        val digest=MessageDigest.getInstance("SHA-256")
        var total=0L
        val buf=ByteArray(256*1024)
        dest.outputStream().use { out ->
            while (true) {
                val n=input.read(buf)
                if(n<0) break
                total+=n
                require(total<=max) { "File exceeds the expected download size" }
                out.write(buf,0,n)
                digest.update(buf,0,n)
                progress(total)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
    try {
        val hash=copy(stream,tmp,pack.maxBytes)
        val ready = if (hash==pack.sha) tmp else {
            require(pack==packs[0]) { "This file does not match ${pack.title} ${pack.version}." }
            ZipFile(tmp).use { zip ->
                val entry=requireNotNull(zip.getEntry("Hyperspace.ftl")) { "Select Hyperspace 1.23.2." }
                zip.getInputStream(entry).use { require(copy(it,inner,9950190L)==pack.sha) { "Wrong Hyperspace version." } }
            }
            inner
        }
        Files.move(ready.toPath(),File(dir,pack.name).toPath(),StandardCopyOption.ATOMIC_MOVE)
    } finally { tmp.delete(); inner.delete() }
}

internal class ModsNeedPreparation : IOException("Prepare this mod stack before playing.")

internal class MultiverseModStack(private val dat: File, private val dir: File, addons: List<Pack>, default: Boolean) {
    private val activePacks = packs + addons
    private val packFiles = activePacks.map { File(dir, it.name) }
    private val cache = ModMergeCache(File(dir, if (default) "prepared-default" else "prepared"),
        if (default) 1 else 3, listOf(dat) + packFiles)

    fun isPrepared() = cache.exists()

    private inline fun <T> withSources(block: (DatFile, List<Zip>) -> T): T {
        val base = DatFile(dat)
        val archives = ArrayList<Zip>(packFiles.size)
        try {
            packFiles.forEach { archives.add(Zip.open(it)) }
            return block(base, archives)
        } catch (e: Throwable) {
            archives.forEach { runCatching { it.close() } }
            runCatching { base.close() }
            throw e
        }
    }

    fun prepare(onStatus: (String) -> Unit) = withSources { base, archives ->
        try {
            android.util.Log.i("FTL-MV-Load", "Preparing ${activePacks.size} mod archives")
            val merged = mergeMods(base.entries.keys.toList(), { base.read(it) ?: byteArrayOf() },
                activePacks.mapIndexed { i, pack -> MergeArchive(pack.title, archives[i]) }, lazyBinary = true,
                baseSize = { base.entries[it]?.length?.toLong() ?: 0L }, patchNative = FtlmanLua,
                onProgress = { progress ->
                    if (progress.file == 0) onStatus("Preparing ${progress.archive + 1}/${activePacks.size}: ${progress.name}")
                })
            cache.write(archives, merged)
            android.util.Log.i("FTL-MV-Load", "Prepared overlay written (${activePacks.size} archives)")
        } finally {
            archives.forEach { it.close() }
            base.close()
        }
    }

    fun open(assets: AssetManager, addonIds: Set<String>, profileKey: String): MultiverseFiles = withSources { base, archives ->
        val merged = cache.read(archives) ?: throw ModsNeedPreparation()
        android.util.Log.i("FTL-MV-Load", "Prepared overlay loaded (${activePacks.size} archives)")
        MultiverseFiles(dir, assets, addonIds, profileKey, activePacks, base, archives, merged)
    }
}

internal class MultiverseFiles(
    dir: File,
    private val assets: AssetManager,
    addonIds: Set<String>,
    profileKey: String,
    activePacks: List<Pack>,
    private val base: DatFile,
    private val archives: List<Zip>,
    private val merged: MergeResult,
) : GameFiles, AutoCloseable {
    private val correctedScripts = mutableMapOf<String, ByteArray>()
    private val aliases = mutableMapOf<String, String>()
    private val names: Set<String>
    private val mixedCase: Map<String, String>
    val session: ModSession
    init {
        val all=LinkedHashSet(base.entries.keys)
        all.removeAll(merged.removed)
        all.addAll(merged.files.keys)
        // ftl.dat looks paths up without regard to case, so Windows mods often ask for a spelling their archive does not
        // use. Only names that are not all lower case need an entry: resolve() tries the lower-case spelling itself.
        mixedCase = HashMap<String, String>().also { map ->
            for (path in all) path.lowercase().let { if (it != path) map[it] = path }
        }
        all.removeAll { isAudio(it) }
        fun alias(missing: String, existing: String) {
            if (missing !in all && existing in all) {
                aliases[missing] = existing
                all.add(missing)
            }
        }
        if ("fr" in addonIds) {
            for (path in all.filter { it.startsWith("img/icons/s_fr_clicker") }) {
                alias(path.replace("s_fr_clicker", "s_clicker"), path)
            }
            // The English release ships several .Lua files but requests the .lua spelling.
            for (path in all.filter { it.startsWith("data/fr_scripts/") && it.endsWith(".Lua") }) {
                alias(path.removeSuffix(".Lua") + ".lua", path)
            }
        }
        if ("oe" in addonIds) {
            // The whale's oxygen callback iterates one room past the end in OE 7.1.10.
            val script = "data/aea_scripts/aea_race_cult.lua"
            entry(script)?.let { bytes ->
                val text = bytes.toString(Charsets.UTF_8)
                correctedScripts[script] = text.replace("for id = 0, shipGraph:RoomCount(), 1 do",
                    "for id = 0, shipGraph:RoomCount() - 1, 1 do").toByteArray()
            }
            for (suffix in listOf("", "_fuel")) {
                alias("img/map/map_icon_aea_lanius_a$suffix.png", "img/map/map_icon_amod_lanius_a$suffix.png")
            }
        }
        if ("rad" in addonIds) {
            alias("img/statusUI/arc_tempHull.png", "img/customizeUI/icons/hull/hull-strong.png")
        }
        fun add(path:String) {
            val children=assets.list(path).orEmpty()
            if(children.isEmpty()) all.add(path) else children.forEach { add("$path/$it") }
        }
        add("engine")
        names=all
        session=ModSession(listOf("thor-mv551", profileKey).filter { it.isNotEmpty() }.joinToString("-"),activePacks.map { ModSession.Mod(it.title,it.version,it.sha,File(dir,it.name).length()) },
            true,packs[0].version,hyperspaceScripts(read("data/hyperspace.xml")))
        require(session.scripts.isNotEmpty()) { "Missing Multiverse script list" }
    }
    private fun entry(n:String):ByteArray? = when(val obj=merged.files[n]) {
        is ByteArray -> obj
        is ArchiveRef -> archives[obj.archive].read(obj.entry)
        is MappedEntry -> obj.read()
        else -> if(n in merged.removed) null else base.read(n)
    }
    override fun names()=names.toList()
    private fun resolve(name: String): String {
        if (name in names || name in merged.removed) return name
        val lower = name.lowercase()
        return mixedCase[lower] ?: lower.takeIf { it in names } ?: name
    }

    override fun contains(name:String)=resolve(name) in names
    override fun read(name:String):ByteArray? {
        val path = resolve(name)
        return if (path.startsWith("engine/") && path in names) assets.open(path).use { it.readBytes() }
        else correctedScripts[path] ?: entry(aliases[path] ?: path)
    }
    // Audio is left out of names(), so a sound is looked up by trying each spelling.
    override fun audio(path:String)=entry(path) ?: path.lowercase().let { lower ->
        mixedCase[lower]?.let(::entry) ?: if (lower != path) entry(lower) else null
    }
    override fun close() { archives.forEach { it.close() }; base.close() }
}
