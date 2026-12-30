# Architecture

This document describes the design of the kmp-privacy-analytics library.

## Core Components

- **Analytics** (`Analytics.kt`): Main entry point; manages consent, pending batches, recording, flushing, and explaining.
- **EventSchema** (`EventSchema.kt`): Declares allowed events and their property types; rejects an empty schema and the reserved event name `other`.
- **PropertyType** (`PropertyType.kt`): Sealed class for enum, bool, and bucket properties.
- **Bucket** (`Bucket.kt`): Defines integer ranges from a list of boundaries and produces labels; `bucket(...)` builds the property type.
- **AnalyticsStorage** (`AnalyticsStorage.kt`): Interface for storing aggregate counts; includes `InMemoryAnalyticsStorage` implementation with max-keys enforcement.
- **Sender** (`Sender.kt`): Functional interface for sending batch JSON.
- **Noise** (`Noise.kt`): Top-level function implementing two-sided geometric noise.
- **ConsentState** and **RecordResult** (`ConsentState.kt`, `RecordResult.kt`): Consent values and recording results.

## Data Flow

1. `record(eventName, properties)` checks consent and validates against the schema.
   - Only supplied property keys are validated; undeclared keys or invalid values reject the event.
   - Enum values must be in the allowed set; bool values must be `true` or `false`; bucket values are parsed as integers and converted to their range label, so exact numbers are not stored.
   - Valid events increment counts in the storage for the current UTC day.
2. `flush()` finds all finished days (before today UTC) with counts meeting `minimumCount`.
   - For each such day, it builds a JSON batch with a random `batchId` and applies noise to counts if configured. The batch is kept until it is sent, so `explain()` and retries give the same payload unless the stored counts for that day change.
   - The batch is sent via `Sender`; on success, the day is cleared from storage. A failure keeps the data and prepared batch for retry.
   - A finished day with no eligible records is cleared without sending.
3. `explain()` returns the JSON payload of the next batch that would be sent (for the earliest pending day), or an empty string.

## Storage Model

`InMemoryAnalyticsStorage` maintains a map from day to a map of `CountKey` (event name + properties) to integer counts. It enforces `maxKeys` by adding the entries that sort last to an `"other"` record with empty properties; the result does not depend on the order of the events. `maxKeys` must be positive.

## Batch JSON Format

```json
{
  "batchId": "uuid",
  "day": "2024-01-01",
  "records": [
    {
      "event": "click",
      "count": 5,
      "properties": {
        "target": "home",
        "dark_mode": "true",
        "screen_width": "50-59"
      }
    }
  ]
}
```

## Differential Privacy Noise

`noise(count, epsilon, random)` adds the difference of two independent geometric samples, `P(k) = (1 - a) * a^k` with `a = exp(-epsilon)`, to the count and turns negative results into 0. It is drawn once per batch, because repeated draws could be averaged. It perturbs counts only: the presence of a record is still disclosed, so the library makes no formal differential-privacy claim.
