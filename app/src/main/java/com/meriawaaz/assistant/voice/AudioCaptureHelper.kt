package com.meriawaaz.assistant.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Records raw 16kHz mono 16-bit PCM audio for owner voice enrollment and verification.
 */
class AudioCaptureHelper {

    private val isRecording = AtomicBoolean(false)

    @SuppressLint("MissingPermission")
    fun recordPcm(
        durationMs: Long,
        onLevel: ((Double) -> Unit)? = null,
        onFinished: (ShortArray?) -> Unit
    ) {
        if (isRecording.getAndSet(true)) {
            onFinished(null)
            return
        }

        Thread {
            val sampleRate = MfccExtractor.SAMPLE_RATE
            val channel = AudioFormat.CHANNEL_IN_MONO
            val encoding = AudioFormat.ENCODING_PCM_16BIT
            val minBuf = AudioRecord.getMinBufferSize(sampleRate, channel, encoding)
            val bufferSize = maxOf(minBuf * 2, 4096)

            var audioRecord: AudioRecord? = null
            try {
                audioRecord = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    sampleRate,
                    channel,
                    encoding,
                    bufferSize
                )
                if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                    audioRecord.release()
                    onFinished(null)
                    return@Thread
                }

                val totalTargetSamples = (sampleRate * durationMs / 1000L).toInt()
                val readBuf = ShortArray(1024)
                val collected = ShortArray(totalTargetSamples)
                var written = 0

                audioRecord.startRecording()
                val startTime = System.currentTimeMillis()
                while (isRecording.get() && written < totalTargetSamples &&
                    (System.currentTimeMillis() - startTime) < durationMs + 500L
                ) {
                    val read = audioRecord.read(readBuf, 0, minOf(readBuf.size, totalTargetSamples - written))
                    if (read > 0) {
                        System.arraycopy(readBuf, 0, collected, written, read)
                        written += read
                        onLevel?.invoke(MfccExtractor.computeRms(readBuf, read))
                    }
                }
                audioRecord.stop()
                audioRecord.release()
                audioRecord = null

                onFinished(if (written > sampleRate / 4) collected.copyOf(written) else null)
            } catch (_: Exception) {
                try { audioRecord?.release() } catch (_: Exception) {}
                onFinished(null)
            } finally {
                isRecording.set(false)
            }
        }.start()
    }

    fun stop() {
        isRecording.set(false)
    }

    companion object {
        fun bytesToShorts(bytes: ByteArray): ShortArray {
            val out = ShortArray(bytes.size / 2)
            for (i in out.indices) {
                val lo = bytes[i * 2].toInt() and 0xFF
                val hi = bytes[i * 2 + 1].toInt()
                out[i] = ((hi shl 8) or lo).toShort()
            }
            return out
        }

        fun shortsToBytes(shorts: ShortArray, count: Int = shorts.size): ByteArray {
            val baos = ByteArrayOutputStream(count * 2)
            for (i in 0 until count) {
                val s = shorts[i].toInt()
                baos.write(s and 0xFF)
                baos.write((s shr 8) and 0xFF)
            }
            return baos.toByteArray()
        }
    }
}
