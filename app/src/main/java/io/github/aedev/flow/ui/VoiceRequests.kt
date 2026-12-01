package io.github.aedev.flow.ui

import android.app.SearchManager
import android.content.Intent
import android.provider.MediaStore

/**
 * A request the Google Assistant (or any voice or search app) sends GFlow by name: "Play lo-fi
 * on GFlow" arrives as [MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH], "Search cats on GFlow"
 * as [Intent.ACTION_SEARCH] or Google's own search action. [play] asks for the top result to start
 * at once; otherwise the results are shown.
 */
internal data class VoiceRequest(
    val query: String,
    val play: Boolean,
)

internal object VoiceRequests {
    /** The search action Google Search and the Assistant send to apps that declare it. */
    const val ACTION_GOOGLE_SEARCH = "com.google.android.gms.actions.SEARCH_ACTION"

    /**
     * The voice request [action] with [query] makes, or null when it is not one. A play request
     * with no words ("Play GFlow") is null too: it just opens the app.
     */
    fun of(
        action: String?,
        query: String?,
    ): VoiceRequest? {
        val words = query?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return when (action) {
            MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH -> VoiceRequest(words, play = true)
            Intent.ACTION_SEARCH, ACTION_GOOGLE_SEARCH -> VoiceRequest(words, play = false)
            else -> null
        }
    }

    fun of(intent: Intent): VoiceRequest? = of(intent.action, intent.getStringExtra(SearchManager.QUERY))
}
