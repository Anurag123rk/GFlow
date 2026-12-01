package io.github.aedev.flow.data.account

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeAccountManagerTest {
    @Test
    fun `a youtube session with SAPISID counts as signed in`() {
        assertTrue(YouTubeAccountManager.isSignedInCookie("VISITOR_INFO1_LIVE=abc; SAPISID=xyz/123; SID=s"))
    }

    @Test
    fun `an anonymous visitor cookie does not`() {
        assertFalse(YouTubeAccountManager.isSignedInCookie("VISITOR_INFO1_LIVE=abc; YSC=def"))
        assertFalse(YouTubeAccountManager.isSignedInCookie("__Secure-3PAPISID=only-the-secure-one"))
        assertFalse(YouTubeAccountManager.isSignedInCookie(""))
        assertFalse(YouTubeAccountManager.isSignedInCookie(null))
    }
}
