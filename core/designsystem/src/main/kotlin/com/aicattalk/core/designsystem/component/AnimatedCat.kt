package com.aicattalk.core.designsystem.component

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aicattalk.core.designsystem.theme.CatTalkColors

/**
 * Original vector cat mascot drawn entirely with Compose primitives — no
 * licensing baggage, resolution-independent, and animated with the same
 * physics everywhere it appears.
 *
 * States drive the animation so the character *reacts* to the app:
 *  IDLE        slow breathing + tail sway + blinking
 *  LISTENING   ears perk, head tilts, sound arcs pulse
 *  SPEAKING    mouth opens in a rhythm, ears bounce
 *  HAPPY       faster tail, closed happy eyes
 */
enum class CatMoodVisual { IDLE, LISTENING, SPEAKING, HAPPY, SLEEPY }

@Composable
fun AnimatedCat(
    mood: CatMoodVisual,
    modifier: Modifier = Modifier,
    size: Dp = 180.dp
) {
    val transition = rememberInfiniteTransition(label = "cat")

    val breath by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(if (mood == CatMoodVisual.SPEAKING) 900 else 2600, easing = FastOutSlowInEasing),
            RepeatMode.Reverse
        ),
        label = "breath"
    )
    val tail by transition.animateFloat(
        initialValue = -1f, targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(
                if (mood == CatMoodVisual.HAPPY) 1100 else 2000,
                easing = FastOutSlowInEasing
            ),
            RepeatMode.Reverse
        ),
        label = "tail"
    )
    val blink by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(180, easing = LinearEasing),
            RepeatMode.Reverse
        ),
        label = "blink"
    )
    val pulse by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse"
    )
    val mouth by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(260, easing = FastOutSlowInEasing), RepeatMode.Reverse
        ),
        label = "mouth"
    )

    Box(modifier = modifier.size(size)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val cx = w / 2f
            val bodyTop = h * 0.34f
            val breathOffset = breath * h * 0.012f

            // --- ambient glow ---
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        CatTalkColors.Violet400.copy(alpha = 0.35f),
                        Color.Transparent
                    ),
                    center = Offset(cx, h * 0.45f),
                    radius = w * 0.52f
                ),
                radius = w * 0.52f,
                center = Offset(cx, h * 0.45f)
            )

            if (mood == CatMoodVisual.LISTENING) {
                // pulsing sound arcs
                for (i in 0..2) {
                    val p = (pulse + i * 0.33f) % 1f
                    drawCircle(
                        color = CatTalkColors.Pink300.copy(alpha = (1f - p) * 0.35f),
                        radius = w * (0.30f + p * 0.24f),
                        center = Offset(cx, bodyTop + h * 0.30f),
                        style = Stroke(width = w * 0.012f)
                    )
                }
            }

            // --- tail ---
            rotate(degrees = tail * 9f, pivot = Offset(cx + w * 0.24f, h * 0.74f)) {
                val tailPath = Path().apply {
                    moveTo(cx + w * 0.20f, h * 0.76f)
                    quadraticTo(
                        cx + w * 0.46f, h * 0.74f + tail * h * 0.03f,
                        cx + w * 0.42f, h * 0.50f + tail * h * 0.02f
                    )
                }
                drawPath(
                    tailPath,
                    brush = Brush.linearGradient(
                        listOf(CatTalkColors.Violet500, CatTalkColors.Pink400),
                        start = Offset(cx, h * 0.7f),
                        end = Offset(cx + w * 0.45f, h * 0.5f)
                    ),
                    style = Stroke(width = w * 0.055f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                )
            }

            // --- body ---
            drawOval(
                brush = Brush.verticalGradient(
                    listOf(
                        CatTalkColors.Violet400,
                        CatTalkColors.Violet600,
                        CatTalkColors.Violet700
                    ),
                    startY = bodyTop,
                    endY = h
                ),
                topLeft = Offset(cx - w * 0.24f, bodyTop + breathOffset),
                size = Size(w * 0.48f, h * 0.60f - breathOffset)
            )

            // chest highlight
            drawOval(
                color = CatTalkColors.InkHigh.copy(alpha = 0.16f),
                topLeft = Offset(cx - w * 0.11f, bodyTop + h * 0.16f),
                size = Size(w * 0.22f, h * 0.28f)
            )

            // --- head ---
            val headTop = h * 0.13f + breathOffset * 0.6f
            val headSize = w * 0.46f

            // ears
            val earLift = if (mood == CatMoodVisual.LISTENING) h * 0.02f else 0f
            val leftEar = Path().apply {
                moveTo(cx - headSize * 0.44f, headTop + headSize * 0.30f)
                lineTo(cx - headSize * 0.34f, headTop - headSize * 0.16f - earLift)
                lineTo(cx - headSize * 0.04f, headTop + headSize * 0.16f)
                close()
            }
            val rightEar = Path().apply {
                moveTo(cx + headSize * 0.44f, headTop + headSize * 0.30f)
                lineTo(cx + headSize * 0.34f, headTop - headSize * 0.16f - earLift)
                lineTo(cx + headSize * 0.04f, headTop + headSize * 0.16f)
                close()
            }
            drawPath(leftEar, CatTalkColors.Violet500)
            drawPath(rightEar, CatTalkColors.Violet500)
            // inner ears
            drawPath(
                Path().apply {
                    moveTo(cx - headSize * 0.36f, headTop + headSize * 0.26f)
                    lineTo(cx - headSize * 0.31f, headTop - headSize * 0.04f - earLift)
                    lineTo(cx - headSize * 0.12f, headTop + headSize * 0.17f)
                    close()
                },
                CatTalkColors.Pink300.copy(alpha = 0.85f)
            )
            drawPath(
                Path().apply {
                    moveTo(cx + headSize * 0.36f, headTop + headSize * 0.26f)
                    lineTo(cx + headSize * 0.31f, headTop - headSize * 0.04f - earLift)
                    lineTo(cx + headSize * 0.12f, headTop + headSize * 0.17f)
                    close()
                },
                CatTalkColors.Pink300.copy(alpha = 0.85f)
            )

            // head shape
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(CatTalkColors.Violet300, CatTalkColors.Violet500),
                    center = Offset(cx - headSize * 0.12f, headTop + headSize * 0.12f),
                    radius = headSize * 0.75f
                ),
                radius = headSize * 0.5f,
                center = Offset(cx, headTop + headSize * 0.30f)
            )

            // --- face ---
            val eyeY = headTop + headSize * 0.30f
            val eyeDx = headSize * 0.19f
            val eyeRadius = headSize * 0.072f
            val happy = mood == CatMoodVisual.HAPPY
            val sleeping = mood == CatMoodVisual.SLEEPY
            val blinkAmount = if (happy || sleeping) 1f else if (blink > 0.86f) 1f else 0f

            if (blinkAmount >= 1f) {
                // closed eyes: gentle arcs
                drawArc(
                    color = CatTalkColors.InkHigh,
                    startAngle = 200f, sweepAngle = 140f, useCenter = false,
                    topLeft = Offset(cx - eyeDx - eyeRadius * 1.6f, eyeY - eyeRadius * 1.2f),
                    size = Size(eyeRadius * 3.2f, eyeRadius * 2.4f),
                    style = Stroke(width = eyeRadius * 0.7f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                )
                drawArc(
                    color = CatTalkColors.InkHigh,
                    startAngle = 200f, sweepAngle = 140f, useCenter = false,
                    topLeft = Offset(cx + eyeDx - eyeRadius * 1.6f, eyeY - eyeRadius * 1.2f),
                    size = Size(eyeRadius * 3.2f, eyeRadius * 2.4f),
                    style = Stroke(width = eyeRadius * 0.7f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                )
            } else {
                drawCircle(CatTalkColors.InkHigh, eyeRadius, Offset(cx - eyeDx, eyeY))
                drawCircle(CatTalkColors.InkHigh, eyeRadius, Offset(cx + eyeDx, eyeY))
                drawCircle(Color(0xFF2B1B4D), eyeRadius * 0.48f, Offset(cx - eyeDx + eyeRadius * 0.12f, eyeY))
                drawCircle(Color(0xFF2B1B4D), eyeRadius * 0.48f, Offset(cx + eyeDx + eyeRadius * 0.12f, eyeY))
                // sparkles
                drawCircle(Color.White, eyeRadius * 0.2f, Offset(cx - eyeDx + eyeRadius * 0.42f, eyeY - eyeRadius * 0.34f))
                drawCircle(Color.White, eyeRadius * 0.2f, Offset(cx + eyeDx + eyeRadius * 0.42f, eyeY - eyeRadius * 0.34f))
            }

            // nose
            val noseY = eyeY + headSize * 0.16f
            drawPath(
                Path().apply {
                    moveTo(cx - headSize * 0.035f, noseY)
                    lineTo(cx + headSize * 0.035f, noseY)
                    lineTo(cx, noseY + headSize * 0.035f)
                    close()
                },
                CatTalkColors.Pink300
            )

            // mouth: "w" shape; opens while speaking
            val mouthOpen = if (mood == CatMoodVisual.SPEAKING) 0.010f + mouth * 0.016f else 0f
            if (mouthOpen > 0f) {
                drawOval(
                    color = Color(0xFF53122F),
                    topLeft = Offset(cx - headSize * 0.04f, noseY + headSize * 0.03f),
                    size = Size(headSize * 0.08f, headSize * (0.02f + mouthOpen * 2.2f))
                )
            }
            val mouthY = noseY + headSize * 0.055f
            val mouthStroke = Stroke(width = headSize * 0.018f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawPath(
                Path().apply {
                    moveTo(cx, noseY + headSize * 0.035f)
                    lineTo(cx, mouthY)
                    moveTo(cx, mouthY)
                    quadraticTo(cx - headSize * 0.05f, mouthY + headSize * 0.035f, cx - headSize * 0.09f, mouthY)
                    moveTo(cx, mouthY)
                    quadraticTo(cx + headSize * 0.05f, mouthY + headSize * 0.035f, cx + headSize * 0.09f, mouthY)
                },
                CatTalkColors.InkHigh.copy(alpha = 0.85f),
                style = mouthStroke
            )

            // whiskers
            drawWhiskers(cx, noseY + headSize * 0.02f, headSize)
            // cheeks
            drawCircle(CatTalkColors.Pink400.copy(alpha = 0.28f), headSize * 0.075f,
                Offset(cx - headSize * 0.27f, noseY + headSize * 0.02f))
            drawCircle(CatTalkColors.Pink400.copy(alpha = 0.28f), headSize * 0.075f,
                Offset(cx + headSize * 0.27f, noseY + headSize * 0.02f))

            if (mood == CatMoodVisual.SLEEPY) {
                // floating Z's
                for (i in 0..1) {
                    val p = (pulse + i * 0.5f) % 1f
                    drawCircle(
                        color = CatTalkColors.Blue300.copy(alpha = (1f - p) * 0.7f),
                        radius = w * 0.012f * (1f + p),
                        center = Offset(cx + w * 0.26f + p * w * 0.06f, headTop - p * h * 0.10f)
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawWhiskers(cx: Float, y: Float, headSize: Float) {
    val stroke = Stroke(width = headSize * 0.012f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
    val color = CatTalkColors.InkHigh.copy(alpha = 0.55f)
    for (side in listOf(-1f, 1f)) {
        for (k in 0..1) {
            val dy = (k - 0.5f) * headSize * 0.055f
            val startX = cx + side * headSize * 0.16f
            val endX = cx + side * headSize * (0.44f + k * 0.03f)
            drawLine(
                color = color,
                start = Offset(startX, y + dy),
                end = Offset(endX, y + dy + (k - 0.5f) * headSize * 0.03f),
                strokeWidth = stroke.width,
                cap = stroke.cap
            )
        }
    }
}
