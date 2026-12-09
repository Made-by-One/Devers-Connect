package studio.madebyone.devers.connect

import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal data class AvailableUpdate(val version: String, val page: String, val apkUrl: String, val sha256: String?)

internal object UpdateChecker {
    private fun version(value: String): List<Int>? {
        val match = Regex("^v?(\\d+)\\.(\\d+)\\.(\\d+)$").matchEntire(value) ?: return null
        return match.groupValues.drop(1).map { it.toIntOrNull() ?: return null }
    }

    internal fun isNewerVersion(current: String, candidate: String): Boolean {
        val next = version(candidate) ?: return false
        val old = version(current.substringBefore('-')) ?: return false
        return (0..2).firstOrNull { next[it] != old[it] }
            ?.let { next[it] > old[it] } ?: current.contains('-')
    }

    fun check(current: String): AvailableUpdate? {
        val connection = URL("https://api.github.com/repos/Made-by-One/Devers-Connect/releases/latest").openConnection() as HttpsURLConnection
        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            if (connection.responseCode == 404) return null
            check(connection.responseCode == 200)
            val raw = connection.inputStream.bufferedReader().use { it.readText() }
            val release = JSONObject(raw)
            if (release.optBoolean("draft") || release.optBoolean("prerelease")) return null
            val tag = release.getString("tag_name")
            if (!isNewerVersion(current, tag)) return null
            val assets = release.getJSONArray("assets")
            val apk = (0 until assets.length())
                .map { assets.getJSONObject(it) }
                .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) }
                ?: return null
            val url = apk.optString("browser_download_url")
            if (!url.startsWith("https://github.com/")) return null
            val digest = apk.optString("digest").removePrefix("sha256:")
                .takeIf { it.matches(Regex("[0-9a-fA-F]{64}")) }
                ?: return null
            return AvailableUpdate(
                tag,
                "https://github.com/Made-by-One/Devers-Connect/releases/tag/" + tag,
                url,
                digest
            )
        } finally { connection.disconnect() }
    }
}
