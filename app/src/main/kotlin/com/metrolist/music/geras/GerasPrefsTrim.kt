package com.metrolist.music.geras

import android.content.SharedPreferences

/**
 * Geras keeps a few per-track caches in SharedPreferences. The whole file is loaded into memory
 * when the app starts, so these caches must not grow with every track ever played.
 */
object GerasPrefsTrim {
    /**
     * When [prefs] holds more than [max] keys accepted by [isCache], drops cache keys until
     * about half of [max] remain, the ones [preferDrop] picks first. Other keys are never touched.
     */
    fun trim(prefs: SharedPreferences, max: Int, isCache: (String) -> Boolean, preferDrop: (String, Any?) -> Boolean = { _, _ -> false }) {
        val all = prefs.all
        val cache = all.keys.filter(isCache)
        if (cache.size <= max) return
        val target = max / 2
        val ordered = cache.sortedByDescending { preferDrop(it, all[it]) }
        val editor = prefs.edit()
        ordered.take(cache.size - target).forEach { editor.remove(it) }
        editor.apply()
    }
}
