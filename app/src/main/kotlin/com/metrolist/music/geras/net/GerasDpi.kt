package com.metrolist.music.geras.net

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory

/**
 * "Bypass throttling without VPN": a tiny HTTP CONNECT proxy on 127.0.0.1 that only this app
 * uses. It forwards traffic untouched except for the very first TLS message (ClientHello),
 * which carries the site name in clear text. That message is cut into two TLS records right
 * inside the host name and sent as several TCP segments, so DPI boxes that look for
 * "googlevideo.com" in one packet do not recognise it. No server, no VPN, nothing leaves the
 * phone except the normal connections. Same idea as ByeDPI / zapret.
 */
object GerasDpi {
    private var prefs: SharedPreferences? = null
    @Volatile private var server: ServerSocket? = null
    private var nativeDirectory: String? = null
    private var connectivity: android.net.ConnectivityManager? = null
    @Volatile private var lastNetwork: android.net.Network? = null

    private val pool = Executors.newCachedThreadPool(
        ThreadFactory { r -> Thread(r, "geras-dpi").apply { isDaemon = true } },
    )

    fun init(context: Context) {
        if (prefs == null) {
            nativeDirectory = context.applicationInfo.nativeLibraryDir
            connectivity = context.applicationContext.getSystemService(android.net.ConnectivityManager::class.java)
            prefs = context.applicationContext.getSharedPreferences("geras_net", Context.MODE_PRIVATE)
        }
    }

    /** 0 = direct, 1 = built-in bypass (no VPN), 2 = the user's own HTTP/SOCKS5 proxy. */
    var mode: Int
        get() = prefs?.let { p -> if (p.contains("mode")) p.getInt("mode", 0) else if (p.getBoolean("dpi", false)) 1 else 0 } ?: 0
        set(v) {
            retryAt.clear()
            prefs?.edit()?.putInt("mode", v)?.apply()
            preferred.clear()
            if (v != 1) ByeDpiEngine.stop()
        }

    /** Kept for older callers: true when any proxying is on. */
    var enabled: Boolean
        get() = mode != 0
        set(v) {
            mode = if (v) 1 else 0
        }

    /** The user's own proxy. type 0 = HTTP, 1 = SOCKS5. */
    data class Custom(val type: Int, val host: String, val port: Int, val user: String, val pass: String) {
        val valid get() = host.isNotBlank() && port in 1..65535
    }

    var custom: Custom
        get() = prefs?.let { p ->
            Custom(p.getInt("px_type", 1), p.getString("px_host", "").orEmpty(), p.getInt("px_port", 1080), p.getString("px_user", "").orEmpty(), p.getString("px_pass", "").orEmpty())
        } ?: Custom(1, "", 1080, "", "")
        set(c) {
            prefs?.edit()?.putInt("px_type", c.type)?.putString("px_host", c.host.trim())?.putInt("px_port", c.port)
                ?.putString("px_user", c.user)?.putString("px_pass", c.pass)?.apply()
        }

    /** Which services go through the proxy: "yt", "sc", "other". */
    fun service(key: String): Boolean = prefs?.getBoolean("svc_$key", true) ?: true

    fun setService(key: String, on: Boolean) {
        prefs?.edit()?.putBoolean("svc_$key", on)?.apply()
        if (key == "yt" && !on) ByeDpiEngine.stop()
    }

    val publicMusicApi: Boolean get() = mode == 1 && method == AUTO && service("yt")

    private val ytHosts = listOf("youtube.com", "googlevideo.com", "ytimg.com", "ggpht.com", "googleapis.com", "youtu.be", "googleusercontent.com", "google.com")
    private val scHosts = listOf("soundcloud.com", "sndcdn.com", "soundcloud.cloud")

    internal fun serviceOf(host: String): String {
        val h = host.lowercase()
        fun under(list: List<String>) = list.any { h == it || h.endsWith(".$it") }
        return when {
            under(ytHosts) -> "yt"
            under(scHosts) -> "sc"
            else -> "other"
        }
    }

    /**
     * AUTO prefers SNI case on supported hosts and keeps legacy routing for the rest.
     * 0 = disorder: the first piece is sent with TTL 1 so it dies on the way and is resent later,
     *     the filter sees the pieces out of order (the strongest, like ByeDPI --disorder);
     * 1 = TLS record split + TCP split; 2 = TCP split only.
     */
    const val AUTO = 3
    const val DNS_CASE = 4
    private const val MULTI_SPLIT = 5
    private const val MEDIA_DISORDER = 6
    private const val BYEDPI = 7

    fun useDnsCase(host: String): Boolean {
        if (mode != 1 || (method != AUTO && method != DNS_CASE)) return false
        val group = serviceOf(host)
        if (!service(group)) return false
        return group == "sc" || YouTubeSegments.supports(host)
    }

    private val retryAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val preferred = java.util.concurrent.ConcurrentHashMap<String, Int>()

    var method: Int
        get() = prefs?.getInt("method2", AUTO) ?: AUTO
        set(v) {
            retryAt.clear()
            prefs?.edit()?.putInt("method2", v)?.apply()
            preferred.clear()
            if (v != AUTO) ByeDpiEngine.stop()
        }

    /**
     * Installs a global ProxySelector, so every OkHttp/Ktor/HttpURLConnection client in the
     * process goes through the bypass while it is on, and directly while it is off. Switching
     * takes effect for new connections immediately, no restart.
     */
    fun install() {
        val previous = java.net.ProxySelector.getDefault()
        if (previous is Selector) return
        java.net.ProxySelector.setDefault(Selector(previous))
    }

    private class Selector(private val fallback: java.net.ProxySelector?) : java.net.ProxySelector() {
        override fun select(uri: java.net.URI?): MutableList<Proxy> {
            val host = uri?.host.orEmpty()
            val local = host == "localhost" || host.startsWith("127.") || host == "::1"
            val scheme = uri?.scheme?.lowercase()
            if (useDnsCase(host) && (method == DNS_CASE || !YouTubeSegments.supports(host))) {
                return fallback?.select(uri) ?: mutableListOf(Proxy.NO_PROXY)
            }
            if (!local && (scheme == "https" || scheme == "http" || scheme == "socket") && service(serviceOf(host))) proxy?.let { return mutableListOf(it) }
            return fallback?.select(uri) ?: mutableListOf(Proxy.NO_PROXY)
        }

        override fun connectFailed(uri: java.net.URI?, sa: java.net.SocketAddress?, ioe: java.io.IOException?) {
            fallback?.connectFailed(uri, sa, ioe)
        }
    }

    /** The proxy to give HTTP clients, or null when the bypass is off. Starts it on first use. */
    val proxy: Proxy?
        get() {
            val m = mode
            if (m == 0 || (m == 2 && !custom.valid)) return null
            val s = server ?: synchronized(this) { server ?: start() } ?: return null
            return Proxy(Proxy.Type.HTTP, InetSocketAddress(InetAddress.getByName("127.0.0.1"), s.localPort))
        }

    private fun start(): ServerSocket? = runCatching {
        val ss = ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"))
        server = ss
        Thread({
            while (!ss.isClosed) {
                val client = runCatching { ss.accept() }.getOrNull() ?: continue
                pool.execute { handle(client) }
            }
        }, "geras-dpi-accept").apply { isDaemon = true }.start()
        ss
    }.getOrNull()

    private fun BufferedInputStream.peekByte(): Int {
        mark(1)
        val byte = read()
        reset()
        return byte
    }

    private fun handle(client: Socket) {
        var upstream: Socket? = null
        try {
            client.tcpNoDelay = true
            client.soTimeout = 15_000
            val input = BufferedInputStream(client.getInputStream())
            val head = readHead(input) ?: return
            val firstLine = head.substringBefore("\r\n")
            val parts = firstLine.split(' ')
            if (parts.size < 3) return
            val out = client.getOutputStream()
            if (parts[0].equals("CONNECT", true)) {
                val host = parts[1].substringBeforeLast(':')
                val port = parts[1].substringAfterLast(':').toIntOrNull() ?: 443
                val network = connectivity?.activeNetwork
                if (network != lastNetwork) {
                    preferred.clear()
                    retryAt.clear()
                    lastNetwork = network
                }
                if (mode == 1 && method == AUTO && android.os.SystemClock.elapsedRealtime() < (retryAt[host] ?: 0L)) return
                val native = if (mode == 1 && method == AUTO && service("yt") && port == 443 &&
                    YouTubeSegments.supports(host) && (preferred[host] ?: BYEDPI) == BYEDPI
                ) {
                    nativeDirectory?.let { ByeDpiEngine.endpoint(it) }?.let {
                        runCatching { viaSocks(it, host, port) }.getOrNull()
                    }
                } else null
                upstream = native ?: connect(host, port)
                out.write("HTTP/1.1 200 Connection established\r\n\r\n".toByteArray())
                out.flush()
                val strategy = method
                if (mode == 1 && input.peekByte() == 0x16) {
                    val header = ByteArray(5)
                    val stream = java.io.DataInputStream(input)
                    stream.readFully(header)
                    val length = ((header[3].toInt() and 255) shl 8) or (header[4].toInt() and 255)
                    require(length in 1..16384)
                    val first = header.copyOf(5 + length)
                    stream.readFully(first, 5, length)
                    val service = serviceOf(host)
                    // Retry only a complete ClientHello, before forwarding any application data.
                    val complete = length >= 4 && first[5].toInt() == 1 && first[6].toInt() == 0 &&
                        (((first[7].toInt() and 255) shl 8) or (first[8].toInt() and 255)) == length - 4
                    val auto = strategy == AUTO && service == "yt" && complete
                    val music = host == "music.youtube.com" || host == "www.youtube.com" || host == "youtubei.googleapis.com"
                    val segmented = auto && YouTubeSegments.supports(host)
                    val media = host == "m.youtube.com" || host.endsWith(".googlevideo.com") || host.endsWith(".c.youtube.com")
                    val cached = preferred[host]?.takeUnless { it == BYEDPI }
                    val fallback = if (segmented && media) listOfNotNull(cached, MEDIA_DISORDER, MULTI_SPLIT, DNS_CASE, 1).distinct()
                        else if (segmented) listOfNotNull(cached, MULTI_SPLIT, MEDIA_DISORDER, DNS_CASE, 1, 0).distinct()
                        else if (auto) listOfNotNull(preferred[host], 1, 2, 0).distinct()
                        else listOf(if (strategy == AUTO) 2 else strategy)
                    val choices = if (native != null) listOf(BYEDPI) + fallback else fallback
                    for ((index, choice) in choices.withIndex()) {
                        if (index > 0) {
                            if (mode != 1 || method != AUTO) return
                            upstream?.close()
                            upstream = try {
                                connect(host, port)
                            } catch (_: java.io.IOException) {
                                if (index == choices.lastIndex) return
                                continue
                            }
                        }
                        val socket = checkNotNull(upstream)
                        sendDesync(socket, socket.getOutputStream(), first, host, choice)
                        if (!auto) break
                        socket.soTimeout = 1900
                        val response = try {
                            socket.getInputStream().read()
                        } catch (_: java.io.IOException) { -1 }
                        if (response < 0) {
                            socket.close()
                            if (index == choices.lastIndex) {
                                if (music) retryAt[host] = android.os.SystemClock.elapsedRealtime() + 15_000L
                                return
                            }
                            continue
                        }
                        socket.soTimeout = 0
                        if (response == 0x16 && segmented) {
                            if (choice == BYEDPI && media) android.util.Log.i("GerasDpi", "ByeDPI media connected")
                            if (preferred.size >= 128) preferred.clear()
                            preferred[host] = choice
                        }
                        out.write(response)
                        out.flush()
                        break
                    }
                }
                client.soTimeout = 0
                pipe(input, out, checkNotNull(upstream), client)
            } else {
                // Plain HTTP through the proxy: rewrite the absolute URL to a path and forward.
                val url = java.net.URI(parts[1])
                val port = if (url.port > 0) url.port else 80
                upstream = connect(url.host, port)
                val path = (url.rawPath ?: "/").ifEmpty { "/" } + (url.rawQuery?.let { "?$it" } ?: "")
                val rest = head.substringAfter("\r\n")
                val up = upstream.getOutputStream()
                up.write("${parts[0]} $path ${parts[2]}\r\n$rest".toByteArray())
                up.flush()
                client.soTimeout = 0
                pipe(input, out, upstream, client)
            }
        } catch (_: Exception) {
        } finally {
            runCatching { client.close() }
            runCatching { upstream?.close() }
        }
    }

    /** Test hook: lets unit tests reach the network through their own gateway. */
    @Volatile internal var upstreamConnector: ((String, Int) -> Socket)? = null

    private fun connect(host: String, port: Int): Socket {
        upstreamConnector?.let { return it(host, port) }
        val c = custom
        if (mode == 2 && c.valid) return if (c.type == 0) viaHttp(c, host, port) else viaSocks(c, host, port)
        return Socket(Proxy.NO_PROXY).apply {
            tcpNoDelay = true
            connect(InetSocketAddress(host, port), 12_000)
            soTimeout = 0
        }
    }

    private fun rawTo(c: Custom): Socket = Socket(Proxy.NO_PROXY).apply {
        tcpNoDelay = true
        connect(InetSocketAddress(c.host, c.port), 12_000)
        soTimeout = 15_000
    }

    /** CONNECT through the user's HTTP proxy, with Basic auth when a login is set. */
    internal fun viaHttp(c: Custom, host: String, port: Int): Socket {
        val s = rawTo(c)
        try {
            val auth = if (c.user.isNotEmpty()) {
                "Proxy-Authorization: Basic " + android.util.Base64.encodeToString("${c.user}:${c.pass}".toByteArray(), android.util.Base64.NO_WRAP) + "\r\n"
            } else ""
            s.getOutputStream().apply {
                write("CONNECT $host:$port HTTP/1.1\r\nHost: $host:$port\r\n$auth\r\n".toByteArray())
                flush()
            }
            val head = readHead(s.getInputStream()) ?: error("proxy closed")
            val code = head.substringBefore("\r\n").split(' ').getOrNull(1)?.toIntOrNull()
            if (code != 200) error("proxy answered $code")
            s.soTimeout = 0
            return s
        } catch (e: Exception) {
            runCatching { s.close() }
            throw e
        }
    }

    /** SOCKS5 with optional username/password (RFC 1928/1929); the proxy resolves the name. */
    internal fun viaSocks(c: Custom, host: String, port: Int): Socket {
        val s = rawTo(c)
        try {
            val out = s.getOutputStream()
            val inp = java.io.DataInputStream(s.getInputStream())
            val withAuth = c.user.isNotEmpty()
            out.write(if (withAuth) byteArrayOf(5, 2, 0, 2) else byteArrayOf(5, 1, 0))
            out.flush()
            if (inp.readUnsignedByte() != 5) error("not socks5")
            when (inp.readUnsignedByte()) {
                0 -> Unit
                2 -> {
                    val u = c.user.toByteArray()
                    val p = c.pass.toByteArray()
                    out.write(byteArrayOf(1, u.size.toByte()) + u + byteArrayOf(p.size.toByte()) + p)
                    out.flush()
                    inp.readUnsignedByte()
                    if (inp.readUnsignedByte() != 0) error("socks login rejected")
                }
                else -> error("socks auth not accepted")
            }
            val h = host.toByteArray()
            out.write(byteArrayOf(5, 1, 0, 3, h.size.toByte()) + h + byteArrayOf((port shr 8).toByte(), port.toByte()))
            out.flush()
            if (inp.readUnsignedByte() != 5) error("bad socks reply")
            val rep = inp.readUnsignedByte()
            if (rep != 0) error("socks connect failed $rep")
            inp.readUnsignedByte()
            val skip = when (inp.readUnsignedByte()) {
                1 -> 4
                4 -> 16
                3 -> inp.readUnsignedByte()
                else -> error("bad socks address")
            }
            inp.readFully(ByteArray(skip + 2))
            s.soTimeout = 0
            return s
        } catch (e: Exception) {
            runCatching { s.close() }
            throw e
        }
    }

    /**
     * Checks the current setting the way the app will use it: one request to YouTube and one to
     * SoundCloud. Returns milliseconds per service, or null when that one failed.
     */
    private val diagnosticClient by lazy {
        okhttp3.OkHttpClient.Builder()
            .apply { com.metrolist.innertube.GerasTransport.configure(this) }
            .connectionPool(okhttp3.ConnectionPool(0, 1, java.util.concurrent.TimeUnit.SECONDS))
            .callTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    suspend fun check(): Map<String, Long?> = coroutineScope {
        listOf(
            "yt" to "https://music.youtube.com/",
            "web" to "https://www.youtube.com/generate_204",
            "sc" to "https://soundcloud.com/robots.txt",
        ).map { (key, url) ->
            async(Dispatchers.IO) { key to latency(key, url) }
        }.awaitAll().toMap()
    }

    private fun latency(key: String, url: String): Long? =
        runCatching {
            val t0 = System.nanoTime()
            val request = okhttp3.Request.Builder().url(url).build()
            diagnosticClient.newCall(request).execute().use {
                check(if (key == "web") it.code == 204 else it.isSuccessful)
            }
            (System.nanoTime() - t0) / 1_000_000
        }.getOrNull()

    private fun readHead(input: InputStream): String? {
        val sb = StringBuilder()
        while (sb.length < 16 * 1024) {
            val c = input.read()
            if (c < 0) return null
            sb.append(c.toChar())
            if (sb.endsWith("\r\n\r\n")) return sb.toString()
        }
        return null
    }

    /** Copy both ways until either side closes. */
    private fun pipe(clientIn: InputStream, clientOut: OutputStream, upstream: Socket, client: Socket) {
        val upIn = upstream.getInputStream()
        val upOut = upstream.getOutputStream()
        val back = pool.submit {
            runCatching {
                val b = ByteArray(32 * 1024)
                while (true) {
                    val n = upIn.read(b)
                    if (n < 0) break
                    clientOut.write(b, 0, n)
                    clientOut.flush()
                }
            }
            runCatching { client.shutdownOutput() }
        }
        runCatching {
            val b = ByteArray(32 * 1024)
            while (true) {
                val n = clientIn.read(b)
                if (n < 0) break
                upOut.write(b, 0, n)
                upOut.flush()
            }
        }
        runCatching { upstream.shutdownOutput() }
        runCatching { back.get(15, java.util.concurrent.TimeUnit.SECONDS) }
    }

    /** Index of the SNI host name bytes inside the ClientHello, or -1. */
    private fun sniOffset(data: ByteArray, host: String): Int {
        val h = host.lowercase().toByteArray()
        if (h.isEmpty()) return -1
        outer@ for (i in 5..data.size - h.size) {
            for (k in h.indices) {
                val value = data[i + k].toInt()
                val lower = if (value in 65..90) value + 32 else value
                if (lower != h[k].toInt()) continue@outer
            }
            return i
        }
        return -1
    }

    private fun sendDesync(socket: Socket, out: OutputStream, data: ByteArray, host: String, method: Int) {
        if (method == DNS_CASE || method == BYEDPI) {
            out.write(data)
            out.flush()
            return
        }
        val sni = sniOffset(data, host)
        if (method == MEDIA_DISORDER) {
            val end = YouTubeSegments.mediaCut(host, sni, data.size)
            if (end != null && disorder(socket, out, data, end, media = true)) return
        }
        if (method == MULTI_SPLIT) {
            var from = 0
            for (end in YouTubeSegments.offsets(host, sni, data.size)) {
                writeSeg(out, data, from, end - from)
                from = end
            }
            out.write(data, from, data.size - from)
            out.flush()
            return
        }
        val cut = if (sni > 5) sni + minOf(2, host.length / 2) else 6
        if (method == 0 && disorder(socket, out, data, cut)) return
        val payload: ByteArray = if (method == 1) splitRecord(data, cut) ?: data else data
        val tcpCut = cut
        // Segment 1: one byte. Segment 2: up to the middle of the host name. Segment 3: the rest.
        writeSeg(out, payload, 0, 1)
        writeSeg(out, payload, 1, tcpCut.coerceIn(2, payload.size) - 1)
        if (tcpCut < payload.size) writeSeg(out, payload, tcpCut, payload.size - tcpCut)
    }

    private fun writeSeg(out: OutputStream, b: ByteArray, off: Int, len: Int) {
        if (len <= 0) return
        out.write(b, off, len)
        out.flush()
        // A short pause keeps the kernel from merging the pieces back into one packet.
        Thread.sleep(3)
    }

    /**
     * Disorder: the head of the ClientHello (up to the middle of the host name) leaves with
     * TTL 1 and is dropped by the first router; the tail goes out normally. The phone's TCP stack
     * then retransmits the head with the normal TTL, so the server gets everything, while the
     * filter on the way only ever saw the tail first. Needs no root: TTL is a plain socket option.
     */
    private fun disorder(socket: Socket, out: OutputStream, data: ByteArray, cut: Int, media: Boolean = false): Boolean {
        val pfd = runCatching { android.os.ParcelFileDescriptor.fromSocket(socket) }.getOrNull() ?: return false
        var started = false
        return try {
            val fd = pfd.fileDescriptor
            val v6 = socket.inetAddress is java.net.Inet6Address
            fun ttl(v: Int) {
                if (v6) {
                    android.system.Os.setsockoptInt(fd, android.system.OsConstants.IPPROTO_IPV6, android.system.OsConstants.IPV6_UNICAST_HOPS, v)
                } else {
                    android.system.Os.setsockoptInt(fd, android.system.OsConstants.IPPROTO_IP, IP_TTL, v)
                }
            }
            val payload = if (media) data else splitRecord(data, cut) ?: data
            ttl(1)
            started = true
            if (media) {
                out.write(payload, 0, 1)
                out.write(payload, 1, cut - 1)
            } else out.write(payload, 0, cut)
            out.flush()
            if (!media) Thread.sleep(5)
            ttl(64)
            out.write(payload, cut, payload.size - cut)
            out.flush()
            true
        } catch (e: Exception) {
            if (started) throw e
            false
        } finally {
            runCatching { pfd.close() }
        }
    }

    private const val IP_TTL = 2

    /** Splits the first TLS record into two records at [cut] (an offset in [data]). */
    private fun splitRecord(data: ByteArray, cut: Int): ByteArray? {
        if (data.size < 6) return null
        val recLen = ((data[3].toInt() and 0xff) shl 8) or (data[4].toInt() and 0xff)
        val recEnd = 5 + recLen
        if (recEnd > data.size || cut <= 5 || cut >= recEnd) return null
        val firstLen = cut - 5
        val secondLen = recLen - firstLen
        val out = ByteArray(data.size + 5)
        // Record 1: header + first part of the handshake.
        out[0] = data[0]; out[1] = data[1]; out[2] = data[2]
        out[3] = (firstLen shr 8).toByte(); out[4] = firstLen.toByte()
        System.arraycopy(data, 5, out, 5, firstLen)
        // Record 2: header + the rest, then anything that followed the original record.
        val h2 = 5 + firstLen
        out[h2] = data[0]; out[h2 + 1] = data[1]; out[h2 + 2] = data[2]
        out[h2 + 3] = (secondLen shr 8).toByte(); out[h2 + 4] = secondLen.toByte()
        System.arraycopy(data, cut, out, h2 + 5, data.size - cut)
        return out
    }
}
