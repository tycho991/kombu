package io.github.tycho991.kombu.ui.household

import io.github.tycho991.kombu.chores.ChoreTagLink

/** What a tag is made for (spec chore-tags, "Making a tag"): a chore or a room, by its shown [name]. */
internal data class TagTarget(val name: String, val link: ChoreTagLink)
