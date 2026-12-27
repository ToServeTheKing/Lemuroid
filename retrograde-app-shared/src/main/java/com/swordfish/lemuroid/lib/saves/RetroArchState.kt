package com.swordfish.lemuroid.lib.saves

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Reads and writes the save state files RetroArch uses, so one file works in both apps.
 *
 * A file is an optional RZIP wrapper (zlib chunks) around either a bare core state or a RASTATE
 * container, whose MEM block holds the core state.
 */
object RetroArchState {
    private val RZIP_MAGIC = byteArrayOf(0x23, 0x52, 0x5A, 0x49, 0x50, 0x76, 0x01, 0x23)
    private val RASTATE_MAGIC = "RASTATE".toByteArray(Charsets.US_ASCII)
    private const val RASTATE_VERSION: Byte = 1
    private const val RZIP_HEADER_SIZE = 20
    private const val CONTAINER_HEADER_SIZE = 8
    private const val BLOCK_HEADER_SIZE = 8
    private const val CHUNK_SIZE = 128 * 1024
    private const val MAX_STATE_SIZE = 512L * 1024L * 1024L

    fun decode(file: ByteArray): ByteArray = extractCoreState(if (file.startsWith(RZIP_MAGIC)) unzip(file) else file)

    fun encode(coreState: ByteArray): ByteArray = zip(wrapCoreState(coreState))

    private fun extractCoreState(data: ByteArray): ByteArray {
        if (!data.startsWith(RASTATE_MAGIC)) return data

        val buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        var position = CONTAINER_HEADER_SIZE
        while (position + BLOCK_HEADER_SIZE <= data.size) {
            val tag = String(data, position, 4, Charsets.US_ASCII)
            val size = buffer.getInt(position + 4)
            val start = position + BLOCK_HEADER_SIZE
            if (size < 0 || size > data.size - start) throw IOException("Truncated state block $tag")
            if (tag == "MEM ") return data.copyOfRange(start, start + size)
            if (tag == "END ") break
            position = start + align(size)
        }
        throw IOException("State has no core data")
    }

    private fun wrapCoreState(coreState: ByteArray): ByteArray {
        val size = CONTAINER_HEADER_SIZE + BLOCK_HEADER_SIZE + align(coreState.size) + BLOCK_HEADER_SIZE
        val buffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put(RASTATE_MAGIC).put(RASTATE_VERSION)
        buffer.put("MEM ".toByteArray(Charsets.US_ASCII)).putInt(coreState.size).put(coreState)
        buffer.position(size - BLOCK_HEADER_SIZE)
        buffer.put("END ".toByteArray(Charsets.US_ASCII)).putInt(0)
        return buffer.array()
    }

    private fun unzip(file: ByteArray): ByteArray {
        if (file.size < RZIP_HEADER_SIZE) throw IOException("Truncated state header")
        val buffer = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN)
        val total = buffer.getLong(12)
        if (total !in 0..MAX_STATE_SIZE) throw IOException("Unreasonable state size $total")

        val result = ByteArray(total.toInt())
        var written = 0
        var position = RZIP_HEADER_SIZE
        val inflater = Inflater()
        try {
            while (written < result.size) {
                if (position + 4 > file.size) throw IOException("Truncated state")
                val size = buffer.getInt(position)
                position += 4
                if (size <= 0 || size > file.size - position) throw IOException("Truncated state chunk")
                inflater.reset()
                inflater.setInput(file, position, size)
                while (!inflater.finished()) {
                    val count = inflater.inflate(result, written, result.size - written)
                    if (count == 0 && !inflater.finished()) throw IOException("Broken state chunk")
                    written += count
                }
                position += size
            }
        } finally {
            inflater.end()
        }
        return result
    }

    private fun zip(data: ByteArray): ByteArray {
        val output = ByteArrayOutputStream(data.size / 4 + RZIP_HEADER_SIZE)
        val header = ByteBuffer.allocate(RZIP_HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        header.put(RZIP_MAGIC).putInt(CHUNK_SIZE).putLong(data.size.toLong())
        output.write(header.array())

        val deflater = Deflater()
        val chunk = ByteArray(CHUNK_SIZE + CHUNK_SIZE / 100 + 64)
        try {
            for (start in data.indices step CHUNK_SIZE) {
                deflater.reset()
                deflater.setInput(data, start, minOf(CHUNK_SIZE, data.size - start))
                deflater.finish()
                var size = 0
                while (!deflater.finished()) size += deflater.deflate(chunk, size, chunk.size - size)
                output.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(size).array())
                output.write(chunk, 0, size)
            }
        } finally {
            deflater.end()
        }
        return output.toByteArray()
    }

    private fun align(size: Int) = (size + 7) and 7.inv()

    private fun ByteArray.startsWith(prefix: ByteArray) =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }
}
