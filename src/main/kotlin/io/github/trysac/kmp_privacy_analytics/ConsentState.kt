package io.github.trysac.kmp_privacy_analytics

/** Consent state for analytics collection. */
public enum class ConsentState {
    /** Analytics collection is allowed. */
    Granted,

    /** Analytics collection is not allowed and stored data must be deleted. */
    Denied,
}
