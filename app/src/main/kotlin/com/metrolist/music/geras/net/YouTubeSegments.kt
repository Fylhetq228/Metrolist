package com.metrolist.music.geras.net

internal object YouTubeSegments {
    private val domains = listOf("youtube.com", "youtubei.googleapis.com", "ytimg.com", "googlevideo.com")

    fun supports(host: String) = domains.any { host.equals(it, true) || host.endsWith(".$it", true) }

    // Keep the final seven bytes of the server name in the last write.
    fun mediaCut(host: String, start: Int, size: Int): Int? =
        if (supports(host) && start >= 5 && start <= size - host.length) start + host.length - 7 else null

    // Socket writes can reproduce the desktop profile's split positions, not raw packet order.
    fun offsets(host: String, start: Int, size: Int): List<Int> {
        if (!supports(host) || start < 5 || start > size - host.length) return emptyList()
        val end = start + host.length
        val dot = host.lastIndexOf('.')
        val label = host.lastIndexOf('.', dot - 1) + 1
        val middle = start + label + (dot - label) / 2
        return if (host.substring(label).equals("googlevideo.com", true)) {
            listOf(1, middle - 1)
        } else {
            listOf(1, start + label + 2, middle + 2, end - 3)
        }.filter { it in 1 until size }.distinct().sorted()
    }
}
