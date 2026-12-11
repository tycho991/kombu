package io.github.tycho991.kombu.caldavclient

import at.bitfire.dav4jvm.Property
import at.bitfire.dav4jvm.PropertyFactory
import at.bitfire.dav4jvm.PropertyRegistry
import org.xmlpull.v1.XmlPullParser

/*
 * The two Nextcloud properties Kombu reads about sharing (design D1 of shared-list-names). dav4jvm does not know them,
 * so their parsers are registered with it once, before the first discovery.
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
 * The accounts and groups an own collection is shared with (`oc:invite`), counted by their `oc:user` entries; Nextcloud
 * lists groups as `oc:user` too. Public links are not in it.
 */
internal data class Invite(val sharees: Int) : Property {
    object Factory : PropertyFactory {
        override fun getName(): Property.Name = NAME

        override fun create(parser: XmlPullParser): Invite {
            val depth = parser.depth
            var sharees = 0
            var event = parser.eventType
            while (!(event == XmlPullParser.END_TAG && parser.depth == depth)) {
                val isSharee = event == XmlPullParser.START_TAG && parser.depth == depth + 1 &&
                    parser.namespace == OWNCLOUD && parser.name == "user"
                if (isSharee) sharees++
                event = parser.next()
            }
            return Invite(sharees)
        }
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

private const val NEXTCLOUD = "http://nextcloud.com/ns"
private const val OWNCLOUD = "http://owncloud.org/ns"
