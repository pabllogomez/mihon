package mihon.feature.translation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.withTranslation
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.Closeable

/**
 * Reads the text of a page and draws its translation over it: each block of text, usually a speech bubble, is
 * covered with the colour around it and the translation is fitted in its place.
 */
class PageTranslator : Closeable {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    private class TextBlock(val text: String, val bounds: Rect)

    /** The page with its text translated, or null when it has no text to translate. */
    suspend fun translate(page: Bitmap, translator: TextTranslator, from: String?, to: String): Bitmap? {
        val blocks = recognize(page)
        if (blocks.isEmpty()) return null

        val texts = blocks.map { it.text.toSentenceCaseIfShouting() }
        val translations = translator.translate(texts, from, to)

        val translated = page.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(translated)
        blocks.zip(translations).forEach { (block, translation) ->
            val text = if (block.text.isShouting()) translation.uppercase() else translation
            drawBlock(canvas, translated, block.bounds, text)
        }
        return translated
    }

    private fun recognize(page: Bitmap): List<TextBlock> {
        // Text recognition shrinks large images, which makes the text of long strips too small to read, so tall
        // pages are read in slices
        val sliceHeight = (page.width * MAX_SLICE_ASPECT).coerceAtLeast(MIN_SLICE_HEIGHT)
        return (0 until page.height step sliceHeight).flatMap { top ->
            val height = minOf(sliceHeight, page.height - top)
            val slice = if (top == 0 &&
                height == page.height
            ) {
                page
            } else {
                Bitmap.createBitmap(page, 0, top, page.width, height)
            }
            val text = Tasks.await(recognizer.process(InputImage.fromBitmap(slice, 0)))
            text.textBlocks.mapNotNull { block ->
                val bounds = block.boundingBox ?: return@mapNotNull null
                val content = block.lines.joinToString(" ") { it.text }.trim()
                if (content.count { it.isLetter() } < MIN_LETTERS) return@mapNotNull null
                bounds.offset(0, top)
                TextBlock(content, bounds)
            }
        }
    }

    private fun drawBlock(canvas: Canvas, page: Bitmap, bounds: Rect, text: String) {
        val area = RectF(bounds).apply { inset(-PADDING, -PADDING) }
        area.intersect(0f, 0f, page.width.toFloat(), page.height.toFloat())
        val background = surroundingColor(page, area)
        canvas.drawRoundRect(area, PADDING, PADDING, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = background })

        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (luminance(background) > 0.5f) Color.BLACK else Color.WHITE
            typeface = Typeface.DEFAULT_BOLD
        }
        val width = area.width().toInt().coerceAtLeast(1)
        // Starts from the size of the original lines and shrinks until the translation fits the block
        var textSize = (bounds.height() / 2f).coerceAtMost(MAX_TEXT_SIZE)
        var layout: StaticLayout
        do {
            paint.textSize = textSize
            layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(false)
                .build()
            textSize -= 1f
        } while (layout.height > area.height() && textSize >= MIN_TEXT_SIZE)

        val top = area.top + (area.height() - layout.height) / 2
        canvas.withTranslation(area.left, top) { layout.draw(this) }
    }

    /** The average colour just outside [area], which is the bubble's or the art's behind the text. */
    private fun surroundingColor(page: Bitmap, area: RectF): Int {
        val left = area.left.toInt().coerceIn(0, page.width - 1)
        val right = area.right.toInt().coerceIn(0, page.width - 1)
        val top = area.top.toInt().coerceIn(0, page.height - 1)
        val bottom = area.bottom.toInt().coerceIn(0, page.height - 1)
        val samples = buildList {
            for (x in left..right step SAMPLE_STEP) {
                add(page.getPixel(x, top))
                add(page.getPixel(x, bottom))
            }
            for (y in top..bottom step SAMPLE_STEP) {
                add(page.getPixel(left, y))
                add(page.getPixel(right, y))
            }
        }
        return Color.rgb(
            samples.map { Color.red(it) }.average().toInt(),
            samples.map { Color.green(it) }.average().toInt(),
            samples.map { Color.blue(it) }.average().toInt(),
        )
    }

    private fun luminance(color: Int): Float {
        return (0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)) / 255f
    }

    override fun close() {
        recognizer.close()
    }

    private companion object {
        const val MAX_SLICE_ASPECT = 2
        const val MIN_SLICE_HEIGHT = 1000
        const val MIN_LETTERS = 2
        const val PADDING = 6f
        const val SAMPLE_STEP = 4
        const val MAX_TEXT_SIZE = 64f
        const val MIN_TEXT_SIZE = 10f
    }
}

/** Comics letter in capitals, which translators read as shouting, so such texts are sent in sentence case. */
private fun String.isShouting(): Boolean {
    return any { it.isLetter() } && this == uppercase()
}

private fun String.toSentenceCaseIfShouting(): String {
    if (!isShouting()) return this
    val lower = lowercase()
    val result = StringBuilder(lower.length)
    var capitalizeNext = true
    lower.forEach { char ->
        if (capitalizeNext && char.isLetter()) {
            result.append(char.uppercaseChar())
            capitalizeNext = false
        } else {
            result.append(char)
        }
        if (char in ".!?") capitalizeNext = true
    }
    return result.toString()
}
