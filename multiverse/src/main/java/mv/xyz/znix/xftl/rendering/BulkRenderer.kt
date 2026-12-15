package mv.xyz.znix.xftl.rendering

import kotlin.math.max

/** Accumulates one draw's vertices until it is flushed to the [DrawQueue]. */
abstract class BulkRenderer {
    /** The vertices' numbers, [used] of them. A plain array: a direct buffer's per-number calls cost more than the drawing. */
    @JvmField protected var data = FloatArray(128)
    @JvmField protected var used = 0
    @JvmField protected var numVerts = 0

    /** Ensures there's room for [required] more numbers in [data]. */
    protected fun checkSize(required: Int) {
        if (data.size - used < required) data = data.copyOf(max(used + required, data.size * 2))
    }

    protected fun clear() {
        used = 0
        numVerts = 0
    }
}
