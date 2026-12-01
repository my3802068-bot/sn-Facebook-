package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ArzenNumberData
import com.example.data.ArzenSmsApi
import com.example.data.Cloud2009Api
import com.example.data.CountryFlagHelper
import com.example.data.FacebookRangeItem
import com.example.data.LiveConsoleHit
import com.example.data.LocalEliteStore
import com.example.data.SmsLyticApi
import com.example.data.VirtualIdentity
import com.example.data.VirtualNameGenerator
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class RangesUiState(
    val isLoading: Boolean = false,
    val ranges: List<FacebookRangeItem> = emptyList(),
    val selectedRange: FacebookRangeItem? = null,
    val error: String? = null,
    val isApiKeyMissing: Boolean = false
)

data class ConsoleUiState(
    val isLoading: Boolean = false,
    val hits: List<LiveConsoleHit> = emptyList(),
    val perMin: List<Int> = emptyList(),
    val totalHits: Int = 0,
    val isLivePolling: Boolean = false,
    val error: String? = null
)

data class AutoCreateSessionState(
    val isActive: Boolean = false,
    val selectedRange: FacebookRangeItem? = null,
    val currentNumber: ArzenNumberData? = null,
    val virtualIdentity: VirtualIdentity? = null,
    val passwordUsed: String = "",
    val otpCode: String = "",
    val fullSmsMessage: String = "",
    val statusText: String = "",
    val isAllocating: Boolean = false,
    val isPollingOtp: Boolean = false,
    val isSwapping: Boolean = false,
    val attemptNumber: Int = 0,
    val error: String? = null
)

class EliteViewModel(
    private val localStore: LocalEliteStore,
    private val arzenApi: ArzenSmsApi,
    private val smsLyticApi: SmsLyticApi,
    private val cloud2009Api: Cloud2009Api
) : ViewModel() {

    val customPassword: StateFlow<String> = localStore.customPassword
    val autoVirtualNameEnabled: StateFlow<Boolean> = localStore.autoVirtualNameEnabled

    private val _selectedPanel = MutableStateFlow(0) // 0 = ArzenSms, 1 = SMS Lytic, 2 = Cloud 2009
    val selectedPanel: StateFlow<Int> = _selectedPanel.asStateFlow()

    fun selectPanel(panel: Int) {
        _selectedPanel.value = panel
    }

    private val _virtualIdentity = MutableStateFlow(VirtualNameGenerator.generate())
    val virtualIdentity: StateFlow<VirtualIdentity> = _virtualIdentity.asStateFlow()

    private val _rangesState = MutableStateFlow(
        RangesUiState(isApiKeyMissing = !arzenApi.isApiKeyConfigured())
    )
    val rangesState: StateFlow<RangesUiState> = _rangesState.asStateFlow()

    private val _smsLyticRangesState = MutableStateFlow(RangesUiState())
    val smsLyticRangesState: StateFlow<RangesUiState> = _smsLyticRangesState.asStateFlow()

    private val _cloud2009RangesState = MutableStateFlow(RangesUiState())
    val cloud2009RangesState: StateFlow<RangesUiState> = _cloud2009RangesState.asStateFlow()

    private val _consoleState = MutableStateFlow(ConsoleUiState())
    val consoleState: StateFlow<ConsoleUiState> = _consoleState.asStateFlow()

    private val _smsLyticConsoleState = MutableStateFlow(ConsoleUiState())
    val smsLyticConsoleState: StateFlow<ConsoleUiState> = _smsLyticConsoleState.asStateFlow()

    private val _cloud2009ConsoleState = MutableStateFlow(ConsoleUiState())
    val cloud2009ConsoleState: StateFlow<ConsoleUiState> = _cloud2009ConsoleState.asStateFlow()

    private val _autoCreateState = MutableStateFlow(AutoCreateSessionState())
    val autoCreateState: StateFlow<AutoCreateSessionState> = _autoCreateState.asStateFlow()

    private var otpPollingJob: Job? = null
    private var consolePollingJob: Job? = null
    private var smsLyticConsolePollingJob: Job? = null
    private var cloud2009ConsolePollingJob: Job? = null
    private var lastAutoSwapMs: Long = 0L

    fun updateCustomPassword(password: String) {
        localStore.saveCustomPassword(password)
    }

    fun setAutoVirtualNameEnabled(enabled: Boolean) {
        localStore.setAutoVirtualNameEnabled(enabled)
        if (enabled) {
            regenerateVirtualIdentity()
        }
    }

    fun setManualVirtualName(firstName: String, lastName: String) {
        val cleanFirst = firstName.trim().ifBlank { _virtualIdentity.value.firstName }
        val cleanLast = lastName.trim().ifBlank { _virtualIdentity.value.lastName }
        _virtualIdentity.value = _virtualIdentity.value.copy(
            firstName = cleanFirst,
            lastName = cleanLast
        )
    }

    fun regenerateVirtualIdentity(countryHint: String? = _rangesState.value.selectedRange?.country): VirtualIdentity {
        val next = VirtualNameGenerator.generate(countryHint)
        _virtualIdentity.value = next
        return next
    }

    private fun prepareIdentityForSession(countryHint: String?): VirtualIdentity {
        return if (localStore.autoVirtualNameEnabled.value) {
            regenerateVirtualIdentity(countryHint)
        } else {
            _virtualIdentity.value
        }
    }

    fun loadFacebookRanges() {
        viewModelScope.launch {
            if (!arzenApi.isApiKeyConfigured()) {
                _rangesState.update {
                    it.copy(
                        isLoading = false,
                        isApiKeyMissing = true,
                        error = "ARZEN_SMS_API_KEY not set in Secrets panel"
                    )
                }
                return@launch
            }
            _rangesState.update { it.copy(isLoading = true, error = null, isApiKeyMissing = false) }
            val result = arzenApi.fetchFacebookRanges()
            result.onSuccess { list ->
                _rangesState.update {
                    it.copy(isLoading = false, ranges = list, error = null)
                }
            }.onFailure { err ->
                _rangesState.update {
                    it.copy(isLoading = false, error = err.message ?: "Failed to load ranges")
                }
            }
        }
    }

    fun loadSmsLyticRanges() {
        viewModelScope.launch {
            _smsLyticRangesState.update { it.copy(isLoading = true, error = null) }
            val result = smsLyticApi.fetchActiveRanges()
            result.onSuccess { smsList ->
                // Map SmsLyticRangeItem to FacebookRangeItem format for unified UI or display
                val mapped = smsList.map { sl ->
                    FacebookRangeItem(
                        range = sl.range,
                        prefix = sl.range.replace("X", "", ignoreCase = true),
                        country = sl.country,
                        dial = "",
                        count = sl.hits,
                        lastAt = System.currentTimeMillis() / 1000L,
                        bulk = false,
                        isHot = sl.hits >= 50 || sl.tag.equals("Premium", true),
                        flagEmoji = sl.flagEmoji
                    )
                }
                _smsLyticRangesState.update {
                    it.copy(isLoading = false, ranges = mapped, error = null)
                }
            }.onFailure { err ->
                _smsLyticRangesState.update {
                    it.copy(isLoading = false, error = err.message ?: "Failed to load SMS Lytic ranges")
                }
            }
        }
    }

    fun startConsolePolling() {
        if (consolePollingJob?.isActive == true) return
        consolePollingJob = viewModelScope.launch {
            _consoleState.update { it.copy(isLivePolling = true, error = null) }
            while (isActive) {
                if (!arzenApi.isApiKeyConfigured()) {
                    _consoleState.update {
                        it.copy(
                            isLoading = false,
                            isLivePolling = false,
                            error = "ARZEN_SMS_API_KEY not set in Secrets panel"
                        )
                    }
                    break
                }
                _consoleState.update { it.copy(isLoading = it.hits.isEmpty()) }
                val res = arzenApi.fetchFacebookConsole(afterId = 0L)
                res.onSuccess { snapshot ->
                    _consoleState.update {
                        it.copy(
                            isLoading = false,
                            hits = snapshot.hits,
                            perMin = snapshot.perMin,
                            totalHits = snapshot.total,
                            error = null
                        )
                    }
                }.onFailure { err ->
                    _consoleState.update {
                        it.copy(isLoading = false, error = err.message ?: "Console fetch failed")
                    }
                }
                delay(4500L)
            }
        }
    }

    fun stopConsolePolling() {
        consolePollingJob?.cancel()
        consolePollingJob = null
        _consoleState.update { it.copy(isLivePolling = false) }
    }

    fun refreshConsoleOnce() {
        viewModelScope.launch {
            _consoleState.update { it.copy(isLoading = true, error = null) }
            arzenApi.fetchFacebookConsole(afterId = 0L).onSuccess { snapshot ->
                _consoleState.update {
                    it.copy(
                        isLoading = false,
                        hits = snapshot.hits,
                        perMin = snapshot.perMin,
                        totalHits = snapshot.total,
                        error = null
                    )
                }
            }.onFailure { err ->
                _consoleState.update {
                    it.copy(isLoading = false, error = err.message ?: "Console refresh failed")
                }
            }
        }
    }

    fun startSmsLyticConsolePolling() {
        if (smsLyticConsolePollingJob?.isActive == true) return
        smsLyticConsolePollingJob = viewModelScope.launch {
            _smsLyticConsoleState.update { it.copy(isLivePolling = true, error = null) }
            while (isActive) {
                _smsLyticConsoleState.update { it.copy(isLoading = it.hits.isEmpty()) }
                val res = smsLyticApi.fetchActiveRanges()
                res.onSuccess { activeRanges ->
                    val hits = activeRanges.mapIndexed { idx, r ->
                        LiveConsoleHit(
                            id = idx.toLong() + 1,
                            ts = System.currentTimeMillis() / 1000L,
                            range = r.range,
                            service = r.service,
                            message = "Active range tag: ${r.tag} (${r.hits} hits)",
                            country = r.country,
                            lang = "en",
                            server = "SMS Lytic",
                            bulk = false,
                            flagEmoji = r.flagEmoji
                        )
                    }
                    val totalHits = activeRanges.sumOf { it.hits }
                    _smsLyticConsoleState.update {
                        it.copy(
                            isLoading = false,
                            hits = hits,
                            totalHits = totalHits,
                            error = null
                        )
                    }
                }.onFailure { err ->
                    _smsLyticConsoleState.update {
                        it.copy(isLoading = false, error = err.message ?: "SMS Lytic console failed")
                    }
                }
                delay(5000L)
            }
        }
    }

    fun stopSmsLyticConsolePolling() {
        smsLyticConsolePollingJob?.cancel()
        smsLyticConsolePollingJob = null
        _smsLyticConsoleState.update { it.copy(isLivePolling = false) }
    }

    fun refreshSmsLyticConsoleOnce() {
        viewModelScope.launch {
            _smsLyticConsoleState.update { it.copy(isLoading = true, error = null) }
            smsLyticApi.fetchActiveRanges().onSuccess { activeRanges ->
                val hits = activeRanges.mapIndexed { idx, r ->
                    LiveConsoleHit(
                        id = idx.toLong() + 1,
                        ts = System.currentTimeMillis() / 1000L,
                        range = r.range,
                        service = r.service,
                        message = "Active range tag: ${r.tag} (${r.hits} hits)",
                        country = r.country,
                        lang = "en",
                        server = "SMS Lytic",
                        bulk = false,
                        flagEmoji = r.flagEmoji
                    )
                }
                val totalHits = activeRanges.sumOf { it.hits }
                _smsLyticConsoleState.update {
                    it.copy(
                        isLoading = false,
                        hits = hits,
                        totalHits = totalHits,
                        error = null
                    )
                }
            }.onFailure { err ->
                _smsLyticConsoleState.update {
                    it.copy(isLoading = false, error = err.message ?: "SMS Lytic refresh failed")
                }
            }
        }
    }

    fun loadCloud2009Ranges() {
        viewModelScope.launch {
            _cloud2009RangesState.update { it.copy(isLoading = true, error = null) }
            cloud2009Api.fetchActiveRanges().onSuccess { smsList ->
                val mapped = smsList.map { sl ->
                    FacebookRangeItem(
                        range = sl.range,
                        prefix = sl.range.replace("X", "", ignoreCase = true),
                        country = sl.country,
                        dial = "",
                        count = sl.hits,
                        lastAt = System.currentTimeMillis() / 1000L,
                        bulk = false,
                        isHot = true,
                        flagEmoji = sl.flagEmoji
                    )
                }
                _cloud2009RangesState.update { it.copy(isLoading = false, ranges = mapped, error = null) }
            }.onFailure { err ->
                _cloud2009RangesState.update { it.copy(isLoading = false, error = err.message ?: "Failed to load Cloud 2009 ranges") }
            }
        }
    }

    fun startCloud2009ConsolePolling() {
        if (cloud2009ConsolePollingJob?.isActive == true) return
        cloud2009ConsolePollingJob = viewModelScope.launch {
            _cloud2009ConsoleState.update { it.copy(isLivePolling = true, error = null) }
            while (isActive) {
                _cloud2009ConsoleState.update { it.copy(isLoading = it.hits.isEmpty()) }
                cloud2009Api.fetchActiveRanges().onSuccess { activeRanges ->
                    val hits = activeRanges.mapIndexed { idx, r ->
                        LiveConsoleHit(
                            id = idx.toLong() + 1,
                            ts = System.currentTimeMillis() / 1000L,
                            range = r.range,
                            service = r.service,
                            message = "Active Cloud 2009 range (${r.tag})",
                            country = r.country,
                            lang = "en",
                            server = "Cloud 2009",
                            bulk = false,
                            flagEmoji = r.flagEmoji
                        )
                    }
                    _cloud2009ConsoleState.update { it.copy(isLoading = false, hits = hits, totalHits = activeRanges.size, error = null) }
                }.onFailure { err ->
                    _cloud2009ConsoleState.update { it.copy(isLoading = false, error = err.message ?: "Cloud 2009 console failed") }
                }
                delay(5000L)
            }
        }
    }

    fun stopCloud2009ConsolePolling() {
        cloud2009ConsolePollingJob?.cancel()
        cloud2009ConsolePollingJob = null
        _cloud2009ConsoleState.update { it.copy(isLivePolling = false) }
    }

    fun refreshCloud2009ConsoleOnce() {
        viewModelScope.launch {
            _cloud2009ConsoleState.update { it.copy(isLoading = true, error = null) }
            cloud2009Api.fetchActiveRanges().onSuccess { activeRanges ->
                val hits = activeRanges.mapIndexed { idx, r ->
                    LiveConsoleHit(
                        id = idx.toLong() + 1,
                        ts = System.currentTimeMillis() / 1000L,
                        range = r.range,
                        service = r.service,
                        message = "Active Cloud 2009 range (${r.tag})",
                        country = r.country,
                        lang = "en",
                        server = "Cloud 2009",
                        bulk = false,
                        flagEmoji = r.flagEmoji
                    )
                }
                _cloud2009ConsoleState.update { it.copy(isLoading = false, hits = hits, totalHits = activeRanges.size, error = null) }
            }.onFailure { err ->
                _cloud2009ConsoleState.update { it.copy(isLoading = false, error = err.message ?: "Cloud 2009 refresh failed") }
            }
        }
    }

    fun startCloud2009AutoCreateWithRange(
        rangeItem: FacebookRangeItem,
        onSessionReady: (ArzenNumberData, VirtualIdentity, String) -> Unit,
        onOtpReceived: (otp: String, fullMsg: String, number: ArzenNumberData) -> Unit
    ) {
        otpPollingJob?.cancel()
        val identity = prepareIdentityForSession(rangeItem.country)
        val password = localStore.customPassword.value

        _cloud2009RangesState.update { it.copy(selectedRange = rangeItem) }
        _autoCreateState.value = AutoCreateSessionState(
            isActive = true,
            selectedRange = rangeItem,
            virtualIdentity = identity,
            passwordUsed = password,
            statusText = "Cloud 2009: Auto creating ${identity.fullName} • ${rangeItem.flagEmoji} ${rangeItem.range}...",
            isAllocating = true,
            attemptNumber = 1
        )

        otpPollingJob = viewModelScope.launch {
            val res = cloud2009Api.requestNumber(rangeItem.range)
            res.onFailure { err ->
                _autoCreateState.update {
                    it.copy(
                        isAllocating = false,
                        statusText = "Cloud 2009 number failed",
                        error = err.message ?: "Cloud 2009 number allocation failed"
                    )
                }
                return@launch
            }

            val slNum = res.getOrNull() ?: return@launch
            val allocated = ArzenNumberData(
                id = slNum.id,
                number = slNum.number,
                fullNumber = slNum.fullNumber,
                nationalNumber = slNum.noPlusNumber,
                noPlusNumber = slNum.noPlusNumber,
                dial = "",
                country = slNum.country,
                operator = slNum.operator,
                service = "Cloud 2009",
                status = slNum.status,
                otp = slNum.otp,
                message = slNum.message,
                range = slNum.range,
                createdAt = System.currentTimeMillis() / 1000L,
                expiresAt = (System.currentTimeMillis() / 1000L) + 1200L
            )

            _autoCreateState.update {
                it.copy(
                    isAllocating = false,
                    currentNumber = allocated,
                    virtualIdentity = identity,
                    passwordUsed = password,
                    otpCode = allocated.otp,
                    fullSmsMessage = allocated.message,
                    attemptNumber = 1,
                    statusText = "Cloud 2009: Waiting OTP for ${allocated.fullNumber}...",
                    isPollingOtp = true,
                    error = null
                )
            }

            onSessionReady(allocated, identity, password)

            val startMs = System.currentTimeMillis()
            val maxWaitMs = 600_000L
            while (isActive && (System.currentTimeMillis() - startMs) < maxWaitMs) {
                val pollRes = cloud2009Api.pollNumberOtp(allocated.noPlusNumber, waitSeconds = 25)
                val updatedSl = pollRes.getOrNull()
                if (updatedSl != null && (updatedSl.status == "success" || updatedSl.otp.isNotBlank())) {
                    val updatedArzen = ArzenNumberData(
                        id = updatedSl.id,
                        number = updatedSl.number,
                        fullNumber = updatedSl.fullNumber,
                        nationalNumber = updatedSl.noPlusNumber,
                        noPlusNumber = updatedSl.noPlusNumber,
                        dial = "",
                        country = updatedSl.country,
                        operator = updatedSl.operator,
                        service = "Cloud 2009",
                        status = updatedSl.status,
                        otp = updatedSl.otp,
                        message = updatedSl.message,
                        range = updatedSl.range,
                        createdAt = System.currentTimeMillis() / 1000L,
                        expiresAt = (System.currentTimeMillis() / 1000L) + 1200L
                    )
                    _autoCreateState.update {
                        it.copy(
                            currentNumber = updatedArzen,
                            otpCode = updatedSl.otp,
                            fullSmsMessage = updatedSl.message,
                            isPollingOtp = false,
                            isActive = false,
                            statusText = "Cloud 2009 OTP Ready: ${updatedSl.otp} (Auto-Create Paused for Manual)"
                        )
                    }
                    if (updatedSl.otp.isNotBlank()) {
                        onOtpReceived(updatedSl.otp, updatedSl.message, updatedArzen)
                    }
                    return@launch
                } else {
                    delay(2000L)
                }
            }
        }
    }

    fun startOneTapAutoCreate(
        onSessionReady: (ArzenNumberData, VirtualIdentity, String) -> Unit,
        onOtpReceived: (otp: String, fullMsg: String, number: ArzenNumberData) -> Unit,
        onFallbackError: (String) -> Unit
    ) {
        val currentSelected = _rangesState.value.selectedRange
        if (currentSelected != null) {
            startAutoCreateWithRange(
                rangeItem = currentSelected,
                onSessionReady = onSessionReady,
                onOtpReceived = onOtpReceived
            )
            return
        }

        val cachedTop = _rangesState.value.ranges.firstOrNull()
        if (cachedTop != null) {
            startAutoCreateWithRange(
                rangeItem = cachedTop,
                onSessionReady = onSessionReady,
                onOtpReceived = onOtpReceived
            )
            return
        }

        if (!arzenApi.isApiKeyConfigured()) {
            onFallbackError("ARZEN_SMS_API_KEY missing in Secrets panel")
            return
        }

        otpPollingJob?.cancel()
        val identity = prepareIdentityForSession(null)
        val password = localStore.customPassword.value
        _autoCreateState.value = AutoCreateSessionState(
            isActive = true,
            virtualIdentity = identity,
            passwordUsed = password,
            statusText = "Finding top Hot FB range...",
            isAllocating = true,
            attemptNumber = 1
        )

        otpPollingJob = viewModelScope.launch {
            val res = arzenApi.fetchFacebookRanges()
            res.onSuccess { list ->
                _rangesState.update { it.copy(isLoading = false, ranges = list, error = null) }
                val bestRange = list.firstOrNull()
                if (bestRange == null) {
                    _autoCreateState.update {
                        it.copy(
                            isAllocating = false,
                            statusText = "No active FB ranges found",
                            error = "No active Facebook ranges available right now"
                        )
                    }
                    onFallbackError("No active Facebook ranges available right now")
                } else {
                    startAutoCreateWithRange(
                        rangeItem = bestRange,
                        onSessionReady = onSessionReady,
                        onOtpReceived = onOtpReceived
                    )
                }
            }.onFailure { err ->
                val msg = err.message ?: "Failed to load Facebook ranges"
                _autoCreateState.update {
                    it.copy(isAllocating = false, statusText = "Range load failed", error = msg)
                }
                onFallbackError(msg)
            }
        }
    }

    fun selectRangeWithoutStarting(rangeItem: FacebookRangeItem) {
        _rangesState.update { it.copy(selectedRange = rangeItem) }
    }

    fun startAutoCreateWithRange(
        rangeItem: FacebookRangeItem,
        onSessionReady: (ArzenNumberData, VirtualIdentity, String) -> Unit,
        onOtpReceived: (otp: String, fullMsg: String, number: ArzenNumberData) -> Unit
    ) {
        otpPollingJob?.cancel()
        val identity = prepareIdentityForSession(rangeItem.country)
        val password = localStore.customPassword.value

        _rangesState.update { it.copy(selectedRange = rangeItem) }
        _autoCreateState.value = AutoCreateSessionState(
            isActive = true,
            selectedRange = rangeItem,
            virtualIdentity = identity,
            passwordUsed = password,
            statusText = "Auto creating ${identity.fullName} • ${rangeItem.flagEmoji} ${rangeItem.range}...",
            isAllocating = true,
            attemptNumber = 1
        )
        allocateAndPollNumber(
            rangeItem = rangeItem,
            identity = identity,
            password = password,
            attempt = 1,
            onSessionReady = onSessionReady,
            onOtpReceived = onOtpReceived
        )
    }

    fun startSmsLyticAutoCreateWithRange(
        rangeItem: FacebookRangeItem,
        onSessionReady: (ArzenNumberData, VirtualIdentity, String) -> Unit,
        onOtpReceived: (otp: String, fullMsg: String, number: ArzenNumberData) -> Unit
    ) {
        otpPollingJob?.cancel()
        val identity = prepareIdentityForSession(rangeItem.country)
        val password = localStore.customPassword.value

        _smsLyticRangesState.update { it.copy(selectedRange = rangeItem) }
        _autoCreateState.value = AutoCreateSessionState(
            isActive = true,
            selectedRange = rangeItem,
            virtualIdentity = identity,
            passwordUsed = password,
            statusText = "SMS Lytic: Auto creating ${identity.fullName} • ${rangeItem.flagEmoji} ${rangeItem.range}...",
            isAllocating = true,
            attemptNumber = 1
        )

        otpPollingJob = viewModelScope.launch {
            val res = smsLyticApi.requestNumber(rangeItem.range)
            res.onFailure { err ->
                _autoCreateState.update {
                    it.copy(
                        isAllocating = false,
                        statusText = "SMS Lytic number failed",
                        error = err.message ?: "SMS Lytic number allocation failed"
                    )
                }
                return@launch
            }

            val slNum = res.getOrNull() ?: return@launch
            val allocated = ArzenNumberData(
                id = slNum.id,
                number = slNum.number,
                fullNumber = slNum.fullNumber,
                nationalNumber = slNum.noPlusNumber,
                noPlusNumber = slNum.noPlusNumber,
                dial = "",
                country = slNum.country,
                operator = slNum.operator,
                service = "SMS Lytic",
                status = slNum.status,
                otp = slNum.otp,
                message = slNum.message,
                range = slNum.range,
                createdAt = System.currentTimeMillis() / 1000L,
                expiresAt = (System.currentTimeMillis() / 1000L) + 1200L
            )

            _autoCreateState.update {
                it.copy(
                    isAllocating = false,
                    currentNumber = allocated,
                    virtualIdentity = identity,
                    passwordUsed = password,
                    otpCode = allocated.otp,
                    fullSmsMessage = allocated.message,
                    attemptNumber = 1,
                    statusText = "SMS Lytic: Waiting OTP for ${allocated.fullNumber}...",
                    isPollingOtp = true,
                    error = null
                )
            }

            onSessionReady(allocated, identity, password)

            val startMs = System.currentTimeMillis()
            val maxWaitMs = 600_000L
            while (isActive && (System.currentTimeMillis() - startMs) < maxWaitMs) {
                val pollRes = smsLyticApi.pollNumberOtp(allocated.noPlusNumber, waitSeconds = 25)
                val updatedSl = pollRes.getOrNull()
                if (updatedSl != null && (updatedSl.status == "success" || updatedSl.otp.isNotBlank())) {
                    val updatedArzen = ArzenNumberData(
                        id = updatedSl.id,
                        number = updatedSl.number,
                        fullNumber = updatedSl.fullNumber,
                        nationalNumber = updatedSl.noPlusNumber,
                        noPlusNumber = updatedSl.noPlusNumber,
                        dial = "",
                        country = updatedSl.country,
                        operator = updatedSl.operator,
                        service = "SMS Lytic",
                        status = updatedSl.status,
                        otp = updatedSl.otp,
                        message = updatedSl.message,
                        range = updatedSl.range,
                        createdAt = System.currentTimeMillis() / 1000L,
                        expiresAt = (System.currentTimeMillis() / 1000L) + 1200L
                    )
                    _autoCreateState.update {
                        it.copy(
                            currentNumber = updatedArzen,
                            otpCode = updatedSl.otp,
                            fullSmsMessage = updatedSl.message,
                            isPollingOtp = false,
                            statusText = "SMS Lytic OTP Ready: ${updatedSl.otp}"
                        )
                    }
                    if (updatedSl.otp.isNotBlank()) {
                        onOtpReceived(updatedSl.otp, updatedSl.message, updatedArzen)
                    }
                    return@launch
                } else {
                    delay(2000L)
                }
            }
        }
    }

    fun startAutoCreateFromRangeString(
        rangeCode: String,
        country: String,
        onSessionReady: (ArzenNumberData, VirtualIdentity, String) -> Unit,
        onOtpReceived: (otp: String, fullMsg: String, number: ArzenNumberData) -> Unit
    ) {
        val cleanRange = rangeCode.trim()
        val item = _rangesState.value.ranges.firstOrNull { it.range == cleanRange }
            ?: FacebookRangeItem(
                range = cleanRange,
                prefix = cleanRange.replace("X", "", ignoreCase = true),
                country = country,
                dial = "",
                count = 1,
                lastAt = System.currentTimeMillis() / 1000L,
                bulk = false,
                isHot = true,
                flagEmoji = CountryFlagHelper.flagFor(country, cleanRange)
            )
        startAutoCreateWithRange(item, onSessionReady, onOtpReceived)
    }

    fun swapToFreshNumber(
        reason: String,
        isAutoDetectedDuplicate: Boolean,
        onSessionReady: (ArzenNumberData, VirtualIdentity, String) -> Unit,
        onOtpReceived: (otp: String, fullMsg: String, number: ArzenNumberData) -> Unit
    ) {
        val currentState = _autoCreateState.value
        val rangeItem = currentState.selectedRange ?: return
        if (!currentState.isActive || currentState.isAllocating || currentState.isSwapping) return

        val now = System.currentTimeMillis()
        if (isAutoDetectedDuplicate) {
            if (now - lastAutoSwapMs < 5500L) return
            if (currentState.attemptNumber >= 6) {
                _autoCreateState.update {
                    it.copy(
                        statusText = "Tried 6 numbers — tap Swap manually if needed",
                        error = "Multiple numbers were already registered on Facebook"
                    )
                }
                return
            }
            lastAutoSwapMs = now
        }

        otpPollingJob?.cancel()
        val previousNumber = currentState.currentNumber
        val nextAttempt = currentState.attemptNumber + 1
        val identity = currentState.virtualIdentity ?: prepareIdentityForSession(rangeItem.country)
        val password = currentState.passwordUsed.ifBlank { localStore.customPassword.value }

        _autoCreateState.update {
            it.copy(
                isSwapping = true,
                isPollingOtp = false,
                otpCode = "",
                fullSmsMessage = "",
                statusText = "$reason → Fetching fresh number (#$nextAttempt)...",
                error = null
            )
        }

        viewModelScope.launch {
            if (previousNumber != null && previousNumber.status == "pending") {
                arzenApi.cancelNumber(previousNumber.id)
            }
            allocateAndPollNumber(
                rangeItem = rangeItem,
                identity = identity,
                password = password,
                attempt = nextAttempt,
                onSessionReady = onSessionReady,
                onOtpReceived = onOtpReceived
            )
        }
    }

    private fun allocateAndPollNumber(
        rangeItem: FacebookRangeItem,
        identity: VirtualIdentity,
        password: String,
        attempt: Int,
        onSessionReady: (ArzenNumberData, VirtualIdentity, String) -> Unit,
        onOtpReceived: (otp: String, fullMsg: String, number: ArzenNumberData) -> Unit
    ) {
        otpPollingJob = viewModelScope.launch {
            val res = arzenApi.requestFacebookNumber(rangeItem.range)
            res.onFailure { err ->
                _autoCreateState.update {
                    it.copy(
                        isAllocating = false,
                        isSwapping = false,
                        isPollingOtp = false,
                        statusText = "Failed to get number",
                        error = err.message ?: "Number allocation failed"
                    )
                }
                return@launch
            }

            val allocated = res.getOrNull() ?: return@launch
            _autoCreateState.update {
                it.copy(
                    isAllocating = false,
                    isSwapping = false,
                    currentNumber = allocated,
                    virtualIdentity = identity,
                    passwordUsed = password,
                    otpCode = allocated.otp,
                    fullSmsMessage = allocated.message,
                    attemptNumber = attempt,
                    statusText = "Auto-filling ${identity.fullName} & waiting OTP...",
                    isPollingOtp = true,
                    error = null
                )
            }

            // Inject virtual name + custom password + number into Facebook WebView & start automation
            onSessionReady(allocated, identity, password)

            val startMs = System.currentTimeMillis()
            val maxWaitMs = 600_000L
            while (isActive && (System.currentTimeMillis() - startMs) < maxWaitMs) {
                val pollRes = arzenApi.pollNumberOtp(allocated.id, waitSeconds = 25)
                val updated = pollRes.getOrNull()
                if (updated != null) {
                    if (updated.status == "success" || updated.otp.isNotBlank()) {
                        val extractedOtp = updated.otp.ifBlank {
                            Regex("""\b(\d{4,8})\b""").find(updated.message)?.groupValues?.getOrNull(1).orEmpty()
                        }
                        _autoCreateState.update {
                            it.copy(
                                currentNumber = updated,
                                otpCode = extractedOtp,
                                fullSmsMessage = updated.message,
                                isPollingOtp = false,
                                statusText = if (extractedOtp.isNotBlank()) {
                                    "OTP Ready: $extractedOtp (Auto-pasted!)"
                                } else {
                                    "SMS received"
                                }
                            )
                        }
                        if (extractedOtp.isNotBlank()) {
                            onOtpReceived(extractedOtp, updated.message, updated)
                        }
                        return@launch
                    } else if (updated.status != "pending") {
                        _autoCreateState.update {
                            it.copy(
                                currentNumber = updated,
                                isPollingOtp = false,
                                statusText = "Number ${updated.status}"
                            )
                        }
                        return@launch
                    }
                } else {
                    delay(2000L)
                }
            }
        }
    }

    fun cancelActiveNumber() {
        otpPollingJob?.cancel()
        otpPollingJob = null
        val state = _autoCreateState.value
        val activeNum = state.currentNumber
        _autoCreateState.value = AutoCreateSessionState(isActive = false)
        if (activeNum != null && activeNum.status == "pending") {
            viewModelScope.launch {
                arzenApi.cancelNumber(activeNum.id)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        otpPollingJob?.cancel()
        consolePollingJob?.cancel()
    }
}
