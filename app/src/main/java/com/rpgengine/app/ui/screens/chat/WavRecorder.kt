package com.rpgengine.app.ui.screens.chat

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object WavEncoder {
    const val SAMPLE_RATE = 16_000
    private const val CHANNELS = 1
    private const val BITS_PER_SAMPLE = 16

    fun encodePcm16(pcm: ByteArray): ByteArray {
        val byteRate = SAMPLE_RATE * CHANNELS * BITS_PER_SAMPLE / 8
        val dataSize = pcm.size
        return ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1.toShort())
            putShort(CHANNELS.toShort())
            putInt(SAMPLE_RATE)
            putInt(byteRate)
            putShort((CHANNELS * BITS_PER_SAMPLE / 8).toShort())
            putShort(BITS_PER_SAMPLE.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
            put(pcm)
        }.array()
    }
}

internal class WavRecorder(private val scope: CoroutineScope) {
    private class ActiveRecording(
        val record: AudioRecord,
        val pcm: ByteArrayOutputStream
    ) {
        @Volatile
        var running = true

        @Volatile
        var error: String? = null
    }

    private var active: ActiveRecording? = null
    private var recordingJob: Job? = null

    @SuppressLint("MissingPermission")
    fun start(): Result<Unit> {
        cancel()
        val minBuffer = AudioRecord.getMinBufferSize(
            WavEncoder.SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) return Result.failure(IllegalStateException("麦克风初始化失败，请稍后再试"))

        val bufferSize = maxOf(minBuffer, 3_200)
        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                WavEncoder.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize * 2
            )
        }.getOrElse {
            return Result.failure(IllegalStateException("麦克风暂时不可用，请稍后再试"))
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return Result.failure(IllegalStateException("麦克风初始化失败，请稍后再试"))
        }

        val started = runCatching { record.startRecording() }.isSuccess
        if (!started) {
            record.release()
            return Result.failure(IllegalStateException("麦克风暂时不可用，请稍后再试"))
        }

        val current = ActiveRecording(record, ByteArrayOutputStream())
        active = current
        recordingJob = scope.launch(Dispatchers.IO) {
            val chunk = ByteArray(bufferSize)
            try {
                while (current.running && isActive && current.pcm.size() < MAX_PCM_BYTES) {
                    val read = record.read(chunk, 0, chunk.size)
                    if (read > 0) {
                        current.pcm.write(chunk, 0, read)
                    } else if (read < 0) {
                        current.error = "录音中断，请重试"
                        break
                    }
                }
            } finally {
                runCatching { record.stop() }
                runCatching { record.release() }
            }
        }
        return Result.success(Unit)
    }

    suspend fun stopAndEncode(): Result<ByteArray> {
        val current = active ?: return Result.failure(IllegalStateException("没有正在进行的录音"))
        active = null
        current.running = false
        runCatching { current.record.stop() }
        recordingJob?.join()
        recordingJob = null

        current.error?.let { return Result.failure(IllegalStateException(it)) }
        val pcm = current.pcm.toByteArray()
        if (pcm.isEmpty()) return Result.failure(IllegalStateException("没有录到声音，请重试"))
        if (pcm.size >= MAX_PCM_BYTES) {
            return Result.failure(IllegalStateException("单次语音最长 3 分钟，请分段输入"))
        }
        return Result.success(WavEncoder.encodePcm16(pcm))
    }

    fun cancel() {
        val current = active ?: return
        active = null
        current.running = false
        runCatching { current.record.stop() }
        recordingJob?.cancel()
        recordingJob = null
    }

    private companion object {
        const val MAX_PCM_BYTES = 180 * WavEncoder.SAMPLE_RATE * 2
    }
}
