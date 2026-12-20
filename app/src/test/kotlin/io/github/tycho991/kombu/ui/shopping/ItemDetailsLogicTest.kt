package io.github.tycho991.kombu.ui.shopping

import io.github.tycho991.kombu.data.tasks.Purchase
import io.github.tycho991.kombu.data.tasks.ShoppingItem
import io.github.tycho991.kombu.data.tasks.TaskState
import io.github.tycho991.kombu.ingredientparser.ShoppingQuantity
import io.github.tycho991.kombu.ingredientparser.ShoppingUnit
import io.github.tycho991.kombu.shoppingcatalog.CatalogGroup
import io.github.tycho991.kombu.shoppingcatalog.CatalogLanguage
import io.github.tycho991.kombu.shoppingcatalog.GroupOrder
import io.github.tycho991.kombu.shoppingcatalog.ShoppingCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Collator
import java.util.Locale

/**
 * Tasks 3.1 to 3.3 and 6.2 of item-details-redesign and tasks 3.1, 3.2, 4.1 and 4.2 of smarter-quantities: the editor,
 * the unit given in advance, the most likely quantity and the category grid.
 */
class ItemDetailsLogicTest {
    private val collator = Collator.getInstance(Locale.GERMAN).apply { strength = Collator.PRIMARY }
    private val german = ShoppingCatalog.load(CatalogLanguage.GERMAN)
    private val order = GroupOrder.default

    private fun editor(quantity: String?, unit: ShoppingUnit?, category: String? = null) =
        ItemDetailsEditor(name = "Saft", category = category, quantity = quantity, unit = unit)

    private fun item(
        localId: Long,
        summary: String,
        quantity: String? = null,
        listId: Long = 1,
        completed: Boolean = false,
        completedAt: Long? = null,
    ) = ShoppingItem(
        localId = localId,
        listId = listId,
        summary = summary,
        categories = emptyList(),
        completed = completed,
        completedAt = completedAt,
        state = TaskState.SYNCED,
        quantity = quantity,
    )

    // The editor (task 3.1)

    @Test
    fun theWheelSetsAStepOrClears() {
        val litres = editor(null, ShoppingUnit.LITER)

        assertEquals(0, litres.position)
        assertEquals("0.7 l", litres.slide(5).quantity)
        assertEquals(5, litres.slide(5).position)
        assertNull(litres.slide(5).slide(0).quantity)
    }

    @Test
    fun anotherUnitKeepsTheNumberOnlyWhenItIsAStep() {
        assertEquals("2 package", editor("2", null).chooseUnit(ShoppingUnit.PACKAGE).quantity)
        val grams = editor("1.5 l", ShoppingUnit.LITER).chooseUnit(ShoppingUnit.GRAM)
        assertNull(grams.quantity)
        assertEquals(ShoppingUnit.GRAM, grams.unit)
        assertEquals(0, grams.position)
        val same = editor("1.5 l", ShoppingUnit.LITER)
        assertSame(same, same.chooseUnit(ShoppingUnit.LITER))
    }

    @Test
    fun typedTextSetsTheQuantityOrIsMarked() {
        val typed = editor("500 g", ShoppingUnit.GRAM).type("0,7 l")
        assertEquals("0.7 l" to ShoppingUnit.LITER, typed.quantity to typed.unit)
        assertFalse(typed.unreadable)

        val unreadable = editor("500 g", ShoppingUnit.GRAM).type("etwa zwei")
        assertEquals("500 g", unreadable.quantity)
        assertTrue(unreadable.unreadable)
        assertEquals("etwa zwei", unreadable.typed)

        val cleared = unreadable.type("")
        assertEquals("500 g", cleared.quantity)
        assertFalse(cleared.unreadable)
    }

    @Test
    fun aHalfTypedQuantityIsNotKept() {
        val one = editor("500 g", ShoppingUnit.GRAM).type("1")
        assertEquals("1 g" to ShoppingUnit.GRAM, one.quantity to one.unit)

        val oneAndAHalf = one.type("1,5 ")
        assertEquals("1.5 g" to ShoppingUnit.GRAM, oneAndAHalf.quantity to oneAndAHalf.unit)
        val half = one.type("1,5 k")
        assertEquals("500 g" to ShoppingUnit.GRAM, half.quantity to half.unit)
        assertTrue(half.unreadable)
        val kilograms = half.type("1,5 kg")
        assertEquals("1.5 kg" to ShoppingUnit.KILOGRAM, kilograms.quantity to kilograms.unit)

        val emptied = one.type("")
        assertEquals("500 g" to ShoppingUnit.GRAM, emptied.quantity to emptied.unit)
        val slidThenTyped = editor("500 g", ShoppingUnit.GRAM).slide(2).type("x")
        assertEquals("20 g", slidThenTyped.quantity)
    }

    @Test
    fun valuesOffTheStepsStayUntilTheUserActs() {
        val between = editor("0.4 l", ShoppingUnit.LITER)
        assertEquals("0.4 l", between.quantity)
        assertEquals(listOf("0.33 l", "0.4 l", "0.5 l"), stored(between).subList(3, 6))
        assertEquals(4, between.position)

        val unknown = editor("2 cups", null)
        assertEquals(0, unknown.position)
        assertNull(unknown.between)
        assertEquals("2 cups", unknown.copy(name = "Mehl").quantity)
    }

    // The quantity between the steps (task 6.2)

    private fun stored(editor: ItemDetailsEditor): List<String?> = editor.positions.map { it?.toStored() }

    @Test
    fun aValueBelowOrAboveTheStepsHasItsOwnPosition() {
        val few = editor("5 g", ShoppingUnit.GRAM)
        assertEquals(listOf(null, "5 g", "10 g"), stored(few).take(3))
        assertEquals(1, few.position)

        val many = editor("200", null)
        assertEquals(listOf("100", "200"), stored(many).takeLast(2))
        assertEquals(many.positions.lastIndex, many.position)
    }

    @Test
    fun turningAwayAndBackKeepsTheValueBetweenTheSteps() {
        val opened = editor("0.4 l", ShoppingUnit.LITER)
        val away = opened.slide(5)
        assertEquals("0.5 l", away.quantity)
        assertEquals(opened.positions, away.positions)
        assertEquals("0.4 l", away.slide(4).quantity)
    }

    @Test
    fun anotherUnitDropsThePositionBetweenTheSteps() {
        val grams = editor("0.4 l", ShoppingUnit.LITER).chooseUnit(ShoppingUnit.GRAM)
        assertNull(grams.between)
        assertEquals(ShoppingQuantity.steps(ShoppingUnit.GRAM).size + 1, grams.positions.size)
    }

    @Test
    fun aTypedValueBetweenTheStepsGetsItsOwnPosition() {
        val typed = editor(null, ShoppingUnit.LITER).type("0,4 l")
        assertEquals("0.4 l", typed.between)
        assertEquals(4, typed.position)
        val step = editor("0.4 l", ShoppingUnit.LITER).type("0,5 l")
        assertEquals("0.4 l", step.between)
        assertEquals(5, step.position)
        val back = editor("0.4 l", ShoppingUnit.LITER).type("1").type("1,")
        assertEquals("0.4 l" to "0.4 l", back.quantity to back.between)
    }

    @Test
    fun clearingTheFieldBringsBackThePositionBetweenTheSteps() {
        val typedAnotherUnit = editor("0.4 l", ShoppingUnit.LITER).slide(5).type("1 kg")
        assertNull(typedAnotherUnit.between)

        val cleared = typedAnotherUnit.type("")
        assertEquals("0.5 l" to ShoppingUnit.LITER, cleared.quantity to cleared.unit)
        assertEquals("0.4 l", cleared.between)
        assertEquals("0.4 l", ItemDetailsEditor.restore(ItemDetailsEditor.save(typedAnotherUnit)).untypedBetween)
    }

    @Test
    fun typingKeyByKeyGivesTheSameAsPasting() {
        val opened = editor("0.4 l", ShoppingUnit.LITER)
        val keyByKey = "0,5 l".indices.fold(opened) { state, end -> state.type("0,5 l".substring(0, end + 1)) }
        assertEquals(opened.type("0,5 l"), keyByKey.copy(typed = "0,5 l"))
        assertEquals("0.4 l", keyByKey.between)

        val grams = editor("500 g", ShoppingUnit.GRAM).type("1,3 kg").type("1,5 kg")
        assertNull(grams.between)
    }

    @Test
    fun detailsSavedByAnOlderVersionAreRestored() {
        val saved = ItemDetailsEditor.save(editor("0.4 l", ShoppingUnit.LITER)).take(8)
        val restored = ItemDetailsEditor.restore(saved)
        assertEquals("0.4 l", restored.between)
        assertEquals("0.4 l", restored.untypedBetween)
        val nine = ItemDetailsEditor.restore(ItemDetailsEditor.save(editor("0.4 l", ShoppingUnit.LITER)).take(9))
        assertEquals("0.4 l", nine.untypedBetween)
        // Saved while typing over 0.4 l: clearing the field brings back 0.4 l at its own position.
        val typing = editor("0.4 l", ShoppingUnit.LITER).type("1 kg")
        val older = ItemDetailsEditor.restore(ItemDetailsEditor.save(typing).take(8))
        val cleared = older.type("")
        assertEquals("0.4 l", cleared.quantity)
        assertEquals("0.4 l", cleared.positions[cleared.position]?.toStored())
        // Saved while typing a step of the same unit: the position of 0.4 l stays on the wheel.
        val step = editor("0.4 l", ShoppingUnit.LITER).type("1 l")
        assertEquals(step, ItemDetailsEditor.restore(ItemDetailsEditor.save(step).take(8)))
    }

    // Typing in the wheel's unit and converting (tasks 3.1 and 3.2 of smarter-quantities)

    @Test
    fun aNumberAloneIsReadInTheUnitFromBeforeTyping() {
        val grams = editor(null, ShoppingUnit.GRAM)
        assertEquals(listOf("7 g", "75 g", "750 g"), listOf("7", "75", "750").map { grams.type(it).quantity })
        val keyByKey = grams.type("7").type("75").type("750")
        assertEquals("750 g" to ShoppingUnit.GRAM, keyByKey.quantity to keyByKey.unit)
        assertEquals(stored(keyByKey).indexOf("750 g"), keyByKey.position)

        assertEquals("1.5 kg", editor(null, ShoppingUnit.KILOGRAM).type("1,5").quantity)
        val kilograms = grams.type("1 kg")
        assertEquals("1 kg" to ShoppingUnit.KILOGRAM, kilograms.quantity to kilograms.unit)
        // After a typed unit, a number still reads in the unit from before typing.
        assertEquals("2 g" to ShoppingUnit.GRAM, kilograms.type("2").let { it.quantity to it.unit })
        assertTrue(editor("500 g", ShoppingUnit.GRAM).type("etwa").unreadable)
        assertTrue(editor(null, null).type("1,5").unreadable)
        assertEquals("2", editor(null, null).type("2").quantity)
    }

    @Test
    fun gramsAndKilogramsConvert() {
        val kilograms = editor("500 g", ShoppingUnit.GRAM).chooseUnit(ShoppingUnit.KILOGRAM)
        assertEquals("0.5 kg", kilograms.quantity)
        assertNull(kilograms.between)
        assertEquals(stored(kilograms).indexOf("0.5 kg"), kilograms.position)
        assertEquals("330 ml", editor("0.33 l", ShoppingUnit.LITER).chooseUnit(ShoppingUnit.MILLILITER).quantity)
        assertEquals("500 g", kilograms.chooseUnit(ShoppingUnit.GRAM).quantity)
    }

    @Test
    fun aConvertedValueWithoutStepGetsItsOwnPosition() {
        val butter = editor("125 g", ShoppingUnit.GRAM).chooseUnit(ShoppingUnit.KILOGRAM)
        assertEquals("0.125 kg" to "0.125 kg", butter.quantity to butter.between)
        assertEquals(listOf(null, "0.125 kg", "0.25 kg"), stored(butter).take(3))
        assertEquals(1, butter.position)
    }

    @Test
    fun aValueTooSmallToConvertIsCleared() {
        val saffron = editor("0.1 g", ShoppingUnit.GRAM).chooseUnit(ShoppingUnit.KILOGRAM)
        assertNull(saffron.quantity)
        assertEquals(0, saffron.position)
        assertEquals(ShoppingUnit.KILOGRAM, saffron.unit)
        // A number that is also a step of the larger unit is not kept as it is.
        assertNull(editor("2.5 g", ShoppingUnit.GRAM).chooseUnit(ShoppingUnit.KILOGRAM).quantity)
        assertNull(editor("0.5 ml", ShoppingUnit.MILLILITER).chooseUnit(ShoppingUnit.LITER).quantity)
    }

    // The suggestion (task 4.2 of smarter-quantities)

    private val litre = checkNotNull(ShoppingQuantity.parse("1 l"))

    private fun suggested(quantity: ShoppingQuantity = litre, unit: ShoppingUnit? = quantity.unit) =
        ItemDetailsEditor.open(item(1, "Milch"), unit, quantity)

    @Test
    fun theWheelRestsAtTheSuggestionWithoutStoringIt() {
        val milch = suggested()
        assertTrue(milch.suggesting)
        assertNull(milch.quantity)
        assertEquals(stored(milch).indexOf("1 l"), milch.position)
        assertEquals(ItemValues("Milch", null, null), milch.values)
        assertEquals(milch.values, milch.choose("Kühlregal", chosen = false).values.copy(category = null))

        val withQuantity = ItemDetailsEditor.open(item(1, "Milch", quantity = "2 l"), ShoppingUnit.LITER, litre)
        assertNull(withQuantity.suggested)
        assertFalse(withQuantity.suggesting)
        assertEquals(stored(withQuantity).indexOf("2 l"), withQuantity.position)
    }

    @Test
    fun choosingTheSuggestionOrAnotherPositionEndsIt() {
        val milch = suggested()
        val taken = milch.slide(milch.position)
        assertEquals("1 l", taken.quantity)
        assertFalse(taken.suggesting)
        assertEquals("1.5 l", milch.slide(milch.position + 1).quantity)
        val none = milch.slide(0)
        assertNull(none.quantity)
        assertFalse(none.suggesting)
        assertEquals(0, none.position)
    }

    @Test
    fun anotherUnitOrTypingEndsTheSuggestion() {
        val flour = suggested(checkNotNull(ShoppingQuantity.parse("500 g")))
        val kilograms = flour.chooseUnit(ShoppingUnit.KILOGRAM)
        assertFalse(kilograms.suggesting)
        assertNull(kilograms.quantity)
        assertEquals(0, kilograms.position)
        // Once taken, the quantity converts like any other.
        assertEquals("0.5 kg", flour.slide(flour.position).chooseUnit(ShoppingUnit.KILOGRAM).quantity)

        val milch = suggested()
        val typed = milch.type("2")
        assertEquals("2 l", typed.quantity)
        assertFalse(typed.suggesting)
        val unreadable = milch.type("etwa")
        assertFalse(unreadable.suggesting)
        assertEquals(0, unreadable.position)
    }

    @Test
    fun aSuggestionWithoutStepGetsItsOwnPosition() {
        val juice = suggested(checkNotNull(ShoppingQuantity.parse("0.4 l")))
        assertEquals(stored(juice).indexOf("0.4 l"), juice.position)
        assertEquals(4, juice.position)
    }

    /** Task 6.1 of smarter-quantities: the suggestion's own position goes with it, unless the user chose it. */
    @Test
    fun turningAwayFromASuggestionWithoutStepLeavesNoPositionBehind() {
        val juice = suggested(checkNotNull(ShoppingQuantity.parse("0.4 l")))

        val half = juice.slide(juice.position + 1)
        assertEquals("0.5 l", half.quantity)
        assertFalse("0.4 l" in stored(half))
        assertEquals(stored(half).indexOf("0.5 l"), half.position)

        val taken = juice.slide(juice.position)
        assertEquals("0.4 l" to "0.4 l", taken.quantity to taken.between)
        assertEquals(4, taken.position)
        assertEquals("0.4 l", taken.slide(taken.position + 1).between)

        // While a text is typed, the wheel does not rest at the suggestion; clearing it brings it back.
        val typed = juice.type("2")
        assertFalse("0.4 l" in stored(typed))
        assertEquals(4, typed.type("").position)
    }

    @Test
    fun aSuggestionSurvivesSavingAndOlderSavesHaveNone() {
        val milch = suggested()
        assertEquals(milch, ItemDetailsEditor.restore(ItemDetailsEditor.save(milch)))
        val ten = ItemDetailsEditor.restore(ItemDetailsEditor.save(milch).take(10))
        assertNull(ten.suggested)
        assertEquals(0, ten.position)
        val tenBetween = ItemDetailsEditor.restore(ItemDetailsEditor.save(editor("0.4 l", ShoppingUnit.LITER)).take(10))
        assertEquals("0.4 l", tenBetween.between)
    }

    @Test
    fun anUnreadableQuantityIsAtTheFirstPosition() {
        val unreadable = editor("etwa zwei", null)
        assertEquals(0, unreadable.position)
        assertEquals(ShoppingQuantity.steps(null).size + 1, unreadable.positions.size)
    }

    @Test
    fun choosingTheChosenCategoryClearsIt() {
        val chosen = editor(null, null).choose("Getränke", chosen = false)
        assertEquals("Getränke", chosen.category)
        assertNull(chosen.choose("Getränke", chosen = true).category)
    }

    @Test
    fun aNewCategoryReusesAnExistingOneIgnoringCase() {
        val existing = listOf("Kasse", "Getränke")
        assertEquals("Kasse", editor(null, null).newCategory(" kasse ", existing).category)
        assertEquals("Baumarkt", editor(null, null).newCategory(" Baumarkt ", existing).category)
        val blank = editor(null, null, category = "Kasse")
        assertSame(blank, blank.newCategory("  ", existing))
    }

    @Test
    fun theEditorSurvivesSavingAndRestoring() {
        val edited = editor("0.4 l", ShoppingUnit.LITER, category = "Getränke").type("x")
        assertEquals(edited, ItemDetailsEditor.restore(ItemDetailsEditor.save(edited)))
        val turned = editor("0.4 l", ShoppingUnit.LITER).slide(5)
        assertEquals("0.4 l", ItemDetailsEditor.restore(ItemDetailsEditor.save(turned)).between)
        val count = editor("2", null)
        assertEquals(count, ItemDetailsEditor.restore(ItemDetailsEditor.save(count)))
        val counted = editor("500 g", ShoppingUnit.GRAM).type("2").type("2x")
        assertEquals(counted, ItemDetailsEditor.restore(ItemDetailsEditor.save(counted)))
        val unknownUnit = ItemDetailsEditor.save(edited).toMutableList().apply { this[3] = "BARREL" }
        assertNull(ItemDetailsEditor.restore(unknownUnit).unit)
    }

    @Test
    fun openingTakesTheItemsValues() {
        val milch = item(3, "Milch", quantity = "1 l").copy(categories = listOf("Kühlregal", "Bio"))
        assertEquals(
            ItemDetailsEditor("Milch", "Kühlregal", "1 l", ShoppingUnit.LITER),
            ItemDetailsEditor.open(milch, ShoppingUnit.LITER),
        )
    }

    // The unit given in advance (task 3.2)

    @Test
    fun theUnitComesFromTheItemThenFromItsNamesakesThenIsACount() {
        val mehl = item(1, "Mehl", quantity = "500 g")
        assertEquals(ShoppingUnit.GRAM, presetUnit(mehl, listOf(mehl), collator))

        val doneMilch = item(2, "Milch", quantity = "1 l", completed = true, completedAt = 5)
        val newMilch = item(3, "milch")
        assertEquals(ShoppingUnit.LITER, presetUnit(newMilch, listOf(doneMilch, newMilch), collator))

        val karte = item(4, "Geburtstagskarte")
        assertNull(presetUnit(karte, listOf(karte, doneMilch), collator))
    }

    @Test
    fun theSuggestionGivesTheUnitAfterTheItemsOwn() {
        val kilogram = checkNotNull(ShoppingQuantity.parse("1 kg"))
        val otherMehl = item(1, "Mehl", quantity = "500 g", listId = 2)
        val newMehl = item(2, "Mehl")
        assertEquals(ShoppingUnit.KILOGRAM, presetUnit(newMehl, listOf(otherMehl, newMehl), collator, kilogram))
        val ownMehl = item(3, "Mehl", quantity = "2 package")
        assertEquals(ShoppingUnit.PACKAGE, presetUnit(ownMehl, listOf(ownMehl), collator, kilogram))
        val counted = checkNotNull(ShoppingQuantity.parse("6"))
        assertNull(presetUnit(newMehl, listOf(otherMehl, newMehl), collator, counted))
    }

    // The most likely quantity (task 4.1 of smarter-quantities)

    private val day = 24L * 60 * 60 * 1000
    private val now = 400 * day

    private fun bought(name: String, daysAgo: Long, quantity: String?) = Purchase(name, now - daysAgo * day, quantity)

    @Test
    fun theUsualQuantityBeatsARecentOne() {
        val purchases = listOf(1L, 8, 15, 22).map { bought("Milch", it, "1 l") } + bought("Milch", 0, "2 l")
        assertEquals(mapOf("Milch" to ShoppingQuantity.parse("1 l")), likelyQuantities(purchases, now, collator))
    }

    @Test
    fun recentPurchasesBeatOldOnes() {
        val purchases = listOf(bought("Mehl", 180, "1 kg"), bought("Mehl", 181, "1 kg")) +
            listOf(bought("Mehl", 5, "500 g"), bought("Mehl", 20, "500 g"))
        assertEquals(ShoppingQuantity.parse("500 g"), likelyQuantities(purchases, now, collator)["Mehl"])
    }

    @Test
    fun ofEqualWeightTheLatestWins() {
        val purchases = listOf(bought("Saft", 10, "1 l"), bought("Saft", 10, "0.7 l"), bought("Saft", 3, "1 l"))
            .let { it + bought("Saft", 3, "0.7 l").copy(boughtAt = now - 3 * day + 1) }
        assertEquals(ShoppingQuantity.parse("0.7 l"), likelyQuantities(purchases, now, collator)["Saft"])
    }

    @Test
    fun onlyReadableQuantitiesCountAndNamesIgnoreCase() {
        val purchases = listOf(
            bought("milch", 9, "1 l"),
            bought("Milch", 2, null),
            bought("Milch", 1, "zwei Flaschen"),
            bought("Brot", 1, null),
            bought("Wasser", 3, "1 l"),
            bought("Wasser", 2, "1000 ml"),
            bought("Wasser", 1, "1000 ml"),
        )
        val likely = likelyQuantities(purchases, now, collator)
        assertEquals(setOf("Milch", "Wasser"), likely.keys)
        assertEquals(ShoppingQuantity.parse("1 l"), likely["Milch"])
        assertEquals(ShoppingQuantity.parse("1000 ml"), likely["Wasser"])
        assertEquals(ShoppingQuantity.parse("1 l"), likelyQuantity("MILCH", likely, collator))
        assertNull(likelyQuantity("Brot", likely, collator))
    }

    @Test
    fun theOpenListAndOpenItemsComeFirst() {
        val otherList = item(1, "Milch", quantity = "1 package", listId = 2)
        val done = item(2, "Milch", quantity = "500 ml", completed = true, completedAt = 9)
        val open = item(3, "Milch", quantity = "1 l")
        val unreadable = item(4, "Milch", quantity = "2 cups")
        val opened = item(5, "Milch")

        assertEquals(
            ShoppingUnit.LITER,
            presetUnit(opened, listOf(otherList, done, open, unreadable, opened), collator),
        )
        assertEquals(ShoppingUnit.MILLILITER, presetUnit(opened, listOf(otherList, done, opened), collator))
        assertEquals(ShoppingUnit.PACKAGE, presetUnit(opened, listOf(otherList, opened), collator))
    }

    // The category grid (task 3.3)

    @Test
    fun groupsComeFirstThenOwnCategoriesOnce() {
        val choices = categoryChoices(
            current = null,
            categories = listOf("Kühlregal", "kasse", "Kasse", "Baumarkt"),
            hidden = emptySet(),
            catalog = german,
            order = order,
            collator = collator,
        )

        val groups = CatalogGroup.entries.map { german.groupName(it) }
        assertEquals(groups + listOf("Baumarkt", "kasse"), choices.map { it.name })
        assertTrue(choices.none { it.chosen })
        assertEquals(1, choices.count { it.name == "Kühlregal" })
    }

    @Test
    fun theCurrentCategoryIsChosenAndANewOneIsShown() {
        val own = categoryChoices("Werkzeug", listOf("Kasse"), emptySet(), german, order, collator)
        assertEquals(listOf("Kasse" to false, "Werkzeug" to true), own.takeLast(2).map { it.name to it.chosen })

        val otherLanguage = categoryChoices("Cold shelf", emptyList(), emptySet(), german, order, collator)
        assertEquals(listOf("Kühlregal"), otherLanguage.filter { it.chosen }.map { it.name })
    }

    @Test
    fun hiddenGroupsAreLeftOutUnlessTheyAreTheItemsGroup() {
        val hidden = setOf(CatalogGroup.MEAT_FISH)
        val brot = categoryChoices(null, emptyList(), hidden, german, order, collator)
        assertTrue(brot.none { it.name == "Fleisch & Fisch" })

        val hack = categoryChoices("Fleisch & Fisch", emptyList(), hidden, german, order, collator)
        assertTrue(hack.single { it.name == "Fleisch & Fisch" }.chosen)
    }

    @Test
    fun whileTheCatalogsLoadTheGridIsEmpty() {
        assertTrue(categoryChoices("Kasse", listOf("Kasse", "Kühlregal"), emptySet(), null, null, collator).isEmpty())
        assertTrue(categoryChoices("Kasse", listOf("Kasse"), emptySet(), german, null, collator).isEmpty())
    }
}
