package com.rbxevents.tracker.ui

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Shows the real Roblox login page in a WebView. Once the .ROBLOSECURITY cookie appears we
 * hand it to the caller (which encrypts it) and wipe the WebView's own cookie jar.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen(onCookie: (String) -> Unit, onCancel: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCancel) { Icon(Icons.Filled.Close, "Cancel") }
            Text("Log in to Roblox", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        AndroidView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            factory = { ctx ->
                val cm = CookieManager.getInstance()
                cm.removeAllCookies(null) // always start from a clean session
                cm.flush()
                var done = false
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    cm.setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (done) return
                            val jar = cm.getCookie("https://www.roblox.com") ?: return
                            val token = jar.split(";").map { it.trim() }
                                .firstOrNull { it.startsWith(".ROBLOSECURITY=") }
                                ?.substringAfter("=")
                            if (!token.isNullOrEmpty()) {
                                done = true
                                cm.removeAllCookies(null)
                                cm.flush()
                                onCookie(token)
                            }
                        }
                    }
                    loadUrl("https://www.roblox.com/login")
                }
            },
            onRelease = { it.destroy() }
        )
    }
}
