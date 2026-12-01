package io.github.aedev.flow.ui.screens.settings.index

import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.settings.SettingEntry
import io.github.aedev.flow.ui.components.settings.SettingsDestination

internal object YouTubeAccountIndex {
    private val page = SettingsDestination.YOUTUBE_ACCOUNT

    private fun entry(
        key: String,
        title: Int,
        summary: Int? = null,
    ) = SettingEntry(
        key = "youtube_account.$key",
        title = title,
        summary = summary,
        keywords = R.string.youtube_account_keywords,
        section = R.string.youtube_account_title,
        destination = page,
    )

    val signIn = entry("sign_in", R.string.youtube_account_sign_in, R.string.youtube_account_sign_in_summary)
    val personalize = entry("personalize", R.string.youtube_account_personalize, R.string.youtube_account_personalize_summary)
    val syncHistory = entry("sync_history", R.string.youtube_account_sync_history, R.string.youtube_account_sync_history_summary)
    val syncSubscriptions =
        entry("sync_subscriptions", R.string.youtube_account_sync_subscriptions, R.string.youtube_account_sync_subscriptions_summary)
    val refresh = entry("refresh", R.string.youtube_account_refresh)
    val signOut = entry("sign_out", R.string.youtube_account_sign_out)

    val all = listOf(signIn, personalize, syncHistory, syncSubscriptions, refresh, signOut)
}
