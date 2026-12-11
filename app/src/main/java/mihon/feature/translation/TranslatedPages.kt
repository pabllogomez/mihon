package mihon.feature.translation

import android.content.Context
import android.graphics.Bitmap
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.io.File

/**
 * The translated copies of downloaded chapters' pages. They're kept in the app's own storage, apart from the
 * downloads, since a chapter can be downloaded as an archive that can't take more files.
 */
@Inject
@SingleIn(AppScope::class)
class TranslatedPages(
    context: Context,
) {

    private val root = File(context.filesDir, "translations")

    /** The translated page at [index], or null when the chapter has none or the page had no text. */
    fun page(chapterId: Long, index: Int): File? {
        return pageFile(chapterDir(chapterId), index).takeIf { it.exists() }
    }

    fun has(chapterId: Long): Boolean {
        return chapterDir(chapterId).isDirectory
    }

    fun delete(chapterId: Long) {
        chapterDir(chapterId).deleteRecursively()
    }

    /**
     * Writes a chapter's translated pages through [write], which gets a function saving the page at an index. The
     * pages only replace the chapter's earlier ones once all are written, so the reader never shows half a
     * translation.
     */
    suspend fun replace(chapterId: Long, write: suspend (save: (index: Int, page: Bitmap) -> Unit) -> Unit) {
        val pendingDir = File(root, "$chapterId.pending")
        pendingDir.deleteRecursively()
        pendingDir.mkdirs()
        try {
            write { index, page ->
                pageFile(pendingDir, index).outputStream().use { page.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            }
            delete(chapterId)
            pendingDir.renameTo(chapterDir(chapterId))
        } finally {
            pendingDir.deleteRecursively()
        }
    }

    private fun chapterDir(chapterId: Long) = File(root, "$chapterId")

    private fun pageFile(dir: File, index: Int) = File(dir, "$index.jpg")
}
