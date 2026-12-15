package eu.kanade.tachiyomi.data.track.suwayomi

/** Fail the whole batch before any mutation if the extension cannot distinguish editions. */
internal fun uniqueRemovalTargets(remote: List<ChapterNode>, selected: Set<Float>): List<ChapterNode>? {
    val targets = remote.filter { it.chapterNumber in selected }
    return targets.takeIf { it.distinctBy(ChapterNode::chapterNumber).size == it.size }
}

/** A missing remote chapter must stay pending, even when the rest of the batch succeeded. */
internal suspend fun applyChapterMarks(
    remote: List<ChapterNode>,
    requested: Set<Float>,
    needsChange: (ChapterNode) -> Boolean,
    send: suspend (List<Int>) -> Unit,
): Set<Float> {
    val matched = mutableSetOf<Float>()
    val ids = mutableListOf<Int>()
    for (chapter in remote) {
        if (chapter.chapterNumber !in requested) continue
        matched.add(chapter.chapterNumber)
        if (needsChange(chapter)) ids.add(chapter.id)
    }
    if (ids.isNotEmpty()) send(ids)
    return matched
}
