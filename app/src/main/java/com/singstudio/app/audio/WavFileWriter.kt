package com.singstudio.app.audio

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Streams 16-bit signed little-endian PCM samples into a standard RIFF/WAVE file.
 * Call [close] when recording finishes so the RIFF and data chunk sizes are finalized.
 */
class WavFileWriter(
    val file: File,
    private val sampleRate: Int = 44100,
    private val channels: Int = 1,
    private val bitsPerSample: Int = 16
) {
    private val raf: RandomAccessFile = RandomAccessFile(file, "rw")
    private var totalPcmBytes: Long = 0L

    init {
        file.parentFile?.mkdirs()
        raf.setLength(0L)
        writeHeader(0L)
    }

    fun writePcm16(buffer: ShortArray, count: Int) {
        if (count <= 0) return
        val byteBuffer = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until count) {
            byteBuffer.putShort(buffer[i])
        }
        val bytes = byteBuffer.array()
        raf.write(bytes)
        totalPcmBytes += bytes.size
    }

    fun close(): Long {
        runCatching {
            writeHeader(totalPcmBytes)
            raf.fd.sync()
        }
        raf.close()
        return totalPcmBytes + 44L
    }

    private fun writeHeader(dataSize: Long) {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = (channels * bitsPerSample / 8).toShort()
        val riffChunkSize = (36L + dataSize).coerceAtMost(UInt.MAX_VALUE.toLong()).toInt()
        val dataChunkSize = dataSize.coerceAtMost(UInt.MAX_VALUE.toLong()).toInt()

        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(riffChunkSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM subchunk size
            putShort(1) // AudioFormat = PCM
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign)
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataChunkSize)
        }

        raf.seek(0L)
        raf.write(header.array())
    }
}
