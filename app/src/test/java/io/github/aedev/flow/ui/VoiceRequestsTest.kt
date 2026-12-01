package io.github.aedev.flow.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceRequestsTest {
    @Test
    fun `play from search starts the top result`() {
        assertEquals(VoiceRequest("lofi beats", play = true), VoiceRequests.of("android.media.action.MEDIA_PLAY_FROM_SEARCH", "  lofi beats "))
    }

    @Test
    fun `search actions show the results`() {
        assertEquals(VoiceRequest("cats", play = false), VoiceRequests.of("android.intent.action.SEARCH", "cats"))
        assertEquals(VoiceRequest("cats", play = false), VoiceRequests.of(VoiceRequests.ACTION_GOOGLE_SEARCH, "cats"))
    }

    @Test
    fun `no words or another action is not a voice request`() {
        assertNull(VoiceRequests.of("android.media.action.MEDIA_PLAY_FROM_SEARCH", " "))
        assertNull(VoiceRequests.of("android.media.action.MEDIA_PLAY_FROM_SEARCH", null))
        assertNull(VoiceRequests.of("android.intent.action.VIEW", "cats"))
    }
}
