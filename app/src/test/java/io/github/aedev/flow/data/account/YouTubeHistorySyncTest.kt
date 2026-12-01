package io.github.aedev.flow.data.account

import io.github.aedev.flow.data.model.Channel
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import org.junit.Assert.assertEquals
import org.junit.Test

class YouTubeHistorySyncTest {
    private fun video(id: String) = Video(id = id, title = id, channelName = "", channelId = "", thumbnailUrl = "", duration = 0, viewCount = 0, uploadDate = "")

    @Test
    fun `history keeps videos and shorts in the page's order and drops everything else`() {
        val items =
            listOf(
                FeedItem.VideoItem(video("v1")),
                FeedItem.RelatedChannelItem(Channel(id = "UC1", name = "c", thumbnailUrl = "", subscriberCount = 0)),
                FeedItem.ShortItem(video("s1")),
                FeedItem.VideoItem(video("")),
                FeedItem.VideoItem(video("v2")),
            )
        val history = items.historyVideos()
        assertEquals(listOf("v1", "s1", "v2"), history.map { it.id })
        assertEquals(listOf(false, true, false), history.map { it.isShort })
    }

    @Test
    fun `account avatars are asked for at profile-photo size`() {
        assertEquals(
            "https://yt3.ggpht.com/abc=s256-c-k-c0x00ffffff-no-rj",
            YouTubeAccountManager.largeAvatarUrl("https://yt3.ggpht.com/abc=s88-c-k-c0x00ffffff-no-rj"),
        )
        assertEquals("https://yt3.ggpht.com/abc=s256", YouTubeAccountManager.largeAvatarUrl("//yt3.ggpht.com/abc=s48"))
        assertEquals("https://example.com/a.png", YouTubeAccountManager.largeAvatarUrl("https://example.com/a.png"))
    }
}
