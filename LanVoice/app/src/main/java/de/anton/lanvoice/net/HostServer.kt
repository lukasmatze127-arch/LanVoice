package de.anton.lanvoice.net

import android.util.Log
import de.anton.lanvoice.audio.AudioMixer
import de.anton.lanvoice.crypto.AesGcm
import de.anton.lanvoice.crypto.KeyExchange
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

class HostServer(
    private val scope: CoroutineScope,
    private val onClientCountChanged: (Int) -> Unit
) {
    private var serverSocket: ServerSocket? = null
    private val clients = ConcurrentHashMap.newKeySet<ConnectedClient>()
    private val audioMixer = AudioMixer()
    private var isRunning = false

    fun start(port: Int) {
        if (isRunning) return
        isRunning = true
        scope.launch(Dispatchers.IO) {
            try {
                serverSocket = ServerSocket(port)
                Log.d("HostServer", "Server started on $port")

                // Mixing Loop
                launch {
                    val bufferSize = 640 // 20ms at 16khz 16bit mono
                    val mixBuffer = ByteArray(bufferSize)

                    while (isActive && isRunning) {
                        val start = System.currentTimeMillis()

                        val activeClients = clients.toList()
                        if (activeClients.isNotEmpty()) {
                            val inputs = activeClients.map {
                                it.popAudio(bufferSize / 2) // Short count
                            }
                            // Volumes - hardcoded 1.0 for now
                            val volumes = activeClients.map { 1.0f }

                            val mixedShorts = audioMixer.mix(inputs, volumes)

                            // Convert back to bytes
                            ByteBuffer.wrap(mixBuffer).order(ByteOrder.BIG_ENDIAN).asShortBuffer().put(mixedShorts)

                            // Broadcast Audio
                            activeClients.forEach { it.sendAudio(mixBuffer) }
                        }

                        val elapsed = System.currentTimeMillis() - start
                        val sleep = 20 - elapsed
                        if (sleep > 0) delay(sleep)
                    }
                }

                while (isActive && isRunning) {
                    val socket = serverSocket?.accept() ?: break
                    val client = ConnectedClient(socket)
                    clients.add(client)
                    client.start()
                    onClientCountChanged(clients.size)
                }
            } catch (e: Exception) {
                Log.e("HostServer", "Server error", e)
            } finally {
                stop()
            }
        }
    }

    fun stop() {
        isRunning = false
        try {
            serverSocket?.close()
        } catch (e: Exception) {}
        clients.forEach { it.stop() }
        clients.clear()
        onClientCountChanged(0)
    }

    fun broadcastJson(json: JSONObject) {
        clients.forEach { it.sendJson(json) }
    }

    private inner class ConnectedClient(val socket: Socket) {
        private var inputStream: DataInputStream? = null
        private var outputStream: DataOutputStream? = null
        private var aesGcm: AesGcm? = null
        private val audioQueue = Collections.synchronizedList(ArrayList<Short>())
        var uuid: String? = null
        var name: String? = null

        fun start() {
            scope.launch(Dispatchers.IO) {
                try {
                    inputStream = DataInputStream(socket.getInputStream())
                    outputStream = DataOutputStream(socket.getOutputStream())

                    // Key Exchange
                    val keyExchange = KeyExchange()
                    val myPub = keyExchange.getPublicKeyEncoded()

                    // Receive Client Pub
                    val len = inputStream?.readInt() ?: -1
                    if (len <= 0) throw Exception("Invalid Key Length")
                    val clientPub = ByteArray(len)
                    inputStream?.readFully(clientPub)

                    // Send Host Pub
                    outputStream?.writeInt(myPub.size)
                    outputStream?.write(myPub)
                    outputStream?.flush()

                    val secret = keyExchange.deriveSharedSecret(clientPub)
                    aesGcm = AesGcm(secret)

                    // Read Loop
                    while (isActive && isRunning) {
                        val type = inputStream?.read() ?: break
                        if (type == -1) break

                        val length = inputStream?.readInt() ?: break
                        if (length < 0) break

                        val payload = ByteArray(length)
                        inputStream?.readFully(payload)

                        val decrypted = aesGcm!!.decrypt(payload)

                        if (type == 0) { // Audio
                            // Add to queue
                            val shorts = ShortArray(decrypted.size / 2)
                            ByteBuffer.wrap(decrypted).order(ByteOrder.BIG_ENDIAN).asShortBuffer().get(shorts)
                            synchronized(audioQueue) {
                                for (s in shorts) audioQueue.add(s)
                                // Cap queue size
                                if (audioQueue.size > 16000) {
                                    audioQueue.subList(0, audioQueue.size - 16000).clear()
                                }
                            }
                        } else if (type == 1) { // JSON
                            val jsonStr = String(decrypted, Charsets.UTF_8)
                            val json = JSONObject(jsonStr)
                            handleJson(json)
                        }
                    }
                } catch (e: Exception) {
                    Log.e("HostServer", "Client Error", e)
                } finally {
                    stop()
                    clients.remove(this@ConnectedClient)
                    onClientCountChanged(clients.size)
                    if (uuid != null) {
                        val leaveJson = JSONObject().apply {
                            put("type", "participant_left")
                            put("uuid", uuid)
                        }
                        broadcastJson(leaveJson)
                    }
                }
            }
        }

        fun popAudio(count: Int): ShortArray {
            synchronized(audioQueue) {
                if (audioQueue.size < count) return ShortArray(count)
                val result = ShortArray(count)
                for (i in 0 until count) {
                    result[i] = audioQueue.removeAt(0)
                }
                return result
            }
        }

        fun sendAudio(data: ByteArray) {
            scope.launch(Dispatchers.IO) {
                try {
                    val encrypted = aesGcm?.encrypt(data) ?: return@launch
                    synchronized(outputStream!!) {
                        outputStream?.write(0)
                        outputStream?.writeInt(encrypted.size)
                        outputStream?.write(encrypted)
                        outputStream?.flush()
                    }
                } catch (e: Exception) {}
            }
        }

        fun sendJson(json: JSONObject) {
            scope.launch(Dispatchers.IO) {
                try {
                    val bytes = json.toString().toByteArray(Charsets.UTF_8)
                    val encrypted = aesGcm?.encrypt(bytes) ?: return@launch
                    synchronized(outputStream!!) {
                        outputStream?.write(1)
                        outputStream?.writeInt(encrypted.size)
                        outputStream?.write(encrypted)
                        outputStream?.flush()
                    }
                } catch (e: Exception) {}
            }
        }

        private fun handleJson(json: JSONObject) {
            if (json.optString("type") == "join") {
                uuid = json.optString("uuid")
                name = json.optString("name")

                val joinMsg = JSONObject().apply {
                    put("type", "participant_joined")
                    put("uuid", uuid)
                    put("name", name)
                }
                broadcastJson(joinMsg)
            }
        }

        fun stop() {
            try {
                socket.close()
            } catch (e: Exception) {}
        }
    }
}
