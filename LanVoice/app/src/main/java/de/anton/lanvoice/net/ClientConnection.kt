package de.anton.lanvoice.net

import android.util.Log
import de.anton.lanvoice.audio.AudioReceiver
import de.anton.lanvoice.audio.AudioSender
import de.anton.lanvoice.crypto.AesGcm
import de.anton.lanvoice.crypto.KeyExchange
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Socket

class ClientConnection(
    private val scope: CoroutineScope,
    private val onMessageReceived: (JSONObject) -> Unit,
    private val onDisconnected: () -> Unit
) {
    private var socket: Socket? = null
    private var outputStream: DataOutputStream? = null
    private var inputStream: DataInputStream? = null
    private var aesGcm: AesGcm? = null
    val audioReceiver = AudioReceiver()
    var audioSender: AudioSender? = null
    var isConnected = false

    fun connect(hostIp: String, port: Int, myUuid: String, myName: String) {
        scope.launch(Dispatchers.IO) {
            try {
                socket = Socket(hostIp, port)
                socket?.keepAlive = true
                outputStream = DataOutputStream(socket!!.getOutputStream())
                inputStream = DataInputStream(socket!!.getInputStream())

                // Key Exchange
                val keyExchange = KeyExchange()
                val myPub = keyExchange.getPublicKeyEncoded()

                // Send my Pub Key
                outputStream?.writeInt(myPub.size)
                outputStream?.write(myPub)
                outputStream?.flush()

                // Read Host Pub Key
                val len = inputStream?.readInt() ?: -1
                if (len <= 0) throw Exception("Invalid Key Length")
                val hostPub = ByteArray(len)
                inputStream?.readFully(hostPub)

                val secret = keyExchange.deriveSharedSecret(hostPub)
                aesGcm = AesGcm(secret)

                // Initialize AudioSender
                audioSender = AudioSender(outputStream!!) { data ->
                    aesGcm!!.encrypt(data)
                }

                // Send Join Info
                val joinJson = JSONObject()
                joinJson.put("type", "join")
                joinJson.put("uuid", myUuid)
                joinJson.put("name", myName)
                sendJson(joinJson)

                // Start Audio Receiver
                audioReceiver.start()
                isConnected = true

                // Read Loop
                while (true) {
                    val type = inputStream?.read() ?: break
                    if (type == -1) break

                    val length = inputStream?.readInt() ?: break
                    if (length < 0) break

                    val payload = ByteArray(length)
                    inputStream?.readFully(payload)

                    try {
                        val decrypted = aesGcm!!.decrypt(payload)

                        if (type == 0) { // Audio
                            audioReceiver.playAudio(decrypted)
                        } else if (type == 1) { // JSON
                            val jsonStr = String(decrypted, Charsets.UTF_8)
                            val json = JSONObject(jsonStr)
                            onMessageReceived(json)
                        }
                    } catch (e: Exception) {
                        Log.e("ClientConnection", "Decryption failed", e)
                    }
                }
            } catch (e: Exception) {
                Log.e("ClientConnection", "Connection error", e)
            } finally {
                disconnect()
                onDisconnected()
            }
        }
    }

    fun sendJson(json: JSONObject) {
        scope.launch(Dispatchers.IO) {
            try {
                val bytes = json.toString().toByteArray(Charsets.UTF_8)
                val encrypted = aesGcm?.encrypt(bytes) ?: return@launch

                synchronized(outputStream!!) {
                    outputStream?.write(1) // Type JSON
                    outputStream?.writeInt(encrypted.size)
                    outputStream?.write(encrypted)
                    outputStream?.flush()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun disconnect() {
        isConnected = false
        try {
            audioSender?.stop()
            audioReceiver.stop()
            socket?.close()
        } catch (e: Exception) {}
    }
}
