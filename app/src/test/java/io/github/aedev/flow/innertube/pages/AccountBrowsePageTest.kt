package io.github.aedev.flow.innertube.pages

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.account.homeVideos
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import kotlinx.serialization.json.Json
import org.junit.Test

class AccountBrowsePageTest {
    private fun resource(name: String) =
        Json.parseToJsonElement(requireNotNull(javaClass.classLoader?.getResourceAsStream(name)).bufferedReader().use { it.readText() })

    @Test
    fun `finds every video in a real youtube response however deep its shelves nest`() {
        val page = resource("search/all_linus_tech_tips.json").toAccountBrowsePage()

        val videos = page.items.homeVideos()
        assertThat(videos).isNotEmpty()
        assertThat(videos.map { it.id }).containsNoDuplicates()
        videos.forEach { video ->
            assertThat(video.id).isNotEmpty()
            assertThat(video.title).isNotEmpty()
            assertThat(video.isShort).isFalse()
        }
    }

    @Test
    fun `reads the subscribed channels list and its next page`() {
        val page = Json.parseToJsonElement(CHANNELS_PAGE).toAccountBrowsePage()

        val channels = page.items.filterIsInstance<FeedItem.RelatedChannelItem>().map { it.channel }
        assertThat(channels.map { it.id }).containsExactly("UCaaaaaaaaaaaaaaaaaaaaaa", "UCbbbbbbbbbbbbbbbbbbbbbb").inOrder()
        assertThat(channels.first().name).isEqualTo("First Channel")
        assertThat(channels.first().thumbnailUrl).contains("yt3.ggpht.com")
        // The chip bar's token is not the list's next page.
        assertThat(page.continuation).isEqualTo("NEXT_PAGE_TOKEN")
    }

    @Test
    fun `a page without a more entry has no continuation`() {
        val page = Json.parseToJsonElement("""{"contents":{"items":[]}}""").toAccountBrowsePage()

        assertThat(page.items).isEmpty()
        assertThat(page.continuation).isNull()
    }

    private companion object {
        val CHANNELS_PAGE =
            """
            {
              "header": {"chipBarViewModel": {"chips": [{"tapCommand": {"continuationCommand": {"token": "CHIP_TOKEN"}}}]}},
              "contents": {"twoColumnBrowseResultsRenderer": {"tabs": [{"tabRenderer": {"content": {"sectionListRenderer": {"contents": [
                {"itemSectionRenderer": {"contents": [{"shelfRenderer": {"content": {"expandedShelfContentsRenderer": {"items": [
                  {"channelRenderer": {"channelId": "UCaaaaaaaaaaaaaaaaaaaaaa", "title": {"simpleText": "First Channel"},
                    "thumbnail": {"thumbnails": [{"url": "//yt3.ggpht.com/first=s88", "width": 88, "height": 88}]}}},
                  {"channelRenderer": {"channelId": "UCbbbbbbbbbbbbbbbbbbbbbb", "title": {"simpleText": "Second Channel"},
                    "thumbnail": {"thumbnails": [{"url": "//yt3.ggpht.com/second=s88", "width": 88, "height": 88}]}}}
                ]}}}}]}},
                {"continuationItemRenderer": {"continuationEndpoint": {"continuationCommand": {"token": "NEXT_PAGE_TOKEN"}}}}
              ]}}}}]}}
            }
            """.trimIndent()
    }
}
