package io.github.aedev.flow.data.account

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.local.AccountHistoryHook
import io.github.aedev.flow.data.local.ViewHistory
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps watch history the same everywhere the account is used.
 *
 * Out: every video watched in GFlow past [ViewHistory.ACCOUNT_REPORT_AFTER_MS] is added to the
 * account's YouTube history, so it shows in the official YouTube app and on every other device.
 * In: the account's YouTube history (watched on another phone, a TV, or the official app) is added to
 * GFlow's history. Deep GFlow, and turning history saving off, stop both directions.
 */
@Singleton
class YouTubeHistorySync
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val store: YouTubeAccountStore,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val importMutex = Mutex()
        private val reportedAt = ConcurrentHashMap<String, Long>()

        /** Starts listening for real playbacks; called once at startup. */
        fun attach() {
            AccountHistoryHook.onWatched = ::onWatched
        }

        private fun onWatched(videoId: String) {
            val account = store.account.value ?: return
            if (!account.syncHistory) return
            val now = System.currentTimeMillis()
            val last = reportedAt[videoId]
            if (last != null && now - last < REPORT_AGAIN_AFTER_MS) return
            reportedAt[videoId] = now
            scope.launch {
                YouTube
                    .reportWatched(videoId)
                    .onFailure {
                        Log.w(TAG, "Could not add $videoId to YouTube history", it)
                        // Let the next progress save try again.
                        reportedAt.remove(videoId, now)
                    }
            }
        }

        /** Adds the account's recent YouTube history to GFlow's; returns how many videos were new here. */
        suspend fun importHistory(): Result<Int> =
            withContext(Dispatchers.IO) {
                importMutex.withLock {
                    runCatching {
                        val account = store.account.value ?: error("Not signed in")
                        if (!account.syncHistory) return@runCatching 0
                        val videos = fetchAccountHistory()
                        val added = ViewHistory.getInstance(context).importFromAccount(videos)
                        store.markHistorySynced(System.currentTimeMillis())
                        added
                    }.onFailure { Log.w(TAG, "History import failed", it) }
                }
            }

        /** Imports when the last import is older than [IMPORT_INTERVAL_MS]; called at startup. */
        suspend fun importHistoryIfStale() {
            val account = store.account.value ?: return
            if (!account.syncHistory) return
            if (System.currentTimeMillis() - store.historySyncedAt() < IMPORT_INTERVAL_MS) return
            importHistory()
        }

        private suspend fun fetchAccountHistory(): List<Video> {
            val videos = mutableListOf<Video>()
            var continuation: String? = null
            for (page in 0 until HISTORY_PAGES) {
                val result = YouTube.accountBrowse(YouTube.ACCOUNT_HISTORY, continuation).getOrThrow()
                videos += result.items.historyVideos()
                continuation = result.continuation ?: break
            }
            return videos.distinctBy { it.id }
        }

        private companion object {
            const val TAG = "YouTubeHistorySync"
            const val HISTORY_PAGES = 3
            const val REPORT_AGAIN_AFTER_MS = 6L * 60L * 60L * 1000L
            const val IMPORT_INTERVAL_MS = 30L * 60L * 1000L
        }
    }

/** Every watched video and Short the history page lists, in its order (newest first). */
internal fun List<FeedItem>.historyVideos(): List<Video> =
    mapNotNull {
        when (it) {
            is FeedItem.VideoItem -> it.video
            is FeedItem.ShortItem -> it.video.copy(isShort = true)
            else -> null
        }
    }.filter { it.id.isNotBlank() }
