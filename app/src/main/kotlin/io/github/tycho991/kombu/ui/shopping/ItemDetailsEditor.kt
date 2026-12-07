package io.github.tycho991.kombu.ui.shopping

import io.github.tycho991.kombu.data.tasks.ShoppingItem
import io.github.tycho991.kombu.data.tasks.sameCategory
import io.github.tycho991.kombu.ingredientparser.ShoppingQuantity
import io.github.tycho991.kombu.ingredientparser.ShoppingUnit

/**
 * What the item details edit (design D3 of item-details-redesign): the [name], the [category] or none, the
 * [quantity] in its stored form or as Kombu found it, and the [unit] of the slider. [typed] is the text of the field
 * for a typed quantity, and [unreadable] says that Kombu cannot read it. [untypedQuantity] and [untypedUnit] are the
 * quantity and unit from before the user started typing, which come back while the text cannot be read.
 *
 * The quantity changes only through [slide], [chooseUnit] and [type], so a value that is not a step, or one Kombu
 * cannot read, stays as it is until the user acts (spec "Setting a quantity with a slider").
 */
internal data class ItemDetailsEditor(
    val name: String,
    val category: String?,
    val quantity: String?,
    val unit: ShoppingUnit?,
    val typed: String = "",
    val unreadable: Boolean = false,
    val untypedQuantity: String? = quantity,
    val untypedUnit: ShoppingUnit? = unit,
) {
    /** The name, category and quantity to store. */
    val values: ItemValues get() = ItemValues(name, category, quantity)

    /** The steps of the slider for [unit]. */
    val steps: List<ShoppingQuantity> get() = ShoppingQuantity.steps(unit)

    /**
     * The position of the slider: 0 for no quantity, otherwise one more than the index of the step closest to the
     * quantity. A quantity Kombu cannot read, or one in another unit, sits at 0.
     */
    val position: Int
        get() {
            val current = quantity?.let(ShoppingQuantity::parse)?.takeIf { it.unit == unit }
            return current?.let { ShoppingQuantity.nearestStep(it, steps) + 1 } ?: 0
        }

    /** Sets the quantity of the slider [position], or clears it at 0. */
    fun slide(position: Int): ItemDetailsEditor = copy(
        quantity = steps.getOrNull(position - 1)?.toStored(),
        typed = "",
        unreadable = false,
    )

    /**
     * Uses [newUnit] for the slider (spec "The unit chip and typed quantities"): the number stays when it is a step of
     * [newUnit], otherwise the quantity is cleared.
     */
    fun chooseUnit(newUnit: ShoppingUnit?): ItemDetailsEditor {
        if (newUnit == unit) return this
        val value = quantity?.let(ShoppingQuantity::parse)?.value
        val kept = ShoppingQuantity.steps(newUnit).firstOrNull { it.value == value }
        return copy(unit = newUnit, quantity = kept?.toStored(), typed = "", unreadable = false)
    }

    /**
     * Takes [text] typed as a quantity: readable text sets the quantity and the slider's unit. Other text is marked as
     * not readable, and like an empty field it brings back the quantity from before typing, so that a half-typed
     * value such as the `1` of `1,5 kg` is never kept.
     */
    fun type(text: String): ItemDetailsEditor {
        val start = if (typed.isEmpty()) copy(untypedQuantity = quantity, untypedUnit = unit) else this
        val read = ShoppingQuantity.fromEntry(text)
        return if (read != null) {
            start.copy(typed = text, quantity = read.toStored(), unit = read.unit, unreadable = false)
        } else {
            start.copy(
                typed = text,
                quantity = start.untypedQuantity,
                unit = start.untypedUnit,
                unreadable = text.isNotBlank(),
            )
        }
    }

    /** Chooses the category [name] from the grid, or clears it when it is the [chosen] one. */
    fun choose(name: String, chosen: Boolean): ItemDetailsEditor = copy(category = if (chosen) null else name)

    /**
     * Takes [name] typed as a new category (spec "New category from the item details"): one of the [existing]
     * categories when it equals it ignoring case, the trimmed name otherwise; a blank name changes nothing.
     */
    fun newCategory(name: String, existing: List<String>): ItemDetailsEditor {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return this
        return copy(category = existing.firstOrNull { sameCategory(it, trimmed) } ?: trimmed)
    }

    /** Opening and restoring the details. */
    companion object {
        private const val UNTYPED_QUANTITY = 6
        private const val UNTYPED_UNIT = 7

        /** The details of [item] when they open, with the slider in [unit] (design D4 of item-details-redesign). */
        fun open(item: ShoppingItem, unit: ShoppingUnit?): ItemDetailsEditor =
            ItemDetailsEditor(name = item.summary, category = item.category, quantity = item.quantity, unit = unit)

        /** The fields as a list of saveable values, for `rememberSaveable`. */
        fun save(editor: ItemDetailsEditor): List<Any?> = with(editor) {
            listOf(name, category, quantity, unit?.name, typed, unreadable, untypedQuantity, untypedUnit?.name)
        }

        /** The details saved by [save]. */
        fun restore(saved: List<Any?>): ItemDetailsEditor {
            // State saved before the untyped values existed has six entries: they are the quantity and unit then.
            val from = if (saved.size > UNTYPED_UNIT) UNTYPED_QUANTITY else 2
            val untyped = saved.subList(from, from + 2)
            return ItemDetailsEditor(
                name = saved[0] as String,
                category = saved[1] as String?,
                quantity = saved[2] as String?,
                unit = (saved[3] as String?)?.let(ShoppingUnit::valueOf),
                typed = saved[4] as String,
                unreadable = saved[5] as Boolean,
                untypedQuantity = untyped[0] as String?,
                untypedUnit = (untyped[1] as String?)?.let(ShoppingUnit::valueOf),
            )
        }
    }
}
