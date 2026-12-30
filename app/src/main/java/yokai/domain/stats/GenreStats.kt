package yokai.domain.stats

import java.util.Locale

/** Time read in series of one genre, and how many series that was. A series counts in full towards each of its genres. */
data class GenreStats(val name: String, val time: Long, val seriesCount: Int) {
    companion object {
        /** The genres in a series' comma-separated [genre] list, each once whatever its capitals. */
        fun names(genre: String?): List<String> = genre.orEmpty()
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase(Locale.ROOT) }

        /** The genres of [series], most read first, with the ones covering more series first when they tie. */
        fun calculate(series: List<SeriesStats>, genreOf: (SeriesStats) -> String?): List<GenreStats> = series
            .flatMap { item -> names(genreOf(item)).map { it to item.time } }
            .groupBy { (name, _) -> name.lowercase(Locale.ROOT) }
            .values
            .map { entries -> GenreStats(entries.first().first, entries.sumOf { it.second }, entries.size) }
            .sortedWith(compareByDescending<GenreStats> { it.time }.thenByDescending { it.seriesCount })
    }
}
