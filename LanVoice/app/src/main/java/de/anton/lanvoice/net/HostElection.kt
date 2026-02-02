package de.anton.lanvoice.net

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress

class HostElection(
    private val scope: CoroutineScope,
    private val myUuid: String,
    private val onNewHost: (String, Int) -> Unit, // ip, port
    private val onBecomeHost: () -> Unit
) {
    private val port = 50005
    private var socket: DatagramSocket? = null
    private var listenJob: Job? = null
    private var heartbeatJob: Job? = null
    private var lastHeartbeatTime = 0L
    private var currentHostUuid: String? = null
    private var isHost = false
    private var participants = listOf<String>()

    fun start() {
        if (socket != null) return
        try {
            socket = DatagramSocket(null)
            socket?.reuseAddress = true
            socket?.bind(InetSocketAddress(port))
            socket?.broadcast = true
        } catch (e: Exception) {
            e.printStackTrace()
            return
        }

        listenJob = scope.launch(Dispatchers.IO) {
            val buffer = ByteArray(1024)
            val packet = DatagramPacket(buffer, buffer.size)

            while (isActive) {
                try {
                    socket?.receive(packet)
                    val data = String(packet.data, 0, packet.length)
                    val json = JSONObject(data)
                    handlePacket(json, packet.address.hostAddress)
                } catch (e: Exception) {
                    if (!isActive) break
                    e.printStackTrace()
                }
            }
        }

        // Watchdog for heartbeats
        scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(1000)
                if (!isHost && currentHostUuid != null) {
                    if (System.currentTimeMillis() - lastHeartbeatTime > 3000) {
                        Log.i("HostElection", "Host dead. Election!")
                        currentHostUuid = null
                        onHostDead()
                    }
                }
            }
        }
    }

    fun updateParticipants(list: List<String>) {
        participants = list
    }

    private fun onHostDead() {
        // Am I the lowest UUID?
        val sorted = (participants + myUuid).distinct().sorted()
        if (sorted.firstOrNull() == myUuid) {
            becomeHost()
        }
    }

    private fun becomeHost() {
        if (isHost) return
        isHost = true
        onBecomeHost()
        startHeartbeat()
        // Broadcast I am new host
        broadcast(JSONObject().apply {
            put("type", "newHost")
            put("uuid", myUuid)
            put("port", 50001) // Assuming fixed port for now
        })
    }

    fun startHeartbeat() {
        isHost = true
        currentHostUuid = myUuid
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                broadcast(JSONObject().apply {
                    put("type", "heartbeat")
                    put("uuid", myUuid)
                })
                delay(2000)
            }
        }
    }

    private fun broadcast(json: JSONObject) {
        scope.launch(Dispatchers.IO) {
            try {
                val data = json.toString().toByteArray()
                val packet = DatagramPacket(data, data.size, InetAddress.getByName("255.255.255.255"), port)
                socket?.send(packet)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun handlePacket(json: JSONObject, senderIp: String) {
        val type = json.optString("type")
        val uuid = json.optString("uuid")

        if (uuid == myUuid) return // Ignore self

        if (type == "heartbeat") {
            lastHeartbeatTime = System.currentTimeMillis()
            currentHostUuid = uuid
        } else if (type == "newHost") {
            val port = json.optInt("port")
            onNewHost(senderIp, port)
            currentHostUuid = uuid
            lastHeartbeatTime = System.currentTimeMillis()
            isHost = false
            heartbeatJob?.cancel()
        }
    }

    fun stop() {
        socket?.close()
        socket = null
        listenJob?.cancel()
        heartbeatJob?.cancel()
    }
}
