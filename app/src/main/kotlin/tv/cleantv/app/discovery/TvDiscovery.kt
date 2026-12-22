package tv.cleantv.app.discovery

import android.content.Context
import android.net.wifi.WifiManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

data class DiscoveredTv(
    val host: String,
    val port: Int = 5555,
    val label: String = host,
    val source: String = "LAN scan",
)

/**
 * Discovers Android TVs advertising ADB on port 5555 using both mDNS (`_adb._tcp.`)
 * and a fast parallel /24 subnet scan fallback.
 */
object TvDiscovery {
    suspend fun scanLan(port: Int = 5555, timeoutMs: Int = 600): List<DiscoveredTv> = withContext(Dispatchers.IO) {
        val localIp = findLocalIpv4() ?: return@withContext emptyList()
        val parts = localIp.split(".")
        if (parts.size != 4) return@withContext emptyList()
        val prefix = "${parts[0]}.${parts[1]}.${parts[2]}"

        coroutineScope {
            (1..254).map { last ->
                async {
                    val ip = "$prefix.$last"
                    if (ip == localIp) return@async null
                    val open = runCatching {
                        Socket().use { s ->
                            s.connect(InetSocketAddress(ip, port), timeoutMs)
                            true
                        }
                    }.getOrDefault(false)
                    if (open) DiscoveredTv(host = ip, port = port, label = ip, source = "Port 5555") else null
                }
            }.awaitAll().filterNotNull()
        }
    }

    fun startMdns(
        context: Context,
        onFound: (DiscoveredTv) -> Unit,
    ): () -> Unit {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lock = wifi?.createMulticastLock("cleantv-mdns")?.apply {
            setReferenceCounted(false)
            runCatching { acquire() }
        }
        val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
            ?: return { runCatching { lock?.release() } }

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceLost(service: NsdServiceInfo) {}
            override fun onServiceFound(service: NsdServiceInfo) {
                runCatching {
                    nsd.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                        override fun onServiceResolved(info: NsdServiceInfo) {
                            val host = info.host?.hostAddress ?: return
                            val port = if (info.port > 0) info.port else 5555
                            val name = info.serviceName.ifBlank { host }
                            onFound(DiscoveredTv(host = host, port = port, label = name, source = "mDNS"))
                        }
                    })
                }
            }
        }

        runCatching { nsd.discoverServices("_adb._tcp.", NsdManager.PROTOCOL_DNS_SD, listener) }
        return {
            runCatching { nsd.stopServiceDiscovery(listener) }
            runCatching { lock?.release() }
        }
    }

    private fun findLocalIpv4(): String? {
        return runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }
                ?.hostAddress
        }.getOrNull()
    }
}
