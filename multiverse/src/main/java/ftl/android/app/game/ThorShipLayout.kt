package ftl.android.app.game

import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/** Shared framing for the Thor's two game engines, in the coordinate space of the rendered ship. */
object ThorShipLayout {
    data class PlayerPose(val scale: Float, val x: Int, val y: Int)

    fun isHullImage(path: String): Boolean =
        path.endsWith("_base.png") && ("/ship/" in path || "/ships_glow/" in path)

    /** Measured on the decoded base sprite, with row stride in pixels and transparent padding excluded. */
    fun visibleHullBounds(pixels: ByteBuffer, width: Int, height: Int, stride: Int): Rect? {
        val bytes = if (pixels.hasArray()) pixels.array() else null
        val start = (if (bytes == null) 0 else pixels.arrayOffset()) + 3
        fun visible(offset: Int): Boolean = (bytes?.get(offset) ?: pixels.get(offset)) != 0.toByte()
        var left = width
        var right = 0
        var top = height
        var bottom = 0
        for (y in 0 until height) {
            val row = start + y * stride * 4
            var first = 0
            while (first < width && !visible(row + first * 4)) first++
            if (first == width) continue
            var last = width - 1
            while (last > first && !visible(row + last * 4)) last--
            left = minOf(left, first)
            right = maxOf(right, last + 1)
            top = minOf(top, y)
            bottom = y + 1
        }
        return if (left < right) Rect(left, top, right, bottom) else null
    }

    @JvmStatic fun player(bounds: Rect, combat: Boolean): PlayerPose {
        // The ship status and the crew list occupy the left and the top; combat adds controls along the bottom.
        val left = 144f
        val top = 84f
        val right = 1262f
        val bottom = if (combat) 597f else 702f
        val scale = minOf(3.1f, (right - left) / bounds.width(), (bottom - top) / bounds.height())
        val x = ((left + right) / 2 - bounds.exactCenterX() * scale).roundToInt()
        val y = ((top + bottom) / 2 - bounds.exactCenterY() * scale).roundToInt()
        return PlayerPose(scale, x, y)
    }

    fun target(bounds: Rect, viewport: RectF): Matrix {
        val upright = minOf(viewport.width() / bounds.width(), viewport.height() / bounds.height())
        val rotated = minOf(viewport.width() / bounds.height(), viewport.height() / bounds.width())
        return Matrix().apply {
            // Keep the ship's native orientation unless the turn materially enlarges its rooms.
            if (rotated > upright * 1.05f) {
                setValues(floatArrayOf(
                    0f, rotated, viewport.centerX() - rotated * bounds.exactCenterY(),
                    -rotated, 0f, viewport.centerY() + rotated * bounds.exactCenterX(),
                    0f, 0f, 1f,
                ))
            } else {
                setRectToRect(RectF(bounds), viewport, Matrix.ScaleToFit.CENTER)
            }
        }
    }
}
