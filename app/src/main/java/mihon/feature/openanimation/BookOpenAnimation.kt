package mihon.feature.openanimation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import mihon.feature.pagecurl.PageCurlRenderer
import tachiyomi.domain.manga.model.Manga
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Opens [manga] like a book over the reader: its cover grows as large as fits the screen, then its left edge lifts, bottom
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

    // Present from the first frame: inserting it next to the reader once the cover loaded crashed the layout
    Canvas(modifier = Modifier.fillMaxSize()) {
        val curlingPage = page
        if (curlingPage == null) {
            // Keeps the chapter hidden until the cover covers it
            drawRect(Color.Black)
        } else {
            curlingPage.draw(drawContext.canvas.nativeCanvas, size.width, size.height, grow.value, turn.value)
        }
    }
}

/** The cover, mirrored once for [PageCurlRenderer], which wants it running from the spine on the right. */
private class CurlingPage(private val cover: Bitmap) {

    private val mirroredCover = Bitmap.createBitmap(
        cover,
        0,
        0,
        cover.width,
        cover.height,
        Matrix().apply { setScale(-1f, 1f) },
        true,
    )
    private val renderer = PageCurlRenderer()

    fun draw(canvas: Canvas, width: Float, height: Float, grow: Float, turn: Float) {
        // The whole cover, as large as fits the screen without stretching it
        val fit = min(width / cover.width, height / cover.height)
        val pageWidth = cover.width * fit
        val pageHeight = cover.height * fit

        // The chapter shows through as the page leaves
        canvas.drawColor(android.graphics.Color.argb((255 * (1f - turn)).roundToInt(), 0, 0, 0))
        renderer.draw(
            canvas = canvas,
            canvasWidth = width,
            canvasHeight = height,
            texture = mirroredCover,
            spineOnRight = true,
            pageLeft = (width - pageWidth) / 2f,
            pageTop = (height - pageHeight) / 2f,
            pageWidth = pageWidth,
            pageHeight = pageHeight,
            turn = turn,
            scale = START_SCALE + (1f - START_SCALE) * grow,
            alpha = min(1f, grow / FADE_IN_FRACTION),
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
