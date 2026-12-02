package yokai.presentation.manga.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.compose.stringResource
import eu.kanade.tachiyomi.data.track.kavita.KavitaRelatedSeries
import yokai.i18n.MR

private val CoverWidth = 128.dp
private val CoverShape = RoundedCornerShape(8.dp)

/**
 * The series Kavita relates to a series, as covers that wrap onto as many rows as they need, prequels and
 * sequels first. Each is labelled with how it's related, such as Sequel, and shows how far it's been read on
 * the server: a bar once started, and a tick once read.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RelatedSeriesGrid(
    related: List<KavitaRelatedSeries.Related>,
    onOpen: (KavitaRelatedSeries.Related) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        related.forEach { RelatedSeriesItem(it, onClick = { onOpen(it) }) }
    }
}

@Composable
private fun RelatedSeriesItem(series: KavitaRelatedSeries.Related, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(CoverWidth)
            .clip(CoverShape)
            .clickable(onClick = onClick),
    ) {
        Box {
            MangaCover(
                data = series.cover,
                ratio = MangaCoverRatio.BOOK,
                contentDescription = series.title,
                shape = CoverShape,
                modifier = Modifier.width(CoverWidth),
            )
            if (series.isRead) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(24.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = stringResource(MR.strings.read),
                        modifier = Modifier.padding(4.dp),
                    )
                }
            } else if (series.isStarted) {
                LinearProgressIndicator(
                    progress = { series.progress },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(6.dp)
                        .clip(CircleShape),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(series.relation.label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = series.title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
