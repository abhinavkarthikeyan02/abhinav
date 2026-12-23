package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException

data class DiscoveredHost(
    val hostIp: String,
    val port: Int,
    val label: String,
)

/**
 * 100% offline UDP LAN discovery so Teacher phones on the same Wi-Fi find the Host phone
 * automatically without typing any IP address. Falls back gracefully if a router blocks UDP.
 */
object LanHostDiscovery {
    const val DISCOVERY_PORT = 8766
    private const val PROBE_MESSAGE = "NEXUS_DISCOVER_V1"

    /**
     * Finds the active Wi-Fi Network object so HTTP calls route over offline Wi-Fi even when
     * cellular mobile data (4G/5G) is still turned on.
     */
    fun findWifiNetwork(context: Context): Network? {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return null
            @Suppress("DEPRECATION")
            val candidates = cm.allNetworks
            for (network in candidates) {
                val caps = cm.getNetworkCapabilities(network) ?: continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    return network
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Sends a lightweight UDP probe on the local Wi-Fi subnet and collects Host responses.
     */
    suspend fun discoverHosts(
        timeoutMs: Int = 1_100,
        discoveryPort: Int = DISCOVERY_PORT,
        allowLoopbackForTesting: Boolean = false,
    ): List<DiscoveredHost> = withContext(Dispatchers.IO) {
        val found = linkedMapOf<String, DiscoveredHost>()
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply {
                broadcast = true
                soTimeout = 250
            }
            val probeBytes = PROBE_MESSAGE.toByteArray(Charsets.UTF_8)
            val targets = buildBroadcastTargets(allowLoopbackForTesting)
            for (target in targets) {
                try {
                    val pkt = DatagramPacket(probeBytes, probeBytes.size, target, discoveryPort)
                    socket.send(pkt)
                } catch (_: Exception) {
                }
            }

            val deadline = System.currentTimeMillis() + timeoutMs
            val buf = ByteArray(1024)
            while (System.currentTimeMillis() < deadline) {
                val remaining = (deadline - System.currentTimeMillis()).toInt().coerceIn(50, 250)
                socket.soTimeout = remaining
                val recv = DatagramPacket(buf, buf.size)
                try {
                    socket.receive(recv)
                } catch (_: SocketTimeoutException) {
                    continue
                } catch (_: Exception) {
                    break
                }

                val text = String(recv.data, recv.offset, recv.length, Charsets.UTF_8)
                val obj = try {
                    JSONObject(text)
                } catch (_: Exception) {
                    continue
                }
                if (obj.optString("app") != "NEXUS") continue
                val rawHost = obj.optString("host").ifBlank { recv.address?.hostAddress.orEmpty() }
                val hostIp = NetworkUtils.normalizeIpAddress(rawHost)
                val port = obj.optInt("port", NexusEmbeddedServer.DEFAULT_PORT)
                if (!NetworkUtils.isPrivateLanIp(hostIp, allowLoopback = allowLoopbackForTesting)) continue
                if (port !in 1..65535) continue
                val label = obj.optString("label", "Nexus Host")
                found["$hostIp:$port"] = DiscoveredHost(hostIp = hostIp, port = port, label = label)
            }
        } catch (_: Exception) {
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {
            }
        }
        found.values.toList()
    }

    private fun buildBroadcastTargets(allowLoopbackForTesting: Boolean): List<InetAddress> {
        val targets = linkedSetOf<InetAddress>()
        if (allowLoopbackForTesting) {
            try {
                targets.add(InetAddress.getByName("127.0.0.1"))
            } catch (_: Exception) {
            }
        }
        try {
            targets.add(InetAddress.getByName("255.255.255.255"))
        } catch (_: Exception) {
        }
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces != null && interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                for (ia in iface.interfaceAddresses) {
                    val bcast = ia.broadcast
                    if (bcast is Inet4Address) {
                        targets.add(bcast)
                    }
                }
            }
        } catch (_: Exception) {
        }
        return targets.toList()
    }

    /**
     * Lightweight UDP responder running alongside NexusEmbeddedServer so Teacher phones
     * discover this Host phone automatically on the same offline Wi-Fi.
     */
    class Responder(
        private val hostIp: String,
        private val httpPort: Int,
        private val subnetPrefixLength: Int,
        private val label: String = "Nexus Host",
        private val discoveryPort: Int = DISCOVERY_PORT,
        private val allowLoopbackForTesting: Boolean = false,
    ) {
        private var socket: DatagramSocket? = null
        private var scope: CoroutineScope? = null
        private var job: Job? = null

        fun start() {
            if (socket != null) return
            val s = try {
                DatagramSocket(null).apply {
                    reuseAddress = true
                    bind(InetSocketAddress(discoveryPort))
                    broadcast = true
                }
            } catch (_: Exception) {
                return
            }
            socket = s
            val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            scope = newScope
            job = newScope.launch {
                val buf = ByteArray(512)
                while (isActive && !s.isClosed) {
                    val pkt = DatagramPacket(buf, buf.size)
                    try {
                        s.receive(pkt)
                    } catch (_: Exception) {
                        break
                    }
                    val msg = String(pkt.data, pkt.offset, pkt.length, Charsets.UTF_8).trim()
                    if (msg != PROBE_MESSAGE) continue
                    val senderIp = pkt.address?.hostAddress.orEmpty()
                    if (!NetworkUtils.isIpInSubnet(senderIp, hostIp, subnetPrefixLength, allowLoopback = allowLoopbackForTesting)) {
                        continue
                    }
                    val replyBytes = JSONObject().apply {
                        put("app", "NEXUS")
                        put("host", hostIp)
                        put("port", httpPort)
                        put("label", label)
                    }.toString().toByteArray(Charsets.UTF_8)
                    try {
                        s.send(DatagramPacket(replyBytes, replyBytes.size, pkt.address, pkt.port))
                    } catch (_: Exception) {
                    }
                }
            }
        }

        fun stop() {
            job?.cancel()
            job = null
            try {
                socket?.close()
            } catch (_: Exception) {
            }
            socket = null
            scope?.cancel()
            scope = null
        }
    }
}
