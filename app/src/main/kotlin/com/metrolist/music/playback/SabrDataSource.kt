package com.metrolist.music.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.metrolist.innertube.YouTube
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrAudioStream
import com.metrolist.innertubex.sabr.SabrBootstrap
import com.metrolist.innertubex.sabr.SabrChunk
import java.io.EOFException
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** Bridges the library's ordered audio fragments to Media3's synchronous byte-range reader. */
@UnstableApi
@OptIn(ExperimentalSabrApi::class)
internal class SabrDataSource : BaseDataSource(true) {
    class Factory(private val http: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = object : DataSource {
            private val direct = http.createDataSource()
            private val segmented = SabrDataSource()
            private var source: DataSource = direct

            override fun addTransferListener(listener: TransferListener) {
                direct.addTransferListener(listener)
                segmented.addTransferListener(listener)
            }

            override fun open(dataSpec: DataSpec): Long {
                source = if (dataSpec.customData is SabrBootstrap) segmented else direct
                return source.open(dataSpec)
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int) = source.read(buffer, offset, length)
            override fun getUri() = source.uri
            override fun getResponseHeaders() = source.responseHeaders
            override fun close() = source.close()
        }
    }

    private var producer: Job? = null
    private var chunks: Channel<SabrChunk>? = null
    private var current: SabrChunk? = null
    private var location: Uri? = null
    private var position = 0L
    private var remaining = 0L

    override fun getUri() = location

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val bootstrap = dataSpec.customData as SabrBootstrap
        position = dataSpec.position
        val available = bootstrap.contentLengthBytes?.takeIf { it > 0 }?.minus(position)
        if (available != null && available < 0) throw EOFException("Seek past audio end")
        remaining = when {
            dataSpec.length == C.LENGTH_UNSET.toLong() -> available ?: C.LENGTH_UNSET.toLong()
            available == null -> dataSpec.length
            else -> minOf(available, dataSpec.length)
        }
        val queue = Channel<SabrChunk>(2)
        chunks = queue
        location = dataSpec.uri
        producer = CoroutineScope(Dispatchers.IO).launch {
            try {
                val client = YouTube.extractionTransport().httpClient
                SabrAudioStream(client, bootstrap).chunks().collect { chunk ->
                    if (chunk.endRangeExclusive > dataSpec.position) queue.send(chunk)
                }
                queue.close()
            } catch (e: Exception) {
                queue.close(e)
            }
        }
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val queue = checkNotNull(chunks)
        while (true) {
            val chunk = current ?: try {
                runBlocking { withTimeout(30_000) { queue.receiveCatching() } }.getOrThrowIfFailed()
            } catch (e: Exception) {
                throw IOException("SABR audio read failed", e)
            }
            if (chunk == null) {
                if (remaining > 0) throw EOFException("Incomplete SABR audio")
                return C.RESULT_END_OF_INPUT
            }
            if (chunk.startRange > position) throw IOException("Gap in SABR audio at $position")
            if (chunk.endRangeExclusive <= position) {
                current = null
                continue
            }
            val start = (position - chunk.startRange).toInt()
            val limit = if (remaining < 0) length else minOf(length.toLong(), remaining).toInt()
            val count = minOf(limit, chunk.data.size - start)
            chunk.data.copyInto(buffer, offset, start, start + count)
            position += count
            if (remaining > 0) remaining -= count
            current = chunk.takeIf { position < it.endRangeExclusive }
            bytesTransferred(count)
            return count
        }
    }

    private fun kotlinx.coroutines.channels.ChannelResult<SabrChunk>.getOrThrowIfFailed(): SabrChunk? {
        exceptionOrNull()?.let { throw it }
        return getOrNull()
    }

    override fun close() {
        producer?.cancel()
        producer = null
        chunks?.cancel()
        chunks = null
        current = null
        if (location != null) {
            location = null
            transferEnded()
        }
    }
}
