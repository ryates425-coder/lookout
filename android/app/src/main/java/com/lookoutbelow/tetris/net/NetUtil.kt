package com.lookoutbelow.tetris.net

import java.net.Inet4Address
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
}
