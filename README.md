# kmp-privacy-analytics

Kotlin/JVM library for privacy-preserving app analytics. Package `io.github.trysac.kmp_privacy_analytics`. Events are recorded only with consent and only if declared in an `EventSchema`; storage keeps daily aggregate counts without identifiers, timestamps, or event order. A `Sender` receives JSON batches.

## Features

- **Consent-gated**: `Analytics` starts in `ConsentState.Denied`. `record` returns `RecordResult.Rejected("consent_denied")`, `flush` returns `0`, and `explain` returns `""` until consent is `Granted`. Setting `Denied` calls `storage.clearAll()` and clears prepared batches.
- **Event allowlist**: `EventSchema(events)` requires at least one event and maps event names to property schemas. The event name `other` is reserved. Unknown events return `RecordResult.Rejected("unknown_event")`.
- **Typed properties**: `EnumProperty(allowed)`, `BoolProperty` (only `"true"` or `"false"`), and `bucket(boundaries)` (an integer string converted to a range label: `bucket(0, 10, 100)` turns `57` into `10-99`; a value outside the boundaries is rejected). Undeclared keys and invalid values return `RecordResult.Rejected("invalid_property")`; there is no free-text property type. Only supplied property keys are validated, so a declared property may be omitted.
- **Aggregate storage**: `AnalyticsStorage` stores only day, event name, transformed properties, and count. `InMemoryAnalyticsStorage(maxKeys = 1000)` keeps at most `maxKeys` entries per day, `"other"` included. Over the limit, the entries that sort last by event name and properties are added to `"other"`, so the result never depends on the order of the events.
- **Flush and retry**: `flush()` sends only days before today in UTC, one batch per day, including records with `count >= minimumCount` (default `1`). A successful `Sender.send` clears that day; failure keeps the data and the prepared batch, so the next call sends the same payload. A finished day whose counts are all below `minimumCount` can never be sent, so its data is deleted. The return value is the number of days sent.
- **Explain**: `explain()` returns the exact JSON that the next `flush()` sends first (the earliest pending finished day), or returns `""` when consent is not granted or no eligible records exist. The noise is drawn once per batch: `explain`, `flush` and retries use the same payload unless the stored counts of that day change.
- **Optional noise**: `AnalyticsConfig(noiseEpsilon = null, noiseRandom = Random.Default, minimumCount = 1)`. If `noiseEpsilon` is non-null, positive counts are adjusted by `noise(count, epsilon, random)` during batch preparation and clamped to zero.

## Installation

This package is not published. Install from the repository:

```sh
git clone https://github.com/Trysac/u721-kmp-privacy-analytics.git
cd u721-kmp-privacy-analytics
./gradlew build
```

## Usage

```kotlin
import io.github.trysac.kmp_privacy_analytics.*
import java.time.Clock

val schema = EventSchema(mapOf("click" to mapOf("target" to PropertyType.EnumProperty(setOf("home", "settings")))))
val storage = InMemoryAnalyticsStorage()
val analytics = Analytics(schema, storage, Sender { println(it); true }, Clock.systemUTC())
analytics.setConsent(ConsentState.Granted)
analytics.record("click", mapOf("target" to "home"))
analytics.flush()
```

## Public API

- `Analytics(schema, storage, sender, clock = Clock.systemUTC(), config = AnalyticsConfig())`
  - `record(eventName, properties): RecordResult` returns `RecordResult.Recorded` or `RecordResult.Rejected` with code `consent_denied`, `unknown_event`, or `invalid_property`.
  - `setConsent(ConsentState)` sets the consent state; `Denied` calls `storage.clearAll()` and clears prepared batches.
  - `flush(): Int` returns the number of finished days sent; `0` without consent.
  - `explain(): String` returns the next pending batch JSON or `""`.
- `AnalyticsConfig(noiseEpsilon: Double? = null, noiseRandom: Random = Random.Default, minimumCount: Int = 1)` controls optional noise, its random source, and the per-record count threshold used by `flush` and `explain`. If `noiseEpsilon` is non-null it must be positive; `noise` throws `IllegalArgumentException` otherwise.
- `EventSchema(events: Map<String, Map<String, PropertyType>>)` throws `IllegalArgumentException` when `events` is empty or declares the reserved name `other`.
- `PropertyType`: `EnumProperty(allowed: Set<String>)`, `BoolProperty`, `BucketProperty(bucket: Bucket)`.
- `bucket(vararg boundaries: Int)` returns a `BucketProperty`. `Bucket(boundaries: List<Int>)` requires at least two boundaries in strictly ascending order; `labelFor(value)` returns `null` below the first boundary or from the last one on, and otherwise `"lower-upperInclusive"`.
- `AnalyticsStorage`: `increment(day, eventName, properties, count = 1)`, `getCountsForDay(day)`, `allDays()`, `clearDay(day)`, `clearAll()`. `InMemoryAnalyticsStorage.increment` throws `IllegalArgumentException` for `count <= 0`, and its constructor for `maxKeys <= 0`.
- `Sender`: functional interface `send(payload: String): Boolean`.
- `noise(count, epsilon, random = Random.Default)`: requires `epsilon > 0.0`, returns `0` for `count <= 0`, otherwise returns a non-negative two-sided geometric-noised count, clamped to `Int.MAX_VALUE`. A smaller `epsilon` gives more noise.
- `ConsentState`: `Granted`, `Denied`.
- `RecordResult`: `Recorded`, `Rejected(code)`.

## Privacy Guarantees and Limitations

- Consent defaults to `Denied`; `Denied` deletes in-memory data and prepared batches. The library does not prevent a caller with direct storage access from reading whatever the storage implementation holds.
- `InMemoryAnalyticsStorage` stores no identifiers, time of day, or event order. It stores UTC day, event name, transformed properties, and aggregate count.
- `BucketProperty` replaces the exact integer with a range label; the range is still disclosed.
- Noise is off by default. When enabled, `noise` adds a two-sided geometric sample to positive counts and clamps negative results to `0`; it does not change event names, property labels, day, or `batchId`. An event that never happened has no record, so the presence of a record is still disclosed, and the code makes no formal differential-privacy guarantee beyond that mechanism.
- Each finished day gets a random UUID `batchId`, reused for retries of that day and different for other days. Prepared batches live in the `Analytics` instance: after a restart, a day that was not sent gets a new `batchId` and new noise. The payload still contains `day` and aggregate records, so content can be correlated across batches.
- Storage is in memory and unencrypted; transport and persistence are delegated to the caller's `AnalyticsStorage` and `Sender`.
- The library is not legal advice or a compliance certification. See [docs/SECURITY.md](docs/SECURITY.md) for the threat model.

## What was tested

- The test suite uses JUnit 5 on the JVM. No Android device, emulator, or iOS target is tested; the build is a plain Kotlin/JVM library.
- `AnalyticsTest.kt` covers consent gating, unknown events, valid and invalid properties, bucket conversion, `setConsent(Denied)` deletion, finished-day-only flushing, `minimumCount`, retry after sender failure, batch ID reuse, `explain` matching the next flush (with and without noise), noise in flushed output, independence from the order of the events, `maxKeys` enforcement, enum/bool/bucket schemas, and JSON escaping.
- `BucketTest.kt` covers range labels, values on and outside the boundaries, and invalid boundaries.
- `InMemoryAnalyticsStorageTest.kt` covers increment/retrieval, `maxKeys` overflow into `"other"` (repeated overflow and a limit of 1 included), `clearDay`, and `clearAll`.
- `NoiseTest.kt` covers non-negative noise output, the noise distribution, the effect of epsilon, zero count, the largest count, and rejection of non-positive epsilon.
- Tests use fixed `Clock` values and seeded `Random` where noise is checked; they use no network or remote service.

## How to verify

Run the test suite:

```sh
./gradlew test
```

Build the library:

```sh
./gradlew build
```
