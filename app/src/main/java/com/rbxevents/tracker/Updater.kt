package com.rbxevents.tracker

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

/**
 * Looks through the latest GitHub releases for a newer build ("versionCode: N" in the release body).
 * Channel 0 = stable (tagged v* releases), 1 = beta (every push to main is a pre-release).
 * Picks the APK for this edition: EventTracker.apk (Full) or EventTracker-LT.apk (Lite).
 */
object Updater {
    suspend fun check(channel: Int): Result<UpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val repo = BuildConfig.GITHUB_REPO
            if (repo.isBlank()) error("repo unknown - install a build made by the GitHub workflow")
            val c = URL("https://api.github.com/repos/$repo/releases?per_page=20").openConnection() as HttpURLConnection
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            when (c.responseCode) {
                200 -> {}
                404 -> error("no releases found (is the repo private?)")
                else -> error("GitHub HTTP ${c.responseCode}")
            }
            val releases = JSONArray(c.inputStream.bufferedReader().use { it.readText() }).objs()
            fun code(o: org.json.JSONObject) =
                Regex("versionCode:\\s*(\\d+)").find(o.optString("body"))?.groupValues?.get(1)?.toIntOrNull()
                    ?: Regex("(\\d+)$").find(o.optString("tag_name"))?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val best = releases
                .filter { !it.optBoolean("draft") && (channel == 1 || !it.optBoolean("prerelease")) }
                .maxByOrNull { code(it) } ?: return@runCatching null
            val n = code(best)
            if (n <= BuildConfig.VERSION_CODE) return@runCatching null
            val apk = best.optJSONArray("assets")?.objs()?.firstOrNull {
                val name = it.str("name")
                if (BuildConfig.LITE) name.endsWith("-LT.apk") else name.endsWith(".apk") && !name.endsWith("-LT.apk")
            }?.strOrNull("browser_download_url")
            UpdateInfo(n, best.str("name").ifEmpty { best.str("tag_name") }, apk, best.str("html_url"))
        }
    }
}
