package de.anton.lanvoice.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioReceiver {
    private val sampleRate = 16000
    private val channelConfig = AudioFormat.CHANNEL_OUT_MONO
    private val audioFormat = AudioFormat.ENCODING_PCM_16BIT
    private val bufferSize = AudioTrack.getMinBufferSize(sampleRate, channelConfig, audioFormat)
    private var audioTrack: AudioTrack? = null
    private var volume = 1.0f

    fun start() {
        if (audioTrack != null) return

        audioTrack = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build())
            .setAudioFormat(AudioFormat.Builder()
                .setEncoding(audioFormat)
                .setSampleRate(sampleRate)
                .setChannelMask(channelConfig)
                .build())
            .setBufferSizeInBytes(bufferSize)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        audioTrack?.play()
    }

    fun playAudio(pcmData: ByteArray) {
        if (audioTrack == null) return

        if (volume == 1.0f) {
            audioTrack?.write(pcmData, 0, pcmData.size)
        } else {
             val shorts = ShortArray(pcmData.size / 2)
             ByteBuffer.wrap(pcmData).order(ByteOrder.BIG_ENDIAN).asShortBuffer().get(shorts)
             for (i in shorts.indices) {
                 var sample = shorts[i].toInt()
                 sample = (sample * volume).toInt()
                 if (sample > Short.MAX_VALUE) sample = Short.MAX_VALUE.toInt()
                 if (sample < Short.MIN_VALUE) sample = Short.MIN_VALUE.toInt()
                 shorts[i] = sample.toShort()
             }
             audioTrack?.write(shorts, 0, shorts.size)
        }
    }

    fun setVolume(v: Float) {
        volume = v.coerceIn(0.0f, 2.0f)
    }

    fun stop() {
        try {
            audioTrack?.stop()
            audioTrack?.release()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        audioTrack = null
    }
}
