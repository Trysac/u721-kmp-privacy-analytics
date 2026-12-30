package io.github.trysac.kmp_privacy_analytics

/** Result of recording an analytics event. */
public sealed class RecordResult {
    /** The event was valid and recorded. */
    public object Recorded : RecordResult()

    /**
     * The event was rejected.
     *
     * @property code a stable machine-readable reason.
     */
    public data class Rejected(
        public val code: String,
    ) : RecordResult()
}
