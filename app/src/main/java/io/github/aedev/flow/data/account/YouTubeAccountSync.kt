package io.github.aedev.flow.data.account

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.local.ChannelSubscription
import io.github.aedev.flow.data.local.SubscriptionRepository
import io.github.aedev.flow.data.model.Channel
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Brings the signed-in account's YouTube data into GFlow: its subscribed channels go into the local
 * subscription store (so the Subscriptions tab and the subscription lane of Home fill from them),
 * and its YouTube home recommendations are offered to the Home feed.
 */
@Singleton
class YouTubeAccountSync
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val store: YouTubeAccountStore,
    ) {
        private val subscriptionMutex = Mutex()

        @Volatile
        private var cachedHome: CachedHome? = null

        private data class CachedHome(
            val cookie: String,
            val videos: List<Video>,
            val fetchedAt: Long,
        )

        /**
         * Adds every channel the account subscribes to on YouTube that GFlow does not follow yet, and
         * returns how many were added. Channels followed only in GFlow are left alone, and channels
         * already followed keep their notification and feed state.
         */
        suspend fun syncSubscriptions(): Result<SubscriptionSyncResult> =
            withContext(Dispatchers.IO) {
                subscriptionMutex.withLock {
                    runCatching {
                        val channels = fetchSubscribedChannels()
                        val repository = SubscriptionRepository.getInstance(context)
                        val known = repository.getAllSubscriptionIds()
                        val now = System.currentTimeMillis()
                        val added =
                            channels
                                .filter { it.id !in known }
                                // Oldest first, so the account's most recent subscriptions end up on top.
                                .asReversed()
                                .mapIndexed { index, channel -> channel.toSubscription(now + index) }
                        repository.subscribeAll(added)
                        store.markSubscriptionsSynced(now)
                        SubscriptionSyncResult(onYouTube = channels.size, added = added.size)
                    }.onFailure { Log.w(TAG, "Subscription sync failed", it) }
                }
            }

        /** Syncs subscriptions when the last sync is older than a day; called at startup. */
        suspend fun syncSubscriptionsIfStale() {
            val account = store.account.value ?: return
            val last = store.subscriptionsSyncedAt()
            if (account.cookie.isBlank() || System.currentTimeMillis() - last < SUBSCRIPTION_SYNC_INTERVAL_MS) return
            syncSubscriptions()
        }

        /**
         * The videos YouTube recommends this account on its home page, in YouTube's order; empty when
         * signed out, personalisation is off, or the request fails. Cached for a few minutes so a
         * pull-to-refresh right after launch does not fetch it twice.
         */
        suspend fun homeRecommendations(): List<Video> =
            withContext(Dispatchers.IO) {
                val account = store.account.value
                if (account == null || !account.personalize) return@withContext emptyList()
                val now = System.currentTimeMillis()
                cachedHome
                    ?.takeIf { it.cookie == account.cookie && now - it.fetchedAt < HOME_CACHE_MS }
                    ?.let { return@withContext it.videos }
                val videos = mutableListOf<Video>()
                var continuation: String? = null
                for (page in 0 until HOME_PAGES) {
                    val result =
                        YouTube
                            .accountBrowse(YouTube.ACCOUNT_HOME, continuation)
                            .onFailure { Log.w(TAG, "Account home page $page failed", it) }
                            .getOrNull() ?: break
                    videos += result.items.homeVideos()
                    continuation = result.continuation ?: break
                }
                val distinct = videos.distinctBy { it.id }
                if (distinct.isNotEmpty()) cachedHome = CachedHome(account.cookie, distinct, now)
                distinct
            }

        fun clear() {
            cachedHome = null
        }

        private suspend fun fetchSubscribedChannels(): List<Channel> {
            val channels = mutableListOf<Channel>()
            var continuation: String? = null
            for (page in 0 until MAX_CHANNEL_PAGES) {
                val result = YouTube.accountBrowse(YouTube.ACCOUNT_CHANNELS, continuation).getOrThrow()
                channels += result.items.mapNotNull { (it as? FeedItem.RelatedChannelItem)?.channel }
                continuation = result.continuation ?: break
            }
            return channels.filter { it.id.startsWith("UC") }.distinctBy { it.id }
        }

        private fun Channel.toSubscription(subscribedAt: Long) =
            ChannelSubscription(
                channelId = id,
                channelName = name,
                channelThumbnail = thumbnailUrl,
                subscribedAt = subscribedAt,
                isMusic = isMusic,
            )

        private companion object {
            const val TAG = "YouTubeAccountSync"
            const val MAX_CHANNEL_PAGES = 40
            const val HOME_PAGES = 2
            const val HOME_CACHE_MS = 5L * 60L * 1000L
            const val SUBSCRIPTION_SYNC_INTERVAL_MS = 24L * 60L * 60L * 1000L
        }
    }

data class SubscriptionSyncResult(
    val onYouTube: Int,
    val added: Int,
)

/** Regular videos only: the home page's Shorts shelf, playlists and posts stay out of the main grid. */
internal fun List<FeedItem>.homeVideos(): List<Video> =
    mapNotNull { (it as? FeedItem.VideoItem)?.video }
        .filter { it.id.isNotBlank() && !it.isShort }
