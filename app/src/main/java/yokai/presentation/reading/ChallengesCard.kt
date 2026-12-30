package yokai.presentation.reading

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.compose.stringResource
import yokai.domain.stats.ChallengeCounts
import yokai.domain.stats.ReadingChallenge
import yokai.i18n.MR
import yokai.presentation.stats.Card
import yokai.presentation.stats.Meter

private val ReadingChallenge.label get() = when (this) {
    ReadingChallenge.SERIES -> MR.strings.stats_series_finished
    ReadingChallenge.BACKLOG -> MR.strings.challenge_backlog
    ReadingChallenge.GENRES -> MR.strings.challenge_genres
}

private val ReadingChallenge.hint get() = when (this) {
    ReadingChallenge.SERIES -> MR.strings.challenge_series_hint
    ReadingChallenge.BACKLOG -> MR.strings.challenge_backlog_hint
    ReadingChallenge.GENRES -> MR.strings.challenge_genres_hint
}

@Composable
internal fun ChallengesCard(
    progress: ChallengeCounts,
    targets: Map<ReadingChallenge, Int>,
    onSave: (Map<ReadingChallenge, Int>) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(MR.strings.reading_challenges, progress.year.toString())
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = { editing = true }) {
                Text(stringResource(if (targets.isEmpty()) MR.strings.challenge_set else MR.strings.edit))
            }
        }
        if (targets.isEmpty()) {
            Text(stringResource(MR.strings.challenge_intro), style = MaterialTheme.typography.bodyMedium)
        }
        ReadingChallenge.entries.forEach { kind ->
            val target = targets[kind] ?: return@forEach
            val done = progress.counts.getValue(kind)
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(kind.label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(if (done >= target) MR.strings.challenge_met else MR.strings.challenge_count, done, target),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            Meter((done.toFloat() / target).coerceIn(0f, 1f))
        }
    }
    if (editing) {
        val kinds = ReadingChallenge.entries
        var fields by rememberSaveable { mutableStateOf(kinds.map { targets[it]?.toString().orEmpty() }) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(MR.strings.challenge_edit_hint))
                    kinds.forEachIndexed { index, kind ->
                        OutlinedTextField(
                            value = fields[index],
                            onValueChange = { value ->
                                fields = fields.toMutableList().apply { this[index] = value.filter(Char::isDigit).take(6) }
                            },
                            label = { Text(stringResource(kind.label)) },
                            placeholder = { Text(kind.suggestedTarget.toString()) },
                            supportingText = { Text(stringResource(kind.hint)) },
                            isError = fields[index].toIntOrNull() == 0,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = fields.all { it.isEmpty() || (it.toIntOrNull() ?: 0) > 0 },
                    onClick = {
                        onSave(kinds.zip(fields).mapNotNull { (kind, field) -> field.toIntOrNull()?.let { kind to it } }.toMap())
                        editing = false
                    },
                ) { Text(stringResource(MR.strings.save)) }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text(stringResource(MR.strings.cancel)) } },
        )
    }
}
