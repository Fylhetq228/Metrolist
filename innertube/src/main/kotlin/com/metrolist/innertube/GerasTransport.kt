package com.metrolist.innertube

import okhttp3.OkHttpClient
import java.net.InetAddress
import java.net.Socket
import java.util.Locale
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

object GerasTransport {
    @Volatile var useDnsCase: (String) -> Boolean = { false }

    private val defaults by lazy { OkHttpClient() }
    private val factory by lazy { CaseFactory(defaults.sslSocketFactory) }

    fun configure(builder: OkHttpClient.Builder) {
        val trust = defaults.x509TrustManager ?: return
        builder.sslSocketFactory(factory, trust)
    }

    // Keep OkHttp's original trust manager, URL and hostname verification.
    private class CaseFactory(private val delegate: SSLSocketFactory) : SSLSocketFactory() {
        override fun createSocket(socket: Socket, host: String, port: Int, autoClose: Boolean): Socket {
            val tls = delegate.createSocket(socket, host, port, autoClose) as SSLSocket
            if (port == 443 && useDnsCase(host)) {
                val name = runCatching { SNIHostName(host.uppercase(Locale.ROOT)) }.getOrNull() ?: return tls
                tls.sslParameters = tls.sslParameters.apply { serverNames = listOf(name) }
            }
            return tls
        }

        override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites
        override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites
        override fun createSocket(): Socket = delegate.createSocket()
        override fun createSocket(host: String, port: Int): Socket = delegate.createSocket(host, port)
        override fun createSocket(host: InetAddress, port: Int): Socket = delegate.createSocket(host, port)
        override fun createSocket(host: String, port: Int, local: InetAddress, localPort: Int): Socket =
            delegate.createSocket(host, port, local, localPort)
        override fun createSocket(host: InetAddress, port: Int, local: InetAddress, localPort: Int): Socket =
            delegate.createSocket(host, port, local, localPort)
    }
}
