package com.example.network

import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

data class HotspotInfo(
    val ssid: String,
    val password: String,
    val hostIp: String,
    val subnetPrefixLength: Int,
    val interfaceName: String,
)

sealed interface HotspotState {
    data object Idle : HotspotState
    data object Starting : HotspotState
    data class Running(val info: HotspotInfo) : HotspotState
    data class Error(val message: String) : HotspotState
}

/**
 * Manages Android LocalOnlyHotspot lifecycle and discovers the host AP subnet IPv4.
 */
class LocalHotspotManager(private val context: Context) {
    private val wifiManager: WifiManager? =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private var reservation: WifiManager.LocalOnlyHotspotReservation? = null

    private val _state = MutableStateFlow<HotspotState>(HotspotState.Idle)
    val state: StateFlow<HotspotState> = _state.asStateFlow()

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    suspend fun startHotspot(): Result<HotspotInfo> {
        val existing = _state.value
        if (existing is HotspotState.Running && reservation != null) {
            return Result.success(existing.info)
        }
        val manager = wifiManager
            ?: return fail("This device does not support Wi-Fi hotspots.")

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return fail("LocalOnlyHotspot requires Android 8.0 or newer.")
        }

        // On Android 8–12, Location Services must be enabled for LocalOnlyHotspot
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && !isLocationEnabled()) {
            return fail("Turn on Location Services to start the offline hotspot on this Android version.")
        }

        _state.value = HotspotState.Starting

        val startResult = suspendCancellableCoroutine<Result<WifiManager.LocalOnlyHotspotReservation>> { cont ->
            try {
                manager.startLocalOnlyHotspot(
                    object : WifiManager.LocalOnlyHotspotCallback() {
                        override fun onStarted(res: WifiManager.LocalOnlyHotspotReservation) {
                            if (cont.isActive) cont.resume(Result.success(res))
                        }

                        override fun onStopped() {
                            reservation = null
                            _state.value = HotspotState.Idle
                        }

                        override fun onFailed(reason: Int) {
                            val message = when (reason) {
                                ERROR_NO_CHANNEL -> "No Wi-Fi channel available. Toggle Airplane mode or disable Wi-Fi tethering and try again."
                                ERROR_INCOMPATIBLE_MODE -> "Hotspot conflicts with an active Wi-Fi mode. Turn off Personal Hotspot/Tethering and retry."
                                ERROR_TETHERING_DISALLOWED -> "Hotspot creation is restricted by device policy on this phone."
                                else -> "Failed to start local hotspot (error code $reason). Ensure Wi-Fi and Location are enabled."
                            }
                            if (cont.isActive) cont.resume(Result.failure(IllegalStateException(message)))
                        }
                    },
                    Handler(Looper.getMainLooper()),
                )
            } catch (se: SecurityException) {
                if (cont.isActive) {
                    cont.resume(
                        Result.failure(
                            IllegalStateException("Missing Wi-Fi/Nearby Devices permission to start the hotspot."),
                        ),
                    )
                }
            } catch (e: Exception) {
                if (cont.isActive) {
                    cont.resume(
                        Result.failure(
                            IllegalStateException(e.message ?: "Unable to start local hotspot on this device."),
                        ),
                    )
                }
            }
        }

        if (startResult.isFailure) {
            val msg = startResult.exceptionOrNull()?.message ?: "Hotspot start failed."
            _state.value = HotspotState.Error(msg)
            return Result.failure(IllegalStateException(msg))
        }

        val res = startResult.getOrThrow()
        reservation = res

        val (ssid, passphrase) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val softAp = res.softApConfiguration
            val s = softAp.ssid?.removeSurrounding("\"").orEmpty()
            val p = softAp.passphrase.orEmpty()
            s to p
        } else {
            val cfg = res.wifiConfiguration
            val s = cfg?.SSID?.removeSurrounding("\"").orEmpty()
            val p = cfg?.preSharedKey?.removeSurrounding("\"").orEmpty()
            s to p
        }

        if (ssid.isBlank()) {
            stopHotspot()
            return fail("Hotspot started, but Android did not return a network name (SSID).")
        }

        // Wait briefly for kernel AP interface to assign its IPv4 address
        var ifaceInfo: HostInterfaceInfo? = null
        repeat(10) {
            ifaceInfo = NetworkUtils.findHotspotInterfaceIp()
            if (ifaceInfo != null) return@repeat
            delay(250L)
        }

        val finalIp = ifaceInfo?.ipAddress ?: FALLBACK_AP_IP
        val finalPrefix = ifaceInfo?.prefixLength ?: 24
        val finalIface = ifaceInfo?.interfaceName ?: "ap0"

        val info = HotspotInfo(
            ssid = ssid,
            password = passphrase,
            hostIp = finalIp,
            subnetPrefixLength = finalPrefix,
            interfaceName = finalIface,
        )
        _state.value = HotspotState.Running(info)
        return Result.success(info)
    }

    fun stopHotspot() {
        try {
            reservation?.close()
        } catch (_: Exception) {
        }
        reservation = null
        _state.value = HotspotState.Idle
    }

    private fun isLocationEnabled(): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lm.isLocationEnabled
        } else {
            @Suppress("DEPRECATION")
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }
    }

    private fun fail(message: String): Result<HotspotInfo> {
        _state.value = HotspotState.Error(message)
        return Result.failure(IllegalStateException(message))
    }

    companion object {
        const val FALLBACK_AP_IP = "192.168.43.1"
    }
}
