package com.metrolist.music.geras.net

import android.os.SystemClock
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** One local SOCKS endpoint. The packaged process reports its bound port before accepting traffic. */
internal object ByeDpiEngine {
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "geras-byedpi").apply { isDaemon = true } }
    private var child: Process? = null
    private var port = 0
    private var retryAfter = 0L

    @Synchronized
    fun endpoint(directory: String): GerasDpi.Custom? {
        if (SystemClock.elapsedRealtime() < retryAfter) return null
        if (child?.isAlive != true) {
            val binary = File(directory, "libgeras_byedpi.so")
            if (!binary.canExecute()) return null
            var starting: Process? = null
            try {
                val process = ProcessBuilder(
                    binary.absolutePath, "-i", "127.0.0.1", "-U", "-c", "64",
                    "-d", "1", "-d", "-7+se",
                ).redirectError(File("/dev/null")).start()
                starting = process
                val bound = worker.submit<Int> {
                    val value = process.inputStream.bufferedReader().readLine()?.toIntOrNull()
                    require(value != null && value in 1024..65535)
                    value
                }.get(2, TimeUnit.SECONDS)
                port = bound
                child = process
            } catch (error: Exception) {
                // A blocking pipe read can outlive Future.cancel. Closing the writer unblocks it.
                starting?.destroyForcibly()
                if (error is InterruptedException) Thread.currentThread().interrupt()
                retryAfter = SystemClock.elapsedRealtime() + 30_000
                android.util.Log.w("GerasDpi", "ByeDPI unavailable: ${error.javaClass.simpleName}")
                return null
            }
        }
        return GerasDpi.Custom(1, "127.0.0.1", port, "", "")
    }

    @Synchronized
    fun stop() {
        child?.destroy()
        child = null
        port = 0
        retryAfter = 0
    }
}
