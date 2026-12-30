package io.github.trysac.kmp_privacy_analytics

/** Event name that storage uses for the counts over its key limit. */
internal const val OTHER_EVENT: String = "other"

/**
 * Defines the allowed events and their property schemas.
 *
 * The name `other` is reserved for the counts over the storage key limit.
 *
 * @property events map from event name to the allowed property types.
 */
public data class EventSchema(
    public val events: Map<String, Map<String, PropertyType>>,
) {
    init {
        require(events.isNotEmpty()) { "schema must define at least one event" }
        require(OTHER_EVENT !in events) { "the event name \"$OTHER_EVENT\" is reserved" }
    }
}
