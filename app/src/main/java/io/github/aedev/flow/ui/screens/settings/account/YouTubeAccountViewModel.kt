package io.github.aedev.flow.ui.screens.settings.account

import android.content.Context
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.YouTubeAccount
import io.github.aedev.flow.data.account.YouTubeAccountManager
import io.github.aedev.flow.data.account.YouTubeAccountSync
import io.github.aedev.flow.data.account.YouTubeHistorySync
import io.github.aedev.flow.ui.screens.settings.SettingsViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
internal class YouTubeAccountViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val manager: YouTubeAccountManager,
        private val sync: YouTubeAccountSync,
        private val historySync: YouTubeHistorySync,
    ) : SettingsViewModel() {
        val account: StateFlow<YouTubeAccount?> = manager.account

        private val _working = MutableStateFlow(false)
        val working: StateFlow<Boolean> = _working.asStateFlow()

        private val _syncing = MutableStateFlow(false)
        val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

        private val _messages = Channel<String>(Channel.BUFFERED)
        val messages: Flow<String> = _messages.receiveAsFlow()

        /** Called by the sign-in page once Google has handed back a youtube.com session. */
        fun completeSignIn(
            cookie: String,
            dataSyncId: String?,
        ) {
            if (_working.value) return
            _working.value = true
            viewModelScope.launch {
                manager
                    .signIn(cookie, dataSyncId)
                    .onSuccess { account ->
                        val label = account.name ?: account.email ?: context.getString(R.string.youtube_account_signed_in)
                        _messages.send(context.getString(R.string.youtube_account_sign_in_done, label))
                        runSubscriptionSync()
                    }.onFailure { _messages.send(context.getString(R.string.youtube_account_sign_in_failed)) }
                _working.value = false
            }
        }

        fun syncSubscriptions() {
            if (_working.value) return
            _working.value = true
            viewModelScope.launch {
                runSubscriptionSync()
                _working.value = false
            }
        }

        private suspend fun runSubscriptionSync() {
            _syncing.value = true
            historySync
                .importHistory()
                .onSuccess { added ->
                    if (added > 0) {
                        _messages.send(context.resources.getQuantityString(R.plurals.youtube_account_history_synced, added, added))
                    }
                }.onFailure { _messages.send(context.getString(R.string.youtube_account_history_failed)) }
            sync
                .syncSubscriptions()
                .onSuccess { result ->
                    _messages.send(
                        context.resources.getQuantityString(
                            R.plurals.youtube_account_subscriptions_synced,
                            result.added,
                            result.added,
                            result.onYouTube,
                        ),
                    )
                }.onFailure { _messages.send(context.getString(R.string.youtube_account_subscriptions_failed)) }
            _syncing.value = false
        }

        fun refresh() {
            if (_working.value) return
            _working.value = true
            viewModelScope.launch {
                manager.refresh().onFailure { _messages.send(context.getString(R.string.youtube_account_refresh_failed)) }
                _working.value = false
            }
        }

        fun setPersonalize(enabled: Boolean) = write { manager.setPersonalize(enabled) }

        fun setSyncHistory(enabled: Boolean) = write { manager.setSyncHistory(enabled) }

        fun signOut() = write { manager.signOut() }
    }
