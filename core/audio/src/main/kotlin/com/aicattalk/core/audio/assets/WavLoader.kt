package com.aicattalk.core.audio.assets

import android.content.Context
import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Minimal RIFF/WAVE reader for the bundled vocalisation pack (PCM16, mono or
 * stereo). Deliberately hand-written: it is ~60 lines, has no dependencies, and
 * can be unit-tested against the real asset bytes on the JVM.
 *
 * Stereo input is down-mixed; 8-bit unsigned is converted to signed. Compressed
 * WAV variants are rejected with a clear message rather than played as noise.
 */
object WavLoader {

    data class Decoded(val samples: ShortArray, val sampleRate: Int)

    class WavFormatException(message: String) : Exception(message)

    fun decode(bytes: ByteArray): Decoded {
        if (bytes.size < 44) throw WavFormatException("File too short for a WAV container")
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val riff = String(bytes, 0, 4, Charsets.US_ASCII)
        val wave = String(bytes, 8, 4, Charsets.US_ASCII)
        if (riff != "RIFF" || wave != "WAVE") throw WavFormatException("Not a RIFF/WAVE file")

        var pos = 12
        var channels = 1
        var sampleRate = 22_050
        var bits = 16
        var dataOffset = -1
        var dataLength = 0

        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4, Charsets.US_ASCII)
            val size = buf.getInt(pos + 4)
            val body = pos + 8
            when (id) {
                "fmt " -> {
                    if (size < 16) throw WavFormatException("Malformed fmt chunk")
                    val format = buf.getShort(body).toInt()
                    if (format != 1) throw WavFormatException("Only PCM WAV is supported (format=$format)")
                    channels = buf.getShort(body + 2).toInt().coerceAtLeast(1)
                    sampleRate = buf.getInt(body + 4)
                    bits = buf.getShort(body + 14).toInt()
                }
                "data" -> {
                    dataOffset = body
                    dataLength = size.coerceAtMost(bytes.size - body)
                }
            }
            pos = body + size + (size and 1) // chunks are word-aligned
        }

        if (dataOffset < 0) throw WavFormatException("No data chunk")
        if (bits != 16 && bits != 8) throw WavFormatException("Unsupported bit depth $bits")

        val frames = dataLength / (channels * (bits / 8))
        val out = ShortArray(frames)
        if (bits == 16) {
            for (f in 0 until frames) {
                var sum = 0
                for (c in 0 until channels) sum += buf.getShort(dataOffset + (f * channels + c) * 2).toInt()
                out[f] = (sum / channels).toShort()
            }
        } else {
            for (f in 0 until frames) {
                var sum = 0
                for (c in 0 until channels) sum += ((buf.get(dataOffset + f * channels + c).toInt() and 0xFF) - 128) * 256
                out[f] = (sum / channels).toShort()
            }
        }
        return Decoded(out, sampleRate)
    }

    fun load(context: Context, assetPath: String): Decoded =
        context.assets.open(assetPath).use { input ->
            decode(DataInputStream(input).readBytes())
        }
}
