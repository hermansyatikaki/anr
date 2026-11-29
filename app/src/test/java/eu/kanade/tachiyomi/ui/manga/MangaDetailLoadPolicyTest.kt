package eu.kanade.tachiyomi.ui.manga

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.service.missingChaptersCount

class MangaDetailLoadPolicyTest {
    @Test
    fun `retries empty suggestions until successful`() = runTest {
        var attempts = 0
        retryEmptySuggestions { ++attempts == 2 }
        assertEquals(2, attempts)
    }

    @Test
    fun `limits empty suggestions to three attempts`() = runTest {
        var attempts = 0
        retryEmptySuggestions {
            attempts++
            false
        }
        assertEquals(3, attempts)
    }

    @Test
    fun `does not retry successful suggestions`() = runTest {
        var attempts = 0
        retryEmptySuggestions {
            attempts++
            true
        }
        assertEquals(1, attempts)
    }

    @Test
    fun `full chapter inventory reports only genuine missing numbers`() {
        val numbers = (1..55).filterNot { it == 52 }.map(Int::toDouble).reversed().toMutableList()
        numbers.remove(34.0)
        numbers.add(1, 34.0)
        assertEquals(1, numbers.missingChaptersCount())
        assertFalse(isChapterOrderMonotonic(numbers, true))
        assertEquals(0, (numbers + 52.0).missingChaptersCount())
    }

    @Test
    fun `out of order chapter does not support gap separators`() {
        assertFalse(isChapterOrderMonotonic(listOf(55.0, 34.0, 54.0, 53.0), true))
        assertTrue(isChapterOrderMonotonic(listOf(55.0, 54.0, 53.0, 51.0), true))
        assertTrue(isChapterOrderMonotonic(listOf(1.0, 2.0, 2.0, 4.0), false))
        assertFalse(isChapterOrderMonotonic(listOf(1.0, 4.0, 2.0), false))
    }
}
