package com.shieldguard.app.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.shieldguard.app.domain.model.Severity
import com.shieldguard.app.ui.theme.LocalCyphoraColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Date

fun formatBytes(context: Context, bytes: Long): String =
    Formatter.formatShortFileSize(context, bytes.coerceAtLeast(0L))

fun formatDateTime(timestampMs: Long): String =
    DateFormat.format("dd MMM yyyy · HH:mm", Date(timestampMs)).toString()

fun openAppInfoSettings(context: Context, packageName: String) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

fun openDeviceAdminSettings(context: Context) {
    val intent = Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

fun openNotificationListenerSettings(context: Context) {
    val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

@Composable
fun severityAccentColor(severity: Severity): Color {
    val semantics = LocalCyphoraColors.current
    return when (severity) {
        Severity.CRITICAL -> semantics.critical
        Severity.HIGH -> semantics.attention
        Severity.MEDIUM -> semantics.info
        Severity.LOW -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

@Composable
fun AppIconImage(
    packageName: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = packageName) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val drawable = context.packageManager.getApplicationIcon(packageName)
                drawable.toBitmap(width = 96, height = 96).asImageBitmap()
            }.getOrNull()
        }
    }

    val loaded = bitmap
    if (loaded != null) {
        Image(
            bitmap = loaded,
            contentDescription = contentDescription,
            modifier = modifier.size(size),
        )
    } else {
        Icon(
            imageVector = Icons.Outlined.Android,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.size(size),
        )
    }
}

/**
 * Faceted Obsidian Vault "C" crest brand mark with dual-tone Emerald + Cyan shield core.
 */
@Composable
fun CyphoraBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
) {
    val shellColor = MaterialTheme.colorScheme.onSurface
    val emeraldCore = LocalCyphoraColors.current.healthy
    val cyanCore = LocalCyphoraColors.current.info
    Canvas(modifier = modifier.size(size)) {
        val sx = this.size.width / 108f
        val sy = this.size.height / 108f
        val shell = Path().apply {
            moveTo(73f * sx, 37f * sy)
            lineTo(54f * sx, 26f * sy)
            lineTo(29f * sx, 40f * sy)
            lineTo(29f * sx, 68f * sy)
            lineTo(54f * sx, 82f * sy)
            lineTo(73f * sx, 71f * sy)
            lineTo(66f * sx, 61f * sy)
            lineTo(54f * sx, 68f * sy)
            lineTo(40f * sx, 60f * sy)
            lineTo(40f * sx, 48f * sy)
            lineTo(54f * sx, 40f * sy)
            lineTo(66f * sx, 47f * sy)
            close()
        }
        val topFacet = Path().apply {
            moveTo(51f * sx, 54f * sy)
            lineTo(65f * sx, 41f * sy)
            lineTo(79f * sx, 54f * sy)
            close()
        }
        val bottomFacet = Path().apply {
            moveTo(51f * sx, 54f * sy)
            lineTo(79f * sx, 54f * sy)
            lineTo(65f * sx, 67f * sy)
            close()
        }
        drawPath(path = shell, color = shellColor)
        drawPath(path = topFacet, color = emeraldCore)
        drawPath(path = bottomFacet, color = cyanCore)
    }
}
