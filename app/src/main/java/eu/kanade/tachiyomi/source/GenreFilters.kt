package eu.kanade.tachiyomi.source

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList

internal fun Source.filtersForGenre(genre: String): FilterList? {
    val filters = getFilterList()
    for (filter in filters) {
        when (filter) {
            is Filter.Group<*> -> {
                for (item in filter.state) {
                    if (item !is Filter<*> || !item.name.equals(genre, ignoreCase = true)) continue
                    when (item) {
                        is Filter.TriState -> item.state = Filter.TriState.STATE_INCLUDE
                        is Filter.CheckBox -> item.state = true
                        else -> continue
                    }
                    return filters
                }
            }
            is Filter.Select<*> -> {
                val index = filter.values.indexOfFirst { it is String && it.equals(genre, ignoreCase = true) }
                if (index >= 0) {
                    filter.state = index
                    return filters
                }
            }
            else -> Unit
        }
    }
    return null
}
