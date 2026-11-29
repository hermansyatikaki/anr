package eu.kanade.tachiyomi.ui.manga

import kotlinx.coroutines.delay

internal suspend fun retryEmptySuggestions(load: suspend () -> Boolean) {
    for (waitMillis in listOf(0L, 1500L, 3500L)) {
        if (waitMillis > 0) delay(waitMillis)
        if (load()) return
    }
}

internal fun isChapterOrderMonotonic(numbers: List<Double>, descending: Boolean): Boolean {
    return numbers.asSequence()
        .filter { it.isFinite() && it >= 0.0 }
        .zipWithNext()
        .all { (first, second) -> if (descending) first >= second else first <= second }
}
