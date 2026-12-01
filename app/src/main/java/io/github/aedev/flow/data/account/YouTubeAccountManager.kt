package io.github.aedev.flow.data.account

import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebStorage
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.utils.parseCookieString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Signs the InnerTube client in and out of a Google account.
 *
 * Signing in hands [YouTube] the session cookie (sent with SAPISIDHASH auth) and the account's
 * dataSyncId. With [YouTubeAccount.personalize] on, browse and main-site requests carry the login
 * too, so home, search, related videos, likes, library and history are the account's own, like the
 * official app. With it off, only actions that need an account (like, subscribe, playlists) use it.
 */
@Singleton
class YouTubeAccountManager
    @Inject
    constructor(
        private val store: YouTubeAccountStore,
        private val sync: YouTubeAccountSync,
    ) {
        val account: StateFlow<YouTubeAccount?> = store.account

        /** Puts the stored account back on the client; called once at startup, off the main thread. */
        fun restore() {
            runCatching { store.load() }
                .onFailure { Log.w(TAG, "YouTube account restore failed", it) }
                .getOrNull()
                ?.let(::apply)
        }

        /**
         * Finishes a sign-in from the cookies the login page left behind. Fails without changing
         * anything when the cookies are not a signed-in YouTube session.
         */
        suspend fun signIn(
            cookie: String,
            dataSyncId: String?,
        ): Result<YouTubeAccount> =
            withContext(Dispatchers.IO) {
                if (!isSignedInCookie(cookie)) {
                    return@withContext Result.failure(IllegalStateException("No YouTube session in the sign-in cookies"))
                }
                val previous = store.account.value
                val pending =
                    YouTubeAccount(
                        cookie = cookie,
                        dataSyncId = dataSyncId?.takeIf { it.isNotBlank() },
                        name = null,
                        email = null,
                        channelHandle = null,
                        thumbnailUrl = null,
                        personalize = previous?.personalize ?: true,
                    )
                apply(pending)
                YouTube
                    .accountInfo()
                    .map { info ->
                        pending
                            .copy(
                                name = info.name,
                                email = info.email,
                                channelHandle = info.channelHandle,
                                thumbnailUrl = info.thumbnailUrl,
                            ).also(store::save)
                    }.onFailure {
                        Log.w(TAG, "Account menu failed after sign-in", it)
                        if (previous != null) apply(previous) else detach()
                    }
            }

        /** Re-reads the name and avatar, e.g. after the user renamed the channel. */
        suspend fun refresh(): Result<YouTubeAccount> =
            withContext(Dispatchers.IO) {
                val current = store.account.value ?: return@withContext Result.failure(IllegalStateException("Not signed in"))
                YouTube.accountInfo().map { info ->
                    current
                        .copy(
                            name = info.name,
                            email = info.email,
                            channelHandle = info.channelHandle,
                            thumbnailUrl = info.thumbnailUrl,
                        ).also(store::save)
                }
            }

        suspend fun setPersonalize(enabled: Boolean) =
            withContext(Dispatchers.IO) {
                val current = store.account.value ?: return@withContext
                val updated = current.copy(personalize = enabled)
                store.save(updated)
                apply(updated)
            }

        /** Forgets the account here and drops the WebView's Google cookies so the next sign-in starts clean. */
        suspend fun signOut() {
            withContext(Dispatchers.IO) {
                store.clear()
                sync.clear()
                detach()
            }
            withContext(Dispatchers.Main) {
                clearWebViewSession()
            }
        }

        private fun apply(account: YouTubeAccount) {
            YouTube.cookie = account.cookie
            YouTube.dataSyncId = account.dataSyncId
            YouTube.useLoginForBrowse = account.personalize
            YouTube.useLoginForWeb = account.personalize
        }

        private fun detach() {
            YouTube.cookie = null
            YouTube.dataSyncId = null
            YouTube.useLoginForBrowse = false
            YouTube.useLoginForWeb = false
        }

        private suspend fun clearWebViewSession() {
            runCatching {
                suspendCancellableCoroutine { cont ->
                    CookieManager.getInstance().removeAllCookies { cont.resume(Unit) }
                }
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
            }.onFailure { Log.w(TAG, "Could not clear the sign-in WebView", it) }
        }

        companion object {
            private const val TAG = "YouTubeAccountManager"

            /** A signed-in youtube.com session always carries SAPISID, which SAPISIDHASH auth is built from. */
            fun isSignedInCookie(cookie: String?): Boolean = cookie != null && "SAPISID" in parseCookieString(cookie)
        }
    }
