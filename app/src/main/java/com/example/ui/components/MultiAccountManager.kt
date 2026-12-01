package com.example.ui.components

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.webkit.ProfileStore
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject
import kotlin.math.hypot

const val FACEBOOK_LOGIN_URL = "https://m.facebook.com/"
const val FACEBOOK_DESKTOP_URL = "https://www.facebook.com/"
const val MODERN_MOBILE_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.7049.111 Mobile Safari/537.36"
const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.7049.115 Safari/537.36"

class SyncWebView(context: Context) : WebView(context) {
    var onDragTouchEvent: ((MotionEvent) -> Unit)? = null
    var onUserInteractStart: (() -> Unit)? = null
    var isReplayingTouch: Boolean = false

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private var pendingDownEvent: MotionEvent? = null
    private var downX = 0f
    private var downY = 0f
    private var isDraggingGesture = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!isReplayingTouch) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    onUserInteractStart?.invoke()
                    pendingDownEvent?.recycle()
                    pendingDownEvent = MotionEvent.obtain(ev)
                    downX = ev.x
                    downY = ev.y
                    isDraggingGesture = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!isDraggingGesture) {
                        val dist = hypot(ev.x - downX, ev.y - downY)
                        if (dist > touchSlop) {
                            isDraggingGesture = true
                            pendingDownEvent?.let { down ->
                                onDragTouchEvent?.invoke(down)
                                down.recycle()
                            }
                            pendingDownEvent = null
                            onDragTouchEvent?.invoke(ev)
                        }
                    } else {
                        onDragTouchEvent?.invoke(ev)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (isDraggingGesture) {
                        onDragTouchEvent?.invoke(ev)
                    }
                    pendingDownEvent?.recycle()
                    pendingDownEvent = null
                    isDraggingGesture = false
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun requestFocus(direction: Int, previouslyFocusedRect: Rect?): Boolean {
        if (isReplayingTouch) {
            return false
        }
        return super.requestFocus(direction, previouslyFocusedRect)
    }

    override fun onDetachedFromWindow() {
        pendingDownEvent?.recycle()
        pendingDownEvent = null
        super.onDetachedFromWindow()
    }
}

class EliteSyncBridge(
    private val paneIndex: Int,
    private val onEventCaptured: (sourcePane: Int, payloadJson: String) -> Unit,
    private val onNumberUsedCaptured: (sourcePane: Int, reason: String) -> Unit
) {
    @JavascriptInterface
    fun onAction(payloadJson: String) {
        onEventCaptured(paneIndex, payloadJson)
    }

    @JavascriptInterface
    fun onNumberAlreadyUsed(reason: String) {
        onNumberUsedCaptured(paneIndex, reason)
    }
}

class MultiAccountManager(
    private val context: Context,
    val onFileChooserRequested: (ValueCallback<Array<Uri>>?, WebChromeClient.FileChooserParams?) -> Boolean
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val webViews = mutableMapOf<Int, SyncWebView>()
    private val defaultUserAgents = mutableMapOf<Int, String>()
    private val compactFlags = mutableMapOf<Int, Boolean>()
    private var lastUserInteractionMs = 0L

    var onFacebookNumberAlreadyUsed: ((paneIndex: Int, reason: String) -> Unit)? = null
    private var isAutoCreateRunning: Boolean = false
    private var activeTargetFullNumber: String? = null
    private var activeTargetNoPlusNumber: String? = null
    private var activeTargetFirstName: String? = null
    private var activeTargetLastName: String? = null
    private var activeTargetPassword: String? = null
    private var activeTargetBirthDay: Int = 12
    private var activeTargetBirthMonth: Int = 6
    private var activeTargetBirthYear: Int = 1999
    private var activeTargetGender: String? = null
    private var activeTargetOtp: String? = null
    private var lastDuplicateReportMs: Long = 0L

    var accountCount by mutableIntStateOf(1)
        private set

    var isAutoMode by mutableStateOf(false)
        private set

    var isDarkMode by mutableStateOf(true)
        private set

    var isDesktopMode by mutableStateOf(false)
        private set

    var isTwoXSpeed by mutableStateOf(false)
        private set

    var forcedAppPackage by mutableStateOf<String?>(null)
        private set

    var forcedAppLabel by mutableStateOf<String?>(null)
        private set

    var lastActivePane by mutableIntStateOf(0)

    val paneLoadingProgress = mutableStateMapOf<Int, Int>()
    val paneErrors = mutableStateMapOf<Int, String?>()

    fun getInitialUrl(): String = if (isDesktopMode) FACEBOOK_DESKTOP_URL else FACEBOOK_LOGIN_URL

    fun getActivePaneUrl(): String? = webViews[lastActivePane]?.url ?: webViews[0]?.url

    fun updateAccountCount(newCount: Int) {
        val clamped = newCount.coerceIn(1, 3)
        val previous = accountCount
        accountCount = clamped
        if (clamped > 1 && previous == 1) {
            isAutoMode = true
        } else if (clamped == 1) {
            isAutoMode = false
        }
        if (lastActivePane >= clamped) {
            lastActivePane = 0
        }
        val keysToRemove = webViews.keys.filter { it >= clamped }
        keysToRemove.forEach { idx ->
            webViews.remove(idx)?.destroy()
            defaultUserAgents.remove(idx)
            compactFlags.remove(idx)
            paneLoadingProgress.remove(idx)
            paneErrors.remove(idx)
        }
    }

    fun updateAutoMode(enabled: Boolean) {
        isAutoMode = if (accountCount > 1) enabled else false
    }

    fun updateDarkMode(enabled: Boolean) {
        isDarkMode = enabled
        for (idx in 0 until accountCount) {
            webViews[idx]?.let { applyDarkModeCss(it, enabled) }
        }
    }

    fun updateTwoXSpeed(enabled: Boolean) {
        isTwoXSpeed = enabled
        for (idx in 0 until accountCount) {
            webViews[idx]?.let { applySpeedModeJs(it, enabled) }
        }
    }

    fun selectForcedApp(app: InstalledFacebookApp?) {
        forcedAppPackage = app?.packageName
        forcedAppLabel = app?.label
        for (idx in 0 until accountCount) {
            val view = webViews[idx] ?: continue
            val isCompact = compactFlags[idx] ?: false
            applyViewSettings(view, idx, isCompact, isDesktopMode)
        }
    }

    fun runForceInsideElite(app: InstalledFacebookApp?, rawTargetUrl: String?) {
        if (app != null) {
            forcedAppPackage = app.packageName
            forcedAppLabel = app.label
        }
        val targetUrl = resolveInsideFacebookUrl(rawTargetUrl)
        for (idx in 0 until accountCount) {
            val view = webViews[idx] ?: continue
            val isCompact = compactFlags[idx] ?: false
            applyViewSettings(view, idx, isCompact, isDesktopMode)
            if (targetUrl != null) {
                if (isAutoMode || idx == lastActivePane) {
                    view.loadUrl(targetUrl)
                }
            } else if (view.url.isNullOrBlank() || view.url == "about:blank") {
                view.loadUrl(getInitialUrl())
            } else if (idx == lastActivePane || isAutoMode) {
                view.reload()
            }
        }
    }

    fun resolveInsideFacebookUrl(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val base = if (isDesktopMode) "https://www.facebook.com" else "https://m.facebook.com"
        return when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.startsWith("fb://facewebmodal/f") -> {
                try {
                    val uri = Uri.parse(trimmed)
                    uri.getQueryParameter("href") ?: "$base/"
                } catch (_: Throwable) {
                    "$base/"
                }
            }
            trimmed.startsWith("fb://group/") -> {
                val id = trimmed.removePrefix("fb://group/").trim('/')
                "$base/groups/$id"
            }
            trimmed.startsWith("fb://profile/") -> {
                val id = trimmed.removePrefix("fb://profile/").trim('/')
                "$base/profile.php?id=$id"
            }
            trimmed.startsWith("fb://page/") -> {
                val id = trimmed.removePrefix("fb://page/").trim('/')
                "$base/$id"
            }
            trimmed.startsWith("fb://") -> "$base/"
            trimmed.contains("facebook.com", ignoreCase = true) || trimmed.contains("fb.me", ignoreCase = true) ->
                "https://$trimmed"
            else -> "$base/$trimmed"
        }
    }

    fun updateDesktopMode(enabled: Boolean) {
        if (isDesktopMode == enabled) return
        isDesktopMode = enabled
        for (idx in 0 until accountCount) {
            val view = webViews[idx] ?: continue
            val isCompact = compactFlags[idx] ?: false
            applyViewSettings(view, idx, isCompact, enabled)
            val currentUrl = view.url ?: ""
            if (enabled) {
                if (currentUrl.contains("://m.facebook.com") || currentUrl.contains("://mbasic.facebook.com")) {
                    view.loadUrl(
                        currentUrl
                            .replace("://m.facebook.com", "://www.facebook.com")
                            .replace("://mbasic.facebook.com", "://www.facebook.com")
                    )
                } else if (currentUrl.isBlank() || currentUrl == "about:blank") {
                    view.loadUrl(FACEBOOK_DESKTOP_URL)
                } else {
                    view.reload()
                }
            } else {
                if (currentUrl.contains("://www.facebook.com") || currentUrl.contains("://web.facebook.com")) {
                    view.loadUrl(
                        currentUrl
                            .replace("://www.facebook.com", "://m.facebook.com")
                            .replace("://web.facebook.com", "://m.facebook.com")
                    )
                } else if (currentUrl.isBlank() || currentUrl == "about:blank") {
                    view.loadUrl(FACEBOOK_LOGIN_URL)
                } else {
                    view.reload()
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun configureWebView(webView: SyncWebView, paneIndex: Int, isCompactWidth: Boolean) {
        webViews[paneIndex] = webView
        compactFlags[paneIndex] = isCompactWidth

        // Pane 0 uses Default profile; Panes 1..2 use isolated named profiles when supported
        if (paneIndex > 0 && WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            val profileName = "nusha_acc_${paneIndex + 1}"
            try {
                val profileCache = java.io.File(context.cacheDir, "WebView/$profileName/HTTP Cache/Code Cache")
                java.io.File(profileCache, "js").mkdirs()
                java.io.File(profileCache, "wasm").mkdirs()
                WebViewCompat.setProfile(webView, profileName)
                val profile = ProfileStore.getInstance().getProfile(profileName)
                profile?.cookieManager?.let { cm ->
                    cm.setAcceptCookie(true)
                    cm.setAcceptThirdPartyCookies(webView, true)
                }
            } catch (_: Throwable) {
                val cm = CookieManager.getInstance()
                cm.setAcceptCookie(true)
                cm.setAcceptThirdPartyCookies(webView, true)
            }
        } else {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(webView, true)
        }

        defaultUserAgents[paneIndex] = webView.settings.userAgentString
        applyViewSettings(webView, paneIndex, isCompactWidth, isDesktopMode)

        webView.isVerticalScrollBarEnabled = false
        webView.isHorizontalScrollBarEnabled = false
        webView.isHapticFeedbackEnabled = true

        webView.onUserInteractStart = {
            lastActivePane = paneIndex
            lastUserInteractionMs = System.currentTimeMillis()
        }

        webView.onDragTouchEvent = { ev ->
            mirrorDragTouchEvent(paneIndex, ev)
        }

        webView.addJavascriptInterface(
            EliteSyncBridge(
                paneIndex = paneIndex,
                onEventCaptured = { sourcePane, payloadJson ->
                    handleCapturedJsEvent(sourcePane, payloadJson)
                },
                onNumberUsedCaptured = { sourcePane, reason ->
                    mainHandler.post {
                        val now = System.currentTimeMillis()
                        if (activeTargetFullNumber != null && now - lastDuplicateReportMs > 4000L) {
                            lastDuplicateReportMs = now
                            onFacebookNumberAlreadyUsed?.invoke(sourcePane, reason)
                        }
                    }
                }
            ),
            "EliteBridge"
        )
    }

    private fun buildModernMobileUa(rawDefaultUa: String?): String {
        val raw = rawDefaultUa.orEmpty()
        if (raw.isBlank()) return MODERN_MOBILE_USER_AGENT
        // Strip Android WebView markers ("; wv" and "Version/4.0") so Facebook serves the latest modern Mobile Chrome web version instead of legacy WebView fallback
        val cleaned = raw
            .replace("; wv)", ")")
            .replace("; wv;", ";")
            .replace(Regex("""\bVersion/\d+(?:\.\d+)*\s*"""), "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
        val chromeMatch = Regex("""Chrome/(\d+)""").find(cleaned)
        val chromeMajor = chromeMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        return if (cleaned.contains("Chrome/") && chromeMajor >= 130) {
            cleaned
        } else {
            MODERN_MOBILE_USER_AGENT
        }
    }

    private fun applyViewSettings(
        webView: SyncWebView,
        paneIndex: Int,
        isCompactWidth: Boolean,
        desktopMode: Boolean
    ) {
        val baseMobileUa = defaultUserAgents[paneIndex] ?: webView.settings.userAgentString
        val effectiveMobileUa = buildModernMobileUa(baseMobileUa)

        webView.settings.apply {
            javaScriptEnabled = true
            javaScriptCanOpenWindowsAutomatically = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = desktopMode
            displayZoomControls = false
            setSupportZoom(desktopMode)
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            cacheMode = WebSettings.LOAD_DEFAULT

            if (desktopMode) {
                userAgentString = DESKTOP_USER_AGENT
                textZoom = 100
            } else {
                userAgentString = effectiveMobileUa
                textZoom = if (isCompactWidth) 88 else 100
            }
        }

        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                @Suppress("DEPRECATION")
                WebSettingsCompat.setRequestedWithHeaderOriginAllowList(webView.settings, emptySet())
            }
        } catch (_: Throwable) {
        }

        when {
            desktopMode -> webView.setInitialScale(0)
            isCompactWidth -> webView.setInitialScale(78)
            else -> webView.setInitialScale(0)
        }
    }

    fun updatePaneDensity(paneIndex: Int, isCompactWidth: Boolean) {
        compactFlags[paneIndex] = isCompactWidth
        val view = webViews[paneIndex] ?: return
        applyViewSettings(view, paneIndex, isCompactWidth, isDesktopMode)
    }

    fun unregisterWebView(paneIndex: Int) {
        webViews.remove(paneIndex)?.destroy()
        defaultUserAgents.remove(paneIndex)
        compactFlags.remove(paneIndex)
        paneLoadingProgress.remove(paneIndex)
        paneErrors.remove(paneIndex)
    }

    fun injectAppAndSyncScripts(webView: WebView) {
        webView.evaluateJavascript(APP_SHELL_JS, null)
        webView.evaluateJavascript(SYNC_LISTENER_JS, null)
        webView.evaluateJavascript(AUTO_CREATE_WATCHER_JS, null)
        applyDarkModeCss(webView, isDarkMode)
        applySpeedModeJs(webView, isTwoXSpeed)
        pushAutoFillTargetsToView(webView)
    }

    fun startFacebookAutoCreateWithNumber(
        fullNumber: String,
        noPlusNumber: String,
        firstName: String,
        lastName: String,
        password: String,
        birthDay: Int,
        birthMonth: Int,
        birthYear: Int,
        gender: String
    ) {
        isAutoCreateRunning = true
        activeTargetFullNumber = fullNumber
        activeTargetNoPlusNumber = noPlusNumber
        activeTargetFirstName = firstName
        activeTargetLastName = lastName
        activeTargetPassword = password
        activeTargetBirthDay = birthDay
        activeTargetBirthMonth = birthMonth
        activeTargetBirthYear = birthYear
        activeTargetGender = gender
        activeTargetOtp = null

        val signupUrl = if (isDesktopMode) {
            "https://www.facebook.com/r.php"
        } else {
            "https://m.facebook.com/reg/"
        }

        val targetPanes = if (isAutoMode && accountCount > 1) {
            (0 until accountCount).toList()
        } else {
            listOf(lastActivePane.coerceIn(0, (accountCount - 1).coerceAtLeast(0)))
        }

        targetPanes.forEach { idx ->
            val view = webViews[idx] ?: return@forEach
            val cur = view.url.orEmpty().lowercase()
            val alreadyInReg = cur.contains("/reg") || cur.contains("/r.php") || cur.contains("createaccount")
            if (!alreadyInReg) {
                view.loadUrl(signupUrl)
            } else {
                pushAutoFillTargetsToView(view, forceFill = true)
            }
        }
    }

    fun injectOtpIntoFacebook(otp: String, copyToClipboardAlso: Boolean = true) {
        val cleanOtp = otp.trim()
        if (cleanOtp.isBlank()) return
        activeTargetOtp = cleanOtp
        if (copyToClipboardAlso) {
            copyToClipboard("Facebook OTP", cleanOtp)
        }

        val targetPanes = if (isAutoMode && accountCount > 1) {
            (0 until accountCount).toList()
        } else {
            listOf(lastActivePane.coerceIn(0, (accountCount - 1).coerceAtLeast(0)))
        }
        targetPanes.forEach { idx ->
            val view = webViews[idx] ?: return@forEach
            pushAutoFillTargetsToView(view, forceFill = true)
        }
    }

    fun clearAutoCreateTargets() {
        isAutoCreateRunning = false
        activeTargetFullNumber = null
        activeTargetNoPlusNumber = null
        activeTargetFirstName = null
        activeTargetLastName = null
        activeTargetPassword = null
        activeTargetGender = null
        activeTargetOtp = null
        for (idx in 0 until accountCount) {
            webViews[idx]?.evaluateJavascript(
                """
                window.__eliteAutoCreateActive = false;
                window.__eliteTargetNumber = '';
                window.__eliteTargetNoPlus = '';
                window.__eliteTargetFirstName = '';
                window.__eliteTargetLastName = '';
                window.__eliteTargetPassword = '';
                window.__eliteTargetGender = '';
                window.__eliteTargetOtp = '';
                """.trimIndent(),
                null
            )
        }
    }

    fun copyPlainText(label: String, text: String) {
        copyToClipboard(label, text)
    }

    private fun pushAutoFillTargetsToView(webView: WebView, forceFill: Boolean = false) {
        val activeFlag = if (isAutoCreateRunning) "true" else "false"
        val full = JSONObject.quote(activeTargetFullNumber.orEmpty())
        val noPlus = JSONObject.quote(activeTargetNoPlusNumber.orEmpty())
        val firstName = JSONObject.quote(activeTargetFirstName.orEmpty())
        val lastName = JSONObject.quote(activeTargetLastName.orEmpty())
        val password = JSONObject.quote(activeTargetPassword.orEmpty())
        val gender = JSONObject.quote(activeTargetGender.orEmpty())
        val otp = JSONObject.quote(activeTargetOtp.orEmpty())
        val force = if (forceFill) "true" else "false"
        val js = """
            (function() {
                window.__eliteAutoCreateActive = $activeFlag;
                window.__eliteTargetNumber = $full;
                window.__eliteTargetNoPlus = $noPlus;
                window.__eliteTargetFirstName = $firstName;
                window.__eliteTargetLastName = $lastName;
                window.__eliteTargetPassword = $password;
                window.__eliteTargetBirthDay = $activeTargetBirthDay;
                window.__eliteTargetBirthMonth = $activeTargetBirthMonth;
                window.__eliteTargetBirthYear = $activeTargetBirthYear;
                window.__eliteTargetGender = $gender;
                window.__eliteTargetOtp = $otp;
                if (window.__eliteRunAutoFill) window.__eliteRunAutoFill($force);
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    private fun applyDarkModeCss(webView: WebView, enabled: Boolean) {
        val js = if (enabled) {
            """
            (function() {
                var style = document.getElementById('elite-dark-mode');
                if (!style) {
                    style = document.createElement('style');
                    style.id = 'elite-dark-mode';
                    style.textContent = 'html { filter: invert(90%) hue-rotate(180deg) !important; background: #0d1117 !important; } img, video, [style*="background-image"] { filter: invert(100%) hue-rotate(180deg) !important; }';
                    (document.head || document.documentElement).appendChild(style);
                }
            })();
            """.trimIndent()
        } else {
            """
            (function() {
                var style = document.getElementById('elite-dark-mode');
                if (style) style.remove();
            })();
            """.trimIndent()
        }
        webView.evaluateJavascript(js, null)
    }

    private fun applySpeedModeJs(webView: WebView, enabled: Boolean) {
        val js = if (enabled) {
            """
            (function() {
                window.__elite2x = true;
                var style = document.getElementById('elite-2x-speed');
                if (!style) {
                    style = document.createElement('style');
                    style.id = 'elite-2x-speed';
                    style.textContent = '*, *::before, *::after { transition-duration: 0.001ms !important; animation-duration: 0.001ms !important; scroll-behavior: auto !important; touch-action: manipulation !important; }';
                    (document.head || document.documentElement).appendChild(style);
                }
            })();
            """.trimIndent()
        } else {
            """
            (function() {
                window.__elite2x = false;
                var style = document.getElementById('elite-2x-speed');
                if (style) style.remove();
            })();
            """.trimIndent()
        }
        webView.evaluateJavascript(js, null)
    }

    private fun getCookieManagerForPane(paneIndex: Int): CookieManager {
        if (paneIndex > 0 && WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            try {
                val profileName = "nusha_acc_${paneIndex + 1}"
                val profile = ProfileStore.getInstance().getProfile(profileName)
                if (profile?.cookieManager != null) {
                    return profile.cookieManager
                }
            } catch (_: Throwable) {
            }
        }
        return CookieManager.getInstance()
    }

    private fun collectFacebookCookies(paneIndex: Int): String {
        val cm = getCookieManagerForPane(paneIndex)
        cm.flush()
        val domains = listOf(
            "https://m.facebook.com",
            "https://www.facebook.com",
            "https://mbasic.facebook.com"
        )
        val merged = linkedMapOf<String, String>()
        for (domain in domains) {
            val raw = cm.getCookie(domain) ?: continue
            raw.split(";").forEach { part ->
                val trimmed = part.trim()
                val eqIdx = trimmed.indexOf('=')
                if (eqIdx > 0) {
                    val key = trimmed.substring(0, eqIdx).trim()
                    val value = trimmed.substring(eqIdx + 1).trim()
                    if (key.isNotEmpty()) {
                        merged[key] = value
                    }
                }
            }
        }
        return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun copyActiveAccountCookies(onResult: (success: Boolean, message: String) -> Unit) {
        val targetPane = lastActivePane.coerceIn(0, (accountCount - 1).coerceAtLeast(0))
        val cookieStr = collectFacebookCookies(targetPane)
        if (cookieStr.isNotBlank()) {
            copyToClipboard("Facebook Cookies (FB #${targetPane + 1})", cookieStr)
            val count = cookieStr.split(";").size
            onResult(true, "FB #${targetPane + 1} Cookies copied ($count items)")
            return
        }

        // Fallback to document.cookie via JS if CookieManager returned empty
        val view = webViews[targetPane]
        if (view == null) {
            onResult(false, "No cookies found yet. Login first!")
            return
        }
        view.evaluateJavascript("(function(){ return document.cookie || ''; })();") { result ->
            val cleaned = decodeJsString(result)
            if (cleaned.isNotBlank()) {
                copyToClipboard("Facebook Cookies (FB #${targetPane + 1})", cleaned)
                onResult(true, "FB #${targetPane + 1} Cookies copied!")
            } else {
                onResult(false, "No cookies found yet. Login first!")
            }
        }
    }

    fun copyActiveAccountUid(onResult: (success: Boolean, message: String) -> Unit) {
        val targetPane = lastActivePane.coerceIn(0, (accountCount - 1).coerceAtLeast(0))
        val cookies = collectFacebookCookies(targetPane)
        val cookieUid = Regex("""(?:^|;\s*)c_user=(\d+)""").find(cookies)?.groupValues?.getOrNull(1)
        if (!cookieUid.isNullOrBlank() && cookieUid != "0") {
            copyToClipboard("Facebook UID (FB #${targetPane + 1})", cookieUid)
            onResult(true, "UID copied: $cookieUid")
            return
        }

        // Fallback: inspect JS globals / profile link in active WebView
        val view = webViews[targetPane]
        if (view == null) {
            onResult(false, "Login to Facebook first to copy UID")
            return
        }
        val uidExtractJs = """
            (function() {
                try {
                    var m = (document.cookie || '').match(/c_user=(\d+)/);
                    if (m && m[1] && m[1] !== '0') return m[1];
                    var html = document.documentElement ? document.documentElement.innerHTML : '';
                    var patterns = [
                        /"USER_ID"\s*:\s*"(\d+)"/,
                        /"actorID"\s*:\s*"(\d+)"/,
                        /"ACCOUNT_ID"\s*:\s*"(\d+)"/,
                        /profile\.php\?id=(\d+)/
                    ];
                    for (var i = 0; i < patterns.length; i++) {
                        var hit = html.match(patterns[i]);
                        if (hit && hit[1] && hit[1] !== '0') return hit[1];
                    }
                } catch (e) {}
                return '';
            })();
        """.trimIndent()
        view.evaluateJavascript(uidExtractJs) { result ->
            val uid = decodeJsString(result)
            if (uid.isNotBlank() && uid != "0") {
                copyToClipboard("Facebook UID (FB #${targetPane + 1})", uid)
                onResult(true, "UID copied: $uid")
            } else {
                onResult(false, "UID not found. Please login to Facebook first.")
            }
        }
    }

    private fun decodeJsString(raw: String?): String {
        if (raw == null || raw == "null") return ""
        return try {
            org.json.JSONTokener(raw).nextValue()?.toString()?.trim() ?: ""
        } catch (_: Throwable) {
            raw.trim().trim('"')
        }
    }

    private fun copyToClipboard(label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun onPaneNavigated(sourcePane: Int, url: String?) {
        if (!isAutoMode || accountCount <= 1) return
        if (sourcePane != lastActivePane) return
        if (System.currentTimeMillis() - lastUserInteractionMs > 4000L) return
        val targetPath = extractSyncableFacebookPath(url) ?: return

        val delay = if (isTwoXSpeed) 150L else 600L
        mainHandler.postDelayed({
            if (!isAutoMode || accountCount <= 1) return@postDelayed
            if (sourcePane != lastActivePane) return@postDelayed
            for (idx in 0 until accountCount) {
                if (idx == sourcePane) continue
                val other = webViews[idx] ?: continue
                val otherPath = extractSyncableFacebookPath(other.url)
                if (otherPath != null && otherPath != targetPath && !isAuthOrCheckpointPath(otherPath)) {
                    val base = if (isDesktopMode) "https://www.facebook.com" else "https://m.facebook.com"
                    other.loadUrl(base + targetPath)
                }
            }
        }, delay)
    }

    private fun extractSyncableFacebookPath(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        return try {
            val uri = Uri.parse(rawUrl)
            val host = uri.host?.lowercase() ?: return null
            if (!host.endsWith("facebook.com")) return null
            val path = uri.path ?: "/"
            if (isAuthOrCheckpointPath(path)) return null
            val safeSectionPrefixes = listOf(
                "/friends", "/notifications", "/watch", "/groups",
                "/marketplace", "/bookmarks", "/menu", "/search", "/home.php", "/feeds"
            )
            if (path == "/" || safeSectionPrefixes.any { path.startsWith(it) }) {
                val query = uri.query
                if (path.startsWith("/search") && !query.isNullOrBlank()) {
                    "$path?$query"
                } else {
                    path
                }
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun isAuthOrCheckpointPath(path: String): Boolean {
        val lower = path.lowercase()
        return lower.startsWith("/login") ||
            lower.startsWith("/checkpoint") ||
            lower.startsWith("/two_step") ||
            lower.startsWith("/reg") ||
            lower.startsWith("/recover")
    }

    private fun mirrorDragTouchEvent(sourcePane: Int, ev: MotionEvent) {
        if (!isAutoMode || accountCount <= 1) return
        val sourceView = webViews[sourcePane] ?: return
        val srcW = sourceView.width
        val srcH = sourceView.height
        if (srcW <= 0 || srcH <= 0) return

        for (idx in 0 until accountCount) {
            if (idx == sourcePane) continue
            val target = webViews[idx] ?: continue
            val dstW = target.width
            val dstH = target.height
            if (dstW <= 0 || dstH <= 0) continue

            val cloned = MotionEvent.obtain(ev)
            if (srcW != dstW || srcH != dstH) {
                val matrix = Matrix()
                matrix.setScale(dstW.toFloat() / srcW.toFloat(), dstH.toFloat() / srcH.toFloat())
                cloned.transform(matrix)
            }
            target.isReplayingTouch = true
            try {
                target.dispatchTouchEvent(cloned)
            } finally {
                target.isReplayingTouch = false
                cloned.recycle()
            }
        }
    }

    private fun handleCapturedJsEvent(sourcePane: Int, payloadJson: String) {
        mainHandler.post {
            lastActivePane = sourcePane
            lastUserInteractionMs = System.currentTimeMillis()
            if (!isAutoMode || accountCount <= 1) return@post

            val quoted = JSONObject.quote(payloadJson)
            val replayDelay = if (isTwoXSpeed) 8 else 55
            val script = "window.__eliteReplay && window.__eliteReplay($quoted, $replayDelay);"
            for (idx in 0 until accountCount) {
                if (idx != sourcePane) {
                    webViews[idx]?.evaluateJavascript(script, null)
                }
            }
        }
    }

    fun reloadAll() {
        val fallback = getInitialUrl()
        for (idx in 0 until accountCount) {
            paneErrors[idx] = null
            val view = webViews[idx]
            if (view != null) {
                if (view.url.isNullOrBlank() || view.url == "about:blank") {
                    view.loadUrl(fallback)
                } else {
                    view.reload()
                }
            }
        }
    }

    fun reloadPane(paneIndex: Int) {
        paneErrors[paneIndex] = null
        val view = webViews[paneIndex] ?: return
        if (view.url.isNullOrBlank() || view.url == "about:blank") {
            view.loadUrl(getInitialUrl())
        } else {
            view.reload()
        }
    }

    fun goBackPane(paneIndex: Int): Boolean {
        val view = webViews[paneIndex] ?: return false
        return if (view.canGoBack()) {
            view.goBack()
            true
        } else {
            false
        }
    }

    fun canAnyGoBack(): Boolean {
        return (0 until accountCount).any { webViews[it]?.canGoBack() == true }
    }

    fun handleSystemBack(): Boolean {
        if (isAutoMode && accountCount > 1) {
            var wentBack = false
            for (idx in 0 until accountCount) {
                if (webViews[idx]?.canGoBack() == true) {
                    webViews[idx]?.goBack()
                    wentBack = true
                }
            }
            return wentBack
        } else {
            val active = webViews[lastActivePane]
            if (active?.canGoBack() == true) {
                active.goBack()
                return true
            }
            for (idx in 0 until accountCount) {
                if (webViews[idx]?.canGoBack() == true) {
                    webViews[idx]?.goBack()
                    return true
                }
            }
            return false
        }
    }

    fun clearAllData(onComplete: () -> Unit) {
        for (idx in 0 until accountCount) {
            paneErrors[idx] = null
            webViews[idx]?.apply {
                clearCache(true)
                clearHistory()
                clearFormData()
                clearSslPreferences()
            }
        }

        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            try {
                val store = ProfileStore.getInstance()
                for (i in 2..3) {
                    store.getProfile("nusha_acc_$i")?.let { profile ->
                        profile.webStorage.deleteAllData()
                        profile.cookieManager.removeAllCookies {
                            profile.cookieManager.flush()
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }

        WebStorage.getInstance().deleteAllData()
        val defaultCookies = CookieManager.getInstance()
        defaultCookies.removeAllCookies {
            defaultCookies.flush()
            mainHandler.post {
                val homeUrl = getInitialUrl()
                for (idx in 0 until accountCount) {
                    webViews[idx]?.loadUrl(homeUrl)
                }
                onComplete()
            }
        }
    }

    companion object {
        private val APP_SHELL_JS = """
            (function() {
                if (window.__eliteAppStyled) return;
                window.__eliteAppStyled = true;

                var style = document.createElement('style');
                style.id = 'elite-app-shell-style';
                style.textContent = [
                    'html, body { overscroll-behavior-y: contain !important; -webkit-tap-highlight-color: transparent !important; }',
                    '::-webkit-scrollbar { display: none !important; width: 0 !important; height: 0 !important; }',
                    '*:not(input):not(textarea):not([contenteditable="true"]) { -webkit-user-select: none !important; user-select: none !important; -webkit-touch-callout: none !important; }',
                    '[data-sigil*="m-app-banner"], #m_install_app_banner, [data-testid="app_banner"], a[href*="fb://"], a[href*="market://"] { display: none !important; }'
                ].join('\n');
                (document.head || document.documentElement).appendChild(style);
            })();
        """.trimIndent()

        private val SYNC_LISTENER_JS = """
            (function() {
                if (window.__eliteHooked) return;
                window.__eliteHooked = true;
                window.__eliteReplaying = false;

                function getCssPath(el) {
                    if (!el || el.nodeType !== 1) return '';
                    var path = [];
                    var curr = el;
                    while (curr && curr.nodeType === 1 && curr !== document.body && path.length < 6) {
                        var selector = curr.tagName.toLowerCase();
                        if (curr.id) {
                            selector += '#' + CSS.escape(curr.id);
                            path.unshift(selector);
                            break;
                        } else {
                            var sib = curr;
                            var nth = 1;
                            while (sib = sib.previousElementSibling) {
                                if (sib.tagName === curr.tagName) nth++;
                            }
                            if (nth > 1) selector += ':nth-of-type(' + nth + ')';
                        }
                        path.unshift(selector);
                        curr = curr.parentElement;
                    }
                    return path.join(' > ');
                }

                function getHrefPath(el) {
                    try {
                        var href = el.getAttribute('href');
                        if (!href || href.startsWith('#') || href.startsWith('javascript:')) return '';
                        var u = new URL(href, location.origin);
                        return u.pathname;
                    } catch (e) {
                        return '';
                    }
                }

                function normalizeLabel(str) {
                    return (str || '').replace(/[0-9]+/g, '#').replace(/\s+/g, ' ').trim().slice(0, 60);
                }

                function buildDescriptor(el) {
                    if (!el || el.nodeType !== 1) return {};
                    var rect = el.getBoundingClientRect();
                    var tag = el.tagName.toLowerCase();
                    var role = el.getAttribute('role') || '';
                    var ariaLabel = el.getAttribute('aria-label') || '';
                    if (!ariaLabel) {
                        var labeledChild = el.querySelector('[aria-label]');
                        if (labeledChild) ariaLabel = labeledChild.getAttribute('aria-label') || '';
                    }
                    var testId = el.getAttribute('data-testid') || el.getAttribute('data-sigil') || '';
                    var name = el.getAttribute('name') || '';
                    var placeholder = el.getAttribute('placeholder') || '';
                    var type = el.getAttribute('type') || '';
                    var hrefPath = getHrefPath(el);
                    var text = (el.innerText || el.value || el.textContent || '').replace(/\s+/g, ' ').trim().slice(0, 60);
                    var inputs = Array.from(document.querySelectorAll(tag));
                    var fieldIndex = inputs.indexOf(el);
                    return {
                        id: el.id || '',
                        tag: tag,
                        role: role,
                        ariaLabel: ariaLabel,
                        normAria: normalizeLabel(ariaLabel),
                        testId: testId,
                        name: name,
                        placeholder: placeholder,
                        inputType: type,
                        hrefPath: hrefPath,
                        text: text,
                        normText: normalizeLabel(text),
                        selector: getCssPath(el),
                        fieldIndex: fieldIndex,
                        xRatio: window.innerWidth > 0 ? (rect.left + rect.width / 2) / window.innerWidth : 0.5,
                        yRatio: window.innerHeight > 0 ? (rect.top + rect.height / 2) / window.innerHeight : 0.5
                    };
                }

                function isVisible(el) {
                    if (!el) return false;
                    var r = el.getBoundingClientRect();
                    return r.width > 0 && r.height > 0;
                }

                function findElement(d) {
                    if (!d) return null;
                    if (d.id) {
                        var byId = document.getElementById(d.id);
                        if (byId && isVisible(byId)) return byId;
                    }
                    if (d.name) {
                        var byName = document.querySelector(d.tag + '[name="' + CSS.escape(d.name) + '"]');
                        if (byName && isVisible(byName)) return byName;
                    }
                    if (d.testId) {
                        var byTestId = document.querySelector('[data-testid="' + CSS.escape(d.testId) + '"]')
                            || document.querySelector('[data-sigil="' + CSS.escape(d.testId) + '"]');
                        if (byTestId && isVisible(byTestId)) return byTestId;
                    }
                    if (d.ariaLabel) {
                        var exactAria = document.querySelector(d.tag + '[aria-label="' + CSS.escape(d.ariaLabel) + '"]')
                            || document.querySelector('[aria-label="' + CSS.escape(d.ariaLabel) + '"]');
                        if (exactAria && isVisible(exactAria)) return exactAria;
                    }
                    if (d.normAria) {
                        var allAria = document.querySelectorAll('[aria-label]');
                        for (var a = 0; a < allAria.length; a++) {
                            if (isVisible(allAria[a]) && normalizeLabel(allAria[a].getAttribute('aria-label')) === d.normAria) {
                                return allAria[a];
                            }
                        }
                    }
                    if (d.placeholder) {
                        var byPh = document.querySelector(d.tag + '[placeholder="' + CSS.escape(d.placeholder) + '"]');
                        if (byPh && isVisible(byPh)) return byPh;
                    }
                    if (d.hrefPath) {
                        var links = document.querySelectorAll('a[href]');
                        for (var i = 0; i < links.length; i++) {
                            if (isVisible(links[i]) && getHrefPath(links[i]) === d.hrefPath) return links[i];
                        }
                    }
                    if (d.text) {
                        var candidates = document.querySelectorAll('button, a, [role="button"], [role="link"], [role="tab"], [role="menuitem"], input[type="submit"], input[type="button"], div[tabindex="0"]');
                        for (var j = 0; j < candidates.length; j++) {
                            if (!isVisible(candidates[j])) continue;
                            var cText = (candidates[j].innerText || candidates[j].value || '').replace(/\s+/g, ' ').trim().slice(0, 60);
                            if (cText === d.text) return candidates[j];
                        }
                        if (d.normText) {
                            for (var k = 0; k < candidates.length; k++) {
                                if (!isVisible(candidates[k])) continue;
                                var nText = normalizeLabel(candidates[k].innerText || candidates[k].value || '');
                                if (nText === d.normText) return candidates[k];
                            }
                        }
                    }
                    if (d.selector) {
                        try {
                            var bySel = document.querySelector(d.selector);
                            if (bySel && isVisible(bySel)) return bySel;
                        } catch (e) {}
                    }
                    if (typeof d.fieldIndex === 'number' && d.fieldIndex >= 0 && (d.tag === 'input' || d.tag === 'textarea' || d.tag === 'select')) {
                        var list = document.querySelectorAll(d.tag);
                        if (list[d.fieldIndex]) return list[d.fieldIndex];
                    }
                    if (typeof d.xRatio === 'number' && typeof d.yRatio === 'number') {
                        return document.elementFromPoint(d.xRatio * window.innerWidth, d.yRatio * window.innerHeight);
                    }
                    return null;
                }

                function setNativeValue(el, value) {
                    var proto = el.tagName === 'TEXTAREA'
                        ? HTMLTextAreaElement.prototype
                        : (el.tagName === 'SELECT' ? HTMLSelectElement.prototype : HTMLInputElement.prototype);
                    var descriptor = Object.getOwnPropertyDescriptor(proto, 'value');
                    if (descriptor && descriptor.set) {
                        descriptor.set.call(el, value);
                    } else {
                        el.value = value;
                    }
                }

                document.addEventListener('click', function(e) {
                    if (window.__eliteReplaying) return;
                    if (!e.isTrusted) return;
                    var target = e.target && e.target.closest
                        ? (e.target.closest('button, a, input, select, textarea, label, [role="button"], [role="link"], [role="menuitem"], [role="tab"], [role="switch"], [role="checkbox"], [data-sigil], [tabindex]') || e.target)
                        : e.target;
                    if (!target) return;
                    var desc = buildDescriptor(target);
                    desc.type = 'click';
                    if (window.innerWidth > 0 && window.innerHeight > 0 && e.clientX && e.clientY) {
                        desc.xRatio = e.clientX / window.innerWidth;
                        desc.yRatio = e.clientY / window.innerHeight;
                    }
                    EliteBridge.onAction(JSON.stringify(desc));
                }, true);

                function emitInput(e) {
                    if (window.__eliteReplaying) return;
                    var target = e.target;
                    if (!target) return;
                    var isEditable = target.isContentEditable;
                    var tag = target.tagName ? target.tagName.toLowerCase() : '';
                    if (!isEditable && tag !== 'input' && tag !== 'textarea' && tag !== 'select') return;
                    var desc = buildDescriptor(target);
                    desc.type = 'input';
                    desc.isContentEditable = !!isEditable;
                    desc.value = isEditable ? (target.innerText || '') : (target.value || '');
                    desc.checked = !!target.checked;
                    EliteBridge.onAction(JSON.stringify(desc));
                }
                document.addEventListener('input', emitInput, true);
                document.addEventListener('change', emitInput, true);

                document.addEventListener('keydown', function(e) {
                    if (window.__eliteReplaying) return;
                    if (e.key === 'Enter' && e.target) {
                        var desc = buildDescriptor(e.target);
                        desc.type = 'enter';
                        EliteBridge.onAction(JSON.stringify(desc));
                    }
                }, true);

                window.__eliteReplay = function(jsonStr, delayMs) {
                    try {
                        var data = JSON.parse(jsonStr);
                        window.__eliteReplaying = true;
                        if (data.type === 'click') {
                            var el = findElement(data);
                            if (el) {
                                if (el.scrollIntoView) {
                                    try { el.scrollIntoView({ block: 'nearest', inline: 'nearest' }); } catch (e) {}
                                }
                                var tag = el.tagName ? el.tagName.toLowerCase() : '';
                                if (tag !== 'input' && tag !== 'textarea' && tag !== 'select' && !el.isContentEditable) {
                                    el.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true }));
                                    el.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true }));
                                    el.click();
                                } else {
                                    if (el.click) el.click();
                                }
                            }
                        } else if (data.type === 'input') {
                            var inp = findElement(data);
                            if (inp) {
                                if (data.isContentEditable) {
                                    inp.innerText = data.value || '';
                                } else if (inp.type === 'checkbox' || inp.type === 'radio') {
                                    inp.checked = !!data.checked;
                                } else {
                                    setNativeValue(inp, data.value || '');
                                }
                                inp.dispatchEvent(new Event('input', { bubbles: true }));
                                inp.dispatchEvent(new Event('change', { bubbles: true }));
                            }
                        } else if (data.type === 'enter') {
                            var targetEl = findElement(data) || document.activeElement;
                            if (targetEl) {
                                if (targetEl.form && typeof targetEl.form.requestSubmit === 'function') {
                                    targetEl.form.requestSubmit();
                                } else if (targetEl.form) {
                                    targetEl.form.submit();
                                } else {
                                    targetEl.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, bubbles: true }));
                                    targetEl.dispatchEvent(new KeyboardEvent('keyup', { key: 'Enter', code: 'Enter', keyCode: 13, bubbles: true }));
                                }
                            }
                        }
                    } catch (err) {
                    } finally {
                        setTimeout(function() {
                            window.__eliteReplaying = false;
                        }, delayMs || 55);
                    }
                };
            })();
        """.trimIndent()

        private val AUTO_CREATE_WATCHER_JS = """
            (function() {
                function setNativeInput(el, value) {
                    if (!el) return;
                    var proto = el.tagName === 'SELECT'
                        ? HTMLSelectElement.prototype
                        : (el.tagName === 'TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype);
                    var desc = Object.getOwnPropertyDescriptor(proto, 'value');
                    if (desc && desc.set) {
                        desc.set.call(el, value);
                    } else {
                        el.value = value;
                    }
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                    el.dispatchEvent(new Event('change', { bubbles: true }));
                    el.dispatchEvent(new Event('blur', { bubbles: true }));
                }

                function isVisibleEl(el) {
                    if (!el) return false;
                    var r = el.getBoundingClientRect();
                    return r.width > 0 && r.height > 0;
                }

                function findVisibleInput(selectors) {
                    for (var i = 0; i < selectors.length; i++) {
                        var cand = document.querySelector(selectors[i]);
                        if (cand && isVisibleEl(cand)) return cand;
                    }
                    return null;
                }

                function clickElementSafely(el) {
                    if (!el) return false;
                    try {
                        el.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true }));
                        el.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true }));
                        el.click();
                        return true;
                    } catch (e) {
                        return false;
                    }
                }

                function clickButtonByLabels(labels, exactOnly) {
                    var candidates = document.querySelectorAll('button, [role="button"], input[type="submit"], input[type="button"], a[role="button"], a');
                    for (var l = 0; l < labels.length; l++) {
                        var needle = labels[l].toLowerCase();
                        for (var i = 0; i < candidates.length; i++) {
                            var el = candidates[i];
                            if (!isVisibleEl(el) || el.disabled || el.getAttribute('aria-disabled') === 'true') continue;
                            var txt = (el.innerText || el.value || el.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim().toLowerCase();
                            if (!txt) continue;
                            if (exactOnly ? (txt === needle) : (txt === needle || txt.indexOf(needle) !== -1)) {
                                return clickElementSafely(el);
                            }
                        }
                    }
                    return false;
                }

                function canRunStep(stepKey) {
                    window.__eliteStepLast = window.__eliteStepLast || {};
                    var now = Date.now();
                    var cooldown = window.__elite2x ? 950 : 1850;
                    var prev = window.__eliteStepLast[stepKey] || 0;
                    if (now - prev < cooldown) return false;
                    window.__eliteStepLast[stepKey] = now;
                    return true;
                }

                function pad2(n) {
                    return n < 10 ? ('0' + n) : ('' + n);
                }

                window.__eliteRunAutoFill = function(forceFill) {
                    try {
                        var active = !!window.__eliteAutoCreateActive;
                        var phone = window.__eliteTargetNumber || '';
                        var firstName = window.__eliteTargetFirstName || '';
                        var lastName = window.__eliteTargetLastName || '';
                        var password = window.__eliteTargetPassword || '';
                        var birthDay = window.__eliteTargetBirthDay || 12;
                        var birthMonth = window.__eliteTargetBirthMonth || 6;
                        var birthYear = window.__eliteTargetBirthYear || 1999;
                        var gender = window.__eliteTargetGender || 'Female';
                        var otp = window.__eliteTargetOtp || '';

                        var bodyText = (document.body && document.body.innerText ? document.body.innerText : '').toLowerCase();

                        var firstInput = findVisibleInput([
                            'input[name="firstname"]',
                            'input[aria-label*="First name" i]',
                            'input[placeholder*="First name" i]'
                        ]);
                        var lastInput = findVisibleInput([
                            'input[name="lastname"]',
                            'input[aria-label*="Last name" i]',
                            'input[placeholder*="Last name" i]',
                            'input[aria-label*="Surname" i]',
                            'input[placeholder*="Surname" i]'
                        ]);
                        var fullNameInput = (!firstInput && !lastInput) ? findVisibleInput([
                            'input[aria-label*="Full name" i]',
                            'input[placeholder*="Full name" i]',
                            'input[name="name"]'
                        ]) : null;
                        var passInput = findVisibleInput([
                            'input[name="reg_passwd__"]',
                            'input[type="password"]',
                            'input[aria-label*="Password" i]',
                            'input[placeholder*="Password" i]'
                        ]);
                        var phoneInput = findVisibleInput([
                            'input[name="reg_email__"]',
                            'input[name="contactpoint"]',
                            'input[type="tel"]',
                            'input[autocomplete="tel"]',
                            'input[aria-label*="Mobile" i]',
                            'input[placeholder*="Mobile" i]',
                            'input[aria-label*="Phone" i]',
                            'input[placeholder*="Phone" i]'
                        ]);
                        var otpInput = otp ? findVisibleInput([
                            'input[name="code"]',
                            'input[name="n"]',
                            'input[autocomplete="one-time-code"]',
                            'input[aria-label*="code" i]',
                            'input[placeholder*="code" i]',
                            'input[aria-label*="confirmation" i]',
                            'input[inputmode="numeric"]'
                        ]) : null;
                        if (otpInput && otpInput.name === 'reg_email__') otpInput = null;

                        // 1. Auto Virtual Name Step
                        if (active && (firstName || lastName)) {
                            var nameFilledNow = false;
                            if (firstInput && (forceFill || !firstInput.value || firstInput.dataset.eliteFilled !== firstName)) {
                                setNativeInput(firstInput, firstName);
                                firstInput.dataset.eliteFilled = firstName;
                                nameFilledNow = true;
                            }
                            if (lastInput && (forceFill || !lastInput.value || lastInput.dataset.eliteFilled !== lastName)) {
                                setNativeInput(lastInput, lastName);
                                lastInput.dataset.eliteFilled = lastName;
                                nameFilledNow = true;
                            }
                            if (fullNameInput) {
                                var fullVal = (firstName + ' ' + lastName).trim();
                                if (forceFill || !fullNameInput.value || fullNameInput.dataset.eliteFilled !== fullVal) {
                                    setNativeInput(fullNameInput, fullVal);
                                    fullNameInput.dataset.eliteFilled = fullVal;
                                    nameFilledNow = true;
                                }
                            }
                            var isMultiStepNameScreen = (firstInput || fullNameInput) && !passInput && !phoneInput;
                            if (isMultiStepNameScreen && firstInput && (!lastInput || lastInput.value) && firstInput.value && canRunStep('step_name')) {
                                clickButtonByLabels(['next', 'continue'], true);
                                return;
                            }
                            if (isMultiStepNameScreen && fullNameInput && fullNameInput.value && canRunStep('step_name')) {
                                clickButtonByLabels(['next', 'continue'], true);
                                return;
                            }
                            if (nameFilledNow && !passInput && !phoneInput) return;
                        }

                        // 2. Date of Birth / Age Step
                        if (active) {
                            var daySel = findVisibleInput(['select[name="birthday_day"]']);
                            var monthSel = findVisibleInput(['select[name="birthday_month"]']);
                            var yearSel = findVisibleInput(['select[name="birthday_year"]']);
                            var dateInp = findVisibleInput(['input[type="date"]']);
                            var ageInp = findVisibleInput(['input[aria-label*="Age" i]', 'input[placeholder*="Age" i]']);

                            if (daySel && monthSel && yearSel) {
                                if (daySel.dataset.eliteDob !== ('' + birthYear)) {
                                    setNativeInput(daySel, '' + birthDay);
                                    setNativeInput(monthSel, '' + birthMonth);
                                    setNativeInput(yearSel, '' + birthYear);
                                    daySel.dataset.eliteDob = '' + birthYear;
                                }
                                if (!passInput && !phoneInput && canRunStep('step_dob')) {
                                    clickButtonByLabels(['next', 'continue'], true);
                                    return;
                                }
                            } else if (dateInp) {
                                var isoDate = birthYear + '-' + pad2(birthMonth) + '-' + pad2(birthDay);
                                if (dateInp.value !== isoDate) {
                                    setNativeInput(dateInp, isoDate);
                                }
                                if (!passInput && !phoneInput && canRunStep('step_dob')) {
                                    clickButtonByLabels(['next', 'continue'], true);
                                    return;
                                }
                            } else if (ageInp) {
                                var targetAge = '' + (new Date().getFullYear() - birthYear);
                                if (ageInp.value !== targetAge) {
                                    setNativeInput(ageInp, targetAge);
                                }
                                if (!passInput && !phoneInput && canRunStep('step_dob')) {
                                    clickButtonByLabels(['next', 'continue'], true);
                                    return;
                                }
                            }
                        }

                        // 3. Gender Step
                        if (active && gender) {
                            var targetSexVal = gender.toLowerCase() === 'male' ? '2' : '1';
                            var classicRadio = document.querySelector('input[name="sex"][value="' + targetSexVal + '"]');
                            if (classicRadio && isVisibleEl(classicRadio)) {
                                if (!classicRadio.checked) {
                                    classicRadio.checked = true;
                                    clickElementSafely(classicRadio);
                                    classicRadio.dispatchEvent(new Event('change', { bubbles: true }));
                                }
                                if (!passInput && !phoneInput && !firstInput && canRunStep('step_gender')) {
                                    clickButtonByLabels(['next', 'continue'], true);
                                    return;
                                }
                            } else if ((bodyText.indexOf("what's your gender") !== -1 || bodyText.indexOf('select your gender') !== -1) && !passInput && !phoneInput && !firstInput) {
                                var gNeedle = gender.toLowerCase();
                                var gEls = document.querySelectorAll('label, [role="radio"], [role="button"], div[tabindex], span');
                                for (var g = 0; g < gEls.length; g++) {
                                    var gTxt = (gEls[g].innerText || '').trim().toLowerCase();
                                    if (gTxt === gNeedle && isVisibleEl(gEls[g])) {
                                        clickElementSafely(gEls[g]);
                                        break;
                                    }
                                }
                                if (canRunStep('step_gender')) {
                                    setTimeout(function() {
                                        clickButtonByLabels(['next', 'continue'], true);
                                    }, window.__elite2x ? 180 : 350);
                                    return;
                                }
                            }
                        }

                        // 4. Phone Number Step
                        if (phone) {
                            if (!phoneInput) {
                                if (bodyText.indexOf('email') !== -1 || findVisibleInput(['input[type="email"]', 'input[aria-label*="Email" i]'])) {
                                    if (canRunStep('switch_mobile')) {
                                        clickButtonByLabels([
                                            'sign up with mobile number',
                                            'use mobile number',
                                            'mobile number instead',
                                            'sign up with mobile'
                                        ], false);
                                    }
                                }
                            } else {
                                if (forceFill || !phoneInput.value || phoneInput.dataset.eliteFilled !== phone) {
                                    setNativeInput(phoneInput, phone);
                                    phoneInput.dataset.eliteFilled = phone;
                                }
                                if (active && !passInput && !firstInput && phoneInput.value === phone && canRunStep('step_phone')) {
                                    clickButtonByLabels(['next', 'continue'], true);
                                    return;
                                }
                            }
                        }

                        // 5. Custom Password Step
                        if (active && password && passInput) {
                            if (forceFill || !passInput.value || passInput.dataset.elitePassFilled !== password) {
                                setNativeInput(passInput, password);
                                passInput.dataset.elitePassFilled = password;
                            }
                            if (passInput.value === password && canRunStep('step_password')) {
                                var websubmitBtn = document.querySelector('button[name="websubmit"], input[name="websubmit"]');
                                if (websubmitBtn && isVisibleEl(websubmitBtn)) {
                                    clickElementSafely(websubmitBtn);
                                } else {
                                    clickButtonByLabels(['next', 'sign up', 'create account', 'continue'], true);
                                }
                                return;
                            }
                        }

                        // 6. OTP Confirmation Step (Auto-paste + Auto-submit)
                        if (otp && otpInput) {
                            if (forceFill || otpInput.value !== otp) {
                                otpInput.focus();
                                setNativeInput(otpInput, otp);
                                otpInput.dataset.eliteOtpFilled = otp;
                            }
                            if (active && otpInput.value === otp && canRunStep('step_otp_' + otp)) {
                                setTimeout(function() {
                                    clickButtonByLabels(['next', 'confirm', 'continue', 'submit'], true);
                                }, window.__elite2x ? 200 : 450);
                                return;
                            }
                        }

                        // 6b. If Facebook defaults to WhatsApp/Email verification instead of SMS, switch to SMS
                        if (active && !otp && (bodyText.indexOf('whatsapp') !== -1 || bodyText.indexOf('send code via sms') !== -1 || bodyText.indexOf('confirm by sms') !== -1 || bodyText.indexOf('text message (sms)') !== -1)) {
                            if (canRunStep('step_sms_channel')) {
                                var smsTargets = document.querySelectorAll('label, [role="radio"], [role="button"], button, a');
                                var clickedSms = false;
                                for (var s = 0; s < smsTargets.length; s++) {
                                    var sEl = smsTargets[s];
                                    if (!isVisibleEl(sEl)) continue;
                                    var sTxt = (sEl.innerText || sEl.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim().toLowerCase();
                                    if (sTxt === 'send code via sms' || sTxt === 'confirm by sms' || sTxt === 'text message (sms)' || sTxt === 'send sms' || (sTxt.indexOf('sms') !== -1 && sTxt.length < 40)) {
                                        clickElementSafely(sEl);
                                        clickedSms = true;
                                        break;
                                    }
                                }
                                if (clickedSms) {
                                    setTimeout(function() {
                                        clickButtonByLabels(['continue', 'next', 'send code'], true);
                                    }, window.__elite2x ? 180 : 350);
                                    return;
                                }
                            }
                        }

                        // 7. Landing / "Get started" or Final Terms "I agree"
                        if (active && !firstInput && !lastInput && !fullNameInput && !passInput && !phoneInput && !otpInput) {
                            if (bodyText.indexOf('get started') !== -1 && canRunStep('step_get_started')) {
                                clickButtonByLabels(['get started', 'create new account'], false);
                                return;
                            }
                            if ((bodyText.indexOf('agree to facebook') !== -1 || bodyText.indexOf('terms and privacy') !== -1 || bodyText.indexOf('finish signing up') !== -1) && canRunStep('step_agree')) {
                                clickButtonByLabels(['i agree', 'agree', 'sign up'], true);
                                return;
                            }
                            if ((bodyText.indexOf('send code') !== -1 || bodyText.indexOf('confirm your mobile') !== -1) && canRunStep('step_send_code')) {
                                if (clickButtonByLabels(['send code', 'get code', 'continue', 'next'], true)) {
                                    return;
                                }
                            }
                            if (bodyText.indexOf('save your login info') !== -1 && canRunStep('step_save_info')) {
                                clickButtonByLabels(['save', 'ok', 'not now'], true);
                                return;
                            }
                        }
                    } catch (e) {}
                };

                if (!window.__eliteAutoWatcherStarted) {
                    window.__eliteAutoWatcherStarted = true;
                    window.__eliteLastDupText = '';
                    setInterval(function() {
                        if (window.__eliteAutoCreateActive || window.__eliteTargetNumber || window.__eliteTargetOtp) {
                            window.__eliteRunAutoFill(false);
                        }
                        if (window.__eliteTargetNumber) {
                            try {
                                var bodyText = (document.body && document.body.innerText ? document.body.innerText : '').toLowerCase();
                                var dupPatterns = [
                                    'already an account',
                                    'already associated',
                                    'existing account',
                                    'account already exists',
                                    'is this your account',
                                    'we found an account',
                                    'phone number is already in use',
                                    'mobile number is already'
                                ];
                                for (var i = 0; i < dupPatterns.length; i++) {
                                    if (bodyText.indexOf(dupPatterns[i]) !== -1) {
                                        var sig = window.__eliteTargetNumber + ':' + dupPatterns[i];
                                        if (window.__eliteLastDupText !== sig) {
                                            window.__eliteLastDupText = sig;
                                            EliteBridge.onNumberAlreadyUsed('Number already registered on Facebook');
                                        }
                                        break;
                                    }
                                }
                            } catch (e) {}
                        }
                    }, 900);
                }
            })();
        """.trimIndent()
    }
}
