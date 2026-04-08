package com.lookoutbelow.tetris.net

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.Collections

object NetUtil {
    fun primaryLanIPv4(): String {
        try {
            val ifaces = Collections.list(NetworkInterface.getNetworkInterfaces())
            for (intf in ifaces) {
                if (!intf.isUp || intf.isLoopback) continue
                val addrs = Collections.list(intf.inetAddresses)
                for (addr in addrs) {
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        return addr.hostAddress ?: continue
                    }
                }
            }
        } catch (_: Exception) {
        }
        return "?"
    }

    /**
     * Prefer an IPv4 on the same /24 as [peer] so the game host IP matches the LAN used to reach the peer
     * (Wi‑Fi vs VPN vs “first interface” from [primaryLanIPv4]).
     */
    fun lanIpv4OnSameSubnet24As(peer: InetAddress): String? {
        if (peer !is Inet4Address || peer.isLoopbackAddress) return null
        val pb = peer.address
        if (pb == null || pb.size < 4) return null
        try {
            val ifaces = Collections.list(NetworkInterface.getNetworkInterfaces())
            for (intf in ifaces) {
                if (!intf.isUp || intf.isLoopback) continue
                for (addr in Collections.list(intf.inetAddresses)) {
                    if (addr !is Inet4Address || addr.isLoopbackAddress) continue
                    val ab = addr.address ?: continue
                    if (ab.size < 4) continue
                    if (ab[0] == pb[0] && ab[1] == pb[1] && ab[2] == pb[2]) {
                        return addr.hostAddress
                    }
                }
            }
        } catch (_: Exception) {
        }
        return null
    }

    /** `/24` same network (IPv4). */
    private fun sameSubnet24(a: Inet4Address, b: Inet4Address): Boolean {
        val ab = a.address
        val bb = b.address
        if (ab == null || bb == null || ab.size < 4 || bb.size < 4) return false
        return ab[0] == bb[0] && ab[1] == bb[1] && ab[2] == bb[2]
    }

    /**
     * A Wi‑Fi or Ethernet [Network] that has an IPv4 on the same /24 as [sameSubnet24As], or else any
     * non‑VPN then any LAN-style network with IPv4. Used to [Network.bindSocket] / process-bind so
     * LAN TCP does not use cellular / wrong default when Wi‑Fi is up.
     */
    fun preferredLanNetwork(cm: ConnectivityManager, sameSubnet24As: Inet4Address?): Network? {
        val nets = cm.allNetworks
        var anyLan: Network? = null
        var nonVpnLan: Network? = null
        for (n in nets) {
            val caps = cm.getNetworkCapabilities(n) ?: continue
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            ) {
                continue
            }
            val lp = cm.getLinkProperties(n) ?: continue
            var hasV4 = false
            for (la in lp.linkAddresses) {
                val a = la.address
                if (a is Inet4Address && !a.isLoopbackAddress) {
                    hasV4 = true
                    if (sameSubnet24As != null && sameSubnet24(a, sameSubnet24As)) {
                        return n
                    }
                }
            }
            if (!hasV4) continue
            anyLan = anyLan ?: n
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) {
                nonVpnLan = nonVpnLan ?: n
            }
        }
        return nonVpnLan ?: anyLan
    }

    /** [Network] whose link addresses include [ip] (e.g. advertised game host IPv4). */
    fun networkOwningIpv4(cm: ConnectivityManager, ip: Inet4Address): Network? {
        for (n in cm.allNetworks) {
            val lp = cm.getLinkProperties(n) ?: continue
            for (la in lp.linkAddresses) {
                if (la.address == ip) return n
            }
        }
        return preferredLanNetwork(cm, ip)
    }
}
