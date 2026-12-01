package io.github.aedev.flow.ui.screens.home

import io.github.aedev.flow.data.model.Video
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeAccountBlendTest {
    private fun videos(vararg ids: String) = ids.map { Video(id = it, title = it, channelName = "", channelId = "", thumbnailUrl = "", duration = 0, viewCount = 0, uploadDate = "") }

    private fun List<Video>.ids() = map { it.id }

    @Test
    fun `signed out leaves the gflow mix untouched`() {
        val flow = videos("f1", "f2")
        assertEquals(flow, blendAccountRecommendations(emptyList(), flow))
    }

    @Test
    fun `two youtube picks lead each gflow pick`() {
        val blended = blendAccountRecommendations(videos("a1", "a2", "a3", "a4"), videos("f1", "f2"))
        assertEquals(listOf("a1", "a2", "f1", "a3", "a4", "f2"), blended.ids())
    }

    @Test
    fun `the longer list fills the tail`() {
        assertEquals(listOf("a1", "f1", "f2", "f3"), blendAccountRecommendations(videos("a1"), videos("f1", "f2", "f3")).ids())
        assertEquals(listOf("a1", "a2", "f1", "a3"), blendAccountRecommendations(videos("a1", "a2", "a3"), videos("f1")).ids())
    }

    @Test
    fun `a video both lists picked appears once, at its first place`() {
        val blended = blendAccountRecommendations(videos("a1", "x", "a2"), videos("x", "f1"))
        assertEquals(listOf("a1", "x", "f1", "a2"), blended.ids())
    }

    @Test
    fun `only youtube picks still make a feed`() {
        assertEquals(listOf("a1", "a2"), blendAccountRecommendations(videos("a1", "a2", "a1"), emptyList()).ids())
    }
}
