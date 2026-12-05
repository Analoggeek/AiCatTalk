package com.aicattalk.core.audio.assets

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt
import kotlin.math.sin

class WavLoaderTest {

    private fun wav(
        sampleRate: Int = 22_050,
        channels: Int = 1,
        bits: Int = 16,
        samples: ShortArray
    ): ByteArray {
        val dataSize = samples.size * (bits / 8)
        val out = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray()); out.putInt(36 + dataSize); out.put("WAVE".toByteArray())
        out.put("fmt ".toByteArray()); out.putInt(16); out.putShort(1); out.putShort(channels.toShort())
        out.putInt(sampleRate); out.putInt(sampleRate * channels * bits / 8)
        out.putShort((channels * bits / 8).toShort()); out.putShort(bits.toShort())
        out.put("data".toByteArray()); out.putInt(dataSize)
        samples.forEach { out.putShort(it) }
        return out.array()
    }

    @Test
    fun `mono 16-bit round trips exactly`() {
        val samples = ShortArray(200) { (6000 * sin(it / 5.0)).roundToInt().toShort() }
        val decoded = WavLoader.decode(wav(samples = samples))
        assertThat(decoded.samples.toList()).isEqualTo(samples.toList())
        assertThat(decoded.sampleRate).isEqualTo(22_050)
    }

    @Test
    fun `stereo is downmixed by averaging`() {
        val interleaved = ShortArray(8) { i -> if (i % 2 == 0) 1000 else 3000 }
        val decoded = WavLoader.decode(wav(channels = 2, samples = interleaved))
        assertThat(decoded.samples).hasLength(4)
        assertThat(decoded.samples.all { it.toInt() == 2000 }).isTrue()
    }

    @Test
    fun `float wav is rejected with a clear message`() {
        val bytes = wav(samples = ShortArray(10)).copyOf()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(20, 3) // IEEE float format tag
        val error = runCatching { WavLoader.decode(bytes) }.exceptionOrNull()
        assertThat(error).isInstanceOf(WavLoader.WavFormatException::class.java)
        assertThat(error!!.message).contains("PCM")
    }

    @Test
    fun `truncated file is rejected rather than crashing`() {
        val error = runCatching { WavLoader.decode(ByteArray(20)) }.exceptionOrNull()
        assertThat(error).isInstanceOf(WavLoader.WavFormatException::class.java)
    }

    @Test
    fun `non riff data is rejected`() {
        val bytes = ByteArray(64) { 'x'.code.toByte() }
        val error = runCatching { WavLoader.decode(bytes) }.exceptionOrNull()
        assertThat(error).isInstanceOf(WavLoader.WavFormatException::class.java)
    }
}
