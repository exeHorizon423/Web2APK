package com.example.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.engine.WebAssetFile
import java.io.ByteArrayInputStream
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebPreviewDialog(
    appName: String,
    entryFile: String,
    assets: List<WebAssetFile>,
    enableJavaScript: Boolean,
    enableDomStorage: Boolean,
    enableZoom: Boolean,
    onDismiss: () -> Unit,
) {
    val consoleLogs = remember { mutableStateListOf<String>() }
    var showConsole by remember { mutableStateOf(false) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val assetMap = remember(assets) {
        assets.associateBy { it.relativePath.trimStart('/').lowercase(Locale.ROOT) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = appName.ifBlank { "Live Preview" },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "https://app.local/${entryFile.trimStart('/')}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("preview_close_button"),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close preview")
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            consoleLogs.clear()
                            webViewRef?.reload()
                        }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Reload preview")
                        }
                        IconButton(onClick = { showConsole = !showConsole }) {
                            BadgedBox(
                                badge = {
                                    if (consoleLogs.isNotEmpty()) {
                                        Badge { Text(consoleLogs.size.coerceAtMost(99).toString()) }
                                    }
                                }
                            ) {
                                Icon(Icons.Rounded.Terminal, contentDescription = "Toggle JS console")
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                )

                if (loadProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { loadProgress / 100f },
                        modifier = Modifier.fillMaxWidth().height(3.dp),
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                configurePreviewSettings(
                                    settings = settings,
                                    enableJs = enableJavaScript,
                                    enableStorage = enableDomStorage,
                                    enableZoom = enableZoom,
                                )
                                webViewClient = object : WebViewClient() {
                                    override fun shouldInterceptRequest(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                    ): WebResourceResponse? {
                                        val uri: Uri = request?.url ?: return null
                                        if (!"app.local".equals(uri.host, ignoreCase = true)) {
                                            return super.shouldInterceptRequest(view, request)
                                        }
                                        val raw = uri.path?.trimStart('/').orEmpty()
                                        val key = (raw.ifBlank { entryFile.trimStart('/') }).lowercase(Locale.ROOT)
                                        val matched = assetMap[key] ?: assetMap[entryFile.trimStart('/').lowercase(Locale.ROOT)]
                                        if (matched == null) {
                                            return WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", null, null)
                                        }
                                        val mime = guessMime(matched.relativePath)
                                        val enc = if (mime.startsWith("text/") || mime.contains("javascript") || mime.contains("json") || mime.contains("svg")) "UTF-8" else null
                                        return WebResourceResponse(
                                            mime,
                                            enc,
                                            200,
                                            "OK",
                                            mapOf("Access-Control-Allow-Origin" to "*"),
                                            ByteArrayInputStream(matched.bytes),
                                        )
                                    }
                                }
                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        loadProgress = newProgress
                                    }

                                    override fun onConsoleMessage(cm: ConsoleMessage?): Boolean {
                                        if (cm != null) {
                                            val level = cm.messageLevel().name
                                            consoleLogs.add("[$level] ${cm.message()} (:${cm.lineNumber()})")
                                        }
                                        return true
                                    }
                                }
                                loadUrl("https://app.local/${entryFile.trimStart('/')}")
                                webViewRef = this
                            }
                        },
                    )
                }

                AnimatedVisibility(visible = showConsole) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 220.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.Terminal,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "JS Console (${consoleLogs.size})",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                            Surface(
                                onClick = { consoleLogs.clear() },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                            ) {
                                Text(
                                    "Clear",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                        if (consoleLogs.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "No console output yet",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                items(consoleLogs) { line ->
                                    Text(
                                        text = line,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (line.startsWith("[ERROR]")) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun configurePreviewSettings(
    settings: WebSettings,
    enableJs: Boolean,
    enableStorage: Boolean,
    enableZoom: Boolean,
) {
    settings.javaScriptEnabled = enableJs
    settings.domStorageEnabled = enableStorage
    settings.allowFileAccess = true
    settings.loadWithOverviewMode = true
    settings.useWideViewPort = true
    settings.setSupportZoom(enableZoom)
    settings.builtInZoomControls = enableZoom
    settings.displayZoomControls = false
    settings.mediaPlaybackRequiresUserGesture = false
}

private fun guessMime(path: String): String {
    return when (path.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        "html", "htm" -> "text/html"
        "js", "mjs" -> "application/javascript"
        "css" -> "text/css"
        "json" -> "application/json"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "woff2" -> "font/woff2"
        "wasm" -> "application/wasm"
        else -> "application/octet-stream"
    }
}
