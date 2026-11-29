package io.github.tycho991.kombu.recipeimport

import io.github.tycho991.kombu.ingredientparser.IngredientLine
import io.github.tycho991.kombu.ingredientparser.IngredientParser

/** The sections of a recipe card (design D1). */
internal enum class Sections {
    INGREDIENTS,
    STEPS,
    NOTES,
    NONE,
    ;

    val isRecipeSection: Boolean get() = this == INGREDIENTS || this == STEPS

    companion object {
        private val WORDS = mapOf(
            "zutaten" to INGREDIENTS,
            "ingredients" to INGREDIENTS,
            "schritte" to STEPS,
            "zubereitung" to STEPS,
            "steps" to STEPS,
            "instructions" to STEPS,
            "directions" to STEPS,
            "method" to STEPS,
            "notizen" to NOTES,
            "tipps" to NOTES,
            "notes" to NOTES,
            "tips" to NOTES,
        )

        /** The section a heading [line] opens, or [NONE] when it is no heading. */
        fun of(line: String): Sections = WORDS[cleaned(line).removeSuffix(":").trim().lowercase()] ?: NONE
    }
}

/** A line without leading Markdown heading marks and surrounding bold marks. */
internal fun cleaned(line: String): String =
    line.trim().trimStart('#').trim().removePrefix("**").removeSuffix("**").trim()

private val BULLET = Regex("""^\s*[•\-*–]\s+""")
private val NUMBERED = Regex("""^\s*\d+[.)]\s+""")
private val TIMER_ONLY = Regex("""^\s*⏱\s*(.*)$""")
private val TIMER_MARK = Regex("""\s*⏱\s*([^⏱]*?)\s*(?=⏱|$)""")

/** Collects steps: numbered lines start one, other lines continue it, and timer marks become brackets (D2). */
internal class StepCollector {
    private val steps = mutableListOf<String>()

    val collected: List<String> get() = steps.map(::withTimers).filter(String::isNotBlank)

    val isEmpty: Boolean get() = steps.isEmpty()

    /** Takes a numbered [line] as a new step; returns whether it was numbered. */
    fun numbered(line: String): Boolean {
        val number = NUMBERED.find(line) ?: return false
        steps += line.substring(number.range.last + 1).trim()
        return true
    }

    /** Adds an unnumbered [line] to the step before it, or starts the first step. */
    fun continued(line: String) {
        val timer = TIMER_ONLY.matchEntire(line)
        val text = if (timer != null) "⏱ ${timer.groupValues[1].trim()}" else line.trim()
        if (steps.isEmpty()) steps += text else steps[steps.lastIndex] = "${steps.last()} $text"
    }

    private fun withTimers(step: String): String = TIMER_MARK.replace(step) { mark ->
        val duration = mark.groupValues[1].trim()
        if (duration.isEmpty()) "" else " ($duration)"
    }.trim()
}

/** An ingredient line without its bullet; everything else as written (spec "Ingredient lines from a card"). */
internal fun ingredientLine(line: String): String = line.replaceFirst(BULLET, "").trim()

/** Reads a recipe card (design D2, D3). */
internal object Card {
    fun read(lines: List<String>): Draft {
        val nameIndex = lines.indexOfFirst(String::isNotBlank)
        val description = mutableListOf<String>()
        val ingredients = mutableListOf<String>()
        val steps = StepCollector()
        var notes = false
        var section = Sections.NONE
        for (line in lines.drop(nameIndex + 1)) {
            val heading = Sections.of(line)
            when {
                heading != Sections.NONE -> section = heading
                line.isBlank() -> if (section == Sections.NONE) description += line
                section == Sections.NONE -> description += line
                section == Sections.INGREDIENTS -> ingredients += ingredientLine(line)
                section == Sections.STEPS -> if (!steps.numbered(line)) steps.continued(line)
                else -> notes = true
            }
        }
        val (metadata, text) = Metadata.split(description.joinToString("\n").trim())
        return Draft(cleaned(lines[nameIndex]), text, metadata, ingredients, steps.collected, notes)
    }
}

/** Reads text without a card's sections (design D4). */
internal object Fallback {
    fun read(lines: List<String>): Draft {
        val nameIndex = lines.indexOfFirst(String::isNotBlank)
        if (nameIndex < 0) return Draft("", "", Metadata(), emptyList(), emptyList())
        val description = mutableListOf<String>()
        val ingredients = mutableListOf<String>()
        val steps = StepCollector()
        for (line in lines.drop(nameIndex + 1).filter(String::isNotBlank)) {
            when {
                steps.numbered(line) -> Unit
                BULLET.containsMatchIn(line) || isMeasured(line) -> ingredients += ingredientLine(line)
                TIMER_ONLY.matches(line) || !steps.isEmpty -> if (!steps.isEmpty) steps.continued(line)
                ingredients.isEmpty() -> description += line.trim()
            }
        }
        val (metadata, text) = Metadata.split(description.joinToString("\n"))
        return Draft(cleaned(lines[nameIndex]), text, metadata, ingredients, steps.collected)
    }

    private fun isMeasured(line: String): Boolean = IngredientParser.parse(line) is IngredientLine.Measured
}
