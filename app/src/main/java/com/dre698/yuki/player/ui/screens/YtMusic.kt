@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.dre698.yuki.player.ui.screens

import com.dre698.yuki.player.ui.components.LocalBackBlocked
import com.dre698.yuki.player.ui.components.predictiveShrink
import com.dre698.yuki.player.ui.components.rememberBackProgress
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButtonDefaults
import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.dre698.yuki.player.yuki
import com.dre698.yuki.player.yt.YtTracks
import com.dre698.yuki.player.i18n.tr

private const val LOGIN_URL =
    "https://accounts.google.com/ServiceLogin?ltmpl=music&service=youtube&passive=true" +
        "&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26next%3Dhttps%253A%252F%252Fmusic.youtube.com%252F"

private const val WEBVIEW_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

@Composable
internal fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { content() }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun YtPlaylistScreen(
    id: String,
    title: String,
    currentId: Long?,
    isPlaying: Boolean,
    actions: LibraryActions,
    bottomPadding: Dp,
    /** The music videos of an artist: tapping a row opens the picture. */
    video: Boolean,
    onBack: () -> Unit,
) {
    val app = LocalContext.current.yuki
    val yt = app.yt
    var reload by remember { mutableIntStateOf(0) }
    val result by produceState<Result<YtTracks>?>(null, id, reload) {
        value = null
        value = runCatching { yt.songs(id) }
    }
    val r = result
    if (r != null && r.isSuccess) {
        val tracks = r.getOrThrow()
        val songs = tracks.songs
        var info = "${songs.size} ${tr("songs")}"
        if (tracks.unavailable > 0) info += " · ${tracks.unavailable} ${tr("unavailable")}"
        if (tracks.duplicate > 0) info += " · ${tracks.duplicate} ${tr("duplicate")}"
        DetailScreen(
            title, info, songs, currentId, isPlaying, actions, bottomPadding, onBack,
            onRowClick = if (video) { song -> VideoRequest.song = song } else null,
            extraActions = {
                FilledTonalIconButton(shapes = IconButtonDefaults.shapes(), onClick = { app.downloads.enqueueAll(songs, title) }) {
                    Icon(Icons.Rounded.Download, tr("Download all"))
                }
            },
        )
    } else {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(shapes = IconButtonDefaults.shapes(), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Back")) }
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Centered {
                if (r == null) {
                    LoadingIndicator()
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(tr("Couldn't load this playlist.") + "\n${r.exceptionOrNull()?.message.orEmpty()}")
                        Spacer(Modifier.size(12.dp))
                        FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { reload++ }) { Text(tr("Retry")) }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YtLoginScreen(onDone: () -> Unit) {
    val yt = LocalContext.current.yuki.yt
    val back = rememberBackProgress(!LocalBackBlocked.current, onDone)
    Column(Modifier.fillMaxSize().predictiveShrink(back).statusBarsPadding()) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = onDone) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Back")) }
            Text(tr("Sign in"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        AndroidView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    // Google refuses sign-in from the default WebView user agent ("wv").
                    settings.userAgentString = WEBVIEW_UA
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (url != null && url.startsWith("https://music.youtube.com")) {
                                val cookie = CookieManager.getInstance().getCookie("https://music.youtube.com")
                                if (cookie != null && yt.auth.save(cookie)) onDone()
                            }
                        }
                    }
                    loadUrl(LOGIN_URL)
                }
            },
            onRelease = { it.destroy() },
        )
    }
}
