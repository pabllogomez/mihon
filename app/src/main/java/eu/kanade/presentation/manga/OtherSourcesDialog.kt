package eu.kanade.presentation.manga

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.components.TabbedDialogPaddings
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.ui.manga.MangaViewModel.OtherSourcesStep
import eu.kanade.tachiyomi.util.system.LocaleHelper
import mihon.app.di.appGraph
import mihon.domain.manga.interactor.FindMissingChapters
import tachiyomi.domain.chapter.service.countMissingChapters
import tachiyomi.domain.chapter.service.formatChapterNumbers
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.secondaryItemAlpha

/**
 * Lists the same series in other sources that fill in the chapters this entry lacks, and searches every source
 * for more.
 */
@Composable
fun OtherSourcesDialog(
    linkedManga: List<Manga>,
    chapterNumbers: List<Double>,
    mainLanguage: String?,
    searchedLanguages: FindMissingChapters.Languages,
    step: OtherSourcesStep,
    matches: List<FindMissingChapters.Match>,
    onDismissRequest: () -> Unit,
    onFindMissingChapters: (FindMissingChapters.Languages) -> Unit,
    onLink: (FindMissingChapters.Match) -> Unit,
    onLinkAll: () -> Unit,
    onUnlink: (Manga) -> Unit,
    onOpenManga: (Manga) -> Unit,
) {
    val horizontalPadding = Modifier.padding(horizontal = TabbedDialogPaddings.Horizontal)
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .padding(vertical = TabbedDialogPaddings.Vertical)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        ) {
            Text(
                text = stringResource(MR.strings.linked_sources),
                style = MaterialTheme.typography.headlineSmall,
                modifier = horizontalPadding,
            )
            Text(
                text = if (linkedManga.isEmpty()) {
                    stringResource(MR.strings.linked_sources_empty)
                } else {
                    stringResource(MR.strings.linked_sources_summary)
                },
                style = MaterialTheme.typography.bodyMedium,
                modifier = horizontalPadding,
            )
            linkedManga.forEach { manga ->
                SourceEntryRow(
                    manga = manga,
                    sourceName = rememberSourceName(manga),
                    detail = null,
                    actionLabel = stringResource(MR.strings.action_unlink),
                    onAction = { onUnlink(manga) },
                    onOpen = { onOpenManga(manga) },
                )
            }

            HorizontalDivider(modifier = horizontalPadding.padding(vertical = MaterialTheme.padding.small))

            MissingChaptersSummary(
                chapterNumbers = chapterNumbers,
                matches = matches,
                modifier = horizontalPadding,
            )

            when (step) {
                OtherSourcesStep.Idle, OtherSourcesStep.Done -> {
                    SearchButtons(
                        mainLanguage = mainLanguage,
                        searchedOnlyMainLanguage = step == OtherSourcesStep.Done &&
                            searchedLanguages is FindMissingChapters.Languages.Only,
                        stillMissing = remember(chapterNumbers, matches) {
                            countMissingChaptersAfterLinking(chapterNumbers, matches) > 0
                        },
                        onFindMissingChapters = onFindMissingChapters,
                        modifier = horizontalPadding.fillMaxWidth(),
                    )
                }
                OtherSourcesStep.LookingUpTitles, is OtherSourcesStep.ChoosingSeries -> {
                    Text(
                        text = stringResource(MR.strings.looking_up_alternative_titles),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = horizontalPadding,
                    )
                    LinearProgressIndicator(modifier = horizontalPadding.fillMaxWidth())
                }
                is OtherSourcesStep.Searching -> {
                    Text(
                        text = stringResource(MR.strings.missing_chapters_progress, step.searched, step.total),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = horizontalPadding,
                    )
                    LinearProgressIndicator(
                        progress = { if (step.total == 0) 0f else step.searched / step.total.toFloat() },
                        modifier = horizontalPadding.fillMaxWidth(),
                    )
                }
            }

            if (step == OtherSourcesStep.Done && matches.isEmpty()) {
                Text(
                    text = stringResource(MR.strings.missing_chapters_none_found),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = horizontalPadding.secondaryItemAlpha(),
                )
            }

            if (step == OtherSourcesStep.Done && matches.size > 1) {
                Button(
                    onClick = onLinkAll,
                    modifier = horizontalPadding.fillMaxWidth(),
                ) {
                    Text(text = stringResource(MR.strings.action_link_all))
                }
            }

            matches.forEach { match ->
                SourceEntryRow(
                    manga = match.manga,
                    sourceName = match.source.name,
                    detail = pluralStringResource(
                        MR.plurals.missing_chapters_found,
                        count = match.missingNumbers.size,
                        match.missingNumbers.size,
                        formatChapterNumbers(match.missingNumbers),
                    ),
                    actionLabel = stringResource(MR.strings.action_link),
                    onAction = { onLink(match) },
                    onOpen = { onOpenManga(match.manga) },
                )
            }
        }
    }
}

/**
 * Searches the entry's language first when it has one, then offers the other languages for what is still missing.
 */
@Composable
private fun SearchButtons(
    mainLanguage: String?,
    searchedOnlyMainLanguage: Boolean,
    stillMissing: Boolean,
    onFindMissingChapters: (FindMissingChapters.Languages) -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        mainLanguage == null -> {
            Button(
                onClick = { onFindMissingChapters(FindMissingChapters.Languages.All) },
                modifier = modifier,
            ) {
                Text(text = stringResource(MR.strings.action_find_missing_chapters))
            }
        }
        searchedOnlyMainLanguage -> {
            if (!stillMissing) return
            Button(
                onClick = { onFindMissingChapters(FindMissingChapters.Languages.AllBut(mainLanguage)) },
                modifier = modifier,
            ) {
                Text(text = stringResource(MR.strings.action_find_missing_chapters_other_languages))
            }
        }
        else -> {
            val languageName = remember(mainLanguage) { LocaleHelper.getLocalizedDisplayName(mainLanguage) }
            Button(
                onClick = { onFindMissingChapters(FindMissingChapters.Languages.Only(mainLanguage)) },
                modifier = modifier,
            ) {
                Text(text = stringResource(MR.strings.action_find_missing_chapters_in, languageName))
            }
            OutlinedButton(
                onClick = { onFindMissingChapters(FindMissingChapters.Languages.All) },
                modifier = modifier,
            ) {
                Text(text = stringResource(MR.strings.action_find_missing_chapters_all_languages))
            }
        }
    }
}

private fun countMissingChaptersAfterLinking(
    chapterNumbers: List<Double>,
    matches: List<FindMissingChapters.Match>,
): Int {
    val matchNumbers = matches.flatMap { it.missingNumbers }
    val lastNumber = (chapterNumbers + matchNumbers).maxOrNull() ?: return 0
    return countMissingChapters(chapterNumbers + matchNumbers, lastNumber)
}

/** How many chapters the numbering lacks, now and once every match is linked. */
@Composable
private fun MissingChaptersSummary(
    chapterNumbers: List<Double>,
    matches: List<FindMissingChapters.Match>,
    modifier: Modifier = Modifier,
) {
    val matchNumbers = matches.flatMap { it.missingNumbers }
    val lastNumber = (chapterNumbers + matchNumbers).maxOrNull() ?: return
    if (lastNumber < 1) return
    val lastNumberText = formatChapterNumbers(listOf(lastNumber))
    val missingCount = countMissingChapters(chapterNumbers, lastNumber)
    Text(
        text = if (missingCount == 0) {
            stringResource(MR.strings.no_chapters_missing_up_to, lastNumberText)
        } else {
            pluralStringResource(MR.plurals.chapters_missing_up_to, missingCount, missingCount, lastNumberText)
        },
        style = MaterialTheme.typography.titleSmall,
        modifier = modifier,
    )
    if (matches.isEmpty() || missingCount == 0) return
    val missingAfterLinkingCount = countMissingChapters(chapterNumbers + matchNumbers, lastNumber)
    Text(
        text = if (missingAfterLinkingCount == 0) {
            stringResource(MR.strings.no_chapters_missing_after_linking_all)
        } else {
            pluralStringResource(
                MR.plurals.chapters_missing_after_linking_all,
                missingAfterLinkingCount,
                missingAfterLinkingCount,
            )
        },
        style = MaterialTheme.typography.bodyMedium,
        modifier = modifier,
    )
}

@Composable
private fun rememberSourceName(manga: Manga): String {
    val context = LocalContext.current
    val sourceManager = remember { context.appGraph.sourceManager }
    val sourceName by produceState(initialValue = "", manga.source) {
        value = sourceManager.getOrStub(manga.source).name
    }
    return sourceName
}

@Composable
private fun SourceEntryRow(
    manga: Manga,
    sourceName: String,
    detail: String?,
    actionLabel: String,
    onAction: () -> Unit,
    onOpen: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TabbedDialogPaddings.Horizontal, vertical = MaterialTheme.padding.extraSmall),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MangaCover.Book(
            data = manga,
            modifier = Modifier.height(64.dp),
            onClick = onOpen,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = sourceName,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = manga.title,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.secondaryItemAlpha(),
            )
            if (detail != null) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        TextButton(onClick = onAction) {
            Text(text = actionLabel)
        }
    }
}
