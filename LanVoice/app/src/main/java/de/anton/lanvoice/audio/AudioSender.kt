package de.anton.lanvoice.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.OutputStream

class AudioSender(
    private val outputStream: OutputStream,
    private val encryptor: (ByteArray) -> ByteArray
) {
    private var job: Job? = null
    private val sampleRate = 16000
    private val channelConfig = AudioFormat.CHANNEL_IN_MONO
    private val audioFormat = AudioFormat.ENCODING_PCM_16BIT
    private val bufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat) * 2
    private var isMuted = false

    @SuppressLint("MissingPermission")
    fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return

        job = scope.launch(Dispatchers.IO) {
            val audioRecord = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate,
                channelConfig,
                audioFormat,
                bufferSize
            )

            if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                Log.e("AudioSender", "AudioRecord not initialized")
                return@launch
            }

            audioRecord.startRecording()
            val buffer = ByteArray(640) // 20ms chunks

            try {
                while (isActive) {
                    val read = audioRecord.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        val dataToSend = if (isMuted) ByteArray(read) else buffer.copyOf(read)
                        val encrypted = encryptor(dataToSend)

                        // Packet: Type (0=Audio) | Length (4 bytes) | Data
                        synchronized(outputStream) {
                            outputStream.write(0)
                            outputStream.write(intToBytes(encrypted.size))
                            outputStream.write(encrypted)
                            outputStream.flush()
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e("AudioSender", "Error sending audio", e)
            } finally {
                try {
                    audioRecord.stop()
                    audioRecord.release()
                } catch (e: Exception) {
                    // Ignore
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    fun setMute(mute: Boolean) {
        isMuted = mute
    }

    private fun intToBytes(i: Int): ByteArray {
        return byteArrayOf(
            (i shr 24).toByte(),
            (i shr 16).toByte(),
            (i shr 8).toByte(),
            i.toByte()
        )
    }
}
