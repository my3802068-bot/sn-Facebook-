package com.example

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ADMIN_TELEGRAM_HANDLE
import com.example.data.ArzenSmsApi
import com.example.data.CredentialAuthHelper
import com.example.data.CredentialAuthHelper.authStateFlow
import com.example.data.EliteFirebaseRepository
import com.example.ui.EliteViewModel
import com.example.ui.UiState
import com.example.ui.components.ActiveNumberOtpBanner
import com.example.ui.components.AdminPanelSheet
import com.example.ui.components.AuthGateScreen
import com.example.ui.components.DeveloperSplashOverlay
import com.example.ui.components.DeviceLockScreen
import com.example.ui.components.EliteBottomControls
import com.example.ui.components.EliteTopBar
import com.example.ui.components.FacebookAppHelper
import com.example.ui.components.FacebookPaneView
import com.example.ui.components.FacebookRangesSheet
import com.example.ui.components.ForceFacebookAppSheet
import com.example.ui.components.InstalledFacebookApp
import com.example.ui.components.LiveConsoleSheet
import com.example.ui.components.MultiAccountManager
import com.example.ui.components.SmsHistorySheet
import com.example.ui.theme.MyApplicationTheme
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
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
    val isFirebaseInitialized = remember(context) {
        FirebaseApp.getApps(context).isNotEmpty() ||
            runCatching { FirebaseApp.initializeApp(context) != null }.getOrDefault(false)
    }
    var showIntroSplash by remember { mutableStateOf(true) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF070B14))
    ) {
        if (!isFirebaseInitialized) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFF101829)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "E lite • Firebase Setup Needed",
                            color = Color(0xFF38BDF8),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "এই APK-টি google-services.json ছাড়া বিল্ড হয়েছে। GitHub Repository Secrets-এ GOOGLE_SERVICES_JSON যোগ করে আবার বিল্ড করুন অথবা AI Studio থেকে APK ডাউনলোড করুন।",
                            color = Color(0xFFE2E8F0),
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            val auth = remember { Firebase.auth }
            val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
            val user = currentUser
            if (user == null) {
                AuthGateScreen(
                    onAuthSuccess = { },
                    canAttemptAutoSignIn = !showIntroSplash
                )
            } else {
            key(user.uid) {
                val eliteViewModel: EliteViewModel = viewModel(
                    key = user.uid,
                    factory = viewModelFactory {
                        initializer {
                            val app = checkNotNull(this[APPLICATION_KEY]) {
                                "APPLICATION_KEY missing from CreationExtras"
                            }
                            val dbId = app.getString(R.string.firestore_database_id)
                            val db = FirebaseFirestore.getInstance(dbId)
                            val deviceKey = EliteFirebaseRepository.getOrCreateLocalDeviceKey(app, user.uid)
                            val deviceName = EliteFirebaseRepository.getDeviceModelName()
                            EliteViewModel(
                                repository = EliteFirebaseRepository(db),
                                arzenApi = ArzenSmsApi(),
                                currentUserId = user.uid,
                                deviceKey = deviceKey,
                                deviceName = deviceName
                            )
                        }
                    }
                )

                val licenseState by eliteViewModel.deviceLicenseState.collectAsStateWithLifecycle()
                val credentialManager = remember(context) { CredentialManager.create(context) }
                val coroutineScope = rememberCoroutineScope()

                val license = (licenseState as? UiState.Success)?.data
                val isApproved = eliteViewModel.isAdmin || license?.status == "approved"

                if (isApproved) {
                    EliteWorkspace(
                        eliteViewModel = eliteViewModel,
                        onSignOut = {
                            CredentialAuthHelper.signOut(credentialManager, coroutineScope)
                        }
                    )
                } else {
                    val statusStr = license?.status ?: "pending"
                    val isLoading = licenseState is UiState.Loading
                    val errorMsg = (licenseState as? UiState.Error)?.message

                    DeviceLockScreen(
                        deviceKey = eliteViewModel.deviceKey,
                        licenseStatus = statusStr,
                        userEmail = user.email.orEmpty(),
                        isLoading = isLoading,
                        errorMessage = errorMsg,
                        onCopyKey = {
                            copyPlainText(context, "E lite Device Key", eliteViewModel.deviceKey)
                        },
                        onMessageOwnerTelegram = {
                            copyPlainText(context, "E lite Device Key", eliteViewModel.deviceKey)
                            val msg = "Assalamu Alaikum! Please approve my E lite Device Key:\n${eliteViewModel.deviceKey}"
                            FacebookAppHelper.openTelegramProfile(
                                context = context,
                                username = ADMIN_TELEGRAM_HANDLE,
                                prefillText = msg
                            )
                        },
                        onRetryRegistration = {
                            eliteViewModel.retryDeviceKeyRegistration()
                        },
                        onSignOut = {
                            CredentialAuthHelper.signOut(credentialManager, coroutineScope)
                        }
                    )
                }
            }
            }
        }

        // 5-Second Welcome Overlay: @shakib_Ahmed_007 & clickable "Admin • Developed by Shakib"
        AnimatedVisibility(
            visible = showIntroSplash,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            DeveloperSplashOverlay(
                onOpenTelegramProfile = {
                    FacebookAppHelper.openTelegramProfile(context, ADMIN_TELEGRAM_HANDLE)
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
    eliteViewModel: EliteViewModel,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var showForceSheet by remember { mutableStateOf(false) }
    var showRangesSheet by remember { mutableStateOf(false) }
    var showConsoleSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showAdminSheet by remember { mutableStateOf(false) }

    var installedFacebookApps by remember {
        mutableStateOf<List<InstalledFacebookApp>>(emptyList())
    }

    val rangesState by eliteViewModel.rangesState.collectAsStateWithLifecycle()
    val consoleState by eliteViewModel.consoleState.collectAsStateWithLifecycle()
    val autoCreateSession by eliteViewModel.autoCreateState.collectAsStateWithLifecycle()
    val smsHistoryState by eliteViewModel.smsHistoryState.collectAsStateWithLifecycle()
    val apiHistory by eliteViewModel.apiHistory.collectAsStateWithLifecycle()
    val allKeysState by eliteViewModel.allDeviceKeysState.collectAsStateWithLifecycle()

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

    val onNumberAllocatedCallback: (com.example.data.ArzenNumberData) -> Unit = remember(manager) {
        { number ->
            manager.startFacebookAutoCreateWithNumber(
                fullNumber = number.fullNumber,
                noPlusNumber = number.noPlusNumber
            )
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Number added to FB: ${number.fullNumber}")
            }
        }
    }

    val onOtpReceivedCallback: (String, String, com.example.data.ArzenNumberData) -> Unit =
        remember(manager) {
            { otp, _, _ ->
                manager.injectOtpIntoFacebook(otp, copyToClipboardAlso = true)
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("OTP $otp copied & pasted into Facebook!")
                }
            }
        }

    // Auto-swap number when Facebook reports an existing account on the allocated number
    DisposableEffect(manager, eliteViewModel) {
        manager.onFacebookNumberAlreadyUsed = { _, reason ->
            eliteViewModel.swapToFreshNumber(
                reason = reason,
                isAutoDetectedDuplicate = true,
                onNumberAllocated = onNumberAllocatedCallback,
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

    val anyOverlayOpen = showForceSheet || showRangesSheet || showConsoleSheet || showHistorySheet || showAdminSheet
    BackHandler(enabled = anyOverlayOpen || manager.canAnyGoBack()) {
        when {
            showForceSheet -> showForceSheet = false
            showRangesSheet -> showRangesSheet = false
            showConsoleSheet -> showConsoleSheet = false
            showHistorySheet -> showHistorySheet = false
            showAdminSheet -> showAdminSheet = false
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
                    isAdmin = eliteViewModel.isAdmin,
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
                    onOpenRangesSheet = {
                        eliteViewModel.loadFacebookRanges()
                        showRangesSheet = true
                    },
                    onOpenLiveConsole = {
                        showConsoleSheet = true
                    },
                    onOpenHistorySheet = {
                        eliteViewModel.refreshApiHistory()
                        showHistorySheet = true
                    },
                    onOpenAdminPanel = {
                        showAdminSheet = true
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
                    },
                    onSignOut = {
                        eliteViewModel.cancelActiveNumber()
                        manager.clearAutoCreateTargets()
                        onSignOut()
                    }
                )

                // Top Control Deck: Dark Mode & Desktop Site above UID Copy, Cookies Copy & 2x Speed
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

                // Active Auto-Create Number & OTP Box HUD
                ActiveNumberOtpBanner(
                    session = autoCreateSession,
                    onCopyNumber = { num ->
                        manager.copyPlainText("Phone Number", num)
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("Copied number: $num")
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
                            onNumberAllocated = onNumberAllocatedCallback,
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
                onRefresh = { eliteViewModel.loadFacebookRanges() },
                onSelectRange = { rangeItem ->
                    showRangesSheet = false
                    eliteViewModel.startAutoCreateWithRange(
                        rangeItem = rangeItem,
                        onNumberAllocated = onNumberAllocatedCallback,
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
                onStartPolling = { eliteViewModel.startConsolePolling() },
                onStopPolling = { eliteViewModel.stopConsolePolling() },
                onRefreshNow = { eliteViewModel.refreshConsoleOnce() },
                onUseRangeFromHit = { hit ->
                    showConsoleSheet = false
                    eliteViewModel.startAutoCreateFromRangeString(
                        rangeCode = hit.range,
                        country = hit.country,
                        onNumberAllocated = onNumberAllocatedCallback,
                        onOtpReceived = onOtpReceivedCallback
                    )
                },
                onDismiss = { showConsoleSheet = false }
            )
        }

        // 3-Dot -> Number & OTP History
        if (showHistorySheet) {
            SmsHistorySheet(
                firestoreHistoryState = smsHistoryState,
                apiHistory = apiHistory,
                onRefresh = { eliteViewModel.refreshApiHistory() },
                onCopyNumber = { num ->
                    manager.copyPlainText("Phone Number", num)
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("Copied: $num")
                    }
                },
                onCopyOtp = { otp ->
                    manager.copyPlainText("OTP Code", otp)
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar("OTP copied: $otp")
                    }
                },
                onDismiss = { showHistorySheet = false }
            )
        }

        // Admin Key Approval Panel
        if (showAdminSheet && eliteViewModel.isAdmin) {
            AdminPanelSheet(
                keysState = allKeysState,
                onApproveKey = { key ->
                    eliteViewModel.adminApproveKey(key) { res ->
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(
                                if (res.isSuccess) "Approved key: $key"
                                else res.exceptionOrNull()?.message ?: "Approve failed"
                            )
                        }
                    }
                },
                onRevokeKey = { key ->
                    eliteViewModel.adminRevokeKey(key) { res ->
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(
                                if (res.isSuccess) "Revoked key: $key"
                                else res.exceptionOrNull()?.message ?: "Revoke failed"
                            )
                        }
                    }
                },
                onDismiss = { showAdminSheet = false }
            )
        }
    }
}

private fun copyPlainText(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}
