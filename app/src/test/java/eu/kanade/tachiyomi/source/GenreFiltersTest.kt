package eu.kanade.tachiyomi.source

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GenreFiltersTest {
    @Test
    fun `finds genre checkbox ignoring case`() {
        val checkbox = object : Filter.CheckBox("Fantasy") {}
        val group = object : Filter.Group<Filter<*>>("Genre", listOf(checkbox)) {}
        val filters = FilterList(group)
        val source = mockk<Source>()
        every { source.getFilterList() } returns filters

        assertSame(filters, source.filtersForGenre("fantasy"))
        assertTrue(checkbox.state)
    }

    @Test
    fun `keeps original select indices`() {
        val select = object : Filter.Select<Any>("Genre", arrayOf(0, "Action", "Fantasy")) {}
        val filters = FilterList(select)
        val source = mockk<Source>()
        every { source.getFilterList() } returns filters

        assertSame(filters, source.filtersForGenre("Fantasy"))
        assertEquals(2, select.state)
    }

    @Test
    fun `unsupported group item does not mask a valid filter`() {
        val header = Filter.Header("Action")
        val triState = object : Filter.TriState("Action") {}
        val group = object : Filter.Group<Filter<*>>("Genre", listOf(header, triState)) {}
        val filters = FilterList(group)
        val source = mockk<Source>()
        every { source.getFilterList() } returns filters

        assertSame(filters, source.filtersForGenre("Action"))
        assertEquals(Filter.TriState.STATE_INCLUDE, triState.state)
        assertNull(source.filtersForGenre("Unknown"))
    }
}
