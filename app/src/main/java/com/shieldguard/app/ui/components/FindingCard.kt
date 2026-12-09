package com.shieldguard.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shieldguard.app.R
import com.shieldguard.app.domain.model.ThreatFinding
import com.shieldguard.app.domain.model.ThreatType

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FindingCard(
    finding: ThreatFinding,
    onWhitelist: () -> Unit,
    onUninstall: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenDeviceAdminSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = severityAccentColor(finding.severity)
    val typeLabel = when (finding.type) {
        ThreatType.KNOWN_MALWARE -> stringResource(R.string.threat_type_known_malware)
        ThreatType.RISKY_PERMISSIONS -> stringResource(R.string.threat_type_risky_permissions)
        ThreatType.SIDELOADED -> stringResource(R.string.threat_type_sideloaded)
        ThreatType.HIDDEN_ICON -> stringResource(R.string.threat_type_hidden_icon)
        ThreatType.DEVICE_ADMIN -> stringResource(R.string.threat_type_device_admin)
    }

    ElevatedCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AppIconImage(
                    packageName = finding.packageName,
                    contentDescription = finding.appLabel,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = finding.appLabel,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = finding.packageName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.app_scan_version_label, finding.versionName),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AssistChip(
                    onClick = {},
                    label = { Text(text = finding.severity.name) },
                    colors = AssistChipDefaults.assistChipColors(
                        labelColor = accent,
                    ),
                )
                AssistChip(
                    onClick = {},
                    label = { Text(text = typeLabel) },
                )
            }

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
                val shortSha = if (finding.sha256.length > 20) {
                    "${finding.sha256.take(12)}…${finding.sha256.takeLast(8)}"
                } else {
                    finding.sha256
                }
                Text(
                    text = stringResource(R.string.app_scan_sha256_label, shortSha),
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (finding.type == ThreatType.DEVICE_ADMIN) {
                FilledTonalButton(
                    onClick = onOpenDeviceAdminSettings,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(imageVector = Icons.Rounded.AdminPanelSettings, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.action_open_device_admin_settings))
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedButton(onClick = onWhitelist) {
                    Icon(imageVector = Icons.Rounded.CheckCircle, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.action_whitelist))
                }
                FilledTonalButton(
                    onClick = onUninstall,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                ) {
                    Icon(imageVector = Icons.Rounded.Delete, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.action_uninstall))
                }
                TextButton(onClick = onOpenAppInfo) {
                    Icon(imageVector = Icons.Rounded.Info, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.action_app_info))
                }
            }
        }
    }
}
