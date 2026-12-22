package com.metrolist.music.geras.ui

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.exoplayer.offline.Download
import com.metrolist.music.LocalDatabase
import com.metrolist.music.LocalDownloadUtil
import com.metrolist.music.LocalPlayerConnection
import com.metrolist.music.R
import com.metrolist.music.constants.SongSortType
import com.metrolist.music.utils.rememberPreference
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map

internal val SmartOfflineKey = booleanPreferencesKey("gerasSmartOffline")

internal fun offlineSelection(liked: Sequence<Pair<String, Boolean>>): List<String> =
    liked.filter { (id, local) -> !local && id.isNotBlank() && !id.startsWith("sc:") }
        .map { it.first }.distinct().take(10).toList()

@Composable
internal fun SmartOffline() {
    val enabled by rememberPreference(SmartOfflineKey, false)
    if (!enabled) return
    val context = LocalContext.current
    val database = LocalDatabase.current
    val downloads = LocalDownloadUtil.current
    val network = remember(context) { context.getSystemService(ConnectivityManager::class.java) } ?: return
    fun eligible(): Boolean {
        val caps = network.getNetworkCapabilities(network.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
    var online by remember { mutableStateOf(eligible()) }
    DisposableEffect(network) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(n: Network, caps: NetworkCapabilities) { online = eligible() }
            override fun onLost(n: Network) { online = eligible() }
        }
        network.registerDefaultNetworkCallback(callback)
        onDispose { network.unregisterNetworkCallback(callback) }
    }
    if (!online) return
    LaunchedEffect(database, downloads) {
        database.likedSongs(SongSortType.CREATE_DATE, descending = true)
            .map { songs ->
                offlineSelection(songs.asSequence().map { it.song.id to it.song.isLocal })
            }
            .distinctUntilChanged()
            .collectLatest { ids ->
                for (id in ids) {
                    if (!eligible() || context.filesDir.usableSpace < 512L * 1024 * 1024) break
                    if (downloads.downloads.value[id] == null) {
                        downloads.download(id)
                        delay(500)
                    }
                }
            }
    }
}

@Composable
internal fun BoxScope.GerasIsland(openPlayer: () -> Unit) {
    val connection = LocalPlayerConnection.current ?: return
    val metadata by connection.mediaMetadata.collectAsStateWithLifecycle()
    val util = LocalDownloadUtil.current
    val downloads by util.downloads.collectAsStateWithLifecycle()
    var previous by remember { mutableStateOf(metadata?.id) }
    var announcement by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableIntStateOf(-1) }
    val active = remember(downloads) {
        downloads.values.firstOrNull { it.state == Download.STATE_DOWNLOADING || it.state == Download.STATE_QUEUED }
    }
    val id = active?.request?.id
    LaunchedEffect(metadata?.id) {
        val changed = previous != null && previous != metadata?.id
        previous = metadata?.id
        announcement = if (changed) metadata?.title else null
        delay(1900)
        announcement = null
    }
    LaunchedEffect(id) {
        progress = -1
        if (id != null) {
            while (true) {
                progress = util.downloadManager.currentDownloads.firstOrNull { it.request.id == id }
                    ?.percentDownloaded?.toInt() ?: -1
                delay(700)
            }
        }
    }
    var dismissed by remember(id) { mutableStateOf(false) }
    val title = if (active != null && !dismissed) {
        val name = active.request.data.decodeToString().ifBlank { stringResource(R.string.downloading) }
        if (progress in 0..100) "$progress%  $name" else name
    } else announcement
    AnimatedVisibility(
        visible = title != null,
        modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 6.dp),
        enter = fadeIn() + scaleIn(spring(.72f, 520f), initialScale = .65f) + slideInVertically { -it },
        exit = fadeOut() + scaleOut(targetScale = .8f),
    ) {
        Row(
            Modifier.widthIn(max = 260.dp).height(44.dp).gerasBounce()
                .gerasPanel(Color(0xFC070910), CircleShape)
                .clickable {
                    if (active != null && !dismissed) dismissed = true else openPlayer()
                    announcement = null
                }.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val icon = if (active != null && !dismissed) R.drawable.offline else R.drawable.geras_wave
            Icon(painterResource(icon), null, tint = Color(0xFF96E4FF), modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(title.orEmpty(), color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
