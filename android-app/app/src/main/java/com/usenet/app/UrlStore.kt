package com.usenet.app

import android.content.Context
import org.json.JSONArray

class UrlStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getUrls(): MutableList<String> {
        val raw = prefs.getString(KEY_URLS, null)
        if (raw == null) {
            saveUrls(DEFAULT_URLS)
            return DEFAULT_URLS.toMutableList()
        }
        val list = mutableListOf<String>()
        val arr = JSONArray(raw)
        for (i in 0 until arr.length()) {
            val item = arr.optString(i).trim()
            if (item.isNotEmpty()) list.add(item)
        }
        return list
    }

    fun saveUrls(urls: List<String>) {
        val arr = JSONArray()
        urls.forEach { arr.put(it.trim()) }
        prefs.edit().putString(KEY_URLS, arr.toString()).apply()

        val selected = getSelectedUrlIndex()
        if (selected >= urls.size) {
            setSelectedUrlIndex(AUTO_ROTATE_INDEX)
        }
    }

    fun addUrl(url: String): Boolean {
        val clean = url.trim()
        if (clean.isEmpty()) return false
        val urls = getUrls()
        urls.add(clean)
        saveUrls(urls)
        return true
    }

    fun updateUrl(index: Int, newUrl: String): Boolean {
        val clean = newUrl.trim()
        val urls = getUrls()
        if (index !in urls.indices || clean.isEmpty()) return false
        urls[index] = clean
        saveUrls(urls)
        return true
    }

    fun deleteUrl(index: Int): Boolean {
        val urls = getUrls()
        if (index !in urls.indices) return false
        urls.removeAt(index)
        saveUrls(urls)
        return true
    }

    /** -1 means Auto Rotate all URLs; >= 0 means specific index in getUrls() */
    fun getSelectedUrlIndex(): Int {
        return prefs.getInt(KEY_SELECTED_INDEX, AUTO_ROTATE_INDEX)
    }

    fun setSelectedUrlIndex(index: Int) {
        prefs.edit().putInt(KEY_SELECTED_INDEX, index).apply()
    }

    fun getTargetValue(): String {
        return prefs.getString(KEY_TARGET_VALUE, "10") ?: "10"
    }

    fun setTargetValue(value: String) {
        prefs.edit().putString(KEY_TARGET_VALUE, value).apply()
    }

    fun isUnitGb(): Boolean {
        return prefs.getBoolean(KEY_IS_UNIT_GB, true)
    }

    fun setUnitGb(isGb: Boolean) {
        prefs.edit().putBoolean(KEY_IS_UNIT_GB, isGb).apply()
    }

    fun getThreads(): Int {
        return prefs.getInt(KEY_THREADS, 4).coerceIn(1, 5)
    }

    fun setThreads(threads: Int) {
        prefs.edit().putInt(KEY_THREADS, threads.coerceIn(1, 5)).apply()
    }

    companion object {
        const val AUTO_ROTATE_INDEX = -1
        private const val PREFS_NAME = "usenet_prefs"
        private const val KEY_URLS = "urls_json"
        private const val KEY_SELECTED_INDEX = "selected_url_index"
        private const val KEY_TARGET_VALUE = "target_value"
        private const val KEY_IS_UNIT_GB = "is_unit_gb"
        private const val KEY_THREADS = "download_threads"

        // Verified reachable (HTTP 200/206) from test machine on Dec 3, 2026.
        // tele2 and Hetzner returned timeouts / connection-closed, so they were removed.
        val DEFAULT_URLS = listOf(
            "http://ipv4.download.thinkbroadband.com/100MB.zip",
            "http://ipv4.download.thinkbroadband.com/512MB.zip",
            "https://proof.ovh.net/files/1Gb.dat",
            "https://proof.ovh.net/files/10Gb.dat",
            "https://fra-de-ping.vultr.com/vultr.com.1000MB.bin",
            "http://hkg.download.datapacket.com/100mb.bin",
            "https://par.download.datapacket.com/1000mb.bin",
            "https://cachefly.cachefly.net/100mb.test"
        )
    }
}
