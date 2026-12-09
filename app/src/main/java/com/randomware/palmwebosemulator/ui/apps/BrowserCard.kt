package com.randomware.palmwebosemulator.ui.apps

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.randomware.palmwebosemulator.core.profile.WebOsProfile
import com.randomware.palmwebosemulator.core.telephony.RadioState

private data class WebBookmark(val title: String, val url: String, val builtInHtml: String?)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserCard(
    profile: WebOsProfile,
    radio: RadioState,
    onRecordDataUsage: (Long, Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val bookmarks = remember(profile, radio) {
        listOf(
            WebBookmark(
                title = "webOS Home",
                url = "webos://start",
                builtInHtml = buildStartPageHtml(profile, radio),
            ),
            WebBookmark(
                title = "WAN Speedtest",
                url = "webos://speedtest",
                builtInHtml = buildSpeedTestHtml(profile, radio),
            ),
            WebBookmark(
                title = "Wikipedia (Live)",
                url = "https://en.m.wikipedia.org/wiki/WebOS",
                builtInHtml = null,
            ),
            WebBookmark(
                title = "Example.com",
                url = "https://example.com",
                builtInHtml = null,
            ),
        )
    }

    var addressInput by remember { mutableStateOf("webos://start") }
    var activeUrl by remember { mutableStateOf("webos://start") }
    var reloadNonce by remember { mutableIntStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0E141B)),
    ) {
        // Address Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1A2430))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Default.Public, contentDescription = null, tint = profile.accentColor, modifier = Modifier.size(18.dp))
            OutlinedTextField(
                value = addressInput,
                onValueChange = { addressInput = it },
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                ),
            )
            IconButton(
                onClick = {
                    val normalized = addressInput.trim().let {
                        if (it.startsWith("http://") || it.startsWith("https://") || it.startsWith("webos://")) it
                        else "https://$it"
                    }
                    addressInput = normalized
                    activeUrl = normalized
                    reloadNonce++
                    if (radio.hasAnyInternet) onRecordDataUsage(18L, 145L)
                }
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Go / Reload", tint = Color.White)
            }
        }

        // Bookmark strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF141C26))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            bookmarks.forEach { bm ->
                val selected = activeUrl == bm.url
                Text(
                    text = bm.title,
                    color = if (selected) Color.Black else Color(0xFFB4C3D2),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) profile.accentColor else Color(0xFF222E3C))
                        .clickable {
                            addressInput = bm.url
                            activeUrl = bm.url
                            reloadNonce++
                            if (radio.hasAnyInternet) onRecordDataUsage(12L, 96L)
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }

        if (!radio.hasAnyInternet) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.CloudOff, contentDescription = null, tint = Color(0xFFFF8A65), modifier = Modifier.size(54.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Unable to Connect to Internet", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = when {
                            radio.airplaneMode -> "Airplane Mode is enabled. Disable Airplane Mode in the Top Status Bar or Host Controls."
                            !radio.wifiEnabled && !radio.mobileDataEnabled -> "Both Wi-Fi and Mobile Data are turned off."
                            else -> "No cellular data signal (${radio.radioTech.label}, ${radio.signalBars}/5 bars)."
                        },
                        color = Color(0xFF9AB0C4),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            val matchedLocal = bookmarks.firstOrNull { it.url == activeUrl }?.builtInHtml
            AndroidView(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = WebViewClient()
                    }
                },
                update = { webView ->
                    val tagKey = "$activeUrl|$reloadNonce|${radio.radioTech.name}|${radio.wifiEnabled}|${radio.dataRxKb / 64}"
                    if (webView.tag != tagKey) {
                        webView.tag = tagKey
                        if (matchedLocal != null) {
                            webView.loadDataWithBaseURL("https://webos.local/", matchedLocal, "text/html", "utf-8", null)
                        } else {
                            webView.loadUrl(activeUrl)
                        }
                    }
                },
            )
            // Bottom telemetry bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF121922))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val transport = if (radio.wifiEnabled) "Wi-Fi (802.11g)" else "${radio.carrierName} ${radio.radioTech.label}"
                Text(transport, color = Color(0xFF6DD47E), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                Text("TX ${radio.dataTxKb}KB • RX ${radio.dataRxKb}KB", color = Color(0xFF8AA0B5), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

private fun buildStartPageHtml(profile: WebOsProfile, radio: RadioState): String = """
    <!DOCTYPE html>
    <html>
    <head>
      <meta name="viewport" content="width=device-width, initial-scale=1.0">
      <style>
        body { margin:0; font-family:sans-serif; background:linear-gradient(180deg,#0c2233,#07131d); color:#eef5fb; padding:18px; }
        .hero { background:rgba(255,255,255,0.06); border:1px solid rgba(255,255,255,0.14); border-radius:14px; padding:16px; margin-bottom:14px; }
        .badge { display:inline-block; background:#0096d6; color:#fff; padding:4px 10px; border-radius:12px; font-size:12px; font-weight:bold; }
        .grid { display:grid; grid-template-columns:1fr 1fr; gap:10px; }
        .tile { background:#132638; border:1px solid #26435e; border-radius:10px; padding:12px; font-size:13px; }
        .k { color:#89a7c2; font-size:11px; }
        .v { font-weight:bold; margin-top:4px; color:#64dfdf; }
      </style>
    </head>
    <body>
      <div class="hero">
        <span class="badge">${profile.browserName}</span>
        <h2 style="margin:10px 0 4px 0;">${profile.displayName}</h2>
        <p style="margin:0;color:#b2c8dc;font-size:13px;">Running on ${profile.deviceModel} (${profile.deviceCodename}) • ${profile.frameworkName}</p>
      </div>
      <div class="grid">
        <div class="tile"><div class="k">Carrier / Link</div><div class="v">${if (radio.wifiEnabled) "Wi-Fi + " else ""}${radio.carrierName}</div></div>
        <div class="tile"><div class="k">Cellular RAT</div><div class="v">${radio.radioTech.label}</div></div>
        <div class="tile"><div class="k">WAN IP</div><div class="v">${radio.ipAddress}</div></div>
        <div class="tile"><div class="k">Traffic Counter</div><div class="v">RX ${radio.dataRxKb} KB</div></div>
      </div>
    </body>
    </html>
""".trimIndent()

private fun buildSpeedTestHtml(profile: WebOsProfile, radio: RadioState): String {
    val speedMbps = if (radio.wifiEnabled) "24.6 Mbps (Wi-Fi)" else "${String.format(java.util.Locale.US, "%.2f", radio.radioTech.speedKbps / 1000.0)} Mbps (${radio.radioTech.label})"
    val latency = if (radio.wifiEnabled) "28 ms" else when (radio.radioTech.speedKbps) {
        in 0..100 -> "480 ms"
        in 101..500 -> "260 ms"
        in 501..4000 -> "115 ms"
        else -> "62 ms"
    }
    return """
        <!DOCTYPE html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1.0">
          <style>
            body { margin:0; font-family:monospace; background:#091017; color:#e2f0fb; padding:18px; }
            .box { background:#111d29; border:1px solid #264059; border-radius:12px; padding:16px; }
            .big { font-size:24px; color:#4ade80; font-weight:bold; margin:10px 0; }
          </style>
        </head>
        <body>
          <div class="box">
            <div>${profile.modemDaemon} :: WAN Link Benchmark</div>
            <div class="big">$speedMbps</div>
            <div>Estimated RTT Latency: <strong>$latency</strong></div>
            <div>Signal RSSI: <strong>${radio.rssiDbm} dBm (${radio.signalBars}/5)</strong></div>
            <div>Roaming: <strong>${if (radio.roaming) "YES" else "NO"}</strong></div>
          </div>
        </body>
        </html>
    """.trimIndent()
}
