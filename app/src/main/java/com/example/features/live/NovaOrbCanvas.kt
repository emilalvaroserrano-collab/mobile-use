package com.example.features.live

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.common.ConnectionState
import com.example.ui.theme.NovaAmberGold
import com.example.ui.theme.NovaHoneyGold
import com.example.ui.theme.NovaOrange
import com.example.ui.theme.NovaOrangeBright
import com.example.ui.theme.NovaOrangeGlow
import com.example.ui.theme.NovaRoseGold
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Photorealistic glowing amber/golden-orange holographic sphere with
 * concentric radiant energy rings as seen in the Max / Nova design.
 */
@Composable
fun NovaOrbCanvas(
    state: ConnectionState,
    amplitude: Float,
    modifier: Modifier = Modifier,
    size: Dp = 260.dp,
) {
    val infinite = rememberInfiniteTransition(label = "max_orb_motion")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(5400, easing = LinearEasing)),
        label = "max_orb_phase"
    )
    val breathe by infinite.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "max_orb_breathe"
    )
    val ringPulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(3000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "max_ring_pulse"
    )
    val smoothAmp by animateFloatAsState(
        targetValue = amplitude.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = 260f, dampingRatio = 0.7f),
        label = "max_orb_amp"
    )

    // Palette: Radiant Amber, Warm Solar Orange, Honey Gold, Rose Gold
    val primaryAmber = when (state) {
        ConnectionState.ERROR -> Color(0xFFEF4444)
        ConnectionState.PROCESSING, ConnectionState.EXECUTING_TOOL -> NovaAmberGold
        else -> NovaOrange
    }
    val secondaryGold = when (state) {
        ConnectionState.ERROR -> Color(0xFFF87171)
        else -> NovaHoneyGold
    }
    val warmCoreRose = when (state) {
        ConnectionState.ERROR -> Color(0xFF7F1D1D)
        else -> NovaRoseGold
    }

    Canvas(modifier = modifier.size(size)) {
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val baseRadius = (this.size.minDimension / 2f) * 0.52f
        val dynamicScale = breathe + smoothAmp * 0.18f
        val r = baseRadius * dynamicScale

        // 1. Broad atmospheric solar warmth aura
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryAmber.copy(alpha = 0.32f + smoothAmp * 0.30f),
                    secondaryGold.copy(alpha = 0.12f + smoothAmp * 0.15f),
                    Color.Transparent
                ),
                center = center,
                radius = r * 2.4f
            ),
            radius = r * 2.4f,
            center = center
        )

        // 2. Concentric radiant energy rings (matching screenshot's glowing thin rings)
        for (i in 1..3) {
            val offsetDist = (ringPulse + i * 0.33f) % 1f
            val ringRadius = r * (1.14f + offsetDist * 0.55f) + sin(phase * 2f + i) * (2f + smoothAmp * 8f)
            val ringAlpha = (1f - offsetDist) * (0.35f + smoothAmp * 0.35f)
            drawCircle(
                color = primaryAmber.copy(alpha = ringAlpha.coerceIn(0.04f, 0.6f)),
                radius = ringRadius,
                center = center,
                style = Stroke(width = (1.5f + (1f - offsetDist) * 1.5f).dp.toPx())
            )
        }

        // Inner glowing core offsets that gently orbit inside the orb
        val lightOffset1 = Offset(
            center.x - r * 0.28f + cos(phase) * r * 0.12f,
            center.y - r * 0.25f + sin(phase) * r * 0.10f
        )
        val lightOffset2 = Offset(
            center.x + r * 0.22f + cos(phase + 2.2f) * r * 0.14f,
            center.y + r * 0.20f + sin(phase + 2.2f) * r * 0.12f
        )
        val lightOffset3 = Offset(
            center.x + cos(phase + 4.1f) * r * 0.16f,
            center.y - r * 0.10f + sin(phase + 4.1f) * r * 0.14f
        )

        // 3. Base sphere: deep obsidian glass base
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF261912),
                    Color(0xFF140D0A),
                    Color(0xFF090706)
                ),
                center = center,
                radius = r
            ),
            radius = r,
            center = center
        )

        // 4. Fiery warm radial glow centered inside
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    NovaOrangeBright.copy(alpha = 0.88f),
                    NovaOrange.copy(alpha = 0.65f),
                    Color.Transparent
                ),
                center = lightOffset1,
                radius = r * 0.95f
            ),
            radius = r,
            center = center
        )

        // 5. Honey golden luminance node
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    secondaryGold.copy(alpha = 0.82f),
                    NovaOrangeGlow.copy(alpha = 0.45f),
                    Color.Transparent
                ),
                center = lightOffset2,
                radius = r * 0.9f
            ),
            radius = r,
            center = center
        )

        // 6. Deep sunset rose-gold refraction node
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    warmCoreRose.copy(alpha = 0.60f),
                    Color.Transparent
                ),
                center = lightOffset3,
                radius = r * 0.75f
            ),
            radius = r,
            center = center
        )

        // 7. Specular glass curved rim and glossy highlight
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.65f),
                    NovaHoneyGold.copy(alpha = 0.50f),
                    Color.Transparent,
                    NovaOrange.copy(alpha = 0.45f)
                ),
                start = Offset(center.x - r, center.y - r),
                end = Offset(center.x + r, center.y + r)
            ),
            radius = r,
            center = center,
            style = Stroke(width = 2.dp.toPx())
        )

        // 8. Soft crest specular reflection arc on upper hemisphere
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.38f + smoothAmp * 0.20f),
                    Color.Transparent
                ),
                center = Offset(center.x - r * 0.35f, center.y - r * 0.35f),
                radius = r * 0.45f
            ),
            radius = r * 0.45f,
            center = Offset(center.x - r * 0.35f, center.y - r * 0.35f)
        )
    }
}
