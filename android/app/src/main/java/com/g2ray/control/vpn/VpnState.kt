package com.g2ray.control.vpn

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class VpnStatus {
    DISCONNECTED,
    STARTING_CODESPACE,
    CONNECTING,
    CONNECTED,
    STOPPING
}

data class VpnUiState(
    val status: VpnStatus = VpnStatus.DISCONNECTED,
    val activeCodespaceName: String? = null,
    val activeDomain: String? = null,
    val statusMessage: String = "",
    val uplinkBytesPerSec: Long = 0L,
    val downlinkBytesPerSec: Long = 0L,
    val totalUplinkBytes: Long = 0L,
    val totalDownlinkBytes: Long = 0L,
    val pingMs: Long? = null,
    val isPinging: Boolean = false,
    val pendingStopAtMillis: Long? = null,
    val pendingStopCodespaceName: String? = null,
    val lastError: String? = null
)

object VpnState {
    private val _state = MutableStateFlow(VpnUiState())
    val state: StateFlow<VpnUiState> = _state.asStateFlow()

    fun update(transform: (VpnUiState) -> VpnUiState) {
        _state.update(transform)
    }

    fun resetDisconnected(
        error: String? = null,
        pendingStopAtMillis: Long? = null,
        pendingStopCodespaceName: String? = null
    ) {
        _state.value = VpnUiState(
            status = VpnStatus.DISCONNECTED,
            pendingStopAtMillis = pendingStopAtMillis,
            pendingStopCodespaceName = pendingStopCodespaceName,
            lastError = error
        )
    }
}
