package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ArzenNumberData
import com.example.data.ArzenSmsApi
import com.example.data.CountryFlagHelper
import com.example.data.FacebookRangeItem
import com.example.data.LiveConsoleHit
import com.example.data.LocalEliteStore
import com.example.data.SmsHistoryEntry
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
    private val arzenApi: ArzenSmsApi
) : ViewModel() {

    val customPassword: StateFlow<String> = localStore.customPassword
    val autoVirtualNameEnabled: StateFlow<Boolean> = localStore.autoVirtualNameEnabled
    val localHistoryState: StateFlow<List<SmsHistoryEntry>> = localStore.history

    private val _virtualIdentity = MutableStateFlow(VirtualNameGenerator.generate())
    val virtualIdentity: StateFlow<VirtualIdentity> = _virtualIdentity.asStateFlow()

    private val _apiHistory = MutableStateFlow<List<ArzenNumberData>>(emptyList())
    val apiHistory: StateFlow<List<ArzenNumberData>> = _apiHistory.asStateFlow()

    private val _rangesState = MutableStateFlow(
        RangesUiState(isApiKeyMissing = !arzenApi.isApiKeyConfigured())
    )
    val rangesState: StateFlow<RangesUiState> = _rangesState.asStateFlow()

    private val _consoleState = MutableStateFlow(ConsoleUiState())
    val consoleState: StateFlow<ConsoleUiState> = _consoleState.asStateFlow()

    private val _autoCreateState = MutableStateFlow(AutoCreateSessionState())
    val autoCreateState: StateFlow<AutoCreateSessionState> = _autoCreateState.asStateFlow()

    private var otpPollingJob: Job? = null
    private var consolePollingJob: Job? = null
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

    fun refreshApiHistory() {
        viewModelScope.launch {
            if (!arzenApi.isApiKeyConfigured()) return@launch
            arzenApi.fetchNumberHistory(perPage = 50).onSuccess { list ->
                _apiHistory.value = list
                list.take(20).forEach { item ->
                    localStore.saveOrUpdateHistoryEntry(
                        SmsHistoryEntry(
                            numberId = item.id,
                            fullNumber = item.fullNumber,
                            range = item.range,
                            country = item.country,
                            serviceName = "Facebook",
                            status = item.status,
                            otp = item.otp,
                            message = item.message
                        )
                    )
                }
            }
        }
    }

    /**
     * 1-Tap Auto Create:
     * Uses the active selected range, or automatically loads and picks the top Hot/high-OTP Facebook range.
     */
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
                localStore.saveOrUpdateHistoryEntry(
                    SmsHistoryEntry(
                        numberId = previousNumber.id,
                        fullNumber = previousNumber.fullNumber,
                        range = previousNumber.range.ifBlank { rangeItem.range },
                        country = previousNumber.country.ifBlank { rangeItem.country },
                        serviceName = "Facebook",
                        status = "cancelled",
                        otp = "",
                        message = reason,
                        virtualName = identity.fullName,
                        passwordUsed = password
                    )
                )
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

            localStore.saveOrUpdateHistoryEntry(
                SmsHistoryEntry(
                    numberId = allocated.id,
                    fullNumber = allocated.fullNumber,
                    range = allocated.range.ifBlank { rangeItem.range },
                    country = allocated.country.ifBlank { rangeItem.country },
                    serviceName = "Facebook",
                    status = allocated.status,
                    otp = allocated.otp,
                    message = allocated.message,
                    virtualName = identity.fullName,
                    passwordUsed = password
                )
            )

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
                        localStore.saveOrUpdateHistoryEntry(
                            SmsHistoryEntry(
                                numberId = updated.id,
                                fullNumber = updated.fullNumber,
                                range = updated.range.ifBlank { rangeItem.range },
                                country = updated.country.ifBlank { rangeItem.country },
                                serviceName = "Facebook",
                                status = "success",
                                otp = extractedOtp,
                                message = updated.message,
                                virtualName = identity.fullName,
                                passwordUsed = password
                            )
                        )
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
                        localStore.saveOrUpdateHistoryEntry(
                            SmsHistoryEntry(
                                numberId = updated.id,
                                fullNumber = updated.fullNumber,
                                range = updated.range.ifBlank { rangeItem.range },
                                country = updated.country.ifBlank { rangeItem.country },
                                serviceName = "Facebook",
                                status = updated.status,
                                otp = updated.otp,
                                message = updated.message,
                                virtualName = identity.fullName,
                                passwordUsed = password
                            )
                        )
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
                localStore.saveOrUpdateHistoryEntry(
                    SmsHistoryEntry(
                        numberId = activeNum.id,
                        fullNumber = activeNum.fullNumber,
                        range = activeNum.range,
                        country = activeNum.country,
                        serviceName = "Facebook",
                        status = "cancelled",
                        otp = "",
                        message = "Cancelled by user",
                        virtualName = state.virtualIdentity?.fullName.orEmpty(),
                        passwordUsed = state.passwordUsed
                    )
                )
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        otpPollingJob?.cancel()
        consolePollingJob?.cancel()
    }
}
