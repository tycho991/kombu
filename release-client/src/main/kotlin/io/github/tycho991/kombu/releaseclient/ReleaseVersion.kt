package io.github.tycho991.kombu.releaseclient

/**
 * The version of a Kombu release (spec build-system, "Version from the release tag"): a stable version
 * `major.minor.patch`, or a dev version `major.minor.patch-dev.n`, which is a pre-release of that stable version.
 *
 * Versions are ordered as their version codes are: `0.1.0 < 0.2.0-dev.1 < 0.2.0-dev.2 < 0.2.0`.
 */
public data class ReleaseVersion(
    /** The major version, from 0. */
    val major: Int,
    /** The minor version, from 0 to 99. */
    val minor: Int,
    /** The patch version, from 0 to 99. */
    val patch: Int,
    /** The dev number from 1 to 98, or `null` for a stable version. */
    val dev: Int? = null,
) : Comparable<ReleaseVersion> {
    init {
        require(major >= 0 && minor in 0 until PART_LIMIT && patch in 0 until PART_LIMIT) { "Invalid version." }
        require(dev == null || dev in 1 until STABLE_SUFFIX) { "Invalid dev number $dev." }
    }

    /** Whether this is a stable version, without a dev number. */
    val isStable: Boolean get() = dev == null

    /**
     * The Android version code: `(10000·major + 100·minor + patch)·100 + s`, where s is the dev number or 99 for a
     * stable version. The build logic computes the same code from the same version.
     */
    val code: Long get() = ((major.toLong() * PART_LIMIT + minor) * PART_LIMIT + patch) * PART_LIMIT +
        (dev ?: STABLE_SUFFIX)

    override fun compareTo(other: ReleaseVersion): Int = code.compareTo(other.code)

    /** The version as Kombu shows it and as the release tag names it without its `v`: `1.2.3` or `1.2.3-dev.4`. */
    override fun toString(): String = "$major.$minor.$patch" + (dev?.let { "-dev.$it" } ?: "")

    /** Parsing of release tags and version names. */
    public companion object {
        private const val PART_LIMIT = 100
        private const val STABLE_SUFFIX = 99
        private val FORM = Regex(
            """v?(?<major>0|[1-9]\d*)\.(?<minor>0|[1-9]\d?)\.(?<patch>0|[1-9]\d?)""" +
                """(?:-dev\.(?<dev>[1-9]|[1-8]\d|9[0-8]))?""",
        )

        /** The version that the tag or version name [text] names, such as `v1.2.3` or `1.2.3-dev.4`, or `null`. */
        public fun parse(text: String): ReleaseVersion? = FORM.matchEntire(text)?.groups?.let { parts ->
            parts["major"]?.value?.toIntOrNull()?.let { major ->
                ReleaseVersion(
                    major = major,
                    minor = parts["minor"]!!.value.toInt(),
                    patch = parts["patch"]!!.value.toInt(),
                    dev = parts["dev"]?.value?.toInt(),
                )
            }
        }
    }
}
