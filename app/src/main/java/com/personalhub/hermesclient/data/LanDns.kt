package com.personalhub.hermesclient.data

import okhttp3.Dns
import java.net.InetAddress

/** Override DNS only for the configured service hosts. TLS still validates the URL hostname. */
class LanDns(private val config: HermesConfig) : Dns {

    override fun lookup(hostname: String): List<InetAddress> {
        run {
            val target = if (config.lanMode) config.lanIp.trim() else config.wireguardIp
            val hosts = listOf(config.serverHost, runCatching { java.net.URI(config.dashboardUrl).host }.getOrNull())
            if (target.isNotEmpty() && hosts.any { hostname.equals(it, ignoreCase = true) }) {
                runCatching { InetAddress.getByName(target) }.getOrNull()?.let { return listOf(it) }
            }
        }
        return Dns.SYSTEM.lookup(hostname)
    }
}