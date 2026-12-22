package com.metrolist.music.geras.audio

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import com.metrolist.music.LocalPlayerConnection
import com.metrolist.music.R
import com.metrolist.music.extensions.toMediaItem
import com.metrolist.music.geras.ui.gerasBounce
import com.metrolist.music.models.MediaMetadata
import com.metrolist.music.playback.queues.ListQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private const val DOCUMENTS = "geras_audio_documents"

// Keep document paths out of media IDs, history and network requests.
internal fun deviceAudioUri(context: Context, id: String): Uri? =
    context.getSharedPreferences(DOCUMENTS, Context.MODE_PRIVATE).getString(id, null)
        ?.toUri()?.takeIf { it.scheme == "content" }

private fun readAudio(context: Context, uri: Uri): MediaMetadata? = runCatching {
    require(uri.scheme == "content")
    val resolver = context.contentResolver
    val reader = MediaMetadataRetriever()
    try {
        reader.setDataSource(context, uri)
        require(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes")
        val title = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            ?: resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0)?.substringBeforeLast('.') else null
            }
        val artist = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
        val duration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        val id = "device:" + UUID.nameUUIDFromBytes(uri.toString().toByteArray())
        runCatching { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        context.getSharedPreferences(DOCUMENTS, Context.MODE_PRIVATE).edit().putString(id, uri.toString()).apply()
        MediaMetadata(
            id = id,
            title = title ?: context.getString(R.string.songs),
            artists = listOfNotNull(artist?.let { MediaMetadata.Artist(null, it) }),
            duration = duration?.div(1000)?.toInt() ?: -1,
        )
    } finally {
        reader.release()
    }
}.getOrNull()

@Composable
fun DeviceAudioButton() {
    val player = LocalPlayerConnection.current ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { documents ->
        if (documents.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val tracks = withContext(Dispatchers.IO) {
                documents.distinct().mapNotNull { readAudio(context, it)?.toMediaItem() }
            }
            if (tracks.isNotEmpty()) player.playQueue(ListQueue(context.getString(R.string.songs), tracks))
            if (tracks.size < documents.size) Toast.makeText(context, R.string.error_file_read, Toast.LENGTH_SHORT).show()
        }
    }
    IconButton(onClick = { open.launch(arrayOf("audio/*")) }, modifier = Modifier.gerasBounce()) {
        Icon(painterResource(R.drawable.music_note), stringResource(R.string.open), tint = MaterialTheme.colorScheme.onSurface)
    }
}
