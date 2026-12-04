package com.aicattalk.core.audio.dsp

/**
 * In-place iterative radix-2 Cooley–Tukey FFT. No external dependency, so it
 * runs identically in unit tests (JVM) and on device.
 */
object Fft {
    /**
     * @param re real part, length must be a power of two
     * @param im imaginary part, same length
     */
    fun transform(re: FloatArray, im: FloatArray) {
        val n = re.size
        require(n == im.size) { "re/im length mismatch" }
        require(n > 0 && n and (n - 1) == 0) { "FFT size must be a power of two, was $n" }

        // bit reversal
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }

        var len = 2
        while (len <= n) {
            val ang = -2.0 * Math.PI / len
            val wRe = Math.cos(ang).toFloat()
            val wIm = Math.sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var curRe = 1f
                var curIm = 0f
                for (k in 0 until len / 2) {
                    val aRe = re[i + k]
                    val aIm = im[i + k]
                    val bRe = re[i + k + len / 2] * curRe - im[i + k + len / 2] * curIm
                    val bIm = re[i + k + len / 2] * curIm + im[i + k + len / 2] * curRe
                    re[i + k] = aRe + bRe
                    im[i + k] = aIm + bIm
                    re[i + k + len / 2] = aRe - bRe
                    im[i + k + len / 2] = aIm - bIm
                    val nextRe = curRe * wRe - curIm * wIm
                    curIm = curRe * wIm + curIm * wRe
                    curRe = nextRe
                }
                i += len
            }
            len = len shl 1
        }
    }

    /** Power spectrum (magnitude squared) of a real signal. */
    fun powerSpectrum(signal: FloatArray): FloatArray {
        var n = 1
        while (n < signal.size) n = n shl 1
        val re = FloatArray(n)
        val im = FloatArray(n)
        signal.copyInto(re)
        transform(re, im)
        val half = n / 2 + 1
        val power = FloatArray(half)
        for (i in 0 until half) {
            power[i] = re[i] * re[i] + im[i] * im[i]
        }
        return power
    }
}
