package mihon.feature.pagecurl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Draws a page bending over as it turns: it curls around a cylinder that rolls from its free edge to its spine,
 * tilted so the bottom corner leads. Where the page has turned past edge on, its blank back shows.
 */
class PageCurlRenderer {

    private val paper = createBitmap(2, 2).apply { eraseColor(Color.WHITE) }
    private val vertices = FloatArray((MESH_COLUMNS + 1) * (MESH_ROWS + 1) * 2)
    private val pageColors = IntArray((MESH_COLUMNS + 1) * (MESH_ROWS + 1))
    private val paperColors = IntArray((MESH_COLUMNS + 1) * (MESH_ROWS + 1))
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    /**
     * Draws [texture] as the page between [pageLeft], [pageTop], [pageWidth] and [pageHeight], turned by [turn]
     * from 0, flat, to 1, gone past its spine, and scaled by [scale] around the middle of a canvas of
     * [canvasWidth] and [canvasHeight].
     *
     * [texture] must run from the spine to the free edge, so mirrored when [spineOnRight]: the mesh is drawn in
     * order, and the turned part, nearer the free edge, has to be drawn over the flat part it lies on.
     */
    fun draw(
        canvas: Canvas,
        canvasWidth: Float,
        canvasHeight: Float,
        texture: Bitmap,
        spineOnRight: Boolean,
        pageLeft: Float,
        pageTop: Float,
        pageWidth: Float,
        pageHeight: Float,
        turn: Float,
        scale: Float = 1f,
        alpha: Float = 1f,
    ) {
        val radius = CURL_RADIUS * pageWidth
        val directionX = cos(CURL_TILT)
        val directionY = -sin(CURL_TILT)
        // The curl line rolls from the bottom free corner until the whole page is past the top of the spine
        val start = -pageHeight * sin(CURL_TILT)
        val end = pageWidth * cos(CURL_TILT) + radius * CURL_END_MARGIN
        val curlLine = start + (end - start) * turn
        val cameraDistance = CAMERA_DISTANCE * maxOf(canvasWidth, canvasHeight)

        for (row in 0..MESH_ROWS) {
            for (column in 0..MESH_COLUMNS) {
                val index = row * (MESH_COLUMNS + 1) + column
                // Worked out as if the spine were on the right, measured from the page's top left corner
                val flatX = pageWidth * (MESH_COLUMNS - column) / MESH_COLUMNS
                val flatY = pageHeight * row / MESH_ROWS
                val along = flatX * directionX + flatY * directionY
                val peeled = curlLine - along

                val angle: Float
                val turnedAlong: Float
                val depth: Float
                when {
                    peeled <= 0f -> {
                        angle = 0f
                        turnedAlong = along
                        depth = 0f
                    }
                    peeled <= PI.toFloat() * radius -> {
                        angle = peeled / radius
                        turnedAlong = curlLine - radius * sin(angle)
                        depth = radius * (1f - cos(angle))
                    }
                    else -> {
                        angle = PI.toFloat()
                        turnedAlong = curlLine + (peeled - PI.toFloat() * radius)
                        depth = 2f * radius
                    }
                }
                val localX = flatX + (turnedAlong - along) * directionX
                val localY = flatY + (turnedAlong - along) * directionY
                val x = pageLeft + if (spineOnRight) localX else pageWidth - localX
                val y = pageTop + localY
                val perspective = cameraDistance / (cameraDistance - depth) * scale
                vertices[index * 2] = canvasWidth / 2f + (x - canvasWidth / 2f) * perspective
                vertices[index * 2 + 1] = canvasHeight / 2f + (y - canvasHeight / 2f) * perspective

                // Lit from the front, so the bend darkens as it turns from the light
                val bend = sin(angle)
                pageColors[index] = shaded(Color.WHITE, 1f - PAGE_SHADE * bend)
                // Transparent where the page faces the viewer, so the paper only covers the turned part
                val facesAway = angle > PI.toFloat() / 2f
                paperColors[index] = if (facesAway) shaded(PAPER_COLOR, 1f - PAPER_SHADE * bend) else 0
            }
        }

        paint.alpha = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
        canvas.drawBitmapMesh(texture, MESH_COLUMNS, MESH_ROWS, vertices, 0, pageColors, 0, paint)
        canvas.drawBitmapMesh(paper, MESH_COLUMNS, MESH_ROWS, vertices, 0, paperColors, 0, paint)
    }

    private fun shaded(color: Int, light: Float): Int {
        val factor = light.coerceIn(0f, 1f)
        return Color.argb(
            255,
            (Color.red(color) * factor).roundToInt(),
            (Color.green(color) * factor).roundToInt(),
            (Color.blue(color) * factor).roundToInt(),
        )
    }

    private companion object {
        const val MESH_COLUMNS = 24
        const val MESH_ROWS = 40
        const val CURL_RADIUS = 0.16f
        val CURL_TILT = (18 * PI / 180).toFloat()
        const val CURL_END_MARGIN = 1.2f
        const val CAMERA_DISTANCE = 1.6f
        const val PAGE_SHADE = 0.4f
        const val PAPER_SHADE = 0.3f
        const val PAPER_COLOR = 0xFFF3EFE6.toInt()
    }
}
