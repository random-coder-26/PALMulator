package com.randomware.palmwebosemulator.ui.apps

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.randomware.palmwebosemulator.core.apps.CustomWebOsApp
import com.randomware.palmwebosemulator.core.profile.WebOsProfile
import java.util.UUID

private class PalmulatorJsBridge(
    private val onLunaCall: (uri: String, payload: String, sender: String) -> String,
    private val onBanner: (appTitle: String, message: String) -> Unit,
) {
    @JavascriptInterface
    fun lunaCall(uri: String, payload: String, sender: String): String {
        return onLunaCall(uri, payload, sender)
    }

    @JavascriptInterface
    fun addBanner(appTitle: String, message: String) {
        onBanner(appTitle, message)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CustomWebAppCard(
    app: CustomWebOsApp,
    profile: WebOsProfile,
    onLunaCall: (uri: String, payload: String, sender: String) -> String,
    onBanner: (appTitle: String, message: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val injectedHtml = remember(app.id, app.htmlContent, profile) {
        CustomWebOsApp.buildInjectedHtml(app, profile.displayName, profile.deviceModel)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0E141B)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF18222E))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${app.title} (${app.appId})",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Mojo/Enyo Bridge",
                color = profile.accentColor,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
            )
        }

        AndroidView(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    webViewClient = WebViewClient()
                    webChromeClient = WebChromeClient()
                    addJavascriptInterface(PalmulatorJsBridge(onLunaCall, onBanner), "PALMulatorBridge")
                }
            },
            update = { webView ->
                val contentKey = "${app.id}|${injectedHtml.hashCode()}"
                if (webView.tag != contentKey) {
                    webView.tag = contentKey
                    webView.loadDataWithBaseURL(
                        "https://${app.appId}/",
                        injectedHtml,
                        "text/html",
                        "utf-8",
                        null,
                    )
                }
            },
        )
    }
}

@Composable
fun AppStudioCard(
    profile: WebOsProfile,
    customApps: List<CustomWebOsApp>,
    onLaunchApp: (CustomWebOsApp) -> Unit,
    onSaveApp: (CustomWebOsApp) -> Unit,
    onDeleteApp: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var editingApp by remember { mutableStateOf<CustomWebOsApp?>(null) }

    if (editingApp != null) {
        AppEditorView(
            initial = editingApp!!,
            profile = profile,
            onCancel = { editingApp = null },
            onSave = { updated ->
                onSaveApp(updated)
                editingApp = null
            },
            modifier = modifier,
        )
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0E141B))
            .padding(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Mojo / Enyo App Studio", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    "Build or edit HTML5/JS webOS apps with PalmSystem & Mojo.Service.Request",
                    color = Color(0xFF8CA0B5),
                    fontSize = 11.sp,
                )
            }
            Button(
                onClick = {
                    val newId = "custom_${UUID.randomUUID().toString().take(6)}"
                    editingApp = CustomWebOsApp(
                        id = newId,
                        appId = "com.custom.$newId",
                        title = "My webOS App",
                        version = "1.0.0",
                        vendor = "Homebrew",
                        iconColorHex = 0xFFFF9F1C,
                        iconGlyph = "H",
                        htmlContent = CustomWebOsApp.defaultTemplateHtml("My webOS App"),
                        isBuiltInSample = false,
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = profile.accentColor),
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("New", fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(customApps, key = { it.id }) { app ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF17212C))
                        .border(1.dp, Color(0xFF263445), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(app.iconColorHex)),
                    ) {
                        Text(app.iconGlyph.take(2), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(app.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("${app.appId} • v${app.version}", color = Color(0xFF8AA0B5), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }
                    IconButton(onClick = { editingApp = app }) {
                        Icon(Icons.Default.Code, contentDescription = "Edit HTML", tint = Color(0xFFAAB8C5))
                    }
                    if (!app.isBuiltInSample) {
                        IconButton(onClick = { onDeleteApp(app.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFFF8A80))
                        }
                    }
                    IconButton(onClick = { onLaunchApp(app) }) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Launch", tint = Color(0xFF4ADE80))
                    }
                }
            }
        }
    }
}

@Composable
private fun AppEditorView(
    initial: CustomWebOsApp,
    profile: WebOsProfile,
    onCancel: () -> Unit,
    onSave: (CustomWebOsApp) -> Unit,
    modifier: Modifier = Modifier,
) {
    var title by remember { mutableStateOf(initial.title) }
    var appId by remember { mutableStateOf(initial.appId) }
    var glyph by remember { mutableStateOf(initial.iconGlyph) }
    var html by remember { mutableStateOf(initial.htmlContent) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0E141B))
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Edit HTML5 webOS Mini-App", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("App Title") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White),
            )
            OutlinedTextField(
                value = glyph,
                onValueChange = { glyph = it.take(2) },
                label = { Text("Icon") },
                singleLine = true,
                modifier = Modifier.width(80.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White),
            )
        }
        OutlinedTextField(
            value = appId,
            onValueChange = { appId = it },
            label = { Text("App ID (e.g. com.custom.myapp)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White),
        )
        OutlinedTextField(
            value = html,
            onValueChange = { html = it },
            label = { Text("HTML5 / JS Source (PalmSystem & Mojo.Service.Request available)") },
            minLines = 10,
            maxLines = 18,
            modifier = Modifier.fillMaxWidth(),
            textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color(0xFF9EE493), unfocusedTextColor = Color(0xFF9EE493)),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    onSave(
                        initial.copy(
                            title = title.trim().ifBlank { "Custom App" },
                            appId = appId.trim().ifBlank { initial.appId },
                            iconGlyph = glyph.trim().ifBlank { "W" },
                            htmlContent = html,
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = profile.accentColor),
                modifier = Modifier.weight(1f),
            ) {
                Text("Save & Install", color = Color.White)
            }
        }
    }
}
