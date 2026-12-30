package io.github.trysac.kmp_privacy_analytics

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.random.Random

class AnalyticsTest {
    private val schema =
        EventSchema(
            mapOf(
                "button_click" to
                    mapOf(
                        "target" to PropertyType.EnumProperty(setOf("home", "settings")),
                        "dark_mode" to PropertyType.BoolProperty,
                        "screen_width" to bucket(0, 50, 60, 100),
                    ),
                "page_view" to
                    mapOf(
                        "screen" to PropertyType.EnumProperty(setOf("main", "profile")),
                    ),
            ),
        )

    private fun fixedClock(date: String): Clock = Clock.fixed(Instant.parse("${date}T00:00:00Z"), ZoneOffset.UTC)

    @Test
    fun `record unknown event returns rejected unknown_event`() {
        val storage = InMemoryAnalyticsStorage()
        val analytics = Analytics(schema, storage, Sender { true }, fixedClock("2024-01-02"))
        analytics.setConsent(ConsentState.Granted)
        val result = analytics.record("unknown_event", emptyMap())
        assertEquals(RecordResult.Rejected("unknown_event"), result)
        assertTrue(storage.allDays().isEmpty())
    }

    @Test
    fun `record with consent denied returns rejected and stores nothing`() {
        val storage = InMemoryAnalyticsStorage()
        val analytics = Analytics(schema, storage, Sender { true }, fixedClock("2024-01-02"))
        // consent defaults to Denied
        val result = analytics.record("button_click", mapOf("target" to "home"))
        assertEquals(RecordResult.Rejected("consent_denied"), result)
        assertEquals(0, analytics.flush())
        assertTrue(storage.allDays().isEmpty())
    }

    @Test
    fun `record valid event stores count`() {
        val storage = InMemoryAnalyticsStorage()
        val analytics = Analytics(schema, storage, Sender { true }, fixedClock("2024-01-02"))
        analytics.setConsent(ConsentState.Granted)
        val result =
            analytics.record(
                "button_click",
                mapOf("target" to "home", "dark_mode" to "true", "screen_width" to "57"),
            )
        assertEquals(RecordResult.Recorded, result)
        val counts = storage.getCountsForDay(LocalDate.of(2024, 1, 2))
        assertEquals(1, counts.size)
        assertEquals("button_click", counts[0].eventName)
        // bucket property should be transformed to label
        assertEquals("50-59", counts[0].properties["screen_width"])
    }

    @Test
    fun `record invalid property returns rejected invalid_property`() {
        val storage = InMemoryAnalyticsStorage()
        val analytics = Analytics(schema, storage, Sender { true }, fixedClock("2024-01-02"))
        analytics.setConsent(ConsentState.Granted)
        val result = analytics.record("button_click", mapOf("target" to "invalid"))
        assertEquals(RecordResult.Rejected("invalid_property"), result)
        assertTrue(storage.allDays().isEmpty())
    }

    @Test
    fun `record bucket value out of range rejected`() {
        val storage = InMemoryAnalyticsStorage()
        val analytics = Analytics(schema, storage, Sender { true }, fixedClock("2024-01-02"))
        analytics.setConsent(ConsentState.Granted)
        val result = analytics.record("button_click", mapOf("screen_width" to "150"))
        assertEquals(RecordResult.Rejected("invalid_property"), result)
        val nonNumeric = analytics.record("button_click", mapOf("screen_width" to "abc"))
        assertEquals(RecordResult.Rejected("invalid_property"), nonNumeric)
        assertTrue(storage.allDays().isEmpty())
    }

    @Test
    fun `set consent denied deletes stored data`() {
        val storage = InMemoryAnalyticsStorage()
        val analytics = Analytics(schema, storage, Sender { true }, fixedClock("2024-01-02"))
        analytics.setConsent(ConsentState.Granted)
        analytics.record("page_view", mapOf("screen" to "main"))
        assertTrue(storage.allDays().isNotEmpty())
        analytics.setConsent(ConsentState.Denied)
        assertTrue(storage.allDays().isEmpty())
    }

    @Test
    fun `flush sends finished days only and clears them`() {
        val storage = InMemoryAnalyticsStorage()
        val sentPayloads = mutableListOf<String>()
        val sender =
            Sender { payload ->
                sentPayloads.add(payload)
                true
            }
        val analytics =
            Analytics(
                schema,
                storage,
                sender,
                fixedClock("2024-01-03"), // today
                AnalyticsConfig(minimumCount = 1),
            )
        analytics.setConsent(ConsentState.Granted)
        // record today (2024-01-03)
        analytics.record("page_view", mapOf("screen" to "main"))
        // Add finished days 2024-01-01 and 2024-01-02 directly to storage.
        storage.increment(LocalDate.of(2024, 1, 1), "page_view", mapOf("screen" to "main"))
        storage.increment(LocalDate.of(2024, 1, 2), "page_view", mapOf("screen" to "main"))

        val flushed = analytics.flush()
        assertEquals(2, flushed) // days 01-01 and 01-02
        assertEquals(2, sentPayloads.size)
        assertTrue(storage.getCountsForDay(LocalDate.of(2024, 1, 1)).isEmpty())
        assertTrue(storage.getCountsForDay(LocalDate.of(2024, 1, 2)).isEmpty())
        // today's data remains
        assertTrue(storage.getCountsForDay(LocalDate.of(2024, 1, 3)).isNotEmpty())
    }

    @Test
    fun `flush respects minimumCount and deletes days that can never be sent`() {
        val storage = InMemoryAnalyticsStorage()
        val sentPayloads = mutableListOf<String>()
        val sender =
            Sender { payload ->
                sentPayloads.add(payload)
                true
            }
        val analytics =
            Analytics(
                schema,
                storage,
                sender,
                fixedClock("2024-01-02"),
                AnalyticsConfig(minimumCount = 2),
            )
        analytics.setConsent(ConsentState.Granted)
        storage.increment(LocalDate.of(2023, 12, 31), "page_view", mapOf("screen" to "main"), 1)
        storage.increment(LocalDate.of(2024, 1, 1), "page_view", mapOf("screen" to "main"), 1)
        storage.increment(LocalDate.of(2024, 1, 1), "page_view", mapOf("screen" to "main"), 1)
        val flushed = analytics.flush()
        assertEquals(1, flushed)
        assertEquals(1, sentPayloads.size)
        assertTrue(storage.getCountsForDay(LocalDate.of(2024, 1, 1)).isEmpty())
        assertTrue(storage.getCountsForDay(LocalDate.of(2023, 12, 31)).isEmpty())
    }

    @Test
    fun `flush failure keeps data and batch id for retry`() {
        val storage = InMemoryAnalyticsStorage()
        var firstAttempt = true
        val sender =
            Sender { payload ->
                if (firstAttempt) {
                    firstAttempt = false
                    false
                } else {
                    true
                }
            }
        val analytics =
            Analytics(
                schema,
                storage,
                sender,
                fixedClock("2024-01-02"),
            )
        analytics.setConsent(ConsentState.Granted)
        storage.increment(LocalDate.of(2024, 1, 1), "page_view", mapOf("screen" to "main"))
        val flushed1 = analytics.flush()
        assertEquals(0, flushed1)
        assertFalse(storage.getCountsForDay(LocalDate.of(2024, 1, 1)).isEmpty())
        val explained = analytics.explain()
        assertTrue(explained.isNotEmpty())
        val flushed2 = analytics.flush()
        assertEquals(1, flushed2)
        // after success, explain should be empty
        assertEquals("", analytics.explain())
    }

    @Test
    fun `batch id is same for retry of same day`() {
        val storage = InMemoryAnalyticsStorage()
        var firstAttempt = true
        val sentPayloads = mutableListOf<String>()
        val sender =
            Sender { payload ->
                sentPayloads.add(payload)
                if (firstAttempt) {
                    firstAttempt = false
                    false
                } else {
                    true
                }
            }
        val analytics =
            Analytics(
                schema,
                storage,
                sender,
                fixedClock("2024-01-02"),
            )
        analytics.setConsent(ConsentState.Granted)
        storage.increment(LocalDate.of(2024, 1, 1), "page_view", mapOf("screen" to "main"))
        analytics.flush() // fails
        val explain1 = analytics.explain()
        analytics.flush() // succeeds
        val payload = sentPayloads[1]
        assertTrue(payload.contains(extractBatchId(explain1)))
    }

    @Test
    fun `explain equals the next flush`() {
        val storage = InMemoryAnalyticsStorage()
        val sentPayloads = mutableListOf<String>()
        val sender =
            Sender { payload ->
                sentPayloads.add(payload)
                true
            }
        val analytics =
            Analytics(
                schema,
                storage,
                sender,
                fixedClock("2024-01-02"),
            )
        analytics.setConsent(ConsentState.Granted)
        storage.increment(LocalDate.of(2024, 1, 1), "page_view", mapOf("screen" to "main"))
        val explained = analytics.explain()
        analytics.flush()
        assertEquals(1, sentPayloads.size)
        assertEquals(explained, sentPayloads[0])
    }

    @Test
    fun `flush with noise adds noise to counts`() {
        val seed = (0..100).first { noise(10, 0.5, Random(it)) != 10 }
        val storage = InMemoryAnalyticsStorage()
        val sentPayloads = mutableListOf<String>()
        val sender =
            Sender { payload ->
                sentPayloads.add(payload)
                true
            }
        val analytics =
            Analytics(
                schema,
                storage,
                sender,
                fixedClock("2024-01-02"),
                AnalyticsConfig(noiseEpsilon = 0.5, noiseRandom = Random(seed)),
            )
        analytics.setConsent(ConsentState.Granted)
        storage.increment(LocalDate.of(2024, 1, 1), "page_view", mapOf("screen" to "main"), 10)
        analytics.flush()
        assertEquals(1, sentPayloads.size)
        val payload = sentPayloads[0]
        assertTrue(payload.contains("\"count\":${noise(10, 0.5, Random(seed))}"), payload)
    }

    @Test
    fun `maxKeys enforced in storage on recording`() {
        val storage = InMemoryAnalyticsStorage(maxKeys = 2)
        val analytics = Analytics(schema, storage, Sender { true }, fixedClock("2024-01-02"))
        analytics.setConsent(ConsentState.Granted)
        // record three different events (or same event with different properties)
        analytics.record("page_view", mapOf("screen" to "main"))
        analytics.record("page_view", mapOf("screen" to "profile"))
        analytics.record("button_click", mapOf("target" to "home"))
        val counts = storage.getCountsForDay(LocalDate.of(2024, 1, 2))
        assertEquals(2, counts.size)
        assertTrue(counts.any { it.eventName == "other" })
    }

    @Test
    fun `schema supports enum bool and bucket property types`() {
        val customSchema =
            EventSchema(
                mapOf(
                    "event" to
                        mapOf(
                            "choice" to PropertyType.EnumProperty(setOf("a", "b")),
                            "flag" to PropertyType.BoolProperty,
                            "size" to bucket(0, 50, 60, 100),
                        ),
                ),
            )
        val storage = InMemoryAnalyticsStorage()
        val analytics = Analytics(customSchema, storage, Sender { true }, fixedClock("2024-01-02"))
        analytics.setConsent(ConsentState.Granted)
        val result =
            analytics.record("event", mapOf("choice" to "a", "flag" to "false", "size" to "57"))
        assertEquals(RecordResult.Recorded, result)
        val counts = storage.getCountsForDay(LocalDate.of(2024, 1, 2))
        assertEquals("a", counts[0].properties["choice"])
        assertEquals("false", counts[0].properties["flag"])
        assertEquals("50-59", counts[0].properties["size"])
        // Invalid bool value and undeclared property key are rejected.
        assertEquals(
            RecordResult.Rejected("invalid_property"),
            analytics.record("event", mapOf("flag" to "maybe")),
        )
        assertEquals(
            RecordResult.Rejected("invalid_property"),
            analytics.record("event", mapOf("undeclared" to "x")),
        )
    }

    @Test
    fun `explain escapes special characters in property values`() {
        val special = "\"\\\b\u000C\n\r\t\u0001x"
        val specialSchema =
            EventSchema(
                mapOf(
                    "event" to
                        mapOf(
                            "p" to PropertyType.EnumProperty(setOf(special)),
                            "q" to PropertyType.EnumProperty(setOf("a")),
                        ),
                ),
            )
        val storage = InMemoryAnalyticsStorage()
        val analytics = Analytics(specialSchema, storage, Sender { true }, fixedClock("2024-01-02"))
        analytics.setConsent(ConsentState.Granted)
        val props = mapOf("p" to special, "q" to "a")
        assertEquals(RecordResult.Recorded, analytics.record("event", props))
        storage.increment(LocalDate.of(2024, 1, 1), "event", props)
        val explained = analytics.explain()
        assertTrue(explained.contains("\\\""))
        assertTrue(explained.contains("\\\\"))
        assertTrue(explained.contains("\\n"))
    }

    @Test
    fun `explain without consent returns empty`() {
        val storage = InMemoryAnalyticsStorage()
        val analytics = Analytics(schema, storage, Sender { true }, fixedClock("2024-01-02"))
        storage.increment(LocalDate.of(2024, 1, 1), "page_view", mapOf("screen" to "main"))
        assertEquals("", analytics.explain())
    }

    @Test
    fun `explain and every retry repeat the same noisy payload`() {
        val storage = InMemoryAnalyticsStorage()
        val sentPayloads = mutableListOf<String>()
        val sender =
            Sender { payload ->
                sentPayloads.add(payload)
                sentPayloads.size == 3
            }
        val config = AnalyticsConfig(noiseEpsilon = 0.1, noiseRandom = Random(7))
        val analytics = Analytics(schema, storage, sender, fixedClock("2024-01-02"), config)
        analytics.setConsent(ConsentState.Granted)
        storage.increment(LocalDate.of(2024, 1, 1), "page_view", mapOf("screen" to "main"), 1000)
        val explained = analytics.explain()
        repeat(3) { analytics.flush() }
        assertEquals(List(3) { explained }, sentPayloads)
        assertEquals("", analytics.explain())
    }

    @Test
    fun `a prepared batch is rebuilt with the same id when its counts change`() {
        val storage = InMemoryAnalyticsStorage()
        val analytics = Analytics(schema, storage, Sender { true }, fixedClock("2024-01-02"))
        analytics.setConsent(ConsentState.Granted)
        val day = LocalDate.of(2024, 1, 1)
        storage.increment(day, "page_view", mapOf("screen" to "main"))
        val before = analytics.explain()
        storage.increment(day, "page_view", mapOf("screen" to "main"))
        val after = analytics.explain()
        assertTrue(before.contains("\"count\":1,"))
        assertTrue(after.contains("\"count\":2,"))
        assertEquals(extractBatchId(before), extractBatchId(after))
    }

    @Test
    fun `two days get different batch ids`() {
        val storage = InMemoryAnalyticsStorage()
        val ids = mutableListOf<String>()
        val sender = Sender { payload -> ids.add(extractBatchId(payload)) }
        val analytics = Analytics(schema, storage, sender, fixedClock("2024-01-03"))
        analytics.setConsent(ConsentState.Granted)
        storage.increment(LocalDate.of(2024, 1, 1), "page_view", emptyMap())
        storage.increment(LocalDate.of(2024, 1, 2), "page_view", emptyMap())
        assertEquals(2, analytics.flush())
        assertEquals(2, ids.toSet().size)
    }

    @Test
    fun `stored content and payload do not depend on the order of the events`() {
        fun recordAll(screens: List<String>): Pair<Set<CountRecord>, String> {
            val storage = InMemoryAnalyticsStorage()
            var now = Instant.parse("2024-01-01T08:00:00Z")
            val clock =
                object : Clock() {
                    override fun getZone() = ZoneOffset.UTC

                    override fun withZone(zone: java.time.ZoneId?) = this

                    override fun instant() = now
                }
            val analytics = Analytics(schema, storage, Sender { true }, clock)
            analytics.setConsent(ConsentState.Granted)
            for (screen in screens) {
                analytics.record("page_view", mapOf("screen" to screen))
                now = now.plusSeconds(3600)
            }
            val stored = storage.getCountsForDay(LocalDate.of(2024, 1, 1)).toSet()
            now = Instant.parse("2024-01-02T00:00:00Z")
            return stored to analytics.explain().substringAfter("\"day\"")
        }
        val expected = recordAll(listOf("main", "profile", "main"))
        assertEquals(expected, recordAll(listOf("profile", "main", "main")))
        assertEquals(2, expected.first.size)
    }

    @Test
    fun `schema rejects the reserved event name other`() {
        assertThrows(IllegalArgumentException::class.java) { EventSchema(mapOf("other" to emptyMap())) }
    }

    private fun extractBatchId(payload: String): String {
        val start = payload.indexOf("\"batchId\":\"") + "\"batchId\":\"".length
        val end = payload.indexOf("\"", start)
        return payload.substring(start, end)
    }
}
