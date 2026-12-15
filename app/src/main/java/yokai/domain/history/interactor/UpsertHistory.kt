package yokai.domain.history.interactor

import eu.kanade.tachiyomi.data.database.models.History
import yokai.domain.history.HistoryRepository

class UpsertHistory(
    private val historyRepository: HistoryRepository
) {
    suspend fun await(chapterId: Long, lastRead: Long, timeRead: Long) =
        historyRepository.upsert(chapterId, lastRead, timeRead)

    suspend fun await(history: History) =
        historyRepository.upsert(history.chapter_id, history.last_read, history.time_read)

    suspend fun mergeSnapshots(histories: List<History>) = historyRepository.mergeSnapshots(histories)

    suspend fun clearChapter(chapterId: Long) = historyRepository.clearChapter(chapterId)

    suspend fun clearSeries(mangaId: Long) = historyRepository.clearSeries(mangaId)
}
