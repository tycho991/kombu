package io.github.tycho991.kombu.recipeimport

import io.github.tycho991.kombu.cookbookclient.RecipeTime
import io.github.tycho991.kombu.cookbookclient.RecipeValues
import io.github.tycho991.kombu.durationparser.IsoDuration
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlin.time.Duration.Companion.minutes

/**
 * Reads the schema.org recipe of a web page from its JSON-LD blocks (spec recipe-import "Recipe from schema.org
 * data", "Fields from a recipe page" and "Image of an imported recipe"; design D1).
 *
 * Every `<script type="application/ld+json">` block is parsed leniently, in the order of the page; a block that does
 * not parse, or nests deeper than [MAX_DEPTH] levels, is skipped. The first object whose `@type` is `Recipe`, or a
 * list containing it, is read, also inside a list, an `@graph` or a `mainEntity`. Texts lose their tags and have
 * their entities decoded. Only JSON-LD is read, no microdata or RDFa. The object is stateless and thread-safe, and
 * [read] never throws.
 */
public object RecipePage {
    private val SCRIPT = Regex(
        """<script\b([^>]*)>(.*?)</script\s*>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val LD_JSON_TYPE = Regex("""(?i)\btype\s*=\s*["']?\s*application/ld\+json""")
    private val WRAPPER = Regex("""^\s*(?:<!--|<!\[CDATA\[)|(?:-->|]]>)\s*$""")
    private val JSON = Json { isLenient = true }

    /** The deepest nesting of a JSON-LD block that is read; real recipe pages stay far below it. */
    private const val MAX_DEPTH = 64

    /**
     * The recipe on the page [html] loaded from [pageUrl], with [pageUrl] as its source link and the image address in
     * [ImportedRecipe.imageUrl]; `null` when the page has no JSON-LD `Recipe`.
     */
    public fun read(html: String, pageUrl: String): ImportedRecipe? = SCRIPT.findAll(html)
        .filter { LD_JSON_TYPE.containsMatchIn(it.groupValues[1]) }
        .mapNotNull { parse(it.groupValues[2]) }
        .firstNotNullOfOrNull(::findRecipe)
        ?.let { toImported(it, pageUrl) }

    private fun parse(block: String): JsonElement? = try {
        JSON.parseToJsonElement(block.replace(WRAPPER, "")).takeIf(::isShallow)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    /**
     * Whether [root] nests at most [MAX_DEPTH] levels deep. It is checked without recursion, so that the recursive
     * walks over a block cannot overflow the stack on a hostile page; a deeper block is skipped like a broken one.
     */
    private fun isShallow(root: JsonElement): Boolean {
        val open = ArrayDeque(listOf(root to 1))
        while (open.isNotEmpty()) {
            val (element, depth) = open.removeLast()
            if (depth > MAX_DEPTH) return false
            val children = when (element) {
                is JsonArray -> element
                is JsonObject -> element.values
                else -> emptyList()
            }
            children.forEach { open.addLast(it to depth + 1) }
        }
        return true
    }

    /** The first recipe object in [element], depth first in document order. */
    private fun findRecipe(element: JsonElement): JsonObject? = when (element) {
        is JsonArray -> {
            element.firstNotNullOfOrNull(::findRecipe)
        }

        is JsonObject -> {
            element.takeIf(::isRecipe)
                ?: element["@graph"]?.let(::findRecipe)
                ?: element["mainEntity"]?.let(::findRecipe)
        }

        else -> {
            null
        }
    }

    private fun isRecipe(json: JsonObject): Boolean = when (val type = json["@type"]) {
        is JsonArray -> type.any { it.string()?.let(::isRecipeType) == true }
        else -> type.string()?.let(::isRecipeType) == true
    }

    /** `Recipe`, also written as `schema:Recipe` or `https://schema.org/Recipe`. */
    private fun isRecipeType(type: String): Boolean = type.substringAfterLast('/').substringAfterLast(':') == "Recipe"

    private fun toImported(recipe: JsonObject, pageUrl: String): ImportedRecipe {
        val ingredients = PageFields.ingredients(recipe["recipeIngredient"] ?: recipe["ingredients"])
        val steps = Steps.of(recipe["recipeInstructions"])
        val servings = PageFields.servings(recipe["recipeYield"])
        val values = RecipeValues(
            name = recipe["name"].string()?.let(HtmlText::line),
            description = recipe["description"].string()?.let(HtmlText::text),
            category = PageFields.firstString(recipe["recipeCategory"])?.let(HtmlText::line),
            keywords = PageFields.keywords(recipe["keywords"]),
            servings = servings,
            prepTime = PageFields.time(recipe["prepTime"]),
            cookTime = PageFields.time(recipe["cookTime"]),
            totalTime = PageFields.time(recipe["totalTime"]),
            ingredients = ingredients,
            steps = steps,
            sourceUrl = pageUrl,
        )
        val notes = buildSet {
            if (servings == null) add(ImportNote.SERVINGS_MISSING)
            if (ingredients.isEmpty() && steps.isEmpty()) add(ImportNote.LITTLE_FOUND)
        }
        return ImportedRecipe(values, notes, imageUrl = PageFields.image(recipe["image"], pageUrl))
    }
}

/** The fields of a schema.org recipe other than its steps, in the forms pages use for them (design D1). */
private object PageFields {
    private val NUMBER = Regex("""\d+""")
    private const val SECONDS_PER_MINUTE = 60

    fun ingredients(element: JsonElement?): List<String> = when (element) {
        is JsonArray -> element.mapNotNull { it.string()?.let(HtmlText::line) }
        else -> element.string()?.let(HtmlText::lines).orEmpty()
    }

    fun keywords(element: JsonElement?): List<String> = when (element) {
        is JsonArray -> element.mapNotNull { it.string() }
        else -> element.string()?.split(',').orEmpty()
    }.mapNotNull(HtmlText::line).distinct()

    fun firstString(element: JsonElement?): String? = when (element) {
        is JsonArray -> element.firstNotNullOfOrNull { it.string() }
        else -> element.string()
    }

    /** The first whole number of the yield: a number, a text, or the first entry of a list that has one. */
    fun servings(element: JsonElement?): Int? = when (element) {
        is JsonArray -> element.firstNotNullOfOrNull(::servings)
        is JsonPrimitive -> NUMBER.find(element.content)?.value?.toIntOrNull()?.takeIf { it >= 1 }
        else -> null
    }

    /** An ISO 8601 duration in whole minutes, at least one; `null` when missing, zero or unreadable. */
    fun time(element: JsonElement?): RecipeTime? {
        val seconds = element.string()?.trim()?.let(IsoDuration::parse)?.inWholeSeconds?.takeIf { it > 0 }
            ?: return null
        val minutes = ((seconds + SECONDS_PER_MINUTE / 2) / SECONDS_PER_MINUTE).coerceAtLeast(1)
        return RecipeTime.Known(minutes.minutes)
    }

    /** The first `http(s)` address of the image, resolved against [pageUrl]: a text, a list or an `ImageObject`. */
    fun image(element: JsonElement?, pageUrl: String): String? = when (element) {
        is JsonArray -> element.firstNotNullOfOrNull { image(it, pageUrl) }
        is JsonObject -> image(element["url"], pageUrl) ?: image(element["contentUrl"], pageUrl)
        else -> element.string()?.let { webAddress(it.trim(), pageUrl) }
    }

    /** [address] resolved against [pageUrl] as browsers do, also on hosts with umlauts; `null` unless `http(s)`. */
    private fun webAddress(address: String, pageUrl: String): String? = address
        .takeUnless { it.any(Char::isWhitespace) }
        ?.let { pageUrl.toHttpUrlOrNull()?.resolve(it)?.toString() }
}

/** The steps of `recipeInstructions`: text, `HowToStep` objects and `HowToSection` objects (design D1). */
private object Steps {
    fun of(element: JsonElement?): List<String> = when (element) {
        is JsonArray -> element.flatMap(::item)
        is JsonObject -> item(element)
        else -> element.string()?.let(HtmlText::lines).orEmpty()
    }

    private fun item(element: JsonElement): List<String> = when (element) {
        is JsonObject -> {
            when (val children = element["itemListElement"]) {
                null -> listOfNotNull((element["text"].string() ?: element["name"].string())?.let(HtmlText::line))
                else -> section(element["name"].string()?.let(HtmlText::line), of(children))
            }
        }

        else -> {
            element.string()?.let(HtmlText::lines).orEmpty()
        }
    }

    /** A section's [steps], its [name] prefixed to the first one as `Name: step`. */
    private fun section(name: String?, steps: List<String>): List<String> = when {
        name == null -> steps
        steps.isEmpty() -> listOf(name)
        else -> listOf("$name: ${steps.first()}") + steps.drop(1)
    }
}

/** The content of a non-blank JSON string or number; `null` for anything else. */
private fun JsonElement?.string(): String? =
    (this as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content?.takeIf(String::isNotBlank)
