package me.weishu.kernelsu.ui.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.weishu.kernelsu.R
import me.weishu.kernelsu.data.uts.UtsTarget
import me.weishu.kernelsu.data.uts.UtsTargetApp
import me.weishu.kernelsu.data.vpnhide.VpnHideRepository
import me.weishu.kernelsu.data.vpnhide.VpnHideStatus
import me.weishu.kernelsu.ksuApp

@Immutable
data class VpnHideUiState(
    val status: VpnHideStatus = VpnHideStatus(),
    val loading: Boolean = true,
    val busy: Boolean = false,
    val message: String? = null,
    val apps: List<UtsTargetApp> = emptyList(),
    val appsLoading: Boolean = false,
    val appsLoaded: Boolean = false,
)

class VpnHideViewModel(
    private val repository: VpnHideRepository = VpnHideRepository(),
) : ViewModel() {
    private val _uiState = MutableStateFlow(VpnHideUiState())
    val uiState: StateFlow<VpnHideUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true) }
            try {
                val st = repository.status()
                _uiState.update { it.copy(status = st, loading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        loading = false,
                        message = e.message ?: ksuApp.getString(R.string.vpnhide_read_failed),
                    )
                }
            }
        }
    }

    fun loadApps() {
        val cur = _uiState.value
        if (cur.appsLoading || cur.appsLoaded) return
        viewModelScope.launch {
            _uiState.update { it.copy(appsLoading = true) }
            try {
                val apps = repository.loadApps()
                _uiState.update { it.copy(apps = apps, appsLoading = false, appsLoaded = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { it.copy(appsLoading = false) }
            }
        }
    }

    fun setGlobalMode(global: Boolean) = applyChange { it.copy(globalMode = global) }
    fun setNetworkHooks(enabled: Boolean) = applyChange { it.copy(networkHooksEnabled = enabled) }
    fun setFsHiding(enabled: Boolean) = applyChange { it.copy(fsHidingEnabled = enabled) }
    fun setDebugLogging(enabled: Boolean) = applyChange { it.copy(debugLogging = enabled) }
    fun setPersistOnBoot(enabled: Boolean) = applyChange { it.copy(persistOnBoot = enabled) }

    fun setTargets(targets: List<UtsTarget>) = applyChange {
        it.copy(targetUids = targets.map(UtsTarget::uid).distinct().sorted())
    }

    fun clearAll() {
        if (_uiState.value.busy) return
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, message = null) }
            try {
                val updated = repository.clearAll()
                _uiState.update {
                    it.copy(
                        status = updated,
                        busy = false,
                        message = ksuApp.getString(R.string.vpnhide_cleared),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(busy = false, message = e.message) }
            }
        }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }

    private fun applyChange(transform: (VpnHideStatus) -> VpnHideStatus) {
        if (_uiState.value.busy) return
        val next = transform(_uiState.value.status)
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true, message = null) }
            try {
                val updated = repository.apply(
                    globalMode = next.globalMode,
                    networkHooks = next.networkHooksEnabled,
                    fsHiding = next.fsHidingEnabled,
                    debugLogging = next.debugLogging,
                    targetUids = next.targetUids,
                    persistOnBoot = next.persistOnBoot,
                )
                _uiState.update {
                    it.copy(
                        status = updated,
                        busy = false,
                        message = ksuApp.getString(R.string.vpnhide_applied),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(busy = false, message = e.message) }
            }
        }
    }
}
