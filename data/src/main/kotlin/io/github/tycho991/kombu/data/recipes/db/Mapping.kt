package io.github.tycho991.kombu.data.recipes.db

import io.github.tycho991.kombu.cookbookclient.RemoteRecipe
import io.github.tycho991.kombu.data.recipes.LocalRecipe
import io.github.tycho991.kombu.data.recipes.SyncProblem

internal fun RecipeEntity.toModel(): LocalRecipe = LocalRecipe(
    localId = localId,
    remoteId = remoteId,
    base = baseJson?.let(::parseStored),
    baseModified = baseModified,
    local = localJson?.let(::parseStored),
    state = state,
    conflict = conflict,
    server = serverJson?.let(::parseStored),
    serverModified = serverModified,
    uploadError = uploadError,
    imageState = imageState,
    localChangeAt = localChangeAt,
)

/** The row for [recipe]; the extracted columns come from the version the app shows. */
internal fun LocalRecipe.toEntity(): RecipeEntity {
    val shown = shown
    return RecipeEntity(
        localId = localId,
        remoteId = remoteId,
        baseJson = base?.encode(),
        baseHash = baseHash,
        baseModified = baseModified,
        localJson = local?.encode(),
        state = state,
        conflict = conflict,
        serverJson = server?.encode(),
        serverModified = serverModified,
        uploadError = uploadError,
        name = shown?.name.orEmpty(),
        category = shown?.category,
        keywords = shown?.keywords.orEmpty().joinToString(","),
        imageState = imageState,
        localChangeAt = localChangeAt,
    )
}

/** Kombu wrote this text itself from a JSON object, so it always parses. */
private fun parseStored(text: String): RemoteRecipe = checkNotNull(
    RemoteRecipe.parse(text),
) { "Stored recipe is not a JSON object" }

internal fun SyncStatusEntity.problemOrNull(): SyncProblem? = problem?.let { storedProblem(it, problemDetail) }

internal fun SyncStatusEntity.withProblem(problem: SyncProblem): SyncStatusEntity {
    val (kind, detail) = problem.toStored()
    return copy(
        problem = kind,
        problemDetail = detail,
        credentialsRejected = credentialsRejected || problem == SyncProblem.CredentialsRejected,
    )
}

/** The problem stored as [kind] with [detail]; recipes and tasks store problems the same way. */
internal fun storedProblem(kind: ProblemKind, detail: String?): SyncProblem = when (kind) {
    ProblemKind.OFFLINE -> SyncProblem.Offline
    ProblemKind.SERVER_ERROR -> SyncProblem.ServerError(detail?.toIntOrNull() ?: 0)
    ProblemKind.CREDENTIALS_REJECTED -> SyncProblem.CredentialsRejected
    ProblemKind.COOKBOOK_MISSING -> SyncProblem.CookbookMissing
    ProblemKind.COOKBOOK_TOO_OLD -> SyncProblem.CookbookTooOld(detail.orEmpty())
}

/** The stored kind and detail of [this] problem. */
internal fun SyncProblem.toStored(): Pair<ProblemKind, String?> = when (this) {
    SyncProblem.Offline -> ProblemKind.OFFLINE to null
    is SyncProblem.ServerError -> ProblemKind.SERVER_ERROR to statusCode.toString()
    SyncProblem.CredentialsRejected -> ProblemKind.CREDENTIALS_REJECTED to null
    SyncProblem.CookbookMissing -> ProblemKind.COOKBOOK_MISSING to null
    is SyncProblem.CookbookTooOld -> ProblemKind.COOKBOOK_TOO_OLD to version
}
