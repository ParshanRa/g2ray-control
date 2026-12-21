package com.g2ray.control.util

import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkUtils {

    fun getLocalLanIpv4Addresses(): List<String> {
        val candidates = ArrayList<Pair<Int, String>>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.orEmpty().lowercase()
                // Skip TUN/VPN virtual interfaces
                if (name.startsWith("tun") || name.startsWith("tap") || name.startsWith("ppp") || name.startsWith("xray")) {
                    continue
                }
                val priority = when {
                    name.startsWith("ap") || name.startsWith("swlan") || name.contains("softap") -> 0
                    name.startsWith("wlan") || name.startsWith("wifi") -> 1
                    name.startsWith("rndis") || name.startsWith("usb") -> 2
                    name.startsWith("eth") -> 3
                    else -> 4
                }
                val addresses = iface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val addr = addresses.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        val ip = addr.hostAddress.orEmpty()
                        if (ip.isNotBlank() && !ip.startsWith("10.10.14.")) {
                            candidates.add(priority to ip)
                        }
                    }
                }
            }
        }
        return candidates
            .sortedBy { it.first }
            .map { it.second }
            .distinct()
    }

    fun getPrimaryLanIp(): String? = getLocalLanIpv4Addresses().firstOrNull()
}
