package io.github.trysac.kmp_privacy_analytics

/** Sends a JSON batch payload; returns true on success, false on failure. */
public fun interface Sender {
    /**
     * Sends the given JSON [payload].
     *
     * @return true on success, false on failure.
     */
    public fun send(payload: String): Boolean
}
