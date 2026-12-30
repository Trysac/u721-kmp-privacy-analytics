# Project record

## Objective

Collect app analytics with consent, an event allowlist, no identifiers, and daily local aggregate counts before anything leaves the device.

## Scope

- In scope: the public Kotlin/JVM API documented in [README.md](../README.md): `Analytics`, `EventSchema`, `ConsentState`, `RecordResult`, `AnalyticsStorage`, `InMemoryAnalyticsStorage`, `Sender`, `Bucket`, `bucket`, `PropertyType`, `AnalyticsConfig`, and `noise`.
- In scope: consent gating, event/property validation, bucket conversion, daily aggregate storage with a per-day key limit, optional two-sided geometric noise, finished-day UTC flushing, retry-stable batch IDs, and `explain()`.
- Out of scope: a server, user identification, sessions, funnels, legal advice, the Android SDK, Compose, and Kotlin Multiplatform plugins. The build is a plain Kotlin/JVM library.

## Timeline

No dated milestones are recorded in the repository.

## Effort metrics

Measured values only; a value that has not been measured stays "pending measurement".

| Metric                  | Value               |
| ----------------------- | ------------------- |
| Tokens (input / output) | 1950498 / 104971    |
| Hours (human)           | pending measurement |
| Cost (USD)              | 0.1615              |
