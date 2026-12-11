package com.shieldguard.app.ui.screens.auditor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shieldguard.app.R
import com.shieldguard.app.domain.model.DangerousPermissionGroup
import com.shieldguard.app.ui.components.AppIconImage
import com.shieldguard.app.ui.components.openAppInfoSettings
import com.shieldguard.app.ui.theme.LocalCyphoraColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PermissionAuditorScreen(
    viewModel: PermissionAuditorViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val semantics = LocalCyphoraColors.current

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = state.selectedFilter == null,
                onClick = { viewModel.selectFilter(null) },
                label = { Text(text = stringResource(R.string.auditor_filter_all)) },
            )
            DangerousPermissionGroup.entries.forEach { group ->
                val label = permissionGroupLabel(group)
                FilterChip(
                    selected = state.selectedFilter == group,
                    onClick = {
                        viewModel.selectFilter(if (state.selectedFilter == group) null else group)
                    },
                    label = { Text(text = label) },
                )
            }
        }

        if (state.isLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                strokeCap = StrokeCap.Round,
            )
        } else if (state.errorMessage != null) {
            Text(
                text = state.errorMessage.orEmpty(),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(16.dp),
            )
        } else if (state.apps.isEmpty()) {
            Text(
                text = stringResource(R.string.auditor_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(
                    items = state.apps,
                    key = { index, item -> "${index}_${item.packageName}" },
                ) { _, app ->
                    val riskColor = when {
                        app.riskScore >= 12 -> semantics.critical
                        app.riskScore >= 6 -> semantics.attention
                        else -> semantics.info
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, semantics.hairline),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                AppIconImage(
                                    packageName = app.packageName,
                                    contentDescription = app.appLabel,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.appLabel,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = app.packageName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = riskColor.copy(alpha = 0.14f),
                                ) {
                                    Text(
                                        text = stringResource(R.string.auditor_risk_score, app.riskScore),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = riskColor,
                                    )
                                }
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                app.grantedGroups.forEach { group ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        onClick = { viewModel.selectFilter(group) },
                                    ) {
                                        Text(
                                            text = permissionGroupLabel(group),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }

                            Text(
                                text = app.grantedPermissions.joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TextButton(onClick = { openAppInfoSettings(context, app.packageName) }) {
                                    Icon(imageVector = Icons.Outlined.Info, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(text = stringResource(R.string.action_app_info))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun permissionGroupLabel(group: DangerousPermissionGroup): String = when (group) {
    DangerousPermissionGroup.CAMERA -> stringResource(R.string.auditor_group_camera)
    DangerousPermissionGroup.MICROPHONE -> stringResource(R.string.auditor_group_mic)
    DangerousPermissionGroup.LOCATION -> stringResource(R.string.auditor_group_location)
    DangerousPermissionGroup.SMS -> stringResource(R.string.auditor_group_sms)
    DangerousPermissionGroup.CONTACTS -> stringResource(R.string.auditor_group_contacts)
    DangerousPermissionGroup.CALL_LOG -> stringResource(R.string.auditor_group_call_log)
    DangerousPermissionGroup.OVERLAY -> stringResource(R.string.auditor_group_overlay)
    DangerousPermissionGroup.ACCESSIBILITY -> stringResource(R.string.auditor_group_accessibility)
}
