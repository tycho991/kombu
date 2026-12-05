package io.github.tycho991.kombu.cookbookclient

import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Response

/** What Cookbook answered to [CookbookClient.importRecipe] (design D5 of recipe-from-link). */
public sealed interface ImportOutcome {
    /** Cookbook stored the recipe under [remoteId]; the recipe sync brings it to the device. */
    public data class Imported(
        /** The id of the stored recipe on the server. */
        val remoteId: String,
    ) : ImportOutcome

    /** Cookbook already has a recipe of that name and changed nothing. */
    public data object Exists : ImportOutcome

    /** Cookbook could not import the page and stored nothing; [message] is its reason, if it gave one. */
    public data class Refused(
        /** Cookbook's message, in the server's words, or `null`. */
        val message: String?,
    ) : ImportOutcome
}

/** Reads Cookbook's answers to an import; see [CookbookClient.importRecipe] for the statuses. */
internal object ImportAnswer {
    private const val HTTP_BAD_REQUEST = 400
    private const val HTTP_CONFLICT = 409

    /** [ImportOutcome.Exists] for 409 and [ImportOutcome.Refused] for 400; `null` for every other status. */
    fun refusal(response: Response): NextcloudResult<ImportOutcome>? = when (response.code) {
        HTTP_CONFLICT -> NextcloudResult.Success(ImportOutcome.Exists)
        HTTP_BAD_REQUEST -> NextcloudResult.Success(ImportOutcome.Refused(message(response.body.string())))
        else -> null
    }

    /** The stored recipe's id from the body of a success, or `null` when the body has none. */
    fun imported(body: String): ImportOutcome? =
        (parseObject(body)?.get("id") as? JsonPrimitive)?.takeIf(::isId)?.content?.let(ImportOutcome::Imported)

    /** Cookbook's message: a JSON string, or the `msg` or `message` of an object; `null` when there is none. */
    private fun message(body: String): String? {
        val element = parseElement(body)
        val message = (element as? JsonObject)?.let { it["msg"] ?: it["message"] } ?: element
        return (message as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf(String::isNotEmpty)
    }
}
