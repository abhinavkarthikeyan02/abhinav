package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import com.example.data.model.NexusQrPayload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

sealed interface ClientWifiState {
    data object Disconnected : ClientWifiState
    data class Connecting(val ssid: String) : ClientWifiState
    data class Connected(val ssid: String, val network: Network?) : ClientWifiState
    data class Error(val message: String) : ClientWifiState
}

/**
 * Connects student phones to the teacher's LocalOnlyHotspot using WifiNetworkSpecifier
 * (Android 10+) and keeps a direct reference to the no-internet Wi-Fi Network so app
 * traffic always routes through the hotspot even when mobile data is off.
 */
class HotspotClientManager(context: Context) {
    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private var activeCallback: ConnectivityManager.NetworkCallback? = null

    private val _state = MutableStateFlow<ClientWifiState>(ClientWifiState.Disconnected)
    val state: StateFlow<ClientWifiState> = _state.asStateFlow()

    val activeNetwork: Network?
        get() = (_state.value as? ClientWifiState.Connected)?.network

    suspend fun connectToHotspot(payload: NexusQrPayload): Result<Network?> {
        disconnect()
        _state.value = ClientWifiState.Connecting(payload.ssid)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            // Android 9 and below cannot use WifiNetworkSpecifier; instruct manual Wi-Fi join
            val err = "On Android 9 or older, join Wi-Fi \"${payload.ssid}\" manually in Settings, then tap Continue."
            _state.value = ClientWifiState.Error(err)
            return Result.failure(IllegalStateException(err))
        }

        val specifier = WifiNetworkSpecifier.Builder()
            .setSsid(payload.ssid)
            .apply {
                if (payload.password.isNotEmpty()) {
                    setWpa2Passphrase(payload.password)
                }
            }
            .build()

        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(specifier)
            .build()

        val result = withTimeoutOrNull(CONNECT_TIMEOUT_MS) {
            suspendCancellableCoroutine<Result<Network>> { cont ->
                val callback = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        // Bind process traffic to this no-internet Wi-Fi hotspot while connected
                        try {
                            connectivityManager.bindProcessToNetwork(network)
                        } catch (_: Exception) {
                        }
                        _state.value = ClientWifiState.Connected(payload.ssid, network)
                        if (cont.isActive) cont.resume(Result.success(network))
                    }

                    override fun onUnavailable() {
                        val msg = "Could not connect to \"${payload.ssid}\". Confirm you accepted the Wi-Fi prompt and stay near the host."
                        _state.value = ClientWifiState.Error(msg)
                        if (cont.isActive) cont.resume(Result.failure(IllegalStateException(msg)))
                    }

                    override fun onLost(network: Network) {
                        if (activeNetwork == network) {
                            try {
                                connectivityManager.bindProcessToNetwork(null)
                            } catch (_: Exception) {
                            }
                            _state.value = ClientWifiState.Error("Lost connection to hotspot \"${payload.ssid}\". Reconnect to continue.")
                        }
                    }
                }
                activeCallback = callback
                try {
                    connectivityManager.requestNetwork(request, callback)
                } catch (e: SecurityException) {
                    val msg = "Permission denied while connecting to Wi-Fi. Grant Location/Nearby Devices permission."
                    _state.value = ClientWifiState.Error(msg)
                    if (cont.isActive) cont.resume(Result.failure(IllegalStateException(msg)))
                } catch (e: Exception) {
                    val msg = e.message ?: "Failed to request hotspot network."
                    _state.value = ClientWifiState.Error(msg)
                    if (cont.isActive) cont.resume(Result.failure(IllegalStateException(msg)))
                }

                cont.invokeOnCancellation {
                    disconnect()
                }
            }
        }

        return if (result != null) {
            result.map { it }
        } else {
            disconnect()
            val msg = "Connection to \"${payload.ssid}\" timed out. Keep your phone close to the teacher's device and try again."
            _state.value = ClientWifiState.Error(msg)
            Result.failure(IllegalStateException(msg))
        }
    }

    fun disconnect() {
        try {
            connectivityManager.bindProcessToNetwork(null)
        } catch (_: Exception) {
        }
        activeCallback?.let { cb ->
            try {
                connectivityManager.unregisterNetworkCallback(cb)
            } catch (_: Exception) {
            }
        }
        activeCallback = null
        _state.value = ClientWifiState.Disconnected
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 28_000L
    }
}
