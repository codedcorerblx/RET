package com.rbxevents.tracker

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.util.Locale

fun joinUri(placeId: Long, jobId: String? = null): String =
    "roblox://experiences/start?placeId=$placeId" + if (!jobId.isNullOrEmpty()) "&gameInstanceId=$jobId" else ""

/** Opens the Roblox app on the experience (optionally a specific server); falls back to the website. */
fun joinGame(ctx: Context, placeId: Long, jobId: String? = null) {
    fun view(u: String) = Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        ctx.startActivity(view(joinUri(placeId, jobId)))
    } catch (e: Exception) {
        runCatching { ctx.startActivity(view("https://www.roblox.com/games/$placeId")) }
    }
}

fun fmtCount(n: Long): String = when {
    n >= 1_000_000_000 -> String.format(Locale.US, "%.1fB", n / 1e9)
    n >= 1_000_000 -> String.format(Locale.US, "%.1fM", n / 1e6)
    n >= 1_000 -> String.format(Locale.US, "%.1fK", n / 1e3)
    else -> n.toString()
}

fun fmtDuration(sec: Long): String {
    val h = sec / 3600
    val m = (sec % 3600) / 60
    return if (h > 0) "${h}h ${m}m" else "${m}m"
}

fun openUrl(ctx: Context, url: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
