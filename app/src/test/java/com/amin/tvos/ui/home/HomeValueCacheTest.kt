package com.amin.tvos.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeValueCacheTest {
    @Test
    fun startsFromTheLastResult() {
        val cache = HomeValueCache()
        assertEquals("", cache.lastOr("rows", ""))
        cache.put("rows", listOf("in"), "out")
        assertEquals("out", cache.lastOr("rows", ""))
    }

    @Test
    fun newInputsAreRecomputed() {
        val cache = HomeValueCache()
        val first = listOf(1, 2)
        cache.put("rows", listOf(first, null), "out")
        assertTrue(cache.isCurrent("rows", listOf(first, null)))
        assertFalse(cache.isCurrent("rows", listOf(listOf(1, 2, 3), null)))
        assertFalse(cache.isCurrent("rows", listOf(first)))
        assertFalse(cache.isCurrent("other", listOf(first, null)))
    }
}
