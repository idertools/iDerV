package com.example

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkUtils {
    /**
     * Returns the current device IPv4 address (preferring Wi-Fi/Ethernet and private LAN ranges),
     * or null when the device has no active non-loopback IPv4 interface.
     */
    fun getLocalIpAddress(): String? {
        return try {
            val candidates = mutableListOf<Pair<Int, String>>()
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (iface.isLoopback || !iface.isUp) continue
                val name = iface.name.lowercase()
                val addresses = iface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val addr = addresses.nextElement()
                    if (addr.isLoopbackAddress || addr !is Inet4Address) continue
                    val host = addr.hostAddress ?: continue
                    if (host.startsWith("127.") || host.startsWith("169.254.")) continue

                    val priority = when {
                        name.startsWith("wlan") || name.startsWith("eth") -> 0
                        name.startsWith("ap") || name.startsWith("swlan") -> 1
                        isPrivateIpv4(host) -> 2
                        else -> 3
                    }
                    candidates.add(priority to host)
                }
            }
            candidates.minByOrNull { it.first }?.second
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Observes IPv4 changes automatically when the device switches Wi-Fi, toggles hotspot,
     * or loses connectivity.
     */
    fun observeLocalIp(context: Context): Flow<String?> = callbackFlow {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

        fun emitCurrent() {
            trySend(getLocalIpAddress())
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = emitCurrent()
            override fun onLost(network: Network) = emitCurrent()
            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) = emitCurrent()
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) = emitCurrent()
        }

        emitCurrent()
        val registered = try {
            cm.registerDefaultNetworkCallback(callback)
            true
        } catch (_: Exception) {
            false
        }

        awaitClose {
            if (registered) {
                try {
                    cm.unregisterNetworkCallback(callback)
                } catch (_: Exception) {}
            }
        }
    }.distinctUntilChanged()

    private fun isPrivateIpv4(host: String): Boolean {
        return host.startsWith("192.168.") ||
            host.startsWith("10.") ||
            Regex("^172\\.(1[6-9]|2[0-9]|3[0-1])\\.").containsMatchIn(host)
    }
}
