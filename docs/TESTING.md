# Testing

## Running

```sh
./gradlew test
```

The build compiles the library and runs the JUnit 5 tests from `src/test/kotlin`.

## Policy

- Tests are deterministic: they use fixed `java.time.Clock` instances for days and seeded `kotlin.random.Random` where noise is tested. They use no network or remote service.
- Tests exercise the public API and assert returned values, stored counts, JSON payloads, and exceptions (`assertThrows`).
- There are no property-based tests and no external conformance suite.

## Tiers

The current test sources define one tier: JUnit 5 tests run by the Gradle `test` task. There are no tagged conformance tests, CI-only tests, or tests that require a download or external tool.

## Layout

Tests live in `src/test/kotlin/io/github/trysac/kmp_privacy_analytics/`:

- `AnalyticsTest.kt`: consent gating, unknown events, valid and invalid properties, bucket conversion and out-of-range values, `setConsent(Denied)` deletion, finished-day-only flushing, `minimumCount`, retry behavior after sender failure, batch ID reuse and differences between days, `explain` matching the next flush, noise in flushed output, same noisy payload on explain and retries, rebuilding a prepared batch with the same ID when counts change, independence from event order, `maxKeys` enforcement through recording, enum/bool/bucket schemas, reserved `other` rejection, and JSON escaping.
- `BucketTest.kt`: range labels, values on and outside the boundaries, and invalid boundaries.
- `InMemoryAnalyticsStorageTest.kt`: increment/retrieval, `maxKeys` overflow into `"other"`, repeated overflow, a limit of 1, invalid `maxKeys`, `clearDay`, and `clearAll`.
- `NoiseTest.kt`: non-negative output, the noise distribution, the effect of epsilon, zero count, the largest count, and rejection of non-positive epsilon.

No fixture or resource files are present in the test sources.
