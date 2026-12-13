package mihon.feature.pagecurl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.core.graphics.createBitmap
import androidx.viewpager.widget.ViewPager
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import kotlin.math.abs
import kotlin.math.exp

/**
 * Turns a horizontal pager's pages like paper. The pages stop sliding and stay stacked where the current one is;
 * the one being turned is hidden and drawn bending over by [draw] instead, from a picture of it taken as it
 * starts to move, so it follows the drag. Only the picture on the page bends, not the margins around it, and it
 * trails the pager a little, so a quick swipe or the pager settling still shows the page turning.
 *
 * With the spine on the right, as in manga, the right page of the two on screen is the one on top, turning away
 * to the right; with it on the left, the left page turns away to the left.
 */
class PagerPageCurl(
    private val spineOnRight: Boolean,
    private val backgroundColor: () -> Int,
) : ViewPager.PageTransformer {

    private val renderer = PageCurlRenderer()
    private var snapshot: Bitmap? = null
    private var snapshotOf: View? = null
    private var snapshotFailed = false
    private var pictureBounds = Rect()

    /** Where the pager has the turning page, 0 flat to 1 turned over. */
    private var pagerTurn = 0f
    private var isDragging = false
    private var shownTurn by mutableFloatStateOf(0f)
    private var isTurning by mutableStateOf(false)

    override fun transformPage(page: View, position: Float) {
        page.translationX = -position * page.width
        val pageTurn = if (spineOnRight) position else -position
        when {
            pageTurn > 0f && pageTurn < 1f -> {
                if (snapshotOf !== page) {
                    takeSnapshot(page)
                    // A new page starts where it is, not where the last one was drawn
                    shownTurn = pageTurn
                }
                if (snapshotFailed) {
                    // Slides over the page underneath as usual instead
                    page.translationX = 0f
                    page.alpha = 1f
                } else {
                    page.alpha = 0f
                    pagerTurn = pageTurn
                    isDragging = true
                    isTurning = true
                }
            }
            // The page underneath the turning one, or the current page at rest
            abs(position) < 1f -> page.alpha = 1f
            else -> page.alpha = 0f
        }
    }

    /** Called when the pager comes to rest on a page, so the next turn takes a fresh picture. */
    fun onSettled() {
        if (isDragging) pagerTurn = if (pagerTurn > 0.5f) 1f else 0f
        isDragging = false
        snapshotOf = null
        snapshotFailed = false
    }

    /** Moves the drawn page after where the pager has it, for as long as the reader shows it. */
    suspend fun followPager() {
        var lastFrame = withFrameNanos { it }
        while (true) {
            withFrameNanos { frame ->
                val seconds = (frame - lastFrame) / 1_000_000_000f
                lastFrame = frame
                if (!isTurning) return@withFrameNanos
                val catchUp = 1f - exp(-seconds / TRAIL_SECONDS)
                shownTurn += (pagerTurn - shownTurn) * catchUp
                if (!isDragging && abs(pagerTurn - shownTurn) < SETTLED_TURN) {
                    shownTurn = pagerTurn
                    isTurning = false
                }
            }
        }
    }

    /** Undoes what turning did to [pages], when turning like paper is switched off. */
    fun reset(pages: Sequence<View>) {
        onSettled()
        isTurning = false
        pages.forEach { page ->
            page.translationX = 0f
            page.alpha = 1f
        }
    }

    fun draw(scope: DrawScope) {
        if (!isTurning) return
        val texture = snapshot ?: return
        val bounds = pictureBounds
        if (bounds.isEmpty) return
        // The picture is mirrored when the spine is on the right
        val pageLeft = if (spineOnRight) texture.width - bounds.right else bounds.left
        renderer.draw(
            canvas = scope.drawContext.canvas.nativeCanvas,
            canvasWidth = scope.size.width,
            canvasHeight = scope.size.height,
            texture = texture,
            spineOnRight = spineOnRight,
            pageLeft = pageLeft.toFloat(),
            pageTop = bounds.top.toFloat(),
            pageWidth = bounds.width().toFloat(),
            pageHeight = bounds.height().toFloat(),
            turn = shownTurn,
        )
    }

    private fun takeSnapshot(page: View) {
        snapshotOf = page
        if (page.width == 0 || page.height == 0) {
            snapshotFailed = true
            return
        }
        val picture = createBitmap(page.width, page.height)
        val background = backgroundColor()
        snapshotFailed = try {
            val canvas = Canvas(picture)
            canvas.drawColor(background)
            // The renderer wants the page running from its spine
            if (spineOnRight) canvas.scale(-1f, 1f, page.width / 2f, 0f)
            page.draw(canvas)
            false
        } catch (e: IllegalArgumentException) {
            // Hardware bitmaps, as animated pages may use, can't be drawn into a picture
            logcat(LogPriority.WARN, e) { "Couldn't take a picture of the page to turn" }
            true
        }
        if (snapshotFailed) return
        val bounds = picture.boundsUnlike(background)
        if (bounds.isEmpty) {
            snapshotFailed = true
            return
        }
        // The renderer bends the whole texture, so it's cut down to the picture
        snapshot = Bitmap.createBitmap(picture, bounds.left, bounds.top, bounds.width(), bounds.height())
        pictureBounds = bounds
    }
}

/** The smallest rectangle holding every pixel that isn't [background], checking every few pixels. */
private fun Bitmap.boundsUnlike(background: Int): Rect {
    val row = IntArray(width)
    var left = width
    var top = height
    var right = 0
    var bottom = 0
    for (y in 0 until height step BOUNDS_STEP) {
        getPixels(row, 0, width, 0, y, width, 1)
        for (x in 0 until width step BOUNDS_STEP) {
            if (row[x] == background) continue
            left = minOf(left, x)
            right = maxOf(right, x + 1)
            top = minOf(top, y)
            bottom = maxOf(bottom, y + 1)
        }
    }
    if (left >= right || top >= bottom) return Rect()
    // Widened by the step skipped, so the picture's edges aren't cut off
    return Rect(
        maxOf(0, left - BOUNDS_STEP),
        maxOf(0, top - BOUNDS_STEP),
        minOf(width, right + BOUNDS_STEP),
        minOf(height, bottom + BOUNDS_STEP),
    )
}

private const val BOUNDS_STEP = 4
private const val TRAIL_SECONDS = 0.12f
private const val SETTLED_TURN = 0.002f
