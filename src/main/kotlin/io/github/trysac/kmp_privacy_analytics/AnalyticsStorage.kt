package io.github.trysac.kmp_privacy_analytics

import java.time.LocalDate

/**
 * Stores aggregate counts per day, event name, and property map.
 */
public interface AnalyticsStorage {
    /**
     * Adds [count] to the aggregate for [day], [eventName], and [properties].
     */
    public fun increment(
        day: LocalDate,
        eventName: String,
        properties: Map<String, String>,
        count: Int = 1,
    )

    /** Returns all counts for [day], possibly including an "other" entry. */
    public fun getCountsForDay(day: LocalDate): List<CountRecord>

    /** Returns all days for which counts exist. */
    public fun allDays(): Set<LocalDate>

    /** Removes all data for [day]. */
    public fun clearDay(day: LocalDate)

    /** Removes all data. */
    public fun clearAll()
}

/**
 * A single aggregate count record.
 *
 * @property day the day of the record.
 * @property eventName the event name.
 * @property properties the transformed property map.
 * @property count the aggregate count.
 */
public data class CountRecord(
    public val day: LocalDate,
    public val eventName: String,
    public val properties: Map<String, String>,
    public val count: Int,
)

/**
 * In-memory [AnalyticsStorage] that keeps at most [maxKeys] entries per day,
 * the entry `other` included.
 *
 * Over the limit, the entries that sort last by event name and properties are
 * added to one entry with the event name `other` and no properties. The choice
 * never depends on the order in which the events arrived.
 */
public class InMemoryAnalyticsStorage(
    private val maxKeys: Int = 1000,
) : AnalyticsStorage {
    init {
        require(maxKeys > 0) { "maxKeys must be positive" }
    }

    private val counts = HashMap<LocalDate, MutableMap<CountKey, Int>>()

    private data class CountKey(
        val eventName: String,
        val properties: Map<String, String>,
    )

    override fun increment(
        day: LocalDate,
        eventName: String,
        properties: Map<String, String>,
        count: Int,
    ) {
        require(count > 0) { "count must be positive" }
        val dayMap = counts.getOrPut(day) { HashMap() }
        val key = CountKey(eventName, properties)
        val newCount = (dayMap[key] ?: 0) + count
        dayMap[key] = newCount
        enforceMaxKeys(day)
    }

    override fun getCountsForDay(day: LocalDate): List<CountRecord> {
        val dayMap = counts[day] ?: return emptyList()
        return dayMap.map { (key, count) ->
            CountRecord(day, key.eventName, key.properties, count)
        }
    }

    override fun allDays(): Set<LocalDate> = counts.keys.toSet()

    override fun clearDay(day: LocalDate) {
        counts.remove(day)
    }

    override fun clearAll() {
        counts.clear()
    }

    private fun enforceMaxKeys(day: LocalDate) {
        val dayMap = counts[day] ?: return
        if (dayMap.size <= maxKeys) return
        val otherKey = CountKey(OTHER_EVENT, emptyMap())
        val alreadyOther = dayMap.remove(otherKey) ?: 0
        // Sort entries by (eventName, serialized properties) to be deterministic.
        val entries =
            dayMap.entries.map { it.toPair() }.sortedWith(
                compareBy({ it.first.eventName }, {
                    it.first.properties
                        .toSortedMap()
                        .toString()
                }),
            )
        val kept = entries.take(maxKeys - 1) // reserve one slot for "other"
        val overflow = entries.drop(maxKeys - 1)
        val otherCount = alreadyOther + overflow.sumOf { it.second }
        dayMap.clear()
        kept.forEach { (key, value) -> dayMap[key] = value }
        dayMap[otherKey] = otherCount
    }
}
