package com.example.network

import java.net.Inet4Address
import java.net.NetworkInterface

data class HostInterfaceInfo(
    val ipAddress: String,
    val prefixLength: Int,
    val interfaceName: String,
)

object NetworkUtils {
    private val HOTSPOT_IFACE_PRIORITY = listOf("ap", "softap", "swlan", "wlan", "p2p")
    private val EXCLUDED_IFACE_PREFIXES = listOf("rmnet", "ccmni", "tun", "tap", "ppp", "dummy", "v4-", "sit", "ip_vti", "ip6_vti")

    /**
     * Strips leading '/', IPv6 zone suffixes (%wlan0), and IPv4-mapped IPv6 prefixes (::ffff:).
     * Android dual-stack ServerSocket frequently reports IPv4 LAN clients as "::ffff:192.168.x.y".
     */
    fun normalizeIpAddress(raw: String): String {
        var ip = raw.trim().removePrefix("/")
        val zoneIdx = ip.indexOf('%')
        if (zoneIdx >= 0) ip = ip.substring(0, zoneIdx)
        if (ip.startsWith("::ffff:", ignoreCase = true)) {
            ip = ip.substring(7)
        } else if (ip.startsWith("0:0:0:0:0:ffff:", ignoreCase = true)) {
            ip = ip.substring(15)
        }
        return ip
    }

    private fun isExcludedInterface(ifaceName: String): Boolean {
        val lower = ifaceName.lowercase()
        return EXCLUDED_IFACE_PREFIXES.any { lower.startsWith(it) }
    }

    /**
     * Strictly allows only private RFC1918 IPv4 LAN addresses (and optional loopback for tests).
     * Guarantees the app never communicates with any public internet address.
     */
    fun isPrivateLanIp(ip: String, allowLoopback: Boolean = false): Boolean {
        val normalized = normalizeIpAddress(ip)
        if (allowLoopback && normalized == "::1") return true
        val parts = parseIpv4(normalized) ?: return false
        val (a, b, _, _) = parts
        if (allowLoopback && a == 127) return true
        return a == 10 ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168)
    }

    /**
     * Validates that a client IPv4 address belongs to the active hotspot/router IPv4 subnet.
     */
    fun isIpInSubnet(
        clientIp: String,
        hostIp: String,
        prefixLength: Int,
        allowLoopback: Boolean = false,
    ): Boolean {
        val normalizedClient = normalizeIpAddress(clientIp)
        if (allowLoopback && normalizedClient == "::1") return true
        val clientOctets = parseIpv4(normalizedClient) ?: return false
        if (allowLoopback && clientOctets[0] == 127) return true
        val hostOctets = parseIpv4(normalizeIpAddress(hostIp)) ?: return false
        val safePrefix = prefixLength.coerceIn(8, 32)

        val clientInt = octetsToInt(clientOctets)
        val hostInt = octetsToInt(hostOctets)
        val mask = if (safePrefix == 32) -1 else -1 shl (32 - safePrefix)
        return (clientInt and mask) == (hostInt and mask)
    }

    /**
     * Discovers the active hotspot AP interface IPv4 address and subnet prefix.
     */
    fun findHotspotInterfaceIp(): HostInterfaceInfo? {
        return try {
            val candidates = mutableListOf<Pair<Int, HostInterfaceInfo>>()
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback || isExcludedInterface(iface.name)) continue
                val name = iface.name.lowercase()
                val priorityIndex = HOTSPOT_IFACE_PRIORITY.indexOfFirst { name.startsWith(it) }
                val score = if (priorityIndex >= 0) priorityIndex else 99

                for (ifaceAddr in iface.interfaceAddresses) {
                    val addr = ifaceAddr.address
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (isPrivateLanIp(ip, allowLoopback = false)) {
                            val prefix = ifaceAddr.networkPrefixLength.toInt().coerceIn(8, 30)
                            // Common Android LocalOnlyHotspot addresses typically end in .1 or use 192.168.x.x
                            val bonus = if (ip.endsWith(".1") && ip.startsWith("192.168.")) -10 else 0
                            candidates.add(
                                (score + bonus) to HostInterfaceInfo(
                                    ipAddress = ip,
                                    prefixLength = prefix,
                                    interfaceName = iface.name,
                                ),
                            )
                        }
                    }
                }
            }
            candidates.minByOrNull { it.first }?.second
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Discovers the host phone's current Wi-Fi IPv4 address when connected to an offline router.
     */
    fun findActiveWifiIp(): HostInterfaceInfo? {
        return try {
            val candidates = mutableListOf<Pair<Int, HostInterfaceInfo>>()
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback || isExcludedInterface(iface.name)) continue
                val name = iface.name.lowercase()
                val score = when {
                    name.startsWith("wlan") -> 0
                    name.startsWith("eth") -> 1
                    name.startsWith("en") -> 2
                    name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("softap") -> 10
                    else -> 20
                }
                for (ifaceAddr in iface.interfaceAddresses) {
                    val addr = ifaceAddr.address
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (isPrivateLanIp(ip, allowLoopback = false)) {
                            val prefix = ifaceAddr.networkPrefixLength.toInt().coerceIn(8, 30)
                            candidates.add(
                                score to HostInterfaceInfo(
                                    ipAddress = ip,
                                    prefixLength = prefix,
                                    interfaceName = iface.name,
                                ),
                            )
                        }
                    }
                }
            }
            candidates.minByOrNull { it.first }?.second
        } catch (_: Exception) {
            null
        }
    }

    private fun parseIpv4(ip: String): IntArray? {
        val segments = ip.trim().split(".")
        if (segments.size != 4) return null
        val out = IntArray(4)
        for (i in 0 until 4) {
            val num = segments[i].toIntOrNull() ?: return null
            if (num !in 0..255) return null
            out[i] = num
        }
        return out
    }

    private fun octetsToInt(octets: IntArray): Int =
        (octets[0] shl 24) or (octets[1] shl 16) or (octets[2] shl 8) or octets[3]
}
