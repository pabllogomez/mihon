package mihon.feature.openanimation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.createBitmap
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import tachiyomi.domain.manga.model.Manga
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Opens [manga] like a book over the reader: its cover grows to fill the screen, then its left edge lifts, bottom
 * corner first, and the page bends over to the right around the spine on the right edge, uncovering the chapter.
 * The animation is skipped when the cover can't be loaded in time.
 */
@Composable
fun BookOpenAnimation(
    manga: Manga?,
    onFinished: () -> Unit,
) {
    val context = LocalContext.current
    var page by remember { mutableStateOf<CurlingPage?>(null) }
    val grow = remember { Animatable(0f) }
    val turn = remember { Animatable(0f) }

    LaunchedEffect(manga != null) {
        if (manga == null) return@LaunchedEffect
        val request = ImageRequest.Builder(context)
            .data(manga)
            // The bitmap is redrawn bent through a mesh, which can't read hardware bitmaps
            .allowHardware(false)
            .build()
        val cover = withTimeoutOrNull(COVER_TIMEOUT_MILLIS) {
            context.imageLoader.execute(request).image?.toBitmap()
        }
        if (cover == null) {
            onFinished()
            return@LaunchedEffect
        }
        page = CurlingPage(cover)
        coroutineScope {
            launch { grow.animateTo(1f, tween(GROW_MILLIS, easing = EmphasizedDecelerate)) }
            // The page starts lifting as the cover settles, so the two read as one motion
            delay((GROW_MILLIS * TURN_START_FRACTION).toLong())
            turn.animateTo(1f, tween(TURN_MILLIS, easing = PageTurnEasing))
        }
        onFinished()
    }

    val curlingPage = page ?: return
    Canvas(modifier = Modifier.fillMaxSize()) {
        curlingPage.draw(drawContext.canvas.nativeCanvas, size.width, size.height, grow.value, turn.value)
    }
}

/**
 * A page drawn as a mesh that curls around a cylinder rolling across it, tilted so the bottom corner leads. Where
 * the page has turned past edge on, its blank back shows instead of the cover.
 */
private class CurlingPage(private val cover: Bitmap) {

    // Mirrored so the mesh can start at the spine: cells are drawn in order, and the turned part, nearer the free
    // edge, must be drawn over the flat part it lies on
    private var mirroredCover: Bitmap? = null
    private var mirroredFor = 0f
    private val paper = createBitmap(2, 2).apply { eraseColor(android.graphics.Color.WHITE) }

    private val vertices = FloatArray((MESH_COLUMNS + 1) * (MESH_ROWS + 1) * 2)
    private val coverColors = IntArray((MESH_COLUMNS + 1) * (MESH_ROWS + 1))
    private val paperColors = IntArray((MESH_COLUMNS + 1) * (MESH_ROWS + 1))
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun draw(canvas: Canvas, width: Float, height: Float, grow: Float, turn: Float) {
        val texture = mirroredCover(width / height)

        // The chapter shows through as the page leaves
        canvas.drawColor(android.graphics.Color.argb((255 * (1f - turn)).roundToInt(), 0, 0, 0))

        val radius = CURL_RADIUS * width
        val directionX = cos(CURL_TILT)
        val directionY = -sin(CURL_TILT)
        // The curl line rolls from the bottom left corner until the whole page is past the top right one
        val start = -height * sin(CURL_TILT)
        val end = width * cos(CURL_TILT) + radius * CURL_END_MARGIN
        val curlLine = start + (end - start) * turn
        val cameraDistance = CAMERA_DISTANCE * maxOf(width, height)
        val scale = START_SCALE + (1f - START_SCALE) * grow

        for (row in 0..MESH_ROWS) {
            for (column in 0..MESH_COLUMNS) {
                val index = row * (MESH_COLUMNS + 1) + column
                val flatX = width * (MESH_COLUMNS - column) / MESH_COLUMNS
                val flatY = height * row / MESH_ROWS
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
                val x = flatX + (turnedAlong - along) * directionX
                val y = flatY + (turnedAlong - along) * directionY
                val perspective = cameraDistance / (cameraDistance - depth) * scale
                vertices[index * 2] = width / 2f + (x - width / 2f) * perspective
                vertices[index * 2 + 1] = height / 2f + (y - height / 2f) * perspective

                // Lit from the front, so the bend darkens as it turns from the light
                val bend = sin(angle)
                coverColors[index] = shaded(android.graphics.Color.WHITE, 1f - COVER_SHADE * bend)
                // Transparent where the cover faces the viewer, so the paper only covers the turned part
                val facesAway = angle > PI.toFloat() / 2f
                paperColors[index] = if (facesAway) shaded(PAPER_COLOR, 1f - PAPER_SHADE * bend) else 0
            }
        }

        paint.alpha = (min(1f, grow / FADE_IN_FRACTION) * 255).roundToInt()
        canvas.drawBitmapMesh(texture, MESH_COLUMNS, MESH_ROWS, vertices, 0, coverColors, 0, paint)
        canvas.drawBitmapMesh(paper, MESH_COLUMNS, MESH_ROWS, vertices, 0, paperColors, 0, paint)
    }

    /** The cover cropped to fill a screen of [ratio] and mirrored, made again only when the screen changes shape. */
    private fun mirroredCover(ratio: Float): Bitmap {
        mirroredCover?.takeIf { mirroredFor == ratio }?.let { return it }
        val coverRatio = cover.width.toFloat() / cover.height
        val cropWidth = if (coverRatio > ratio) (cover.height * ratio).roundToInt() else cover.width
        val cropHeight = if (coverRatio > ratio) cover.height else (cover.width / ratio).roundToInt()
        val mirror = Matrix().apply { setScale(-1f, 1f) }
        val bitmap = Bitmap.createBitmap(
            cover,
            (cover.width - cropWidth) / 2,
            (cover.height - cropHeight) / 2,
            cropWidth,
            cropHeight,
            mirror,
            true,
        )
        mirroredCover = bitmap
        mirroredFor = ratio
        return bitmap
    }

    private fun shaded(color: Int, light: Float): Int {
        val factor = light.coerceIn(0f, 1f)
        return android.graphics.Color.argb(
            255,
            (android.graphics.Color.red(color) * factor).roundToInt(),
            (android.graphics.Color.green(color) * factor).roundToInt(),
            (android.graphics.Color.blue(color) * factor).roundToInt(),
        )
    }
}

private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private val PageTurnEasing = CubicBezierEasing(0.42f, 0f, 0.3f, 1f)

private const val COVER_TIMEOUT_MILLIS = 800L
private const val GROW_MILLIS = 650
private const val TURN_MILLIS = 1300
private const val TURN_START_FRACTION = 0.8f
private const val START_SCALE = 0.55f
private const val FADE_IN_FRACTION = 0.3f

private const val MESH_COLUMNS = 24
private const val MESH_ROWS = 40
private const val CURL_RADIUS = 0.16f
private val CURL_TILT = (18 * PI / 180).toFloat()
private const val CURL_END_MARGIN = 1.2f
private const val CAMERA_DISTANCE = 1.6f
private const val COVER_SHADE = 0.4f
private const val PAPER_SHADE = 0.3f
private const val PAPER_COLOR = 0xFFF3EFE6.toInt()
