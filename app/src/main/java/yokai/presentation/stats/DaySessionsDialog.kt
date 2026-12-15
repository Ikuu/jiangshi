package yokai.presentation.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.compose.pluralStringResource
import dev.icerock.moko.resources.compose.stringResource
import eu.kanade.tachiyomi.domain.manga.models.Manga
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import yokai.domain.stats.ReadingSession
import yokai.i18n.MR
import yokai.presentation.manga.components.MangaCover
import yokai.presentation.manga.components.MangaCoverRatio

/**
 * A day's reading sessions, each with the series' cover, and the chapter, when, how long and how many pages.
 * Tapping one opens its series, if it's still in the app, and each can be deleted, such as one from a reader
 * left open.
 */
@Composable
internal fun DaySessionsDialog(
    date: LocalDate,
    sessions: List<ReadingSession>,
    chapterName: (ReadingSession) -> String?,
    mangaFor: (ReadingSession) -> Manga?,
    onOpen: (Manga) -> Unit,
    onDelete: (ReadingSession) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val dateFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.getDefault()) }
    var deleting by remember { mutableStateOf<ReadingSession?>(null) }

    deleting?.let { session ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(MR.strings.stats_delete_session_title)) },
            text = {
                Text(stringResource(MR.strings.stats_delete_session_body, context.formatReadTime(session.duration), session.mangaTitle))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(session)
                        deleting = null
                    },
                ) { Text(stringResource(MR.strings.delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(MR.strings.cancel)) } },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dateFormat.format(date)) },
        text = {
            if (sessions.isEmpty()) {
                Text(stringResource(MR.strings.stats_day_no_sessions))
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 480.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(sessions, key = { it.id ?: it.startedAt }) { session ->
                        SessionRow(
                            session = session,
                            manga = mangaFor(session),
                            chapterName = chapterName(session),
                            onOpen = onOpen,
                            onDelete = { deleting = session },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(MR.strings.close)) } },
    )
}

@Composable
private fun SessionRow(
    session: ReadingSession,
    manga: Manga?,
    chapterName: String?,
    onOpen: (Manga) -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val zone = remember { ZoneId.systemDefault() }
    val timeFormat = remember { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault()) }
    val chapterNumberFormat = remember { java.text.DecimalFormat("#.###") }
    val started = Instant.ofEpochMilli(session.startedAt).atZone(zone)
    // The number is only a fallback for series no longer in the app, as volumes don't always have a real one
    val chapter = chapterName ?: session.chapterNumber.takeIf { it > 0 }?.let { number ->
        stringResource(MR.strings.chapter_, chapterNumberFormat.format(number))
    }
    val details = listOfNotNull(
        stringResource(MR.strings.stats_session_when, timeFormat.format(started), context.formatReadTime(session.duration)),
        session.pagesRead.takeIf { it > 0 }?.let { pluralStringResource(MR.plurals.pages_plural, it, it) },
    ).joinToString(" · ")

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(if (manga != null) Modifier.clickable { onOpen(manga) } else Modifier)
            .padding(vertical = 6.dp, horizontal = 4.dp),
    ) {
        MangaCover(
            data = manga,
            ratio = MangaCoverRatio.BOOK,
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier.width(48.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                session.mangaTitle,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            chapter?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    details,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (session.completed) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Outlined.CheckCircle,
                        contentDescription = stringResource(MR.strings.stats_session_finished),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Outlined.Delete, contentDescription = stringResource(MR.strings.stats_delete_session))
        }
    }
}
