package io.github.trysac.kmp_privacy_analytics

import kotlin.math.exp
import kotlin.random.Random

/**
 * Applies two-sided geometric noise to [count] with privacy parameter [epsilon].
 *
 * The noise is the difference of two geometric samples, each with
 * `P(k) = (1 - a) * a^k` and `a = exp(-epsilon)`: a smaller [epsilon] gives more
 * noise. A negative result becomes 0, and a [count] of 0 or less gives 0.
 */
public fun noise(
    count: Int,
    epsilon: Double,
    random: Random = Random.Default,
): Int {
    require(epsilon > 0.0) { "epsilon must be positive" }
    if (count <= 0) return 0
    val continueProbability = exp(-epsilon)

    fun sampleGeometric(): Long {
        var steps = 0L
        while (random.nextDouble() < continueProbability) {
            steps++
        }
        return steps
    }
    val g1 = sampleGeometric()
    val g2 = sampleGeometric()
    return (count + g1 - g2).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
}
