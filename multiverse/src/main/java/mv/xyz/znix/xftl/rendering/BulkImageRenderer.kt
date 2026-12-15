package mv.xyz.znix.xftl.rendering

import mv.org.lwjgl.opengl.GL30.*
import mv.xyz.znix.xftl.f

/**
 * Instances of this class accumulate a bunch of stuff
 * to render, and then send it to the graphics API when flushed.
 *
 * This can be used to improve rendering performance for
 * stuff like text where there's otherwise a silly number
 * of draw calls.
 */
class BulkImageRenderer : BulkRenderer() {
    var imageFiltering: Int = Image.DEFAULT_TEXTURE_FILTERING

    fun pushImage(
        x1: Float, y1: Float, // Corner A on-screen
        x2: Float, y2: Float, // Corner B on-screen
        u1: Float, v1: Float, // Corner A in-texture
        u2: Float, v2: Float, // Corner B in-texture
        colour: Colour
    ) {
        pushImage(
            x1, y1, x2, y2,
            u1, v1, u2, v2,
            colour.r, colour.g, colour.b, colour.a
        )
    }

    fun pushImage(
        x1: Float, y1: Float, // Corner A on-screen
        x2: Float, y2: Float, // Corner B on-screen
        u1: Float, v1: Float, // Corner A in-texture
        u2: Float, v2: Float, // Corner B in-texture
        r: Float, g: Float, b: Float, a: Float // Modulate colour
    ) {
        pushVert(x1, y1, u1, v1, r, g, b, a)
        pushVert(x2, y2, u2, v2, r, g, b, a)
        pushVert(x2, y1, u2, v1, r, g, b, a)

        pushVert(x1, y1, u1, v1, r, g, b, a)
        pushVert(x1, y2, u1, v2, r, g, b, a)
        pushVert(x2, y2, u2, v2, r, g, b, a)
    }

    fun pushVert(x: Float, y: Float, u: Float, v: Float) {
        pushVert(x, y, u, v, 1f, 1f, 1f, 1f)
    }

    fun pushVert(
        x: Float, y: Float,
        u: Float, v: Float,
        r: Float, g: Float, b: Float, a: Float // Modulate colour
    ) {
        checkSize(8)

        // Transform our position to reflect the Graphics translate calls.
        // 3x3 matrix multiply, with (baseX,baseY,1)
        val m = Graphics.getTextureTransformMatrix()
        val transformedX = x * m.m00 + y * m.m01 + m.m02
        val transformedY = x * m.m10 + y * m.m11 + m.m12
        // Don't need to calculate a W value

        val d = data; val at = used
        d[at] = transformedX
        d[at + 1] = transformedY
        d[at + 2] = u
        d[at + 3] = v

        val tint = Graphics.tint
        d[at + 4] = r * tint.r
        d[at + 5] = g * tint.g
        d[at + 6] = b * tint.b
        d[at + 7] = a * tint.a

        used = at + 8
        numVerts++
    }

    fun flush(image: Image) {
        if (numVerts == 0)
            return

        if (image.texture.freed) {
            // Its game content was replaced and the texture deleted. WebGL refuses to bind it and the quad would
            // sample whatever texture was bound before, so draw nothing and say so.
            Texture.reportFreedDraw(image)
            clear()
            return
        }

        val texture = image.texture
        val scaleU = 1f / texture.rawTextureWidth
        val scaleV = 1f / texture.rawTextureHeight
        val offsetU = image.textureOffsetX.f / texture.rawTextureWidth
        val offsetV = image.textureOffsetY.f / texture.rawTextureHeight

        val d = data
        DrawQueue.begin(GL_TRIANGLES, texture, imageFiltering, numVerts)
        for (i in 0 until numVerts) {
            val at = i * 8
            DrawQueue.vert(
                d[at], d[at + 1],
                // UVs are 0-1 in both axes.
                d[at + 2] * scaleU + offsetU, d[at + 3] * scaleV + offsetV,
                d[at + 4], d[at + 5], d[at + 6], d[at + 7]
            )
        }

        // Clear out the buffer for subsequent renders
        clear()
    }
}
