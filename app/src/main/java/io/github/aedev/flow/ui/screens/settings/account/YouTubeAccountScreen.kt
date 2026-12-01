package io.github.aedev.flow.ui.screens.settings.account

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.YouTubeAccount
import io.github.aedev.flow.ui.components.settings.SettingsGroupScope
import io.github.aedev.flow.ui.components.settings.SettingsPage
import io.github.aedev.flow.ui.components.settings.nav
import io.github.aedev.flow.ui.components.settings.switch
import io.github.aedev.flow.ui.components.shared.FlowAlertDialog
import io.github.aedev.flow.ui.components.shared.FlowNavRow
import io.github.aedev.flow.ui.screens.settings.index.YouTubeAccountIndex

/** Sign in to YouTube with a Google account, see who is signed in, and sign out. */
@Composable
internal fun YouTubeAccountScreen(
    onBack: (() -> Unit)?,
    highlight: String?,
    viewModel: YouTubeAccountViewModel = hiltViewModel(),
) {
    val account by viewModel.account.collectAsStateWithLifecycle()
    val working by viewModel.working.collectAsStateWithLifecycle()
    val syncing by viewModel.syncing.collectAsStateWithLifecycle()
    val syncingLabel = stringResource(R.string.youtube_account_syncing)
    val snackbarHostState = remember { SnackbarHostState() }
    var showSignIn by rememberSaveable { mutableStateOf(false) }
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(viewModel) { viewModel.messages.collect { snackbarHostState.showSnackbar(it) } }

    SettingsPage(
        title = stringResource(R.string.youtube_account_title),
        onBack = onBack,
        highlight = highlight,
        snackbarHostState = snackbarHostState,
    ) {
        val current = account
        group(key = "youtube_account.account", footer = R.string.youtube_account_footer) {
            if (current == null) {
                nav(
                    YouTubeAccountIndex.signIn,
                    icon = Icons.AutoMirrored.Outlined.Login,
                    enabled = !working,
                    showChevron = false,
                    onClick = { showSignIn = true },
                )
            } else {
                accountRow(current)
            }
        }
        if (current != null) {
            group(key = "youtube_account.options") {
                switch(
                    YouTubeAccountIndex.personalize,
                    current.personalize,
                    viewModel::setPersonalize,
                    icon = Icons.Outlined.AccountCircle,
                )
                switch(
                    YouTubeAccountIndex.syncHistory,
                    current.syncHistory,
                    viewModel::setSyncHistory,
                    icon = Icons.Outlined.History,
                )
                nav(
                    YouTubeAccountIndex.syncSubscriptions,
                    icon = Icons.Outlined.Subscriptions,
                    value = if (syncing) syncingLabel else null,
                    enabled = !working,
                    showChevron = false,
                    onClick = viewModel::syncSubscriptions,
                )
                nav(
                    YouTubeAccountIndex.refresh,
                    icon = Icons.Outlined.Refresh,
                    enabled = !working,
                    showChevron = false,
                    onClick = viewModel::refresh,
                )
                nav(
                    YouTubeAccountIndex.signOut,
                    icon = Icons.AutoMirrored.Outlined.Logout,
                    showChevron = false,
                    onClick = { confirmSignOut = true },
                )
            }
        }
    }

    if (showSignIn) {
        GoogleSignInDialog(
            onSignedIn = { cookie, dataSyncId ->
                showSignIn = false
                viewModel.completeSignIn(cookie, dataSyncId)
            },
            onDismiss = { showSignIn = false },
        )
    }

    if (confirmSignOut) {
        FlowAlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text(stringResource(R.string.youtube_account_sign_out_title)) },
            text = { Text(stringResource(R.string.youtube_account_sign_out_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmSignOut = false
                    viewModel.signOut()
                }) { Text(stringResource(R.string.youtube_account_sign_out)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }) { Text(stringResource(R.string.btn_cancel)) }
            },
        )
    }
}

private fun SettingsGroupScope.accountRow(account: YouTubeAccount) {
    row("youtube_account.current") { shape ->
        val signedIn = stringResource(R.string.youtube_account_signed_in)
        FlowNavRow(
            title = account.name ?: signedIn,
            supportingText = listOfNotNull(account.channelHandle, account.email).joinToString(" · ").ifBlank { signedIn },
            leadingIcon = if (account.thumbnailUrl == null) Icons.Outlined.Person else null,
            leadingContent =
                account.thumbnailUrl?.let { url ->
                    {
                        AsyncImage(
                            model = url,
                            contentDescription = null,
                            modifier = Modifier.size(AVATAR_SIZE).clip(CircleShape),
                        )
                    }
                },
            showChevron = false,
            shape = shape,
            onClick = {},
        )
    }
}

private val AVATAR_SIZE = 40.dp
