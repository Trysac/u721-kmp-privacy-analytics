package io.github.trysac.kmp_privacy_analytics

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class BucketTest {
    @Test
    fun `bucket 0 10 100 turns 57 into 10-99`() {
        assertEquals("10-99", bucket(0, 10, 100).bucket.labelFor(57))
    }

    @Test
    fun `a boundary belongs to the range that it starts`() {
        val ranges = Bucket(listOf(0, 10, 100))
        assertEquals("0-9", ranges.labelFor(0))
        assertEquals("0-9", ranges.labelFor(9))
        assertEquals("10-99", ranges.labelFor(10))
        assertEquals("10-99", ranges.labelFor(99))
    }

    @Test
    fun `a value outside the boundaries has no label`() {
        val ranges = Bucket(listOf(0, 10, 100))
        assertNull(ranges.labelFor(-1))
        assertNull(ranges.labelFor(100))
    }

    @Test
    fun `bucket rejects fewer than two boundaries`() {
        assertThrows(IllegalArgumentException::class.java) { bucket(10) }
    }

    @Test
    fun `bucket rejects boundaries that do not ascend`() {
        assertThrows(IllegalArgumentException::class.java) { bucket(0, 10, 10) }
        assertThrows(IllegalArgumentException::class.java) { bucket(0, 100, 10) }
    }
}
