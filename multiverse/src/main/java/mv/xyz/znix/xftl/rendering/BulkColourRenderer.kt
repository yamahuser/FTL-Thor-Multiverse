package mv.xyz.znix.xftl.rendering

import mv.org.lwjgl.opengl.GL30.*

class BulkColourRenderer(val drawType: Int) : BulkRenderer() {
    fun pushVert(
        x: Float, y: Float,
        r: Float, g: Float, b: Float, a: Float
    ) {
        checkSize(6)

        // Transform our position to reflect the Graphics translate calls.
        // 3x3 matrix multiply, with (baseX,baseY,1)
        val m = Graphics.getTextureTransformMatrix()
        val transformedX = x * m.m00 + y * m.m01 + m.m02
        val transformedY = x * m.m10 + y * m.m11 + m.m12
        // Don't need to calculate a W value

        val d = data; val at = used
        d[at] = transformedX
        d[at + 1] = transformedY

        val tint = Graphics.tint
        d[at + 2] = r * tint.r
        d[at + 3] = g * tint.g
        d[at + 4] = b * tint.b
        d[at + 5] = a * tint.a

        used = at + 6
        numVerts++
    }

    fun pushVert(x: Float, y: Float, colour: Colour) {
        pushVert(
            x, y,
            colour.r, colour.g, colour.b, colour.a
        )
    }

    fun flush() {
        if (numVerts == 0)
            return

        // Packed as position then colour
        val d = data
        val u = DrawQueue.NO_TEXTURE_U
        if (drawType == GL_QUADS) {
            // Quads isn't supported in OpenGL core, so each becomes two triangles.
            // Assume the vertices are added clockwise, as we build our CCW face.
            val quads = numVerts / 4
            DrawQueue.begin(GL_TRIANGLES, null, 0, quads * 6)
            for (q in 0 until quads) {
                val first = q * 4
                for (corner in QUAD_CORNERS) {
                    val at = (first + corner) * STRIDE
                    DrawQueue.vert(
                        d[at], d[at + 1], u, 0f,
                        d[at + 2], d[at + 3], d[at + 4], d[at + 5]
                    )
                }
            }
        } else {
            DrawQueue.begin(drawType, null, 0, numVerts)
            for (i in 0 until numVerts) {
                val at = i * STRIDE
                DrawQueue.vert(
                    d[at], d[at + 1], u, 0f,
                    d[at + 2], d[at + 3], d[at + 4], d[at + 5]
                )
            }
        }

        // Clear out the buffer for subsequent renders
        clear()
    }

    private companion object {
        const val STRIDE = 2 + 4
        val QUAD_CORNERS = intArrayOf(0, 2, 1, 2, 0, 3)
    }
}
