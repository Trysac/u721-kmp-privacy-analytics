package io.github.trysac.kmp_privacy_analytics

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.exp
import kotlin.random.Random

class NoiseTest {
    @Test
    fun `noise never gives a negative count`() {
        val random = Random(42)
        val results = List(1000) { noise(1, 0.1, random) }
        assertTrue(results.all { it >= 0 })
        assertTrue(results.any { it == 0 })
    }

    @Test
    fun `noise follows the two-sided geometric distribution`() {
        val random = Random(42)
        val samples = List(20_000) { noise(1000, 0.5, random) - 1000 }
        val decay = exp(-0.5)
        val unchanged = samples.count { it == 0 } / samples.size.toDouble()
        assertEquals((1 - decay) / (1 + decay), unchanged, 0.02)
        assertEquals(0.0, samples.average(), 0.1)
    }

    @Test
    fun `a smaller epsilon gives more noise`() {
        val random = Random(42)

        fun meanDistance(epsilon: Double) = List(5000) { abs(noise(10_000, epsilon, random) - 10_000) }.average()
        assertTrue(meanDistance(0.1) > meanDistance(1.0) * 5)
    }

    @Test
    fun `noise near the largest count does not overflow`() {
        val random = Random(42)
        assertTrue(List(100) { noise(Int.MAX_VALUE, 0.1, random) }.all { it > 1_000_000 })
    }

    @Test
    fun `noise with epsilon positive and count zero returns zero`() {
        assertEquals(0, noise(0, 0.5))
    }

    @Test
    fun `noise rejects non-positive epsilon`() {
        assertThrows(IllegalArgumentException::class.java) { noise(10, 0.0) }
    }
}
