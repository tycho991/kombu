package io.github.tycho991.kombu.ui.shopping

import io.github.tycho991.kombu.data.tasks.ShoppingItem
import io.github.tycho991.kombu.data.tasks.sameCategory
import io.github.tycho991.kombu.ingredientparser.ShoppingQuantity
import io.github.tycho991.kombu.ingredientparser.ShoppingUnit

/**
 * What the item details edit (design D3 of item-details-redesign): the [name], the [category] or none, the
 * [quantity] in its stored form or as Kombu found it, and the [unit] of the wheel. [typed] is the text of the field
 * for a typed quantity, and [unreadable] says that Kombu cannot read it. [untypedQuantity] and [untypedUnit] are the
 * quantity and unit from before the user started typing, which come back while the text cannot be read. [between]
 * is the stored form of a quantity in [unit] that is no step and has its own position in the wheel, and
 * [untypedBetween] the one from before typing. [suggested] is the stored form of the item's most likely quantity, at
 * which the wheel rests while the item has none (design D5 of smarter-quantities); it is never stored.
 *
 * The quantity changes only through [slide], [chooseUnit] and [type], so a value that is not a step, or one Kombu
 * cannot read, stays as it is until the user acts (spec "Setting a quantity with a wheel", "Quantities between the
 * steps of the wheel").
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
    val between: String? = betweenSteps(quantity, unit),
    val untypedBetween: String? = between,
    val suggested: String? = null,
) {
    /** The name, category and quantity to store. */
    val values: ItemValues get() = ItemValues(name, category, quantity)

    /**
     * The positions of the wheel: `null` for no quantity, then the steps of [unit] with the quantity [between] them,
     * and the [suggested] one while the wheel rests at it, in order of size.
     */
    val positions: List<ShoppingQuantity?>
        get() {
            val extras = listOfNotNull(between, suggested.takeIf { suggesting })
                .mapNotNull { ShoppingQuantity.parse(it)?.takeIf { read -> read.unit == unit } }
            val values = ShoppingQuantity.steps(unit) + extras
            return listOf(null) + values.distinctBy { it.value }.sortedBy { it.value }
        }

    /** Whether the wheel rests at the [suggested] quantity: the item has none, and no text is typed. */
    val suggesting: Boolean get() = quantity == null && typed.isEmpty() && suggested != null

    /**
     * The position of the quantity in [positions], or of the suggestion while [suggesting]; 0 without either, or for
     * a quantity Kombu cannot read.
     */
    val position: Int
        get() {
            val shown = if (suggesting) suggested else quantity
            val current = shown?.let(ShoppingQuantity::parse)?.takeIf { it.unit == unit } ?: return 0
            return positions.indexOfFirst { it?.value == current.value }.coerceAtLeast(0)
        }

    /**
     * Sets the quantity of the wheel's [position], or clears it at 0; the position between the steps stays, and the
     * suggestion is gone, with its own position unless the user chose it.
     */
    fun slide(position: Int): ItemDetailsEditor {
        val chosen = positions.getOrNull(position)?.toStored()
        return copy(
            quantity = chosen,
            typed = "",
            unreadable = false,
            between = betweenSteps(chosen, unit) ?: between,
            suggested = null,
        )
    }

    /**
     * Uses [newUnit] for the wheel (spec "Changing the unit"): grams and kilograms, and millilitres and litres,
     * convert; otherwise the number stays when it is a step of [newUnit], and the quantity is cleared when it is not.
     * The suggestion is gone, so that it never comes back in a unit the user has left (design D5 of
     * smarter-quantities).
     */
    fun chooseUnit(newUnit: ShoppingUnit?): ItemDetailsEditor {
        if (newUnit == unit) return this
        val kept = quantity?.let(ShoppingQuantity::parse)?.let { read ->
            // A metric amount converts or is cleared; it never keeps its number in the other unit, 2.5 g as 2.5 kg.
            if (read.convertsTo(newUnit)) {
                read.convertedTo(newUnit)
            } else {
                ShoppingQuantity.steps(newUnit).firstOrNull { it.value == read.value }
            }
        }?.toStored()
        return copy(
            unit = newUnit,
            quantity = kept,
            typed = "",
            unreadable = false,
            between = betweenSteps(kept, newUnit),
            suggested = null,
        )
    }

    /**
     * Takes [text] typed as a quantity: readable text sets the quantity and the wheel's unit. Other text is marked as
     * not readable, and like an empty field it brings back the quantity from before typing, so that a half-typed
     * value such as the `1` of `1,5 kg` is never kept. A quantity between the steps gets its own position.
     */
    fun type(text: String): ItemDetailsEditor {
        val start = if (typed.isEmpty()) {
            copy(untypedQuantity = quantity, untypedUnit = unit, untypedBetween = between)
        } else {
            this
        }
        // A number without unit is read in the unit from before typing (design D1 of smarter-quantities).
        val read = ShoppingQuantity.fromEntry(text, start.untypedUnit)
        // Built on the state from before typing, so that the result does not depend on the keys on the way.
        val untyped = start.copy(
            quantity = start.untypedQuantity,
            unit = start.untypedUnit,
            between = start.untypedBetween,
        )
        return if (read != null) {
            untyped.withQuantity(read.toStored(), read.unit).copy(typed = text, unreadable = false)
        } else {
            untyped.copy(typed = text, unreadable = text.isNotBlank())
        }
    }

    /**
     * The [newQuantity] in [newUnit]: a quantity between the steps takes the position between them; otherwise the
     * one there stays as long as the unit does.
     */
    private fun withQuantity(newQuantity: String?, newUnit: ShoppingUnit?): ItemDetailsEditor = copy(
        quantity = newQuantity,
        unit = newUnit,
        between = betweenSteps(newQuantity, newUnit) ?: between.takeIf { newUnit == unit },
    )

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

        /**
         * The details of [item] when they open, with the wheel in [unit] (design D4 of item-details-redesign), and
         * resting at [suggestion] when the item has no quantity (design D5 of smarter-quantities).
         */
        fun open(item: ShoppingItem, unit: ShoppingUnit?, suggestion: ShoppingQuantity? = null): ItemDetailsEditor {
            val suggested = suggestion?.takeIf { item.quantity == null }?.toStored()
            // The suggestion's own position comes from positions while the wheel rests at it, not from between.
            val between = betweenSteps(item.quantity, unit)
            return ItemDetailsEditor(
                name = item.summary,
                category = item.category,
                quantity = item.quantity,
                unit = unit,
                between = between,
                untypedBetween = between,
                suggested = suggested,
            )
        }

        /** The fields as a list of saveable values, for `rememberSaveable`. */
        fun save(editor: ItemDetailsEditor): List<Any?> = with(editor) {
            listOf(
                name,
                category,
                quantity,
                unit?.name,
                typed,
                unreadable,
                untypedQuantity,
                untypedUnit?.name,
                between,
                untypedBetween,
                suggested,
            )
        }

        /** The number of entries [save] writes. */
        private const val SAVED_SIZE = 11

        /** The number of entries saved before the suggestion, by v0.2.0-dev.28 and earlier. */
        private const val BETWEEN_SIZE = 10

        /** The details saved by [save]; a unit Kombu no longer knows is read as none. */
        fun restore(saved: List<Any?>): ItemDetailsEditor {
            // The arguments are read in the order of save, from top to bottom.
            val next = saved.iterator()
            val restored = ItemDetailsEditor(
                name = next.next() as String,
                category = next.next() as String?,
                quantity = next.next() as String?,
                unit = unitNamed(next.next() as String?),
                typed = next.next() as String,
                unreadable = next.next() as Boolean,
                untypedQuantity = next.next() as String?,
                untypedUnit = unitNamed(next.next() as String?),
            )
            // Details saved by v0.2.0-dev.13 end here; shorter saves of untagged builds drop their extra entry.
            if (saved.size < BETWEEN_SIZE) return typedAgain(restored)
            val between = restored.copy(between = next.next() as String?, untypedBetween = next.next() as String?)
            // Details saved by v0.2.0-dev.28 end here, without a suggestion.
            return if (saved.size < SAVED_SIZE) between else between.copy(suggested = next.next() as String?)
        }

        /**
         * Details saved without the positions between the steps: these follow from the quantity, and text being typed
         * is typed again on the state from before, as [type] would have built it.
         */
        private fun typedAgain(restored: ItemDetailsEditor): ItemDetailsEditor {
            if (restored.typed.isEmpty()) return restored
            val untypedBetween = betweenSteps(restored.untypedQuantity, restored.untypedUnit)
            val untyped = restored.copy(
                quantity = restored.untypedQuantity,
                unit = restored.untypedUnit,
                typed = "",
                unreadable = false,
                between = untypedBetween,
                untypedBetween = untypedBetween,
            )
            return untyped.type(restored.typed)
        }

        private fun unitNamed(name: String?): ShoppingUnit? = ShoppingUnit.entries.firstOrNull { it.name == name }

        /** The stored form of [quantity] when Kombu reads it in [unit] and it is no step of that unit, else `null`. */
        fun betweenSteps(quantity: String?, unit: ShoppingUnit?): String? {
            val read = quantity?.let(ShoppingQuantity::parse)?.takeIf { it.unit == unit } ?: return null
            return read.toStored().takeIf { ShoppingQuantity.steps(unit).none { it.value == read.value } }
        }
    }
}
