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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ArzenNumberData
import com.example.data.ArzenSmsApi
import com.example.data.Cloud2009Api
import com.example.data.DEV_TELEGRAM_HANDLE
import com.example.data.LocalEliteStore
import com.example.data.SmsLyticApi
import com.example.data.VirtualIdentity
import com.example.ui.EliteViewModel
import com.example.ui.components.ActiveNumberOtpBanner
import com.example.ui.components.AutoCreateSetupSheet
import com.example.ui.components.DeveloperSplashOverlay
import com.example.ui.components.EliteBottomControls
import com.example.ui.components.EliteTopBar
import com.example.ui.components.FacebookAppHelper
import com.example.ui.components.FacebookPaneView
import com.example.ui.components.FacebookRangesSheet
import com.example.ui.components.ForceFacebookAppSheet
import com.example.ui.components.InstalledFacebookApp
import com.example.ui.components.LiveConsoleSheet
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
                EliteRootApp()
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
fun EliteRootApp() {
    val context = LocalContext.current
    var showIntroSplash by remember { mutableStateOf(true) }
    var showWelcomeMsg by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(1000L)
        showWelcomeMsg = false
    }

    val eliteViewModel: EliteViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                EliteViewModel(
                    localStore = LocalEliteStore(app),
                    arzenApi = ArzenSmsApi(),
                    smsLyticApi = SmsLyticApi(),
                    cloud2009Api = Cloud2009Api()
                )
            }
        }
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF070B14))
    ) {
        EliteWorkspace(eliteViewModel = eliteViewModel)

        // Dynamic 1-second Welcome message banner
        androidx.compose.animation.AnimatedVisibility(
            visible = showWelcomeMsg,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 16.dp)
        ) {
            androidx.compose.material3.Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF10B981),
                shadowElevation = 8.dp
            ) {
                Text(
                    text = "Welcome to Nusha Tools",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        // 5-Second Welcome Overlay: @shakib_Ahmed_007 & clickable "Developed by Shakib"
        androidx.compose.animation.AnimatedVisibility(
            visible = showIntroSplash,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            DeveloperSplashOverlay(
                onOpenTelegramProfile = {
                    FacebookAppHelper.openTelegramProfile(context, DEV_TELEGRAM_HANDLE)
                },
                onFinished = {
                    showIntroSplash = false
                }
            )
        }
    }
}

@Composable
fun EliteWorkspace(
    eliteViewModel: EliteViewModel
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var showForceSheet by remember { mutableStateOf(false) }
    var showRangesSheet by remember { mutableStateOf(false) }
    var showConsoleSheet by remember { mutableStateOf(false) }
    var showAutoSetupSheet by remember { mutableStateOf(false) }

    var installedFacebookApps by remember {
        mutableStateOf<List<InstalledFacebookApp>>(emptyList())
    }

    val rangesState by eliteViewModel.rangesState.collectAsStateWithLifecycle()
    val smsLyticRangesState by eliteViewModel.smsLyticRangesState.collectAsStateWithLifecycle()
    val cloud2009RangesState by eliteViewModel.cloud2009RangesState.collectAsStateWithLifecycle()
    val consoleState by eliteViewModel.consoleState.collectAsStateWithLifecycle()
    val smsLyticConsoleState by eliteViewModel.smsLyticConsoleState.collectAsStateWithLifecycle()
    val cloud2009ConsoleState by eliteViewModel.cloud2009ConsoleState.collectAsStateWithLifecycle()
    val selectedPanel by eliteViewModel.selectedPanel.collectAsStateWithLifecycle()
    val autoCreateSession by eliteViewModel.autoCreateState.collectAsStateWithLifecycle()
    val customPassword by eliteViewModel.customPassword.collectAsStateWithLifecycle()
    val autoVirtualNameEnabled by eliteViewModel.autoVirtualNameEnabled.collectAsStateWithLifecycle()
    val virtualIdentity by eliteViewModel.virtualIdentity.collectAsStateWithLifecycle()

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

    val onSessionReadyCallback: (ArzenNumberData, VirtualIdentity, String) -> Unit =
        remember(manager) {
            { number, identity, password ->
                manager.startFacebookAutoCreateWithNumber(
                    fullNumber = number.fullNumber,
                    noPlusNumber = number.noPlusNumber,
                    firstName = identity.firstName,
                    lastName = identity.lastName,
                    password = password,
                    birthDay = identity.birthDay,
                    birthMonth = identity.birthMonth,
                    birthYear = identity.birthYear,
                    gender = identity.gender
                )
                coroutineScope.launch {
                    snackbarHostState.showSnackbar(
                        "Auto Create: ${identity.fullName} • ${number.fullNumber}"
                    )
                }
            }
        }

    val onOtpReceivedCallback: (String, String, ArzenNumberData) -> Unit =
        remember(manager) {
            { otp, _, _ ->
                manager.injectOtpIntoFacebook(otp, copyToClipboardAlso = true)
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("OTP $otp auto-pasted & submitting!")
                }
            }
        }

    // Auto-swap number when Facebook reports an existing account on the allocated number
    DisposableEffect(manager, eliteViewModel) {
        manager.onFacebookNumberAlreadyUsed = { _, reason ->
            eliteViewModel.swapToFreshNumber(
                reason = reason,
                isAutoDetectedDuplicate = true,
                onSessionReady = onSessionReadyCallback,
                onOtpReceived = onOtpReceivedCallback
            )
        }
        onDispose {
            manager.onFacebookNumberAlreadyUsed = null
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

    val anyOverlayOpen = showForceSheet || showRangesSheet || showConsoleSheet || showAutoSetupSheet
    BackHandler(enabled = anyOverlayOpen || manager.canAnyGoBack()) {
        when {
            showForceSheet -> showForceSheet = false
            showRangesSheet -> showRangesSheet = false
            showConsoleSheet -> showConsoleSheet = false
            showAutoSetupSheet -> showAutoSetupSheet = false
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
                EliteTopBar(
                    accountCount = manager.accountCount,
                    isAutoMode = manager.isAutoMode,
                    isTwoXSpeed = manager.isTwoXSpeed,
                    forcedAppLabel = manager.forcedAppLabel,
                    activeRangeLabel = autoCreateSession.selectedRange?.let { "${it.flagEmoji} ${it.range}" },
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
                    onOpenAutoSetup = {
                        showAutoSetupSheet = true
                    },
                    onOpenRangesSheet = {
                        eliteViewModel.loadFacebookRanges()
                        showRangesSheet = true
                    },
                    onOpenLiveConsole = {
                        showConsoleSheet = true
                    },
                    onSelectAccountCount = { count ->
                        manager.updateAccountCount(count)
                        coroutineScope.launch {
                            val msg = if (count == 1) {
                                "1 Facebook account active"
                            } else {
                                "$count Cloud active • Sync ON"
                            }
                            snackbarHostState.showSnackbar(msg)
                        }
                    },
                    onSetAutoMode = { enabled ->
                        manager.updateAutoMode(enabled)
                        coroutineScope.launch {
                            val msg = if (enabled) {
                                "Sync ON: Actions mirror across all panes"
                            } else {
                                "Sync OFF: Manual mode active"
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

                // Control Deck: Dark Mode & Desktop Site + UID, Cookies, 2x Speed + Pass Setup & 1-Tap Auto Create
                EliteBottomControls(
                    isDarkMode = manager.isDarkMode,
                    isDesktopMode = manager.isDesktopMode,
                    isTwoXSpeed = manager.isTwoXSpeed,
                    isAutoCreateActive = autoCreateSession.isActive,
                    customPasswordPreview = customPassword,
                    autoVirtualNameEnabled = autoVirtualNameEnabled,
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
                    },
                    onOpenAutoSetup = {
                        showAutoSetupSheet = true
                    },
                    onOneTapAutoCreate = {
                        eliteViewModel.startOneTapAutoCreate(
                            onSessionReady = onSessionReadyCallback,
                            onOtpReceived = onOtpReceivedCallback,
                            onFallbackError = { errMsg ->
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(errMsg)
                                }
                                showRangesSheet = true
                            }
                        )
                    }
                )

                // Active Auto-Create Virtual Name, Custom Pass, Number & OTP Box HUD
                ActiveNumberOtpBanner(
                    session = autoCreateSession,
                    onCopyNumber = { num ->
                        manager.copyPlainText("Phone Number", num)
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("Copied number: $num")
                        }
                    },
                    onCopyText = { label, value ->
                        manager.copyPlainText(label, value)
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("$label copied: $value")
                        }
                    },
                    onCopyAndPasteOtp = { otp ->
                        manager.injectOtpIntoFacebook(otp, copyToClipboardAlso = true)
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("OTP $otp copied & pasted!")
                        }
                    },
                    onSwapNumber = {
                        eliteViewModel.swapToFreshNumber(
                            reason = "Manual number swap",
                            isAutoDetectedDuplicate = false,
                            onSessionReady = onSessionReadyCallback,
                            onOtpReceived = onOtpReceivedCallback
                        )
                    },
                    onCancelSession = {
                        eliteViewModel.cancelActiveNumber()
                        manager.clearAutoCreateTargets()
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("Auto Create session stopped")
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
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    paneContents[0](2, false)
                                }
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    paneContents[1](2, false)
                                }
                            }
                        }
                        else -> {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    paneContents[0](3, false)
                                }
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    paneContents[1](3, false)
                                }
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    paneContents[2](3, false)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Auto Create Setup Sheet (Custom Password + Auto Virtual Name + Range Picker)
        if (showAutoSetupSheet) {
            AutoCreateSetupSheet(
                customPassword = customPassword,
                autoVirtualNameEnabled = autoVirtualNameEnabled,
                virtualIdentity = virtualIdentity,
                selectedRange = rangesState.selectedRange,
                onSavePassword = { pwd ->
                    eliteViewModel.updateCustomPassword(pwd)
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Custom password saved!")
                    }
                },
                onToggleAutoVirtualName = { enabled ->
                    eliteViewModel.setAutoVirtualNameEnabled(enabled)
                },
                onRegenerateVirtualName = {
                    eliteViewModel.regenerateVirtualIdentity()
                },
                onUpdateManualName = { first, last ->
                    eliteViewModel.setManualVirtualName(first, last)
                },
                onOpenRangePicker = {
                    showAutoSetupSheet = false
                    eliteViewModel.loadFacebookRanges()
                    showRangesSheet = true
                },
                onStartAutoCreate = {
                    showAutoSetupSheet = false
                    eliteViewModel.startOneTapAutoCreate(
                        onSessionReady = onSessionReadyCallback,
                        onOtpReceived = onOtpReceivedCallback,
                        onFallbackError = { errMsg ->
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(errMsg)
                            }
                        }
                    )
                },
                onDismiss = { showAutoSetupSheet = false }
            )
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
                },
                onRunInsideElite = { app, url ->
                    manager.runForceInsideElite(app, url)
                    showForceSheet = false
                    coroutineScope.launch {
                        val msg = if (app == null) {
                            "Running E lite Default inside app"
                        } else {
                            "Running ${app.label} inside E lite"
                        }
                        snackbarHostState.showSnackbar(msg)
                    }
                },
                onDismiss = { showForceSheet = false }
            )
        }

        // 3-Dot -> Facebook Ranges Sheet (Auto Facebook Create)
        if (showRangesSheet) {
            FacebookRangesSheet(
                state = rangesState,
                smsLyticState = smsLyticRangesState,
                cloud2009State = cloud2009RangesState,
                activePanel = selectedPanel,
                onSelectPanel = { panelIdx ->
                    eliteViewModel.selectPanel(panelIdx)
                },
                onRefreshArzen = { eliteViewModel.loadFacebookRanges() },
                onRefreshSmsLytic = { eliteViewModel.loadSmsLyticRanges() },
                onRefreshCloud2009 = { eliteViewModel.loadCloud2009Ranges() },
                onSelectArzenRange = { rangeItem ->
                    showRangesSheet = false
                    eliteViewModel.startAutoCreateWithRange(
                        rangeItem = rangeItem,
                        onSessionReady = onSessionReadyCallback,
                        onOtpReceived = onOtpReceivedCallback
                    )
                },
                onSelectSmsLyticRange = { rangeItem ->
                    showRangesSheet = false
                    eliteViewModel.startSmsLyticAutoCreateWithRange(
                        rangeItem = rangeItem,
                        onSessionReady = onSessionReadyCallback,
                        onOtpReceived = onOtpReceivedCallback
                    )
                },
                onSelectCloud2009Range = { rangeItem ->
                    showRangesSheet = false
                    eliteViewModel.startCloud2009AutoCreateWithRange(
                        rangeItem = rangeItem,
                        onSessionReady = onSessionReadyCallback,
                        onOtpReceived = onOtpReceivedCallback
                    )
                },
                onDismiss = { showRangesSheet = false }
            )
        }

        // 3-Dot -> Live Console (Facebook SMS Feed)
        if (showConsoleSheet) {
            LiveConsoleSheet(
                state = consoleState,
                smsLyticState = smsLyticConsoleState,
                cloud2009State = cloud2009ConsoleState,
                activePanel = selectedPanel,
                onSelectPanel = { panelIdx ->
                    eliteViewModel.selectPanel(panelIdx)
                },
                onStartArzenPolling = { eliteViewModel.startConsolePolling() },
                onStopArzenPolling = { eliteViewModel.stopConsolePolling() },
                onRefreshArzenNow = { eliteViewModel.refreshConsoleOnce() },
                onStartSmsLyticPolling = { eliteViewModel.startSmsLyticConsolePolling() },
                onStopSmsLyticPolling = { eliteViewModel.stopSmsLyticConsolePolling() },
                onRefreshSmsLyticNow = { eliteViewModel.refreshSmsLyticConsoleOnce() },
                onStartCloud2009Polling = { eliteViewModel.startCloud2009ConsolePolling() },
                onStopCloud2009Polling = { eliteViewModel.stopCloud2009ConsolePolling() },
                onRefreshCloud2009Now = { eliteViewModel.refreshCloud2009ConsoleOnce() },
                onUseRangeFromHit = { hit ->
                    showConsoleSheet = false
                    if (hit.server == "SMS Lytic") {
                        eliteViewModel.startSmsLyticAutoCreateWithRange(
                            rangeItem = com.example.data.FacebookRangeItem(
                                range = hit.range,
                                prefix = hit.range.replace("X", "", ignoreCase = true),
                                country = hit.country,
                                dial = "",
                                count = 1,
                                lastAt = hit.ts,
                                bulk = false,
                                isHot = true,
                                flagEmoji = hit.flagEmoji
                            ),
                            onSessionReady = onSessionReadyCallback,
                            onOtpReceived = onOtpReceivedCallback
                        )
                    } else if (hit.server == "Cloud 2009") {
                        eliteViewModel.startCloud2009AutoCreateWithRange(
                            rangeItem = com.example.data.FacebookRangeItem(
                                range = hit.range,
                                prefix = hit.range.replace("X", "", ignoreCase = true),
                                country = hit.country,
                                dial = "",
                                count = 1,
                                lastAt = hit.ts,
                                bulk = false,
                                isHot = true,
                                flagEmoji = hit.flagEmoji
                            ),
                            onSessionReady = onSessionReadyCallback,
                            onOtpReceived = onOtpReceivedCallback
                        )
                    } else {
                        eliteViewModel.startAutoCreateFromRangeString(
                            rangeCode = hit.range,
                            country = hit.country,
                            onSessionReady = onSessionReadyCallback,
                            onOtpReceived = onOtpReceivedCallback
                        )
                    }
                },
                onDismiss = { showConsoleSheet = false }
            )
        }
    }
}
