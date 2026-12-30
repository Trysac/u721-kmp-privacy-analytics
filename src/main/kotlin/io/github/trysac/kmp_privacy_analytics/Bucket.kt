package io.github.trysac.kmp_privacy_analytics

/**
 * Integer ranges defined by their boundaries.
 *
 * Each range starts at one boundary, inclusive, and ends before the next one:
 * the boundaries 0, 10 and 100 give the ranges `0-9` and `10-99`.
 *
 * @property boundaries at least two values in strictly ascending order.
 */
public data class Bucket(
    public val boundaries: List<Int>,
) {
    init {
        require(boundaries.size >= 2) { "a bucket needs at least two boundaries" }
        require(boundaries.zipWithNext().all { (lower, upper) -> lower < upper }) {
            "boundaries must be in strictly ascending order"
        }
    }

    /**
     * Returns the range label for [value], or null if [value] is below the
     * first boundary or not below the last one.
     */
    public fun labelFor(value: Int): String? =
        boundaries
            .zipWithNext()
            .firstOrNull { (lower, upper) -> value >= lower && value < upper }
            ?.let { (lower, upper) -> "$lower-${upper - 1}" }
}

/**
 * Declares a property that is stored only as a range label.
 *
 * `bucket(0, 10, 100)` turns 57 into `10-99`.
 */
public fun bucket(vararg boundaries: Int): PropertyType.BucketProperty =
    PropertyType.BucketProperty(Bucket(boundaries.toList()))
