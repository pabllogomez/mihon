package mihon.feature.translation

import android.content.Context
import android.graphics.BitmapFactory
import androidx.core.app.NotificationCompat
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import eu.kanade.tachiyomi.util.system.cancelNotification
import eu.kanade.tachiyomi.util.system.notify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import logcat.LogPriority
import mihon.core.archive.archiveReader
import mihon.core.metro.AppCoroutineScope
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.i18n.MR
import java.io.InputStream

/** Translates downloaded chapters one at a time, in the order they're queued, showing its progress in a notification. */
@Inject
@SingleIn(AppScope::class)
class ChapterTranslator(
    private val context: Context,
    @AppCoroutineScope appScope: CoroutineScope,
    private val downloadManager: DownloadManager,
    private val downloadProvider: DownloadProvider,
    private val sourceManager: SourceManager,
    private val network: NetworkHelper,
    private val json: Json,
    private val preferences: TranslationPreferences,
    private val translatedPages: TranslatedPages,
) {

    private val queue = Channel<Pair<Manga, Chapter>>(Channel.UNLIMITED)

    init {
        appScope.launch(Dispatchers.IO) {
            for ((manga, chapter) in queue) {
                try {
                    translate(manga, chapter)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logcat(LogPriority.ERROR, e) { "Failed to translate chapter ${chapter.id}" }
                    notifyError(chapter, e)
                }
            }
        }
    }

    fun enqueue(manga: Manga, chapters: List<Chapter>) {
        chapters.forEach { queue.trySend(manga to it) }
    }

    private suspend fun translate(manga: Manga, chapter: Chapter) {
        val source = sourceManager.getOrStub(manga.source)
        val translator = textTranslator()
        val from = source.lang.takeUnless { it in UNKNOWN_LANGUAGES }
        val to = preferences.targetLanguage.get()

        withDownloadedPages(manga, chapter, source) { pages ->
            PageTranslator().use { pageTranslator ->
                translatedPages.replace(chapter.id) { save ->
                    pages.forEachIndexed { position, (index, openStream) ->
                        notifyProgress(manga, chapter, position, pages.size)
                        // Formats Android can't decode, such as animated images, are left untranslated
                        val page = openStream().use { BitmapFactory.decodeStream(it) } ?: return@forEachIndexed
                        val translated = pageTranslator.translate(page, translator, from, to)
                        if (translated != null) {
                            save(index, translated)
                            translated.recycle()
                        }
                        page.recycle()
                    }
                }
            }
        }
        context.cancelNotification(Notifications.ID_TRANSLATION_PROGRESS)
    }

    private fun textTranslator(): TextTranslator {
        return when (preferences.engine.get()) {
            TranslationEngine.GOOGLE -> GoogleTextTranslator(network, json)
            TranslationEngine.ML_KIT -> MlKitTextTranslator()
            TranslationEngine.GEMINI -> GeminiTextTranslator(network, json, preferences.geminiApiKey.get())
        }
    }

    /** Gives [block] the chapter's pages with the index the reader gives each, read the same way it reads them. */
    private suspend fun withDownloadedPages(
        manga: Manga,
        chapter: Chapter,
        source: Source,
        block: suspend (List<Pair<Int, () -> InputStream>>) -> Unit,
    ) {
        val chapterDir = downloadProvider.findChapterDir(
            chapter.name,
            chapter.scanlator,
            chapter.url,
            manga.title,
            source,
        ) ?: throw TranslationException(context.stringResource(MR.strings.translation_not_downloaded))

        if (!chapterDir.isFile) {
            val pages = downloadManager.buildPageList(source, manga, chapter).map { page ->
                page.index to { context.contentResolver.openInputStream(page.uri!!)!! }
            }
            block(pages)
            return
        }
        chapterDir.archiveReader(context).use { archive ->
            val names = archive.useEntries { entries ->
                entries
                    .filter { it.isFile && ImageUtil.isImage(it.name) { archive.getInputStream(it.name)!! } }
                    .map { it.name }
                    .sortedWith { name1, name2 -> name1.compareToCaseInsensitiveNaturalOrder(name2) }
                    .toList()
            }
            block(names.mapIndexed { index, name -> index to { archive.getInputStream(name)!! } })
        }
    }

    private fun notifyProgress(manga: Manga, chapter: Chapter, page: Int, pageCount: Int) {
        context.notify(Notifications.ID_TRANSLATION_PROGRESS, Notifications.CHANNEL_DOWNLOADER_PROGRESS) {
            setSmallIcon(android.R.drawable.stat_sys_download)
            setContentTitle(context.stringResource(MR.strings.translation_progress, manga.title))
            setContentText(chapter.name)
            setProgress(pageCount, page, false)
            setOngoing(true)
            setOnlyAlertOnce(true)
            setPriority(NotificationCompat.PRIORITY_LOW)
        }
    }

    private fun notifyError(chapter: Chapter, error: Exception) {
        context.cancelNotification(Notifications.ID_TRANSLATION_PROGRESS)
        context.notify(Notifications.ID_TRANSLATION_ERROR, Notifications.CHANNEL_DOWNLOADER_ERROR) {
            setSmallIcon(android.R.drawable.stat_sys_warning)
            setContentTitle(context.stringResource(MR.strings.translation_error, chapter.name))
            setContentText(error.message)
            setStyle(NotificationCompat.BigTextStyle().bigText(error.message))
        }
    }

    private companion object {
        // Multi-language, local and missing sources
        val UNKNOWN_LANGUAGES = setOf("all", "other", "")
    }
}
