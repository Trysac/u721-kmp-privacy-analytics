package io.github.trysac.kmp_privacy_analytics

/** A property type supported by the analytics schema. */
public sealed class PropertyType {
    /**
     * A property that must be one of the allowed values.
     *
     * @property allowed the allowed values.
     */
    public data class EnumProperty(
        val allowed: Set<String>,
    ) : PropertyType()

    /** A property that is either "true" or "false". */
    public object BoolProperty : PropertyType()

    /**
     * A property that is bucketed into ranges defined by the bucket.
     *
     * @property bucket the bucket definition.
     */
    public data class BucketProperty(
        val bucket: Bucket,
    ) : PropertyType()
}
