package com.rbxevents.tracker

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Asks GitHub for the latest release and compares its "versionCode: N" with the installed build. */
object Updater {
    suspend fun check(): Result<UpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val repo = BuildConfig.GITHUB_REPO
            if (repo.isBlank()) error("repo unknown - install a build made by the GitHub workflow")
            val c = URL("https://api.github.com/repos/$repo/releases/latest").openConnection() as HttpURLConnection
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            when (c.responseCode) {
                200 -> {}
                404 -> error("no releases found (is the repo private?)")
                else -> error("GitHub HTTP ${c.responseCode}")
            }
            val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val code = Regex("versionCode:\\s*(\\d+)").find(o.optString("body"))?.groupValues?.get(1)?.toIntOrNull()
                ?: Regex("(\\d+)$").find(o.optString("tag_name"))?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val apk = o.optJSONArray("assets")?.objs()?.firstOrNull { it.str("name").endsWith(".apk") }?.strOrNull("browser_download_url")
            if (code > BuildConfig.VERSION_CODE) UpdateInfo(code, o.str("name").ifEmpty { o.str("tag_name") }, apk, o.str("html_url")) else null
        }
    }
}
