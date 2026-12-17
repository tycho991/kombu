package io.github.tycho991.kombu.caldavclient

import at.bitfire.dav4jvm.Property
import at.bitfire.dav4jvm.PropertyFactory
import at.bitfire.dav4jvm.PropertyRegistry
import org.xmlpull.v1.XmlPullParser

/*
 * The two Nextcloud properties Kombu reads about sharing (design D1 of shared-list-names, design D1 of list-sharing).
 * dav4jvm does not know them, so their parsers are registered with it once, before the first request.
 */

/** Nextcloud's display name of a collection's owner (`nc:owner-displayname`), or `null` when it is empty. */
internal data class OwnerDisplayName(val name: String?) : Property {
    object Factory : PropertyFactory {
        override fun getName(): Property.Name = NAME

        override fun create(parser: XmlPullParser): OwnerDisplayName =
            OwnerDisplayName(parser.nextText().trim().ifEmpty { null })
    }

    companion object {
        val NAME = Property.Name(NEXTCLOUD, "owner-displayname")
    }
}

/**
 * The accounts and groups an own collection is shared with (`oc:invite`), one entry per `oc:user`; Nextcloud lists
 * groups as `oc:user` too. Public links are not in it.
 */
internal data class Invite(val entries: List<Entry>) : Property {
    /**
     * One share: the principal address as Nextcloud writes it, such as `principal:principals/users/kim`, the
     * sharee's display name if the server reports it, and whether the share allows writing (`oc:read-write`).
     */
    data class Entry(val href: String, val commonName: String?, val readWrite: Boolean)

    object Factory : PropertyFactory {
        override fun getName(): Property.Name = NAME

        override fun create(parser: XmlPullParser): Invite {
            val depth = parser.depth
            val entries = mutableListOf<Entry>()
            var entry: EntryReader? = null
            var event = parser.eventType
            while (!(event == XmlPullParser.END_TAG && parser.depth == depth)) {
                if (event == XmlPullParser.START_TAG) {
                    if (parser.depth == depth + 1 && parser.isOwnCloud("user")) entry = EntryReader()
                    entry?.read(parser)
                } else if (event == XmlPullParser.END_TAG && parser.depth == depth + 1) {
                    entry?.entry()?.let(entries::add)
                    entry = null
                }
                event = parser.next()
            }
            return Invite(entries)
        }
    }

    /** Collects the parts of one `oc:user` as the parser passes its elements. */
    private class EntryReader {
        private var href: String? = null
        private var commonName: String? = null
        private var readWrite = false

        fun read(parser: XmlPullParser) {
            when {
                parser.namespace == DAV && parser.name == "href" -> href = parser.nextText().trim()
                parser.isOwnCloud("common-name") -> commonName = parser.nextText().trim().ifEmpty { null }
                parser.isOwnCloud("read-write") -> readWrite = true
            }
        }

        fun entry(): Entry? = href?.takeIf { it.isNotEmpty() }?.let { Entry(it, commonName, readWrite) }
    }

    companion object {
        val NAME = Property.Name(OWNCLOUD, "invite")
    }
}

/** Registers the parsers of the Nextcloud properties with dav4jvm; later calls do nothing. */
internal object NextcloudProperties {
    private val registered by lazy { PropertyRegistry.register(listOf(OwnerDisplayName.Factory, Invite.Factory)) }

    fun register() = registered
}

private fun XmlPullParser.isOwnCloud(element: String): Boolean = namespace == OWNCLOUD && name == element

private const val DAV = "DAV:"
private const val NEXTCLOUD = "http://nextcloud.com/ns"
private const val OWNCLOUD = "http://owncloud.org/ns"
