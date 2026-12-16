package mv.xyz.znix.xftl.sector

import mv.xyz.znix.xftl.Datafile
import org.jdom2.Document
import java.util.ArrayDeque
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * Parses game data files on worker threads while the caller handles them in order on its own thread. The files are
 * read on the caller's thread (the archives are not shared between threads); only the text-to-document step runs
 * elsewhere, a few files ahead, so no more than [AHEAD] parsed documents wait at once.
 */
object ParallelXml {
    private const val AHEAD = 6

    fun inOrder(df: Datafile, files: List<String>, each: (String, Document) -> Unit) {
        val workers = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 4)
        if (files.size < 2 || workers < 2) {
            for (f in files) each(f, df.parseXML(df[f]))
            return
        }
        val pool = Executors.newFixedThreadPool(workers) { r -> Thread(r, "FTL-XmlParse").apply { isDaemon = true } }
        try {
            val waiting = ArrayDeque<Pair<String, Future<Document>>>()
            var next = 0
            fun fill() {
                while (waiting.size < AHEAD && next < files.size) {
                    val name = files[next++]
                    val text = df.readString(df[name])
                    waiting.add(name to pool.submit(Callable { mv.xyz.znix.xftl.hs.HsLoad.parseXml(name, text) }))
                }
            }
            fill()
            while (waiting.isNotEmpty()) {
                val (name, parsed) = waiting.removeFirst()
                val doc = try { parsed.get() } catch (e: ExecutionException) { throw e.cause ?: e }
                fill()
                each(name, doc)
            }
        } finally {
            pool.shutdownNow()
        }
    }
}
