package com.shieldguard.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shieldguard.app.R
import com.shieldguard.app.ui.theme.StatusPalette
import kotlin.math.cos
import kotlin.math.sin

/**
 * Animated 0–100 security health gauge rendered with a multi-ring Compose Canvas arc.
 * Supports both full and compact hero layouts.
 */
@Composable
fun HealthGauge(
    score: Int?,
    modifier: Modifier = Modifier,
    diameter: Dp = 152.dp,
    compact: Boolean = false,
) {
    val isDark = isSystemInDarkTheme()
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val tickColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    val secondaryAccent = MaterialTheme.colorScheme.secondary
    val targetFraction = ((score ?: 0).coerceIn(0, 100)) / 100f

    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        label = "health_gauge_fraction",
    )

    val targetColor = when {
        score == null -> MaterialTheme.colorScheme.outline
        score >= 80 -> if (isDark) StatusPalette.HealthyGreenDark else StatusPalette.HealthyGreen
        score >= 50 -> if (isDark) StatusPalette.AttentionAmberDark else StatusPalette.AttentionAmber
        else -> if (isDark) StatusPalette.CriticalRedDark else StatusPalette.CriticalRed
    }

    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 500),
        label = "health_gauge_color",
    )

    val statusText = when {
        score == null -> stringResource(R.string.dashboard_never_scanned)
        score >= 80 -> stringResource(R.string.dashboard_status_healthy)
        score >= 50 -> stringResource(R.string.dashboard_status_attention)
        else -> stringResource(R.string.dashboard_status_critical)
    }

    val cdText = if (score == null) {
        stringResource(R.string.dashboard_gauge_unscanned_cd)
    } else {
        stringResource(R.string.dashboard_gauge_cd, score, statusText)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(diameter)
            .semantics(mergeDescendants = true) {
                contentDescription = cdText
            },
    ) {
        Box(
            modifier = Modifier
                .size(diameter * 0.76f)
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            animatedColor.copy(alpha = if (score == null) 0.05f else 0.18f),
                            animatedColor.copy(alpha = 0.0f),
                        ),
                    ),
                ),
        )

        Canvas(modifier = Modifier.size(diameter - 8.dp)) {
            val strokePx = if (compact) 11.dp.toPx() else 14.dp.toPx()
            val inset = strokePx / 2f + 7.dp.toPx()
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            val strokeStyle = Stroke(width = strokePx, cap = StrokeCap.Round)

            val center = Offset(size.width / 2f, size.height / 2f)
            val tickOuter = size.width / 2f - 1.dp.toPx()
            val tickInner = tickOuter - 4.dp.toPx()
            for (step in 0..24) {
                val angleDeg = 150.0 + (240.0 * step / 24.0)
                val rad = Math.toRadians(angleDeg)
                val start = Offset(
                    x = center.x + (tickInner * cos(rad)).toFloat(),
                    y = center.y + (tickInner * sin(rad)).toFloat(),
                )
                val end = Offset(
                    x = center.x + (tickOuter * cos(rad)).toFloat(),
                    y = center.y + (tickOuter * sin(rad)).toFloat(),
                )
                val lit = score != null && (step / 24f) <= animatedFraction
                drawLine(
                    color = if (lit) animatedColor.copy(alpha = 0.85f) else tickColor,
                    start = start,
                    end = end,
                    strokeWidth = if (step % 6 == 0) 2.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            drawArc(
                color = trackColor,
                startAngle = 150f,
                sweepAngle = 240f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = strokeStyle,
            )

            if (score != null && animatedFraction > 0f) {
                val endColor = if (score >= 80) secondaryAccent else animatedColor
                drawArc(
                    brush = Brush.linearGradient(
                        colors = listOf(animatedColor, endColor),
                        start = Offset(0f, size.height),
                        end = Offset(size.width, 0f),
                    ),
                    startAngle = 150f,
                    sweepAngle = 240f * animatedFraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = strokeStyle,
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = score?.toString() ?: "--",
                fontSize = if (compact) 34.sp else 42.sp,
                lineHeight = if (compact) 38.sp else 46.sp,
                fontWeight = FontWeight.ExtraBold,
                color = animatedColor,
            )
            if (!compact) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = animatedColor.copy(alpha = 0.14f),
                ) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = animatedColor,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.dashboard_score_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
