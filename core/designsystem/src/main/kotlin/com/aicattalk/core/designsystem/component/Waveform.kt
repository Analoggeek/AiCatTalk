package com.aicattalk.core.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import com.aicattalk.core.designsystem.theme.CatTalkColors
import kotlin.math.abs
import kotlinx.coroutines.delay

/**
 * Live recording waveform.
 *
 * Fed by real RMS levels from the recorder (dBFS). The bar list is capped so
 * memory stays flat during long sessions, and new samples animate in rather
 * than snapping, which reads as "alive" without hiding the actual signal.
 */
class WaveformState(initial: List<Float> = emptyList(), private val capacity: Int = 64) {
    val levels: SnapshotStateList<Float> = mutableStateListOf<Float>().apply { addAll(initial.takeLast(capacity)) }

    fun push(rmsDb: Float) {
        // Map -60..0 dBFS → 0..1, with a slight perceptual curve.
        val normalised = ((rmsDb + 60f) / 60f).coerceIn(0f, 1f)
        val shaped = normalised * normalised
        if (levels.size >= capacity) levels.removeAt(0)
        levels.add(shaped)
    }

    fun clear() = levels.clear()
}

@Composable
fun rememberWaveformState(): WaveformState = remember { WaveformState() }

@Composable
fun LiveWaveform(
    state: WaveformState,
    modifier: Modifier = Modifier,
    active: Boolean = true,
    barCount: Int = 64
) {
    val idlePulse by animateFloatAsState(if (active) 1f else 0.25f, label = "waveformActive")
    Box(modifier.fillMaxWidth().height(88.dp)) {
        Canvas(Modifier.fillMaxWidth().height(88.dp)) {
            val w = size.width
            val h = size.height
            val centerY = h / 2f
            val slot = w / barCount
            val barWidth = slot * 0.48f
            val brush = Brush.verticalGradient(
                listOf(CatTalkColors.Violet300, CatTalkColors.Blue400, CatTalkColors.Pink300)
            )
            val levels = state.levels
            for (i in 0 until barCount) {
                val level = if (i < levels.size) levels[i] else 0.04f
                val amplitude = (level * idlePulse).coerceIn(0.02f, 1f) * h * 0.44f
                val x = i * slot + slot / 2f
                drawLine(
                    brush = brush,
                    start = Offset(x, centerY - amplitude),
                    end = Offset(x, centerY + amplitude),
                    strokeWidth = barWidth,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

/**
 * Static waveform of a saved clip (drawn from stored peak data). Used in the
 * conversation replay rows so users can see what they captured.
 */
@Composable
fun StaticWaveform(
    peaks: List<Float>,
    modifier: Modifier = Modifier,
    progress: Float = 0f
) {
    Canvas(modifier.fillMaxWidth().height(36.dp)) {
        if (peaks.isEmpty()) return@Canvas
        val slot = size.width / peaks.size
        val centerY = size.height / 2f
        peaks.forEachIndexed { i, peak ->
            val a = abs(peak).coerceIn(0.04f, 1f) * size.height * 0.45f
            val played = i.toFloat() / peaks.size <= progress
            val color = if (played) CatTalkColors.Violet300 else CatTalkColors.Midnight500
            drawLine(
                color = color,
                start = Offset(i * slot + slot / 2f, centerY - a),
                end = Offset(i * slot + slot / 2f, centerY + a),
                strokeWidth = slot * 0.55f,
                cap = StrokeCap.Round
            )
        }
    }
}

/** Animated three-dot "thinking" indicator. */
@Composable
fun ThinkingDots(modifier: Modifier = Modifier, tint: androidx.compose.ui.graphics.Color = CatTalkColors.Violet200) {
    val state = remember { WaveformState(listOf(0.35f, 0.7f, 0.5f, 0.9f, 0.4f)) }
    LaunchedEffect(Unit) {
        var i = 0
        while (true) {
            delay(180)
            state.push(-30f + (i % 5) * 6f)
            i++
        }
    }
    LiveWaveform(state = state, modifier = modifier, barCount = 12)
}
