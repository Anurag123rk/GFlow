package io.github.aedev.flow.innertube.pages

import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import io.github.aedev.flow.innertube.pages.renderer.FeedItemOwner
import io.github.aedev.flow.innertube.pages.renderer.distinctKey
import io.github.aedev.flow.innertube.pages.renderer.toFeedItem
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** One page of a signed-in browse feed: the account's home or its subscribed channels. */
data class AccountBrowsePage(
    val items: List<FeedItem>,
    val continuation: String?,
)

/**
 * Every item the page lists, wherever its shelf put it.
 *
 * The home grid, its shelves and the channel list nest their items at different depths and move
 * them around between site versions, so instead of following one path this walks the whole
 * response and hands every array entry to the shared [toFeedItem] parsers. An entry that parses is
 * not searched further, so a video's own badges and menus are never mistaken for items.
 */
internal fun JsonElement.toAccountBrowsePage(): AccountBrowsePage {
    val items = mutableListOf<FeedItem>()
    var continuation: String? = null

    fun walk(node: JsonElement?) {
        when (node) {
            is JsonArray -> {
                node.forEach { entry ->
                    val item = entry.toFeedItem(FeedItemOwner())
                    if (item != null) items += item else walk(entry)
                }
            }

            is JsonObject -> {
                // Only the list's own "more" entry pages it; the chip bar carries tokens of its own.
                val more = node["continuationItemRenderer"].objectOrNull()
                if (more != null) {
                    if (continuation == null) continuation = more.findContinuationToken()
                    return
                }
                node.values.forEach(::walk)
            }

            else -> {
                Unit
            }
        }
    }

    walk(this)
    return AccountBrowsePage(items.distinctBy { it.distinctKey() }, continuation)
}

private fun JsonElement?.findContinuationToken(): String? =
    when (this) {
        is JsonObject -> {
            this["continuationCommand"]
                .objectOrNull()
                ?.get("token")
                .stringOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: values.firstNotNullOfOrNull { it.findContinuationToken() }
        }

        is JsonArray -> {
            firstNotNullOfOrNull { it.findContinuationToken() }
        }

        else -> {
            null
        }
    }
