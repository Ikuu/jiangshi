package yokai.presentation.reading

import androidx.compose.runtime.Immutable
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.util.system.launchIO
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import uy.kohesive.injekt.injectLazy
import yokai.domain.manga.interactor.GetManga
import yokai.domain.stats.ChallengeCounts
import yokai.domain.stats.GoalProgress
import yokai.domain.stats.ReadingChallenge
import yokai.domain.stats.ReadingGoal
import yokai.domain.stats.ReadingSession
import yokai.domain.stats.StatsSeriesRepository
import yokai.domain.stats.interactor.GetFinishedSeries
import yokai.domain.stats.interactor.GetReadingSessions

class ReadingGoalsScreenModel : StateScreenModel<ReadingGoalsScreenModel.State>(State.Loading) {

    private val getReadingSessions: GetReadingSessions by injectLazy()
    private val getFinishedSeries: GetFinishedSeries by injectLazy()
    private val getManga: GetManga by injectLazy()
    private val statsSeries: StatsSeriesRepository by injectLazy()
    private val preferences: PreferencesHelper by injectLazy()

    private var loadJob: Job? = null

    /** Works out the progress again, for coming back to the screen after reading. */
    fun refresh() {
        loadJob?.cancel()
        loadJob = screenModelScope.launchIO {
            val zone = ZoneId.systemDefault()
            val sessions = getReadingSessions.awaitAll()
            val keys = sessions.map { it.mangaSource to it.mangaUrl }.toSet()
            val series = getManga.awaitAll().filter { (it.source to it.url) in keys }
            val chapters = statsSeries.getChapters(series.mapNotNull { it.id }, filterScanlators = false)
            val counts = ChallengeCounts.calculate(
                sessions, getFinishedSeries.await(sessions), series, chapters, LocalDate.now(zone), zone,
            )
            mutableState.value = State.Success(
                sessions = sessions,
                goal = progress(ReadingGoal.decode(preferences.readingGoal().get()), sessions),
                challenges = counts,
                targets = ReadingChallenge.decode(preferences.readingChallenges().get()),
            )
        }
    }

    /** Sets the reading goal, or clears it with null. */
    fun setGoal(goal: ReadingGoal?) {
        preferences.readingGoal().set(goal?.encode().orEmpty())
        mutableState.update { if (it is State.Success) it.copy(goal = progress(goal, it.sessions)) else it }
    }

    fun setChallenges(targets: Map<ReadingChallenge, Int>) {
        preferences.readingChallenges().set(ReadingChallenge.encode(targets))
        mutableState.update { if (it is State.Success) it.copy(targets = targets) else it }
    }

    private fun progress(goal: ReadingGoal?, sessions: List<ReadingSession>): GoalProgress? =
        goal?.progress(sessions, Instant.now(), ZoneId.systemDefault(), WeekFields.of(Locale.getDefault()).firstDayOfWeek)

    sealed interface State {
        @Immutable
        data object Loading : State

        @Immutable
        data class Success(
            val sessions: List<ReadingSession>,
            /** The reading goal and how far along it is, or null without one. */
            val goal: GoalProgress?,
            val challenges: ChallengeCounts,
            val targets: Map<ReadingChallenge, Int>,
        ) : State
    }
}
