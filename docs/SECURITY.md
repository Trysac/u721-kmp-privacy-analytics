# Security notes

## Threat model

`io.github.trysac.kmp_privacy_analytics` is a Kotlin/JVM library. It performs no network I/O; `Analytics` calls caller-supplied `AnalyticsStorage` and `Sender`.

Defended by the library:

- Consent starts in `ConsentState.Denied`; without `Granted`, `record` rejects with `consent_denied`, `flush` returns `0`, and `explain` returns `""`. Switching to `Denied` calls `storage.clearAll()` and clears prepared batches.
- `record` accepts only event names declared in `EventSchema` and property keys/values allowed by `EnumProperty`, `BoolProperty`, or `BucketProperty`. Unknown events return `unknown_event`; invalid or undeclared properties return `invalid_property`. Only supplied property keys are checked, so a declared property may be omitted.
- No free-text property type exists. `BucketProperty` stores only its range label, not the exact integer; `Bucket.labelFor` returns `null` for a value outside the boundaries, and the event is rejected.
- Stored records contain day, event name, transformed properties, and count only. No identifiers, timestamps, or event order are stored.
- `InMemoryAnalyticsStorage` enforces `maxKeys` per day and merges overflow into an `"other"` entry instead of retaining every distinct key.
- `flush` sends only days before today in UTC and only records with `count >= minimumCount`. A failed `Sender.send` keeps the day's data and the prepared batch, noise included, for retry. A finished day with no eligible records is cleared without sending.
- Batch JSON escapes quotes, backslashes, standard JSON escapes, and control characters below 0x20; property keys are sorted in the output.
- `noise(count, epsilon, random)` rejects non-positive epsilon, returns `0` for non-positive counts, and clamps its two-sided geometric result to non-negative values and `Int.MAX_VALUE`.

Not defended by the library:

- Consent is a mutable in-memory field set by the caller; the library does not authenticate the caller or enforce an external consent record.
- `InMemoryAnalyticsStorage` is in memory, unencrypted, and not synchronized. Persistence, access control, and at-rest protection are the caller's responsibility.
- `Sender` is caller-supplied; transport security, authentication, and delivery guarantees are outside the library.
- Noise is optional (`noiseEpsilon = null` by default). When enabled, it perturbs only counts; event names, property labels, day, record keys, and `batchId` are not noised. The code makes no formal differential-privacy claim.
- Batch IDs are random per day and reused on retry, but each payload includes `day` and aggregate records; content can still be compared across batches. After a restart, an unsent day gets a new `batchId` and new noise if noise is enabled.
- `minimumCount` is applied at flush time; low counts stay in storage until the first `flush` after their day ends. If a day has eligible records, the whole day is cleared only after that send succeeds; if it has no eligible records, it is cleared without sending.
- The library does not provide a server, user identification, sessions, funnels, or legal/compliance advice.

## Publishing

The package is not published. Registry publishing metadata and a dry run are prepared, but no artifact has been uploaded. Release credentials and signing keys are not stored in the repository.

To report a vulnerability, use the repository's private security reporting channel and avoid including exploit details in a public issue.
