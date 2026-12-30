package io.github.trysac.kmp_privacy_analytics

import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import kotlin.random.Random

private const val JSON_CONTROL_CHAR_LIMIT = 0x20

/**
 * Configuration options for [Analytics].
 *
 * @property noiseEpsilon if not null, adds two-sided geometric noise to every count
 *                        of a batch with this epsilon.
 * @property noiseRandom random source for noise generation.
 * @property minimumCount minimum aggregate count to include a record in a batch.
 */
public data class AnalyticsConfig(
    public val noiseEpsilon: Double? = null,
    public val noiseRandom: Random = Random.Default,
    public val minimumCount: Int = 1,
)

/**
 * Collects app analytics with consent, an event allowlist, no identifiers,
 * and daily local counts before anything leaves the device.
 *
 * @param schema defines the allowed events and property types.
 * @param storage stores aggregate counts per day.
 * @param sender sends JSON batch payloads.
 * @param clock provides the current date in UTC.
 * @param config noise, random source and minimum count options.
 */
public class Analytics(
    private val schema: EventSchema,
    private val storage: AnalyticsStorage,
    private val sender: Sender,
    private val clock: Clock = Clock.systemUTC(),
    private val config: AnalyticsConfig = AnalyticsConfig(),
) {
    private var consent: ConsentState = ConsentState.Denied
    private val pendingBatches = mutableMapOf<LocalDate, PendingBatch>()

    /** A prepared batch, kept so that `explain`, `flush` and retries use the same payload. */
    private class PendingBatch(
        val batchId: String,
        val records: List<CountRecord>,
        val payload: String,
    )

    /**
     * Records an analytics event if consent is granted and the event and its
     * properties are valid according to the schema.
     *
     * @return [RecordResult.Recorded] on success, otherwise a [RecordResult.Rejected]
     *         with a stable code.
     */
    public fun record(
        eventName: String,
        properties: Map<String, String>,
    ): RecordResult {
        if (consent != ConsentState.Granted) {
            return RecordResult.Rejected("consent_denied")
        }
        val eventSchema = schema.events[eventName]
        val result =
            if (eventSchema == null) {
                RecordResult.Rejected("unknown_event")
            } else {
                val transformedProperties = transformProperties(eventSchema, properties)
                if (transformedProperties == null) {
                    RecordResult.Rejected("invalid_property")
                } else {
                    val day = LocalDate.now(clock)
                    storage.increment(day, eventName, transformedProperties)
                    RecordResult.Recorded
                }
            }
        return result
    }

    private fun transformProperties(
        eventSchema: Map<String, PropertyType>,
        properties: Map<String, String>,
    ): Map<String, String>? {
        val transformed = mutableMapOf<String, String>()
        var valid = true
        for ((key, value) in properties) {
            val propType = eventSchema[key]
            val converted = if (propType == null) null else convertProperty(propType, value)
            if (converted == null) {
                valid = false
                break
            }
            transformed[key] = converted
        }
        return if (valid) transformed else null
    }

    private fun convertProperty(
        propType: PropertyType,
        value: String,
    ): String? =
        when (propType) {
            is PropertyType.EnumProperty -> if (value in propType.allowed) value else null
            is PropertyType.BoolProperty -> if (value == "true" || value == "false") value else null
            is PropertyType.BucketProperty -> value.toIntOrNull()?.let { propType.bucket.labelFor(it) }
        }

    /**
     * Sets the consent state. When changed to [ConsentState.Denied], all stored
     * data is deleted.
     */
    public fun setConsent(state: ConsentState) {
        consent = state
        if (state == ConsentState.Denied) {
            storage.clearAll()
            pendingBatches.clear()
        }
    }

    /**
     * Sends all finished days (days before today in UTC) that contain at least
     * one record with count >= [AnalyticsConfig.minimumCount]. Returns the number of days
     * successfully sent. On failure, the data and the prepared batch are kept,
     * so the next call sends the same payload.
     *
     * A finished day whose counts are all below the minimum can never be sent,
     * so its data is deleted.
     */
    public fun flush(): Int {
        if (consent != ConsentState.Granted) return 0
        val today = LocalDate.now(clock)
        var sent = 0
        val days = storage.allDays().filter { it.isBefore(today) }.sorted()
        for (day in days) {
            val eligible = eligibleRecords(day)
            if (eligible.isEmpty()) {
                storage.clearDay(day)
            } else if (sender.send(prepareBatch(day, eligible))) {
                storage.clearDay(day)
                pendingBatches.remove(day)
                sent++
            }
        }
        return sent
    }

    /**
     * Returns the exact JSON payload that the next successful flush call would
     * send for the earliest finished day, or an empty string if no data is
     * pending.
     */
    public fun explain(): String {
        val today = LocalDate.now(clock)
        val pending =
            if (consent == ConsentState.Granted) {
                storage
                    .allDays()
                    .filter { it.isBefore(today) }
                    .sorted()
                    .map { day -> day to eligibleRecords(day) }
                    .firstOrNull { it.second.isNotEmpty() }
            } else {
                null
            }
        return if (pending == null) "" else prepareBatch(pending.first, pending.second)
    }

    /** The records of [day] to send, in an order that does not depend on how they arrived. */
    private fun eligibleRecords(day: LocalDate): List<CountRecord> =
        storage
            .getCountsForDay(day)
            .filter { it.count >= config.minimumCount }
            .sortedWith(compareBy({ it.eventName }, { it.properties.toSortedMap().toString() }))

    /**
     * Returns the payload of [day]. The noise is drawn once per batch: drawing it
     * again on every call would let repeated payloads be averaged.
     */
    private fun prepareBatch(
        day: LocalDate,
        records: List<CountRecord>,
    ): String {
        val pending = pendingBatches[day]
        if (pending != null && pending.records == records) return pending.payload
        val batchId = pending?.batchId ?: UUID.randomUUID().toString()
        val noisyRecords =
            records.map { record ->
                val epsilon = config.noiseEpsilon
                if (epsilon != null) {
                    record.copy(count = noise(record.count, epsilon, config.noiseRandom))
                } else {
                    record
                }
            }
        val payload = buildJsonBatch(batchId, day, noisyRecords)
        pendingBatches[day] = PendingBatch(batchId, records, payload)
        return payload
    }

    private fun buildJsonBatch(
        batchId: String,
        day: LocalDate,
        records: List<CountRecord>,
    ): String {
        val sb = StringBuilder()
        sb.append("{")
        sb.append("\"batchId\":\"").append(escapeJson(batchId)).append("\",")
        sb.append("\"day\":\"").append(day.toString()).append("\",")
        sb.append("\"records\":[")
        records.forEachIndexed { index, record ->
            if (index > 0) sb.append(",")
            sb.append("{")
            sb.append("\"event\":\"").append(escapeJson(record.eventName)).append("\",")
            sb.append("\"count\":").append(record.count).append(",")
            sb.append("\"properties\":{")
            val props = record.properties.toSortedMap()
            props.entries.forEachIndexed { propIndex, entry ->
                if (propIndex > 0) sb.append(",")
                sb
                    .append("\"")
                    .append(escapeJson(entry.key))
                    .append("\":\"")
                    .append(escapeJson(entry.value))
                    .append("\"")
            }
            sb.append("}}")
        }
        sb.append("]}")
        return sb.toString()
    }

    private fun escapeJson(input: String): String {
        val sb = StringBuilder()
        for (c in input) {
            when (c) {
                '"' -> {
                    sb.append("\\\"")
                }

                '\\' -> {
                    sb.append("\\\\")
                }

                '\b' -> {
                    sb.append("\\b")
                }

                '\u000C' -> {
                    sb.append("\\f")
                }

                '\n' -> {
                    sb.append("\\n")
                }

                '\r' -> {
                    sb.append("\\r")
                }

                '\t' -> {
                    sb.append("\\t")
                }

                else -> {
                    if (c.code < JSON_CONTROL_CHAR_LIMIT) {
                        sb.append("\\u%04x".format(c.code))
                    } else {
                        sb.append(c)
                    }
                }
            }
        }
        return sb.toString()
    }
}
