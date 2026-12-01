package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ArzenNumberData
import com.example.data.ArzenSmsApi
import com.example.data.CountryFlagHelper
import com.example.data.DeviceKeyLicense
import com.example.data.EliteFirebaseRepository
import com.example.data.FacebookRangeItem
import com.example.data.LiveConsoleHit
import com.example.data.SmsHistoryEntry
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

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
    private val repository: EliteFirebaseRepository,
    private val arzenApi: ArzenSmsApi,
    val currentUserId: String,
    val deviceKey: String,
    private val deviceName: String
) : ViewModel() {

    val isAdmin: Boolean = repository.isCurrentUserAdmin()

    val deviceLicenseState: StateFlow<UiState<DeviceKeyLicense?>> =
        if (isAdmin) {
            MutableStateFlow(
                UiState.Success(
                    DeviceKeyLicense(
                        id = deviceKey,
                        deviceKey = deviceKey,
                        ownerUid = currentUserId,
                        deviceName = deviceName,
                        status = "approved"
                    )
                )
            )
        } else {
            repository.observeDeviceKey(deviceKey)
                .map<DeviceKeyLicense?, UiState<DeviceKeyLicense?>> { UiState.Success(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing device key license", rootError)
                    emit(UiState.Error(rootError.message ?: "Failed to check device key status"))
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                    initialValue = UiState.Loading
                )
        }

    val allDeviceKeysState: StateFlow<UiState<List<DeviceKeyLicense>>> =
        if (isAdmin) {
            repository.adminObserveAllDeviceKeys()
                .map<List<DeviceKeyLicense>, UiState<List<DeviceKeyLicense>>> { UiState.Success(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing all device keys", rootError)
                    emit(UiState.Error(rootError.message ?: "Failed to observe device keys"))
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                    initialValue = UiState.Loading
                )
        } else {
            flowOf<UiState<List<DeviceKeyLicense>>>(UiState.Success(emptyList()))
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                    initialValue = UiState.Success(emptyList())
                )
        }

    val smsHistoryState: StateFlow<UiState<List<SmsHistoryEntry>>> =
        repository.observeUserSmsHistory(currentUserId)
            .map<List<SmsHistoryEntry>, UiState<List<SmsHistoryEntry>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing SMS history", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load number history"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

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

    init {
        viewModelScope.launch {
            if (isAdmin) {
                repository.syncAdminRecordIfEligible()
            } else {
                repository.ensureDeviceKeyRegistered(deviceKey, deviceName)
            }
        }
    }

    fun retryDeviceKeyRegistration() {
        viewModelScope.launch {
            if (!isAdmin) {
                repository.ensureDeviceKeyRegistered(deviceKey, deviceName)
            }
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
                // Also sync latest statuses into user's Firestore history
                list.take(15).forEach { item ->
                    repository.saveOrUpdateSmsHistory(
                        SmsHistoryEntry(
                            userId = currentUserId,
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

    fun startAutoCreateWithRange(
        rangeItem: FacebookRangeItem,
        onNumberAllocated: (ArzenNumberData) -> Unit,
        onOtpReceived: (otp: String, fullMsg: String, number: ArzenNumberData) -> Unit
    ) {
        otpPollingJob?.cancel()
        _rangesState.update { it.copy(selectedRange = rangeItem) }
        _autoCreateState.value = AutoCreateSessionState(
            isActive = true,
            selectedRange = rangeItem,
            statusText = "Getting ${rangeItem.flagEmoji} ${rangeItem.range} number...",
            isAllocating = true,
            attemptNumber = 1
        )
        allocateAndPollNumber(
            rangeItem = rangeItem,
            attempt = 1,
            onNumberAllocated = onNumberAllocated,
            onOtpReceived = onOtpReceived
        )
    }

    fun startAutoCreateFromRangeString(
        rangeCode: String,
        country: String,
        onNumberAllocated: (ArzenNumberData) -> Unit,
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
        startAutoCreateWithRange(item, onNumberAllocated, onOtpReceived)
    }

    fun swapToFreshNumber(
        reason: String,
        isAutoDetectedDuplicate: Boolean,
        onNumberAllocated: (ArzenNumberData) -> Unit,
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
                repository.saveOrUpdateSmsHistory(
                    SmsHistoryEntry(
                        userId = currentUserId,
                        numberId = previousNumber.id,
                        fullNumber = previousNumber.fullNumber,
                        range = previousNumber.range.ifBlank { rangeItem.range },
                        country = previousNumber.country.ifBlank { rangeItem.country },
                        serviceName = "Facebook",
                        status = "cancelled",
                        otp = "",
                        message = reason
                    )
                )
            }
            allocateAndPollNumber(
                rangeItem = rangeItem,
                attempt = nextAttempt,
                onNumberAllocated = onNumberAllocated,
                onOtpReceived = onOtpReceived
            )
        }
    }

    private fun allocateAndPollNumber(
        rangeItem: FacebookRangeItem,
        attempt: Int,
        onNumberAllocated: (ArzenNumberData) -> Unit,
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
                    otpCode = allocated.otp,
                    fullSmsMessage = allocated.message,
                    attemptNumber = attempt,
                    statusText = "Checking FB & waiting OTP...",
                    isPollingOtp = true,
                    error = null
                )
            }

            // Persist initial pending number to user's Firestore history
            repository.saveOrUpdateSmsHistory(
                SmsHistoryEntry(
                    userId = currentUserId,
                    numberId = allocated.id,
                    fullNumber = allocated.fullNumber,
                    range = allocated.range.ifBlank { rangeItem.range },
                    country = allocated.country.ifBlank { rangeItem.country },
                    serviceName = "Facebook",
                    status = allocated.status,
                    otp = allocated.otp,
                    message = allocated.message
                )
            )

            // Auto-fill into Facebook WebView
            onNumberAllocated(allocated)

            // Long-poll loop for OTP until success/expired/cancelled or user cancels
            val startMs = System.currentTimeMillis()
            val maxWaitMs = 600_000L // 10 minutes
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
                        repository.saveOrUpdateSmsHistory(
                            SmsHistoryEntry(
                                userId = currentUserId,
                                numberId = updated.id,
                                fullNumber = updated.fullNumber,
                                range = updated.range.ifBlank { rangeItem.range },
                                country = updated.country.ifBlank { rangeItem.country },
                                serviceName = "Facebook",
                                status = "success",
                                otp = extractedOtp,
                                message = updated.message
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
                        repository.saveOrUpdateSmsHistory(
                            SmsHistoryEntry(
                                userId = currentUserId,
                                numberId = updated.id,
                                fullNumber = updated.fullNumber,
                                range = updated.range.ifBlank { rangeItem.range },
                                country = updated.country.ifBlank { rangeItem.country },
                                serviceName = "Facebook",
                                status = updated.status,
                                otp = updated.otp,
                                message = updated.message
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
        val activeNum = _autoCreateState.value.currentNumber
        _autoCreateState.value = AutoCreateSessionState(isActive = false)
        if (activeNum != null && activeNum.status == "pending") {
            viewModelScope.launch {
                arzenApi.cancelNumber(activeNum.id)
                repository.saveOrUpdateSmsHistory(
                    SmsHistoryEntry(
                        userId = currentUserId,
                        numberId = activeNum.id,
                        fullNumber = activeNum.fullNumber,
                        range = activeNum.range,
                        country = activeNum.country,
                        serviceName = "Facebook",
                        status = "cancelled",
                        otp = "",
                        message = "Cancelled by user"
                    )
                )
            }
        }
    }

    fun adminApproveKey(key: String, onDone: (Result<Unit>) -> Unit) {
        viewModelScope.launch {
            val res = repository.adminSetDeviceKeyStatus(key, "approved")
            onDone(res)
        }
    }

    fun adminRevokeKey(key: String, onDone: (Result<Unit>) -> Unit) {
        viewModelScope.launch {
            val res = repository.adminSetDeviceKeyStatus(key, "revoked")
            onDone(res)
        }
    }

    override fun onCleared() {
        super.onCleared()
        otpPollingJob?.cancel()
        consolePollingJob?.cancel()
    }

    private companion object {
        const val TAG = "EliteVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
