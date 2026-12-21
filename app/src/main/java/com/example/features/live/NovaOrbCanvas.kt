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
import com.example.ui.theme.NovaAmber
import com.example.ui.theme.NovaCyan
import com.example.ui.theme.NovaIndigo
import com.example.ui.theme.NovaMint
import com.example.ui.theme.NovaRose
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun NovaOrbCanvas(
    state: ConnectionState,
    amplitude: Float,
    modifier: Modifier = Modifier,
    size: Dp = 240.dp,
) {
    val infinite = rememberInfiniteTransition(label = "orb")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(4600, easing = LinearEasing)),
        label = "orb_phase"
    )
    val breathe by infinite.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_breathe"
    )
    val smoothAmp by animateFloatAsState(
        targetValue = amplitude.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = 300f, dampingRatio = 0.65f),
        label = "orb_amp"
    )

    val (primary, secondary, tertiary) = when (state) {
        ConnectionState.SPEAKING -> Triple(NovaCyan, NovaMint, NovaIndigo)
        ConnectionState.LISTENING -> Triple(NovaCyan, Color(0xFF0EA5E9), NovaIndigo)
        ConnectionState.PROCESSING, ConnectionState.EXECUTING_TOOL -> Triple(NovaIndigo, NovaAmber, NovaCyan)
        ConnectionState.CONNECTING, ConnectionState.RECONNECTING -> Triple(NovaAmber, NovaCyan, NovaIndigo)
        ConnectionState.ERROR -> Triple(NovaRose, NovaIndigo, Color(0xFF9F1239))
        else -> Triple(NovaCyan.copy(alpha = 0.8f), NovaIndigo.copy(alpha = 0.8f), NovaMint.copy(alpha = 0.6f))
    }

    Canvas(modifier = modifier.size(size)) {
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val baseRadius = (this.size.minDimension / 2f) * 0.56f
        val dynamicScale = breathe + smoothAmp * 0.22f
        val r = baseRadius * dynamicScale

        // Ambient outer glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primary.copy(alpha = 0.28f + smoothAmp * 0.25f), Color.Transparent),
                center = center,
                radius = r * 2.1f
            ),
            radius = r * 2.1f,
            center = center
        )

        // Concentric reactive ripple rings
        for (ring in 1..3) {
            val ringRadius = r * (1.12f + ring * 0.16f) + sin(phase * 1.5f + ring) * (4f + smoothAmp * 16f)
            drawCircle(
                color = primary.copy(alpha = (0.30f - ring * 0.08f).coerceAtLeast(0.05f)),
                radius = ringRadius,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )
        }

        // Orbiting luminous nodes inside core
        val c1 = Offset(
            center.x + cos(phase) * r * 0.34f,
            center.y + sin(phase) * r * 0.28f
        )
        val c2 = Offset(
            center.x + cos(phase + 2.1f) * r * 0.36f,
            center.y + sin(phase + 2.1f) * r * 0.30f
        )
        val c3 = Offset(
            center.x + cos(phase + 4.2f) * r * 0.28f,
            center.y + sin(phase + 4.2f) * r * 0.34f
        )

        // Core glass sphere
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF1E293B), Color(0xFF070B14)),
                center = center,
                radius = r
            ),
            radius = r,
            center = center
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primary.copy(alpha = 0.75f), Color.Transparent),
                center = c1,
                radius = r * 0.9f
            ),
            radius = r,
            center = center
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(secondary.copy(alpha = 0.65f), Color.Transparent),
                center = c2,
                radius = r * 0.85f
            ),
            radius = r,
            center = center
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(tertiary.copy(alpha = 0.55f), Color.Transparent),
                center = c3,
                radius = r * 0.8f
            ),
            radius = r,
            center = center
        )

        // Specular rim
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(Color.White.copy(alpha = 0.55f), Color.Transparent, primary.copy(alpha = 0.45f))
            ),
            radius = r,
            center = center,
            style = Stroke(width = 1.6.dp.toPx())
        )
    }
}
