package yokai.presentation.reading

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.navigator.Navigator
import dev.icerock.moko.resources.compose.stringResource
import eu.kanade.tachiyomi.ui.base.controller.BaseComposeController
import yokai.i18n.MR
import yokai.presentation.stats.formatReadTime
import yokai.util.Screen

/** The reading goal and the year's challenges. */
class ReadingGoalsController : BaseComposeController() {
    @Composable
    override fun ScreenContent() {
        Navigator(screen = ReadingGoalsScreen())
    }
}

private class ReadingGoalsScreen : Screen() {
    @Composable
    override fun Content() {
        val context = LocalContext.current
        val screenModel = rememberScreenModel { ReadingGoalsScreenModel() }
        val state by screenModel.state.collectAsState()
        val time = remember(context) { { ms: Long -> context.formatReadTime(ms) } }
        var editingGoal by remember { mutableStateOf(false) }

        LaunchedEffect(Unit) { screenModel.refresh() }

        val success = state as? ReadingGoalsScreenModel.State.Success
        if (editingGoal && success != null) {
            GoalDialog(
                current = success.goal?.goal,
                onDismiss = { editingGoal = false },
                onSave = {
                    screenModel.setGoal(it)
                    editingGoal = false
                },
            )
        }
        CardListScreen(stringResource(MR.strings.reading_goals), loading = success == null) {
            if (success == null) return@CardListScreen
            item(key = "goal") { GoalCard(success.goal, time, onEdit = { editingGoal = true }) }
            item(key = "challenges") { ChallengesCard(success.challenges, success.targets, screenModel::setChallenges) }
        }
    }
}
