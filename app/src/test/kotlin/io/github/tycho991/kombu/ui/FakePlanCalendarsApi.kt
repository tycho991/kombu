package io.github.tycho991.kombu.ui

import io.github.tycho991.kombu.caldavclient.DescriptionResult
import io.github.tycho991.kombu.caldavclient.EventCalendar
import io.github.tycho991.kombu.data.meals.PlanCalendarsApi
import io.github.tycho991.kombu.nextcloudauth.NextcloudError
import io.github.tycho991.kombu.nextcloudauth.NextcloudResult
import okhttp3.HttpUrl.Companion.toHttpUrl

/** The account's event calendars on a pretend server, which tests change and take offline. */
class FakePlanCalendarsApi : PlanCalendarsApi {
    val remote = mutableListOf<EventCalendar>()
    var online = true
    val created = mutableListOf<String>()
    val descriptions = mutableListOf<String>()

    /** A calendar at `calendars/alex/<path>/`, as Nextcloud names own and shared calendars. */
    fun add(
        path: String,
        name: String?,
        owned: Boolean = true,
        writable: Boolean = true,
        description: String? = null,
        color: Int? = null,
        ownerName: String? = null,
        sharedByMe: Boolean = false,
    ): EventCalendar = EventCalendar(
        "https://cloud.example.org/remote.php/dav/calendars/alex/$path/".toHttpUrl(),
        name,
        color,
        description,
        "ctag",
        writable,
        owned,
        ownerName,
        sharedByMe,
    ).also { remote += it }

    override suspend fun calendars(): NextcloudResult<List<EventCalendar>> =
        if (online) NextcloudResult.Success(remote.toList()) else offline()

    override suspend fun createCalendar(name: String, color: String?): NextcloudResult<EventCalendar> = if (online) {
        created += name
        NextcloudResult.Success(add(name.lowercase(), name))
    } else {
        offline()
    }

    override suspend fun setDescription(calendar: EventCalendar, text: String): NextcloudResult<DescriptionResult> =
        when {
            !online -> offline()

            !calendar.owned -> NextcloudResult.Success(DescriptionResult.NotOwner)

            else -> {
                descriptions += text
                val index = remote.indexOfFirst { it.href == calendar.href }
                if (index >= 0) remote[index] = remote[index].copy(description = text)
                NextcloudResult.Success(DescriptionResult.Written)
            }
        }

    private fun offline() = NextcloudResult.Failure(NextcloudError.Unreachable)
}
