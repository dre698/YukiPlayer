@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.dre698.yuki.player.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dre698.yuki.player.yuki
import com.dre698.yuki.player.yt.HomeItem
import com.dre698.yuki.player.yt.YtKind
import com.dre698.yuki.player.yt.YtMore
import com.dre698.yuki.player.yt.YtRef

/** All of an artist's albums, or all singles and EPs, as a grid of covers. */
@Composable
fun YtReleasesScreen(
    id: String,
    params: String?,
    title: String,
    bottomPadding: Dp,
    onOpen: (YtRef) -> Unit,
    onBack: () -> Unit,
) {
    val app = LocalContext.current.yuki
    var reload by remember { mutableIntStateOf(0) }
    val result by produceState<Result<List<HomeItem.Collection>>?>(null, id, params, reload) {
        value = null
        value = runCatching { app.yt.releases(YtMore(id, params)) }
    }
    val releases = result?.getOrNull()
    if (releases == null) {
        PageStatus(title, failed = result != null, error = result?.exceptionOrNull()?.message.orEmpty(), onRetry = { reload++ }, onBack = onBack)
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = bottomPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
            PageHeader(title, onBack)
        }
        items(releases, key = { it.id }) { release ->
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .clickable { onOpen(YtRef(YtKind.ALBUM, release.id, release.title)) },
            ) {
                UrlArt(release.thumb, release.title, Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(20.dp))
                Text(
                    release.title,
                    modifier = Modifier.padding(start = 6.dp, top = 8.dp, end = 6.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    release.subtitle,
                    modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
