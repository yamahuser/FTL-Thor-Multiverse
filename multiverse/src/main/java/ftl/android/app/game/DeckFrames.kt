package ftl.android.app.game

import android.graphics.Bitmap
import android.opengl.GLES30 as GL
import java.util.concurrent.atomic.AtomicReferenceArray

/** PixelCopy can return an older swap buffer. Carry its layout ID in the hidden tooltip tile. */
class DeckFrames<T : Any> {
    private data class Entry<T>(val id: Int, val layout: T)
    private val recent = AtomicReferenceArray<Entry<T>?>(64)
    private var sequence = 0
    private val box = IntArray(4)
    private val colour = FloatArray(4)
    private val mask = IntArray(4)
    private val samples = IntArray(4)

    /** Called on the render thread with the window draw framebuffer bound. */
    fun publish(tileWidth: Int, layout: T) {
        if (tileWidth < 4) return
        sequence = sequence % 4032 + 1
        recent.set(sequence % recent.length(), Entry(sequence, layout))
        val clipped = GL.glIsEnabled(GL.GL_SCISSOR_TEST)
        GL.glGetIntegerv(GL.GL_SCISSOR_BOX, box, 0)
        GL.glGetIntegerv(GL.GL_COLOR_WRITEMASK, mask, 0)
        GL.glGetFloatv(GL.GL_COLOR_CLEAR_VALUE, colour, 0)
        GL.glEnable(GL.GL_SCISSOR_TEST)
        GL.glColorMask(true, true, true, true)
        for (i in 0..3) {
            val bits = sequence shr (3 * i)
            GL.glClearColor((bits and 1).toFloat(), ((bits shr 1) and 1).toFloat(), ((bits shr 2) and 1).toFloat(), 1f)
            GL.glScissor(tileWidth * 3 - 4 + i, 0, 1, 1)
            GL.glClear(GL.GL_COLOR_BUFFER_BIT)
        }
        GL.glClearColor(colour[0], colour[1], colour[2], colour[3])
        GL.glColorMask(mask[0]!=0, mask[1]!=0, mask[2]!=0, mask[3]!=0)
        GL.glScissor(box[0], box[1], box[2], box[3])
        if (!clipped) GL.glDisable(GL.GL_SCISSOR_TEST)
    }

    /** Called on the UI thread, before the captured bitmap is presented. */
    fun resolve(image: Bitmap): T? {
        if (image.width < 4 || image.height < 2) return null
        val x = image.width - 4
        val y = image.height - 1
        image.getPixels(samples, 0, 4, x, y, 4, 1)
        var id = 0
        for (i in samples.indices) {
            val p = samples[i]
            val bits = ((p ushr 23) and 1) or (((p ushr 15) and 1) shl 1) or (((p ushr 7) and 1) shl 2)
            id = id or (bits shl (3 * i))
        }
        val entry = recent.get(id % recent.length()) ?: return null
        if (entry.id != id) return null
        image.getPixels(samples, 0, 4, x, y-1, 4, 1)
        image.setPixels(samples, 0, 4, x, y, 4, 1)
        return entry.layout
    }
}
