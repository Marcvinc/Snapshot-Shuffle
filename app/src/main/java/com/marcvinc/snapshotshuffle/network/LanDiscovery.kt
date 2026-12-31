package com.marcvinc.snapshotshuffle.network

import android.content.Context
import android.net.wifi.WifiManager
import com.marcvinc.snapshotshuffle.ui.DiscoveredHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException

object LanDiscovery {

    const val DISCOVERY_PORT = 5001
    private const val DISCOVER_REQUEST = "SNAPSHOT_SHUFFLE_DISCOVER"
    private const val HOST_RESPONSE_PREFIX = "SNAPSHOT_SHUFFLE_HOST"

    /**
     * UDP broadcast kérést küld a helyi hálózatra, és összegyűjti a válaszoló hostokat.
     */
    suspend fun discoverHosts(context: Context, timeoutMillis: Int = 2000): List<DiscoveredHost> = withContext(Dispatchers.IO) {
        val discoveredList = mutableListOf<DiscoveredHost>()
        var socket: DatagramSocket? = null
        var multicastLock: WifiManager.MulticastLock? = null

        try {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            multicastLock = wifiManager?.createMulticastLock("SnapshotShuffleMulticastLock")?.apply {
                setReferenceCounted(true)
                acquire()
            }

            socket = DatagramSocket().apply {
                broadcast = true
                soTimeout = timeoutMillis
            }

            val requestData = DISCOVER_REQUEST.toByteArray()
            val broadcastAddresses = (getInterfaceBroadcastAddresses() +
                InetAddress.getByName("255.255.255.255")).distinct()
            broadcastAddresses.forEach { address ->
                socket.send(DatagramPacket(requestData, requestData.size, address, DISCOVERY_PORT))
            }

            val receiveBuffer = ByteArray(1024)
            val receivePacket = DatagramPacket(receiveBuffer, receiveBuffer.size)

            val startTime = System.currentTimeMillis()
            while (System.currentTimeMillis() - startTime < timeoutMillis) {
                try {
                    socket.receive(receivePacket)
                    val message = String(receivePacket.data, 0, receivePacket.length).trim()
                    if (message.startsWith(HOST_RESPONSE_PREFIX)) {
                        val senderIp = receivePacket.address.hostAddress ?: continue
                        val parts = message.split("|")
                        val roomName = parts.getOrNull(1) ?: "Ismeretlen szoba"
                        val port = parts.getOrNull(2)?.toIntOrNull() ?: 5000
                        val playerCount = parts.getOrNull(3)?.toIntOrNull() ?: 1

                        if (discoveredList.none { it.ipAddress == senderIp }) {
                            discoveredList.add(
                                DiscoveredHost(
                                    id = senderIp,
                                    name = roomName,
                                    ipAddress = senderIp,
                                    port = port,
                                    playerCount = playerCount,
                                ),
                            )
                        }
                    }
                } catch (_: SocketTimeoutException) {
                    break
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            try {
                multicastLock?.release()
            } catch (_: Exception) {}
            socket?.close()
        }

        discoveredList
    }

    private fun getInterfaceBroadcastAddresses(): List<InetAddress> {
        return try {
            NetworkInterface.getNetworkInterfaces()
                ?.toList()
                .orEmpty()
                .asSequence()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.interfaceAddresses.asSequence() }
                .filter { it.address is Inet4Address }
                .mapNotNull { it.broadcast }
                .distinct()
                .toList()
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }
}
