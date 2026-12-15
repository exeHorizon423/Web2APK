package com.example

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.Web2ApkViewModel
import com.example.ui.screens.AppsScreen
import com.example.ui.screens.BuilderScreen
import com.example.ui.screens.SigningScreen
import com.example.ui.theme.Web2ApkTheme
import kotlinx.coroutines.launch
import java.io.File

const val ROUTE_BUILDER = "builder"
const val ROUTE_APPS = "apps"
const val ROUTE_SIGNING = "signing"

private data class NavDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val DESTINATIONS = listOf(
    NavDestination(ROUTE_BUILDER, R.string.nav_builder, Icons.Rounded.Build, Icons.Outlined.Build, "nav_builder"),
    NavDestination(ROUTE_APPS, R.string.nav_apps, Icons.Rounded.Apps, Icons.Outlined.Apps, "nav_apps"),
    NavDestination(ROUTE_SIGNING, R.string.nav_signing, Icons.Rounded.VerifiedUser, Icons.Outlined.VerifiedUser, "nav_signing"),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: Web2ApkViewModel = viewModel()
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            Web2ApkTheme(darkTheme = state.isDarkTheme) {
                Web2ApkRoot(viewModel = viewModel, state = state)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Web2ApkRoot(
    viewModel: Web2ApkViewModel,
    state: com.example.ui.Web2ApkUiState,
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: ROUTE_BUILDER
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var pendingExportApk by remember { mutableStateOf<File?>(null) }
    val safExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
    ) { uri ->
        val file = pendingExportApk
        pendingExportApk = null
        if (uri != null && file != null) {
            viewModel.copyApkToSafUri(file, uri)
        }
    }

    LaunchedEffect(state.statusBannerMessage) {
        val msg = state.statusBannerMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissBanner()
        }
    }

    val navigateTo: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val handleInstallApk: (File) -> Unit = { apkFile ->
        runCatching {
            context.startActivity(viewModel.repository.createInstallApkIntent(apkFile))
        }.onFailure { err ->
            scope.launch { snackbarHostState.showSnackbar(err.message ?: "Unable to launch installer") }
        }
    }

    val handleShareApk: (File, String) -> Unit = { apkFile, appName ->
        runCatching {
            context.startActivity(viewModel.repository.createShareApkIntent(apkFile, appName))
        }.onFailure { err ->
            scope.launch { snackbarHostState.showSnackbar(err.message ?: "Unable to share APK") }
        }
    }

    val handleSaveApk: (File) -> Unit = { apkFile ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            viewModel.saveApkToDownloads(apkFile)
        } else {
            pendingExportApk = apkFile
            safExportLauncher.launch(apkFile.name)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = when (currentRoute) {
                                ROUTE_APPS -> stringResource(R.string.nav_apps)
                                ROUTE_SIGNING -> stringResource(R.string.nav_signing)
                                else -> stringResource(R.string.app_name)
                            },
                            style = MaterialTheme.typography.titleLarge,
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                    ),
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        modifier = Modifier.navigationBarsPadding(),
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        DESTINATIONS.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                modifier = Modifier.testTag(dest.testTag),
                                icon = {
                                    val icon = if (selected) dest.selectedIcon else dest.unselectedIcon
                                    if (dest.route == ROUTE_APPS && state.builtApks.isNotEmpty()) {
                                        BadgedBox(badge = { Badge { Text(state.builtApks.size.toString()) } }) {
                                            Icon(icon, contentDescription = stringResource(dest.labelRes))
                                        }
                                    } else {
                                        Icon(icon, contentDescription = stringResource(dest.labelRes))
                                    }
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        DESTINATIONS.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                modifier = Modifier.testTag(dest.testTag),
                                icon = {
                                    val icon = if (selected) dest.selectedIcon else dest.unselectedIcon
                                    if (dest.route == ROUTE_APPS && state.builtApks.isNotEmpty()) {
                                        BadgedBox(badge = { Badge { Text(state.builtApks.size.toString()) } }) {
                                            Icon(icon, contentDescription = stringResource(dest.labelRes))
                                        }
                                    } else {
                                        Icon(icon, contentDescription = stringResource(dest.labelRes))
                                    }
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_BUILDER,
                    ) {
                        composable(ROUTE_BUILDER) {
                            BuilderScreen(
                                state = state,
                                viewModel = viewModel,
                                onInstallApk = handleInstallApk,
                                onShareApk = handleShareApk,
                                onSaveApk = handleSaveApk,
                            )
                        }
                        composable(ROUTE_APPS) {
                            AppsScreen(
                                records = state.builtApks,
                                viewModel = viewModel,
                                onInstallApk = handleInstallApk,
                                onShareApk = handleShareApk,
                                onSaveApk = handleSaveApk,
                                onNavigateToBuilder = { navigateTo(ROUTE_BUILDER) },
                            )
                        }
                        composable(ROUTE_SIGNING) {
                            SigningScreen(
                                state = state,
                                viewModel = viewModel,
                                onCopiedToast = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
