package com.example

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.ValueCallback
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.ui.components.DeveloperSplashOverlay
import com.example.ui.components.EliteBottomControls
import com.example.ui.components.EliteTopBar
import com.example.ui.components.FacebookAppHelper
import com.example.ui.components.FacebookPaneView
import com.example.ui.components.ForceFacebookAppSheet
import com.example.ui.components.InstalledFacebookApp
import com.example.ui.components.MultiAccountManager
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ensureWebViewCacheDirs()
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme(darkTheme = true) {
                EliteApp()
            }
        }
    }

    private fun ensureWebViewCacheDirs() {
        try {
            val baseCache = java.io.File(cacheDir, "WebView/Default/HTTP Cache/Code Cache")
            java.io.File(baseCache, "js").mkdirs()
            java.io.File(baseCache, "wasm").mkdirs()
        } catch (_: Throwable) {
        }
    }
}

@Composable
fun EliteApp() {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var showIntroSplash by remember { mutableStateOf(true) }
    var showForceSheet by remember { mutableStateOf(false) }
    var installedFacebookApps by remember {
        mutableStateOf<List<InstalledFacebookApp>>(emptyList())
    }

    // File chooser for photo/file uploads inside Facebook WebViews
    var fileUploadCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val intentData = result.data
            val uris: Array<Uri>? = when {
                intentData?.data != null -> arrayOf(intentData.data!!)
                intentData?.clipData != null -> {
                    val count = intentData.clipData!!.itemCount
                    Array(count) { i -> intentData.clipData!!.getItemAt(i).uri }
                }
                else -> null
            }
            fileUploadCallback?.onReceiveValue(uris)
        } else {
            fileUploadCallback?.onReceiveValue(null)
        }
        fileUploadCallback = null
    }

    val manager = remember {
        MultiAccountManager(context) { callback, params ->
            fileUploadCallback?.onReceiveValue(null)
            fileUploadCallback = callback
            try {
                val intent = params?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                    type = "*/*"
                    addCategory(Intent.CATEGORY_OPENABLE)
                }
                fileChooserLauncher.launch(intent)
                true
            } catch (_: Exception) {
                fileUploadCallback = null
                false
            }
        }
    }

    // Preserve active WebViews across 1 / 2 / 3 layout changes
    val paneContents = remember(manager) {
        List(3) { index ->
            movableContentOf<Int, Boolean> { totalPanes, compactWidth ->
                FacebookPaneView(
                    paneIndex = index,
                    totalPanes = totalPanes,
                    isCompactWidth = compactWidth,
                    isMultiSyncEnabled = manager.isAutoMode,
                    isLastActive = manager.lastActivePane == index,
                    manager = manager,
                    onPaneTouched = { touchedIdx ->
                        manager.lastActivePane = touchedIdx
                    }
                )
            }
        }
    }

    BackHandler(enabled = showForceSheet || manager.canAnyGoBack()) {
        when {
            showForceSheet -> showForceSheet = false
            else -> manager.handleSystemBack()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF070B14))
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A0F1A))
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
            contentWindowInsets = WindowInsets(0.dp),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = Color(0xFF070B14)
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                // Top Bar with Clear Data icon, Force Facebook App icon, and 3-Dot Menu
                EliteTopBar(
                    accountCount = manager.accountCount,
                    isAutoMode = manager.isAutoMode,
                    isTwoXSpeed = manager.isTwoXSpeed,
                    forcedAppLabel = manager.forcedAppLabel,
                    onClearAllData = {
                        manager.clearAllData {
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar("All Facebook data & cookies cleared!")
                            }
                        }
                    },
                    onOpenForceSheet = {
                        installedFacebookApps = FacebookAppHelper.discoverInstalledFacebookApps(context)
                        showForceSheet = true
                    },
                    onSelectAccountCount = { count ->
                        manager.updateAccountCount(count)
                        coroutineScope.launch {
                            val msg = if (count == 1) {
                                "1 Facebook account active"
                            } else {
                                "$count Cloud active • Auto Mode ON"
                            }
                            snackbarHostState.showSnackbar(msg)
                        }
                    },
                    onSetAutoMode = { enabled ->
                        manager.updateAutoMode(enabled)
                        coroutineScope.launch {
                            val msg = if (enabled) {
                                "Auto Mode ON: Actions mirror across all panes"
                            } else {
                                "Auto Mode OFF: Manual mode active"
                            }
                            snackbarHostState.showSnackbar(msg)
                        }
                    },
                    onReloadAll = {
                        manager.reloadAll()
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("Reloading Facebook...")
                        }
                    }
                )

                // Multi-Account Home Page Grid (1 to 3 Facebook panes)
                val count = manager.accountCount
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color(0xFF070B14))
                        .then(if (count > 1) Modifier.padding(4.dp) else Modifier)
                ) {
                    when (count) {
                        1 -> {
                            Box(modifier = Modifier.fillMaxSize()) {
                                paneContents[0](1, false)
                            }
                        }
                        2 -> {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                ) {
                                    paneContents[0](2, false)
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                ) {
                                    paneContents[1](2, false)
                                }
                            }
                        }
                        else -> {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                ) {
                                    paneContents[0](3, false)
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                ) {
                                    paneContents[1](3, false)
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                ) {
                                    paneContents[2](3, false)
                                }
                            }
                        }
                    }
                }

                // Bottom Control Deck:
                // Row 1 (Above action buttons): Dark Mode (OFF/ON) & Desktop Site (OFF/ON)
                // Row 2 (Action buttons): UID Copy, Cookies Copy, and 2x Speed
                EliteBottomControls(
                    isDarkMode = manager.isDarkMode,
                    isDesktopMode = manager.isDesktopMode,
                    isTwoXSpeed = manager.isTwoXSpeed,
                    activePaneNumber = manager.lastActivePane + 1,
                    totalPanes = manager.accountCount,
                    onToggleDarkMode = { enabled ->
                        manager.updateDarkMode(enabled)
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(
                                if (enabled) "Dark Mode ON" else "Dark Mode OFF"
                            )
                        }
                    },
                    onToggleDesktopMode = { enabled ->
                        manager.updateDesktopMode(enabled)
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(
                                if (enabled) "Desktop Site ON" else "Desktop Site OFF"
                            )
                        }
                    },
                    onCopyUid = {
                        manager.copyActiveAccountUid { _, msg ->
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(msg)
                            }
                        }
                    },
                    onCopyCookies = {
                        manager.copyActiveAccountCookies { _, msg ->
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(msg)
                            }
                        }
                    },
                    onToggleTwoXSpeed = { enabled ->
                        manager.updateTwoXSpeed(enabled)
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(
                                if (enabled) "2× Speed Mode ON" else "2× Speed Mode OFF"
                            )
                        }
                    }
                )
            }
        }

        // Force Facebook App Selection & Face Join Sheet
        if (showForceSheet) {
            ForceFacebookAppSheet(
                installedApps = installedFacebookApps,
                selectedPackage = manager.forcedAppPackage,
                currentPageUrl = manager.getActivePaneUrl(),
                onRefreshApps = {
                    installedFacebookApps = FacebookAppHelper.discoverInstalledFacebookApps(context)
                },
                onSelectApp = { app ->
                    manager.selectForcedApp(app)
                    coroutineScope.launch {
                        val msg = if (app == null) {
                            "Using E lite Built-in Browser"
                        } else {
                            "Selected ${app.label} for Force Join"
                        }
                        snackbarHostState.showSnackbar(msg)
                    }
                },
                onLaunchFaceJoin = { pkg, url ->
                    val opened = FacebookAppHelper.openInFacebookApp(context, pkg, url)
                    showForceSheet = false
                    if (!opened) {
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("Unable to launch selected Facebook app")
                        }
                    }
                },
                onDismiss = { showForceSheet = false }
            )
        }

        // 5-Second Welcome Overlay: @shakib_Ahmed_007 & clickable "Developed by Shakib"
        AnimatedVisibility(
            visible = showIntroSplash,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            DeveloperSplashOverlay(
                onOpenTelegramProfile = {
                    FacebookAppHelper.openTelegramProfile(context, "shakib_Ahmed_007")
                },
                onFinished = {
                    showIntroSplash = false
                }
            )
        }
    }
}
