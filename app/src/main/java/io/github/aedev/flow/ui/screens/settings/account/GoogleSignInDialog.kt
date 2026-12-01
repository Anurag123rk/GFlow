package io.github.aedev.flow.ui.screens.settings.account

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.YouTubeAccountManager
import org.json.JSONTokener

/**
 * Google's own sign-in page in a WebView. Flow never sees the password: it waits until Google
 * redirects back to youtube.com, then reads the youtube.com session cookie and the account's
 * dataSyncId from the page's ytcfg and hands both to [onSignedIn].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GoogleSignInDialog(
    onSignedIn: (cookie: String, dataSyncId: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val signedIn by rememberUpdatedState(onSignedIn)
    var loading by remember { mutableStateOf(true) }
    var finishing by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            if (finishing) {
                                stringResource(R.string.youtube_account_signing_in)
                            } else {
                                stringResource(R.string.youtube_account_sign_in)
                            },
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.youtube_account_close))
                        }
                    },
                )
            },
            containerColor = MaterialTheme.colorScheme.surface,
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (loading || finishing) LinearProgressIndicator(Modifier.fillMaxWidth())
                Box(Modifier.fillMaxSize()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { context ->
                            createSignInWebView(
                                context = context,
                                onLoading = { loading = it },
                                onSession = { cookie, dataSyncId ->
                                    if (!finishing) {
                                        finishing = true
                                        signedIn(cookie, dataSyncId)
                                    }
                                },
                            )
                        },
                        onRelease = { webView ->
                            webView.stopLoading()
                            webView.destroy()
                        },
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createSignInWebView(
    context: Context,
    onLoading: (Boolean) -> Unit,
    onSession: (cookie: String, dataSyncId: String?) -> Unit,
): WebView =
    WebView(context).apply {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        webViewClient =
            object : WebViewClient() {
                override fun onPageStarted(
                    view: WebView,
                    url: String?,
                    favicon: Bitmap?,
                ) {
                    onLoading(true)
                }

                override fun onPageFinished(
                    view: WebView,
                    url: String?,
                ) {
                    onLoading(false)
                    if (!isYouTubeHost(url)) return
                    val cookie = CookieManager.getInstance().getCookie(YOUTUBE_ORIGIN) ?: return
                    if (!YouTubeAccountManager.isSignedInCookie(cookie)) return
                    CookieManager.getInstance().flush()
                    view.evaluateJavascript(DATA_SYNC_ID_SCRIPT) { raw ->
                        onSession(cookie, parseDataSyncId(raw))
                    }
                }

                // Google's sign-in flow and youtube.com stay in this WebView; nothing else is opened.
                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest,
                ): Boolean {
                    val scheme = request.url.scheme
                    return scheme != "https" && scheme != "http"
                }
            }
        loadUrl(SIGN_IN_URL)
    }

private fun isYouTubeHost(url: String?): Boolean {
    val host = url?.let { Uri.parse(it).host } ?: return false
    return host == "youtube.com" || host.endsWith(".youtube.com")
}

/** ytcfg's DATASYNC_ID is "<channel identity>||<user>"; the first part is what InnerTube sends as onBehalfOfUser. */
private fun parseDataSyncId(raw: String?): String? =
    runCatching { JSONTokener(raw ?: return null).nextValue() as? String }
        .getOrNull()
        ?.substringBefore("||")
        ?.takeIf { it.isNotBlank() }

private const val YOUTUBE_ORIGIN = "https://www.youtube.com"

private const val SIGN_IN_URL =
    "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true" +
        "&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26app%3Dm%26next%3Dhttps%253A%252F%252Fwww.youtube.com%252F"

private const val DATA_SYNC_ID_SCRIPT =
    "(function(){try{return (window.ytcfg&&ytcfg.get('DATASYNC_ID'))||'';}catch(e){return '';}})()"
