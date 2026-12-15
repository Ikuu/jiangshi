package yokai.presentation.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.compose.pluralStringResource
import dev.icerock.moko.resources.compose.stringResource
import java.text.NumberFormat
import yokai.domain.stats.GoalMeasure
import yokai.domain.stats.GoalPeriod
import yokai.domain.stats.GoalProgress
import yokai.domain.stats.ReadingGoal
import yokai.i18n.MR

@Composable
internal fun GoalCard(progress: GoalProgress?, time: (Long) -> String, onEdit: () -> Unit) {
    if (progress == null) {
        Surface(
            onClick = onEdit,
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(stringResource(MR.strings.stats_goal_set), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(MR.strings.stats_goal_set_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }
    val goal = progress.goal
    val numbers = NumberFormat.getIntegerInstance()
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(goalTitle(goal.period)), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onEdit) { Text(stringResource(MR.strings.edit)) }
        }
        val counts = when (goal.measure) {
            GoalMeasure.MINUTES -> MR.plurals.stats_goal_minutes_of
            GoalMeasure.CHAPTERS -> MR.plurals.stats_goal_chapters_of
        }
        Text(
            pluralStringResource(counts, goal.target, numbers.format(progress.done), numbers.format(goal.target)),
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(Modifier.height(8.dp))
        Meter(progress.fraction)
        Spacer(Modifier.height(8.dp))
        val status = if (progress.isMet) {
            stringResource(MR.strings.stats_goal_met)
        } else {
            val left = when (goal.measure) {
                GoalMeasure.MINUTES -> time(progress.remaining * 60_000L)
                GoalMeasure.CHAPTERS -> numbers.format(progress.remaining)
            }
            listOfNotNull(
                stringResource(MR.strings.stats_goal_to_go, left),
                when {
                    goal.period == GoalPeriod.DAY -> null
                    progress.isOnTrack -> stringResource(MR.strings.stats_goal_on_track)
                    else -> stringResource(MR.strings.stats_goal_behind)
                },
            ).joinToString(" · ")
        }
        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

internal fun goalTitle(period: GoalPeriod) = when (period) {
    GoalPeriod.DAY -> MR.strings.stats_goal_day
    GoalPeriod.WEEK -> MR.strings.stats_goal_week
    GoalPeriod.MONTH -> MR.strings.stats_goal_month
    GoalPeriod.YEAR -> MR.strings.stats_goal_year
}

@Composable
internal fun GoalDialog(current: ReadingGoal?, onDismiss: () -> Unit, onSave: (ReadingGoal?) -> Unit) {
    var period by remember { mutableStateOf(current?.period ?: GoalPeriod.WEEK) }
    var measure by remember { mutableStateOf(current?.measure ?: GoalMeasure.CHAPTERS) }
    var target by remember { mutableStateOf(current?.target?.toString() ?: "") }
    val targetNumber = target.toIntOrNull()?.takeIf { it > 0 }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(MR.strings.stats_goal_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(MR.strings.stats_goal_each), style = MaterialTheme.typography.labelLarge)
                ChoiceRow(
                    options = listOf(
                        GoalPeriod.DAY to MR.strings.stats_goal_period_day,
                        GoalPeriod.WEEK to MR.strings.stats_goal_period_week,
                        GoalPeriod.MONTH to MR.strings.stats_goal_period_month,
                        GoalPeriod.YEAR to MR.strings.stats_goal_period_year,
                    ),
                    selected = period,
                    onSelect = { period = it },
                )
                Text(stringResource(MR.strings.stats_goal_measure), style = MaterialTheme.typography.labelLarge)
                ChoiceRow(
                    options = listOf(
                        GoalMeasure.MINUTES to MR.strings.stats_goal_minutes,
                        GoalMeasure.CHAPTERS to MR.strings.stats_goal_chapters,
                    ),
                    selected = measure,
                    onSelect = { measure = it },
                )
                OutlinedTextField(
                    value = target,
                    onValueChange = { value -> target = value.filter { it.isDigit() }.take(6) },
                    label = { Text(stringResource(MR.strings.stats_goal_target)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(ReadingGoal(period, measure, targetNumber ?: return@TextButton)) }, enabled = targetNumber != null) {
                Text(stringResource(MR.strings.save))
            }
        },
        dismissButton = {
            Row {
                if (current != null) {
                    TextButton(onClick = { onSave(null) }) { Text(stringResource(MR.strings.remove)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(MR.strings.cancel)) }
            }
        },
    )
}

@Composable
private fun <T> ChoiceRow(options: List<Pair<T, dev.icerock.moko.resources.StringResource>>, selected: T, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (option, label) ->
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                icon = {},
            ) {
                Text(stringResource(label), maxLines = 1)
            }
        }
    }
}
