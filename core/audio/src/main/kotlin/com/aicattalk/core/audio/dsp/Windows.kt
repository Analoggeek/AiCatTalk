package com.aicattalk.core.audio.dsp

object Windows {
    fun hann(size: Int): FloatArray = FloatArray(size) { i ->
        (0.5 - 0.5 * Math.cos(2.0 * Math.PI * i / (size - 1))).toFloat()
    }
}
