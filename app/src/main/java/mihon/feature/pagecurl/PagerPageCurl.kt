package mihon.feature.pagecurl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.core.graphics.createBitmap
import androidx.viewpager.widget.ViewPager
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import kotlin.math.abs

/**
 * Turns a horizontal pager's pages like paper. The pages stop sliding and stay stacked where the current one is;
 * the one being turned is hidden and drawn bending over by [draw] instead, from a picture of it taken as it
 * starts to move, so it follows the drag.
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

    private var turn by mutableFloatStateOf(0f)
    private var isTurning by mutableStateOf(false)

    override fun transformPage(page: View, position: Float) {
        page.translationX = -position * page.width
        val pageTurn = if (spineOnRight) position else -position
        when {
            pageTurn > 0f && pageTurn < 1f -> {
                if (snapshotOf !== page) takeSnapshot(page)
                if (snapshotFailed) {
                    // Slides over the page underneath as usual instead
                    page.translationX = 0f
                    page.alpha = 1f
                } else {
                    page.alpha = 0f
                    turn = pageTurn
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
        isTurning = false
        snapshotOf = null
        snapshotFailed = false
    }

    /** Undoes what turning did to [pages], when turning like paper is switched off. */
    fun reset(pages: Sequence<View>) {
        onSettled()
        pages.forEach { page ->
            page.translationX = 0f
            page.alpha = 1f
        }
    }

    fun draw(scope: DrawScope) {
        if (!isTurning) return
        val texture = snapshot ?: return
        val width = scope.size.width
        val height = scope.size.height
        renderer.draw(
            canvas = scope.drawContext.canvas.nativeCanvas,
            canvasWidth = width,
            canvasHeight = height,
            texture = texture,
            spineOnRight = spineOnRight,
            pageLeft = 0f,
            pageTop = 0f,
            pageWidth = width,
            pageHeight = height,
            turn = turn,
        )
    }

    private fun takeSnapshot(page: View) {
        snapshotOf = page
        if (page.width == 0 || page.height == 0) {
            snapshotFailed = true
            return
        }
        val bitmap = snapshot?.takeIf { it.width == page.width && it.height == page.height }
            ?: createBitmap(page.width, page.height).also { snapshot = it }
        snapshotFailed = try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(backgroundColor())
            // The renderer wants the page running from its spine
            if (spineOnRight) canvas.scale(-1f, 1f, page.width / 2f, 0f)
            page.draw(canvas)
            false
        } catch (e: IllegalArgumentException) {
            // Hardware bitmaps, as animated pages may use, can't be drawn into a picture
            logcat(LogPriority.WARN, e) { "Couldn't take a picture of the page to turn" }
            true
        }
    }
}
