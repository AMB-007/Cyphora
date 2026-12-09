package com.shieldguard.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shieldguard.app.R
import com.shieldguard.app.ui.theme.StatusPalette

/**
 * Animated 0–100 security health gauge rendered with a Compose Canvas arc.
 * Colors transition across red (<50), amber (50–79), and green (>=80).
 */
@Composable
fun HealthGauge(
    score: Int?,
    modifier: Modifier = Modifier,
) {
    val isDark = isSystemInDarkTheme()
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val targetFraction = ((score ?: 0).coerceIn(0, 100)) / 100f

    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 800, easing = FastOutSlowInEasing),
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
            .size(210.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = cdText
            },
    ) {
        Canvas(modifier = Modifier.size(196.dp)) {
            val strokePx = 16.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            val topLeft = Offset(inset, inset)
            val strokeStyle = Stroke(width = strokePx, cap = StrokeCap.Round)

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
                drawArc(
                    color = animatedColor,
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
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = animatedColor,
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.dashboard_score_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
