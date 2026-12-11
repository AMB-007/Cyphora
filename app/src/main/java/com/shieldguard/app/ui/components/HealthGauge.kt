package com.shieldguard.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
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
import com.shieldguard.app.R
import com.shieldguard.app.ui.theme.LocalCyphoraColors

@Composable
fun HealthGauge(
    score: Int?,
    modifier: Modifier = Modifier,
    diameter: Dp = 128.dp,
    strokeWidth: Dp = 10.dp,
) {
    val semanticsColors = LocalCyphoraColors.current
    val targetFraction = if (score == null) 0f else (score.coerceIn(0, 100) / 100f)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "health_gauge_fraction",
    )

    val statusText = when {
        score == null -> stringResource(R.string.dashboard_never_scanned)
        score >= 80 -> stringResource(R.string.dashboard_status_healthy)
        score >= 50 -> stringResource(R.string.dashboard_status_attention)
        else -> stringResource(R.string.dashboard_status_critical)
    }

    val targetColor = when {
        score == null -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        score >= 80 -> semanticsColors.healthy
        score >= 50 -> semanticsColors.attention
        else -> semanticsColors.critical
    }

    val activeColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 400),
        label = "health_gauge_color",
    )
    val trackColor = semanticsColors.hairline

    val accessibleDescription = if (score != null) {
        stringResource(R.string.dashboard_gauge_cd, score, statusText)
    } else {
        stringResource(R.string.dashboard_gauge_unscanned_cd)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(diameter)
            .semantics(mergeDescendants = true) {
                contentDescription = accessibleDescription
            },
    ) {
        Canvas(modifier = Modifier.size(diameter)) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            val topLeft = Offset(inset, inset)
            val startAngle = -215f
            val fullSweep = 250f

            drawArc(
                color = trackColor,
                startAngle = startAngle,
                sweepAngle = fullSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )

            // Subtle inner precision vault bezel ring
            val innerInset = strokePx + 6.dp.toPx()
            val innerWidth = (size.width - innerInset * 2f).coerceAtLeast(1f)
            drawArc(
                color = trackColor.copy(alpha = 0.55f),
                startAngle = startAngle,
                sweepAngle = fullSweep,
                useCenter = false,
                topLeft = Offset(innerInset, innerInset),
                size = Size(innerWidth, innerWidth),
                style = Stroke(width = 1.dp.toPx()),
            )

            if (animatedFraction > 0f) {
                val endAccent = when {
                    score != null && score >= 80 -> semanticsColors.info
                    else -> activeColor
                }
                val arcBrush = Brush.linearGradient(
                    colors = listOf(activeColor, endAccent),
                    start = Offset(0f, size.height),
                    end = Offset(size.width, 0f),
                )
                drawArc(
                    brush = arcBrush,
                    startAngle = startAngle,
                    sweepAngle = fullSweep * animatedFraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = score?.toString() ?: "--",
                style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelMedium,
                color = activeColor,
            )
        }
    }
}
