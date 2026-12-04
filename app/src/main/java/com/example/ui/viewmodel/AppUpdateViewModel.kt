package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.AppReleaseInfo
import com.example.data.repository.AppUpdateCheckResult
import com.example.data.repository.AppUpdateRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface AppUpdateStatus {
    data object Idle : AppUpdateStatus
    data object Checking : AppUpdateStatus
    data class UpToDate(val release: AppReleaseInfo?) : AppUpdateStatus
    data class UpdateAvailable(val release: AppReleaseInfo) : AppUpdateStatus
    data object NoFeedConfigured : AppUpdateStatus
    data class Error(val message: String) : AppUpdateStatus
}

data class AppUpdateUiState(
    val currentVersionName: String = "",
    val currentVersionCode: Int = 0,
    val configuredSource: String = "",
    val lastCheckedAtMillis: Long? = null,
    val status: AppUpdateStatus = AppUpdateStatus.Idle,
    val sourceValidationError: String? = null
) {
    val hasUpdateAvailable: Boolean
        get() = status is AppUpdateStatus.UpdateAvailable
}

class AppUpdateViewModel(
    private val repository: AppUpdateRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AppUpdateUiState(
            currentVersionName = repository.getCurrentVersionName(),
            currentVersionCode = repository.getCurrentVersionCode(),
            configuredSource = repository.getConfiguredReleaseSource(),
            lastCheckedAtMillis = repository.getLastCheckedAtMillis()
        )
    )
    val uiState: StateFlow<AppUpdateUiState> = _uiState.asStateFlow()

    fun checkForUpdates(silent: Boolean = false) {
        if (_uiState.value.status is AppUpdateStatus.Checking) return
        viewModelScope.launch {
            if (!silent) {
                _uiState.update { it.copy(status = AppUpdateStatus.Checking, sourceValidationError = null) }
            }
            try {
                val result = repository.checkForUpdate()
                val checkedAt = repository.getLastCheckedAtMillis()
                val nextStatus = when (result) {
                    is AppUpdateCheckResult.UpdateAvailable -> AppUpdateStatus.UpdateAvailable(result.release)
                    is AppUpdateCheckResult.UpToDate -> AppUpdateStatus.UpToDate(result.release)
                    is AppUpdateCheckResult.NoReleaseFeedConfigured -> {
                        if (silent) AppUpdateStatus.Idle else AppUpdateStatus.NoFeedConfigured
                    }
                    is AppUpdateCheckResult.Error -> {
                        if (silent) AppUpdateStatus.Idle else AppUpdateStatus.Error(result.message)
                    }
                }
                _uiState.update {
                    it.copy(
                        status = nextStatus,
                        lastCheckedAtMillis = checkedAt,
                        configuredSource = repository.getConfiguredReleaseSource()
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!silent) {
                    _uiState.update {
                        it.copy(
                            status = AppUpdateStatus.Error(
                                e.message ?: "Could not check for updates right now."
                            )
                        )
                    }
                }
            }
        }
    }

    fun saveReleaseSourceAndCheck(rawInput: String) {
        val result = repository.saveReleaseSource(rawInput)
        result.onSuccess { spec ->
            _uiState.update {
                it.copy(
                    configuredSource = spec.displayInput,
                    sourceValidationError = null
                )
            }
            checkForUpdates(silent = false)
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    sourceValidationError = err.message
                        ?: "Enter a GitHub repo (owner/repo) or valid https:// JSON URL."
                )
            }
        }
    }

    fun clearReleaseSource() {
        repository.clearReleaseSource()
        _uiState.update {
            it.copy(
                configuredSource = "",
                sourceValidationError = null,
                status = AppUpdateStatus.NoFeedConfigured
            )
        }
    }
}
