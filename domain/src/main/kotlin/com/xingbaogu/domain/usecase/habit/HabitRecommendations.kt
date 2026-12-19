package com.xingbaogu.domain.usecase.habit

import com.xingbaogu.core.model.habit.HabitHintStrength

internal fun <T> recommendHabit(
    candidates: List<T>,
    now: Long,
    useCount: (T) -> Int,
    lastUsedAt: (T) -> Long,
    stableOrder: Comparator<T>,
): Pair<T, HabitHintStrength>? {
    val byTie = compareByDescending<T> { lastUsedAt(it) }.then(stableOrder)
    val ranked = candidates.map { it to HabitScorer.score(useCount(it), lastUsedAt(it), now) }
        .sortedWith(compareByDescending<Pair<T, Double>> { it.second }.thenComparator { a, b ->
            byTie.compare(a.first, b.first)
        })
    val (winner, score) = ranked.firstOrNull() ?: return null
    if (!HabitScorer.shouldRecommend(useCount(winner))) return null
    val strong = HabitScorer.shouldHighlight(score, ranked.getOrNull(1)?.second)
    return winner to if (strong) HabitHintStrength.STRONG else HabitHintStrength.WEAK
}
