package io.github.trysac.kmp_privacy_analytics

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class InMemoryAnalyticsStorageTest {
    @Test
    fun `increment and retrieve counts`() {
        val storage = InMemoryAnalyticsStorage()
        val day = LocalDate.of(2024, 1, 1)
        storage.increment(day, "click", mapOf("target" to "button"))
        storage.increment(day, "click", mapOf("target" to "button"), 2)
        val counts = storage.getCountsForDay(day)
        assertEquals(1, counts.size)
        assertEquals(3, counts[0].count)
        assertEquals("click", counts[0].eventName)
        assertEquals(mapOf("target" to "button"), counts[0].properties)
    }

    @Test
    fun `max keys enforcement merges overflow into other`() {
        val storage = InMemoryAnalyticsStorage(maxKeys = 2)
        val day = LocalDate.of(2024, 1, 1)
        storage.increment(day, "e1", mapOf("p" to "1"))
        storage.increment(day, "e2", mapOf("p" to "2"))
        storage.increment(day, "e3", mapOf("p" to "3"))
        val counts = storage.getCountsForDay(day)
        assertEquals(2, counts.size)
        val other = counts.find { it.eventName == "other" }
        assertTrue(other != null)
        assertEquals(2, other!!.count)
        assertTrue(other.properties.isEmpty())
    }

    @Test
    fun `other keeps its count when a later overflow adds to it`() {
        val storage = InMemoryAnalyticsStorage(maxKeys = 3)
        val day = LocalDate.of(2024, 1, 1)
        for (event in listOf("a", "x", "y", "z", "w", "b")) storage.increment(day, event, emptyMap())
        val counts = storage.getCountsForDay(day).associate { it.eventName to it.count }
        assertEquals(mapOf("a" to 1, "b" to 1, "other" to 4), counts)
    }

    @Test
    fun `max keys of one keeps every count in other`() {
        val storage = InMemoryAnalyticsStorage(maxKeys = 1)
        val day = LocalDate.of(2024, 1, 1)
        repeat(3) { storage.increment(day, "e$it", emptyMap()) }
        assertEquals(listOf(CountRecord(day, "other", emptyMap(), 3)), storage.getCountsForDay(day))
        assertThrows(IllegalArgumentException::class.java) { InMemoryAnalyticsStorage(maxKeys = 0) }
    }

    @Test
    fun `clear day and clear all`() {
        val storage = InMemoryAnalyticsStorage()
        val day1 = LocalDate.of(2024, 1, 1)
        val day2 = LocalDate.of(2024, 1, 2)
        storage.increment(day1, "e", emptyMap())
        storage.increment(day2, "e", emptyMap())
        storage.clearDay(day1)
        assertTrue(storage.getCountsForDay(day1).isEmpty())
        assertTrue(storage.getCountsForDay(day2).isNotEmpty())
        storage.clearAll()
        assertTrue(storage.allDays().isEmpty())
    }
}
