package io.github.tycho991.kombu.chores

/**
 * How much work a chore is (spec household-chores "Fairness view", design D3): stored as `1`, `2` or `3` in
 * `X-KOMBU-EFFORT`, and counted with that [weight] in the fairness view.
 */
public enum class Effort {
    /** A light chore, weight 1. */
    LIGHT,

    /** A medium chore, weight 2; also the effort of a chore without a readable one. */
    MEDIUM,

    /** A heavy chore, weight 3. */
    HEAVY,
    ;

    /** The weight of the effort in the fairness view, and its stored value: 1, 2 or 3. */
    public val weight: Int get() = ordinal + 1

    /** The effort as stored in `X-KOMBU-EFFORT`. */
    public fun format(): String = weight.toString()

    /** Reading a stored effort. */
    public companion object {
        /** The effort stored as [text]; [MEDIUM] when it is missing or unreadable. */
        public fun parse(text: String?): Effort = entries.firstOrNull { it.format() == text?.trim() } ?: MEDIUM
    }
}
