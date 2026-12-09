package com.shieldguard.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shieldguard.app.R
import com.shieldguard.app.domain.model.ThreatFinding
import com.shieldguard.app.domain.model.ThreatType
import com.shieldguard.app.ui.theme.LocalCyphoraColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FindingCard(
    finding: ThreatFinding,
    onWhitelist: () -> Unit,
    onUninstall: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenDeviceAdminSettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit = {},
    showAppActions: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val accent = severityAccentColor(finding.severity)
    val hairline = LocalCyphoraColors.current.hairline
    val typeLabel = when (finding.type) {
        ThreatType.KNOWN_MALWARE -> stringResource(R.string.threat_type_known_malware)
        ThreatType.YARA_MATCH -> stringResource(R.string.threat_type_yara_match)
        ThreatType.ML_HEURISTIC -> stringResource(R.string.threat_type_ml_heuristic)
        ThreatType.RISKY_PERMISSIONS -> stringResource(R.string.threat_type_risky_permissions)
        ThreatType.NOTIFICATION_LISTENER -> stringResource(R.string.threat_type_notification_listener)
        ThreatType.DEBUG_CERTIFICATE -> stringResource(R.string.threat_type_debug_cert)
        ThreatType.SIDELOADED -> stringResource(R.string.threat_type_sideloaded)
        ThreatType.HIDDEN_ICON -> stringResource(R.string.threat_type_hidden_icon)
        ThreatType.DEVICE_ADMIN -> stringResource(R.string.threat_type_device_admin)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, hairline),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (showAppActions) {
                    AppIconImage(
                        packageName = finding.packageName,
                        contentDescription = finding.appLabel,
                        size = 40.dp,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = finding.appLabel.ifBlank { finding.packageName },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = finding.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.app_scan_version_label, finding.versionName),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = accent.copy(alpha = 0.12f),
                ) {
                    Text(
                        text = finding.severity.name,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = accent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        text = typeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                finding.mlRiskPercent?.let { riskPct ->
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Text(
                            text = stringResource(R.string.ml_risk_badge, riskPct),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = accent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            HorizontalDivider(color = hairline)

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                finding.reasons.forEach { reason ->
                    Text(
                        text = "• $reason",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            if (finding.sha256.isNotBlank()) {
                val displaySha = if (finding.sha256.length > 24) {
                    "${finding.sha256.take(12)}...${finding.sha256.takeLast(8)}"
                } else {
                    finding.sha256
                }
                Text(
                    text = stringResource(R.string.app_scan_sha256_label, displaySha),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (showAppActions) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedButton(
                        onClick = onWhitelist,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, hairline),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.action_whitelist), style = MaterialTheme.typography.labelLarge)
                    }

                    OutlinedButton(
                        onClick = onUninstall,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.action_uninstall), style = MaterialTheme.typography.labelLarge)
                    }

                    TextButton(
                        onClick = onOpenAppInfo,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = stringResource(R.string.action_app_info), style = MaterialTheme.typography.labelLarge)
                    }

                    if (finding.type == ThreatType.DEVICE_ADMIN) {
                        OutlinedButton(
                            onClick = onOpenDeviceAdminSettings,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, hairline),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_open_device_admin_settings),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }

                    if (finding.type == ThreatType.NOTIFICATION_LISTENER) {
                        OutlinedButton(
                            onClick = onOpenNotificationSettings,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, hairline),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Outlined.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_open_notification_access),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}
