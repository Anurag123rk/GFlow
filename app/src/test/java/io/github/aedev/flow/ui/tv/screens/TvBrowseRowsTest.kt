package io.github.aedev.flow.ui.tv.screens

import io.github.aedev.flow.data.model.Video
import org.junit.Assert.assertEquals
import org.junit.Test

class TvBrowseRowsTest {
    private fun video(
        id: String,
        timestamp: Long,
        isShort: Boolean = false,
    ) = Video(
        id = id,
        title = id,
        channelName = "",
        channelId = "",
        thumbnailUrl = "",
        duration = 0,
        viewCount = 0,
        uploadDate = "",
        timestamp = timestamp,
        isShort = isShort,
    )

    @Test
    fun `subscription row shows the newest regular uploads first, once each`() {
        val row =
            latestSubscriptionUploads(
                listOf(video("old", 1), video("short", 9, isShort = true), video("new", 5), video("new", 5), video("", 7)),
            )
        assertEquals(listOf("new", "old"), row.map { it.id })
    }

    @Test
    fun `subscription row is capped`() {
        val row = latestSubscriptionUploads((1..50).map { video("v$it", it.toLong()) })
        assertEquals(ROW_MAX, row.size)
        assertEquals("v50", row.first().id)
    }
}
