package com.example.ui.screens

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Html
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.engine.ApkBuilderEngine
import com.example.engine.BuiltApkRecord
import com.example.engine.HtmlTemplates
import com.example.engine.ScreenOrientationOption
import com.example.ui.BuildUiState
import com.example.ui.HtmlSourceMode
import com.example.ui.Web2ApkUiState
import com.example.ui.Web2ApkViewModel
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.io.File

private data class IconPreset(val label: String, val bgInt: Int, val accentInt: Int)

private val ICON_PRESETS = listOf(
    IconPreset("Emerald", android.graphics.Color.parseColor("#0D1B2A"), android.graphics.Color.parseColor("#10B981")),
    IconPreset("Cyan", android.graphics.Color.parseColor("#082F49"), android.graphics.Color.parseColor("#06B6D4")),
    IconPreset("Amber", android.graphics.Color.parseColor("#271A06"), android.graphics.Color.parseColor("#F59E0B")),
    IconPreset("Indigo", android.graphics.Color.parseColor("#1E1B4B"), android.graphics.Color.parseColor("#818CF8")),
    IconPreset("Rose", android.graphics.Color.parseColor("#2B0B17"), android.graphics.Color.parseColor("#FB7185")),
    IconPreset("Slate", android.graphics.Color.parseColor("#1E293B"), android.graphics.Color.parseColor("#F8FAFC")),
)

private val STATUS_BAR_SWATCHES = listOf(
    "#0B0F14", "#0F172A", "#064E3B", "#164E63", "#1E1B4B", "#FFFFFF"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BuilderScreen(
    state: Web2ApkUiState,
    viewModel: Web2ApkViewModel,
    onInstallApk: (File) -> Unit,
    onShareApk: (File, String) -> Unit,
    onSaveApk: (File) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var showPreview by remember { mutableStateOf(false) }
    var showRuntimeOptions by remember { mutableStateOf(false) }
    var showPermissionsDialog by remember { mutableStateOf(false) }

    val singleHtmlPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { viewModel.importSingleFile(it) } }

    val multiFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> if (uris.isNotEmpty()) viewModel.importMultipleFiles(uris) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri -> uri?.let { viewModel.importFolderTree(it) } }

    val iconPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let { viewModel.pickCustomIcon(it) } }

    if (showPreview) {
        WebPreviewDialog(
            appName = state.appName,
            entryFile = state.entryFile,
            assets = state.activeWebAssets,
            enableJavaScript = state.enableJavaScript,
            enableDomStorage = state.enableDomStorage,
            enableZoom = state.enableZoom,
            onDismiss = { showPreview = false },
        )
    }

    if (showPermissionsDialog) {
        AlertDialog(
            onDismissRequest = { showPermissionsDialog = false },
            title = { Text("Allow App Installs") },
            text = {
                Text(
                    "To install the compiled APK directly from Web2APK, enable \"Allow from this source\" in Android Settings, or use \"Save to Downloads\" to install from your Files app."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showPermissionsDialog = false
                    context.startActivity(viewModel.repository.createUnknownSourcesSettingsIntent())
                }) {
                    Text("Open Settings")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionsDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            HeroForgeBanner()

            // STEP 1: HTML SOURCE & EDITOR
            SectionCard(
                stepLabel = "01",
                title = "Web Source (index.html)",
                trailingAction = {
                    OutlinedButton(
                        onClick = { showPreview = true },
                        enabled = state.activeWebAssets.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("live_preview_button"),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_preview_html), style = MaterialTheme.typography.labelLarge)
                    }
                }
            ) {
                Text(
                    text = "Import an index.html file, a full web folder, or a .zip bundle—or edit HTML right here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(12.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ImportActionChip(
                        icon = Icons.Rounded.Html,
                        label = "Pick index.html",
                        testTag = "pick_html_button",
                        onClick = { singleHtmlPicker.launch(arrayOf("text/html", "text/plain", "*/*")) },
                    )
                    ImportActionChip(
                        icon = Icons.Rounded.FolderOpen,
                        label = "Import Folder",
                        testTag = "pick_folder_button",
                        onClick = { folderPicker.launch(null) },
                    )
                    ImportActionChip(
                        icon = Icons.Rounded.Archive,
                        label = "Import .ZIP",
                        testTag = "pick_zip_button",
                        onClick = { singleHtmlPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) },
                    )
                    ImportActionChip(
                        icon = Icons.Rounded.LibraryAdd,
                        label = "Multi-File",
                        testTag = "pick_multi_button",
                        onClick = { multiFilePicker.launch(arrayOf("*/*")) },
                    )
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    "Starter Templates",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HtmlTemplates.all.forEach { tpl ->
                        val selected = state.sourceMode == HtmlSourceMode.EDITOR && state.selectedTemplateId == tpl.id
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.selectTemplate(tpl.id) },
                            label = { Text(tpl.title) },
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                if (state.sourceMode == HtmlSourceMode.IMPORTED && state.importedAssets.isNotEmpty()) {
                    ImportedBundleCard(
                        sourceLabel = state.importedSourceLabel,
                        entryFile = state.entryFile,
                        assetPaths = state.importedAssets.map { it.relativePath to it.bytes.size },
                        onSwitchToEditor = { viewModel.switchToEditorMode() },
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val totalBytes = state.htmlCode.toByteArray().size.toLong()
                        Text(
                            text = "${state.entryFile} • ${ApkBuilderEngine.formatBytes(totalBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = {
                                    clipboard.getText()?.text?.let { pasted ->
                                        if (pasted.isNotBlank()) viewModel.updateHtmlCode(pasted)
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Paste", style = MaterialTheme.typography.labelSmall)
                            }
                            TextButton(
                                onClick = { viewModel.updateHtmlCode("") },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Clear", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = state.htmlCode,
                        onValueChange = { viewModel.updateHtmlCode(it) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 190.dp, max = 300.dp)
                            .testTag("html_code_input"),
                        textStyle = TextStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        placeholder = {
                            Text(
                                "<!DOCTYPE html>\n<html>\n  <body>Hello Android!</body>\n</html>",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                    )
                }
            }

            // STEP 2: APP IDENTITY & ICON
            SectionCard(
                stepLabel = "02",
                title = "App Identity & Icon",
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    val iconBitmap = remember(state.customIconPngBytes, state.appName) {
                        val bytes = state.customIconPngBytes
                            ?: ApkBuilderEngine.generateDefaultMonogramIcon(state.appName)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                        modifier = Modifier.size(72.dp),
                    ) {
                        if (iconBitmap != null) {
                            Image(
                                bitmap = iconBitmap,
                                contentDescription = "Selected app icon",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Android, contentDescription = null, modifier = Modifier.size(36.dp))
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    iconPhotoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("pick_icon_button"),
                            ) {
                                Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pick Icon", style = MaterialTheme.typography.labelLarge)
                            }
                            if (state.customIconPngBytes != null) {
                                TextButton(onClick = { viewModel.clearCustomIcon() }) {
                                    Text("Reset")
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ICON_PRESETS.forEach { preset ->
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(Color(preset.bgInt))
                                        .border(2.dp, Color(preset.accentInt), CircleShape)
                                        .clickable { viewModel.selectPresetIcon(preset.bgInt, preset.accentInt) },
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                OutlinedTextField(
                    value = state.appName,
                    onValueChange = { viewModel.updateAppName(it) },
                    label = { Text("App Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("app_name_input"),
                    shape = RoundedCornerShape(14.dp),
                )

                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = state.packageName,
                    onValueChange = { viewModel.updatePackageName(it) },
                    label = { Text("Package ID (e.g. com.myapp.web)") },
                    singleLine = true,
                    isError = state.packageName.isNotBlank() && !state.isPackageValid,
                    supportingText = {
                        if (state.packageName.isNotBlank() && !state.isPackageValid) {
                            Text(stringResource(R.string.error_invalid_package))
                        }
                    },
                    textStyle = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = 14.sp),
                    modifier = Modifier.fillMaxWidth().testTag("package_name_input"),
                    shape = RoundedCornerShape(14.dp),
                )

                Spacer(Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = state.versionName,
                        onValueChange = { viewModel.updateVersionName(it) },
                        label = { Text("Version") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("version_name_input"),
                        shape = RoundedCornerShape(14.dp),
                    )
                    OutlinedTextField(
                        value = state.versionCodeText,
                        onValueChange = { viewModel.updateVersionCode(it) },
                        label = { Text("Build #") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(0.7f).testTag("version_code_input"),
                        shape = RoundedCornerShape(14.dp),
                    )
                }
            }

            // STEP 3: RUNTIME & PERMISSIONS (EXPANDABLE)
            SectionCard(
                stepLabel = "03",
                title = "Runtime & Permissions",
                trailingAction = {
                    IconButton(onClick = { showRuntimeOptions = !showRuntimeOptions }) {
                        Icon(
                            imageVector = if (showRuntimeOptions) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = "Toggle runtime options",
                        )
                    }
                }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showRuntimeOptions = !showRuntimeOptions },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = buildString {
                                append(if (state.enableJavaScript) "JS On" else "JS Off")
                                append(" • ")
                                append(state.orientation.label)
                                append(if (state.fullscreen) " • Fullscreen" else "")
                                if (state.enableInternet) append(" • Internet")
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        if (showRuntimeOptions) "Hide" else "Configure",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                AnimatedVisibility(visible = showRuntimeOptions) {
                    Column(
                        modifier = Modifier.padding(top = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Text("Screen Orientation", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ScreenOrientationOption.entries.forEach { opt ->
                                FilterChip(
                                    selected = state.orientation == opt,
                                    onClick = { viewModel.updateOrientation(opt) },
                                    label = { Text(opt.label) },
                                )
                            }
                        }

                        Text("Status Bar Color", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            STATUS_BAR_SWATCHES.forEach { hex ->
                                val parsed = Color(android.graphics.Color.parseColor(hex))
                                val selected = state.statusBarColorHex.equals(hex, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(parsed)
                                        .border(
                                            width = if (selected) 2.5.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                            shape = CircleShape,
                                        )
                                        .clickable { viewModel.updateStatusBarColor(hex) },
                                )
                            }
                        }

                        ToggleRow("JavaScript Engine", state.enableJavaScript) {
                            viewModel.updateRuntimeFlags(enableJavaScript = it)
                        }
                        ToggleRow("DOM Storage / localStorage", state.enableDomStorage) {
                            viewModel.updateRuntimeFlags(enableDomStorage = it)
                        }
                        ToggleRow("Fullscreen Immersive Mode", state.fullscreen) {
                            viewModel.updateRuntimeFlags(fullscreen = it)
                        }
                        ToggleRow("Hardware Back Navigates History", state.enableBackNavigation) {
                            viewModel.updateRuntimeFlags(enableBackNavigation = it)
                        }
                        ToggleRow("Pinch-to-Zoom", state.enableZoom) {
                            viewModel.updateRuntimeFlags(enableZoom = it)
                        }
                        ToggleRow("Keep External Links Inside App", state.keepExternalLinksInApp) {
                            viewModel.updateRuntimeFlags(keepExternalLinksInApp = it)
                        }

                        Text("APK Android Permissions", style = MaterialTheme.typography.labelMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(
                                selected = state.enableInternet,
                                onClick = { viewModel.updateRuntimeFlags(enableInternet = !state.enableInternet) },
                                label = { Text("Internet") },
                            )
                            FilterChip(
                                selected = state.enableCameraPermission,
                                onClick = { viewModel.updateRuntimeFlags(enableCameraPermission = !state.enableCameraPermission) },
                                label = { Text("Camera") },
                            )
                            FilterChip(
                                selected = state.enableLocationPermission,
                                onClick = { viewModel.updateRuntimeFlags(enableLocationPermission = !state.enableLocationPermission) },
                                label = { Text("Location") },
                            )
                            FilterChip(
                                selected = state.enableVibratePermission,
                                onClick = { viewModel.updateRuntimeFlags(enableVibratePermission = !state.enableVibratePermission) },
                                label = { Text("Vibrate") },
                            )
                        }
                    }
                }
            }

            // BUILD ACTION & LIVE PIPELINE CONSOLE
            Button(
                onClick = { viewModel.buildApk() },
                enabled = state.canBuild,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .testTag("build_apk_button"),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                if (state.buildState is BuildUiState.Building) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.5.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.action_building), style = MaterialTheme.typography.titleMedium)
                } else {
                    Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.action_build_apk), style = MaterialTheme.typography.titleMedium)
                }
            }

            when (val bs = state.buildState) {
                is BuildUiState.Building -> {
                    BuildConsoleCard(
                        logs = bs.logs.map { "[${it.stepIndex}/${it.totalSteps}] ${it.message}" },
                        progress = bs.progress,
                        isError = false,
                    )
                }
                is BuildUiState.Error -> {
                    BuildConsoleCard(
                        logs = bs.logs.map { "[${it.stepIndex}/${it.totalSteps}] ${it.message}" } + "ERROR: ${bs.message}",
                        progress = 1f,
                        isError = true,
                    )
                }
                is BuildUiState.Success -> {
                    BuildSuccessCard(
                        record = bs.record,
                        onInstall = {
                            if (viewModel.repository.canRequestPackageInstalls()) {
                                onInstallApk(File(bs.record.apkFilePath))
                            } else {
                                showPermissionsDialog = true
                            }
                        },
                        onSave = { onSaveApk(File(bs.record.apkFilePath)) },
                        onShare = { onShareApk(File(bs.record.apkFilePath), bs.record.appName) },
                    )
                }
                BuildUiState.Idle -> Unit
            }

            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun HeroForgeBanner() {
    Card(
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(152.dp),
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_forge_hero_1797313403283),
                contentDescription = "HTML to APK Forge banner",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xEB0B0F14),
                                Color(0xCC0B0F14),
                                Color(0x550B0F14),
                            )
                        )
                    ),
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                ) {
                    Text(
                        text = stringResource(R.string.hero_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Column {
                    Text(
                        text = stringResource(R.string.hero_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.hero_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFCBD5E1),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    stepLabel: String,
    title: String,
    trailingAction: @Composable (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = stepLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (trailingAction != null) {
                    trailingAction()
                }
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun ImportActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = Modifier.testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun ImportedBundleCard(
    sourceLabel: String,
    entryFile: String,
    assetPaths: List<Pair<String, Int>>,
    onSwitchToEditor: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(sourceLabel, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Entry: $entryFile • ${assetPaths.size} file(s) bundled",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                OutlinedButton(
                    onClick = onSwitchToEditor,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Edit HTML", style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.height(10.dp))
            assetPaths.take(8).forEach { (path, size) ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            Icons.Rounded.Code,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            path,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        ApkBuilderEngine.formatBytes(size.toLong()),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (assetPaths.size > 8) {
                Text(
                    "+ ${assetPaths.size - 8} more files...",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun BuildConsoleCard(
    logs: List<String>,
    progress: Float,
    isError: Boolean,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            1.dp,
            if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
        ),
        modifier = Modifier.fillMaxWidth().testTag("build_console_card"),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!isError) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                )
                Spacer(Modifier.height(4.dp))
            }
            logs.forEach { line ->
                Row(verticalAlignment = Alignment.Top) {
                    if (isError && line.startsWith("ERROR:")) {
                        Icon(
                            Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp).padding(top = 2.dp),
                            tint = MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = line,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (line.startsWith("ERROR:")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun BuildSuccessCard(
    record: BuiltApkRecord,
    onInstall: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth().testTag("build_success_card"),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = "Build successful",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        "Signed APK Ready!",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "${record.appName} • v${record.versionName} • ${ApkBuilderEngine.formatBytes(record.fileSizeBytes)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Text(
                text = "Package: ${record.packageName}\nSigned: v1 + v2 (${record.certSha256.take(23)}…)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Button(
                onClick = onInstall,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("install_apk_button"),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Rounded.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_install_apk))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onSave,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("save_downloads_button"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save APK", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onShare,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("share_apk_button"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share", maxLines = 1)
                }
            }
        }
    }
}
