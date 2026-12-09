package com.shieldguard.app.ui.screens.cache

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shieldguard.app.R
import com.shieldguard.app.domain.model.ShizukuStatus
import com.shieldguard.app.ui.components.AppIconImage
import com.shieldguard.app.ui.components.PermissionRationaleDialog
import com.shieldguard.app.ui.components.formatBytes
import com.shieldguard.app.ui.components.openAppInfoSettings
import com.shieldguard.app.ui.theme.LocalCyphoraColors
import com.shieldguard.app.worker.CacheCleaningState

@Composable
fun AppCacheScreen(
    viewModel: AppCacheViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val semantics = LocalCyphoraColors.current
    var showUsageRationale by remember { mutableStateOf(false) }
    var showAssistantRationale by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showUsageRationale) {
        PermissionRationaleDialog(
            title = stringResource(R.string.cache_rationale_title),
            body = stringResource(R.string.cache_rationale_body),
            confirmText = stringResource(R.string.action_open_settings),
            onConfirm = {
                showUsageRationale = false
                runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
            },
            onDismiss = { showUsageRationale = false },
        )
    }

    if (showAssistantRationale) {
        PermissionRationaleDialog(
            title = stringResource(R.string.cache_assistant_rationale_title),
            body = stringResource(R.string.cache_assistant_rationale_body),
            confirmText = stringResource(R.string.action_open_settings),
            onConfirm = {
                showAssistantRationale = false
                runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            },
            onDismiss = { showAssistantRationale = false },
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 14.dp,
                bottom = if (uiState.hasUsageAccess && uiState.appCaches.isNotEmpty()) 96.dp else 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Shizuku Power-User Card
            item {
                ShizukuStatusCard(
                    status = uiState.shizukuStatus,
                    totalCacheBytes = uiState.totalCacheBytes,
                    isShizukuCleaning = uiState.isShizukuCleaning,
                    onInstantClear = viewModel::clearAllViaShizuku,
                    onRequestPermission = viewModel::requestShizukuPermission,
                    onOpenShizuku = {
                        if (!viewModel.openShizukuManager()) {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("market://details?id=moe.shizuku.privileged.api"),
                                    ),
                                )
                            }
                        }
                    },
                )
            }

            uiState.lastShizukuResult?.let { res ->
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = if (res.success) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(
                                        if (res.success) R.string.shizuku_result_success_title
                                        else R.string.shizuku_result_failed_title,
                                    ),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                )
                                TextButton(onClick = viewModel::dismissShizukuResult) {
                                    Text(text = stringResource(R.string.action_close))
                                }
                            }
                            Text(
                                text = if (res.success) {
                                    stringResource(
                                        R.string.shizuku_result_freed,
                                        formatBytes(context, res.freedBytes),
                                        res.appsRemainingWithCache,
                                    )
                                } else {
                                    res.message
                                },
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }

            if (!uiState.hasUsageAccess) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, semantics.hairline),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.cache_permission_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = stringResource(R.string.cache_permission_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = { showUsageRationale = true },
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text(text = stringResource(R.string.action_grant_access))
                            }
                        }
                    }
                }
            } else {
                // Accessibility fallback control row + running banner
                item {
                    val activeState = uiState.cleaningState
                    when (activeState) {
                        is CacheCleaningState.Running -> {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.cache_running_title),
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        OutlinedButton(onClick = viewModel::stopOneClickClean) {
                                            Icon(Icons.Outlined.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(text = stringResource(R.string.dashboard_stop_scan))
                                        }
                                    }
                                    LinearProgressIndicator(
                                        progress = {
                                            if (activeState.totalCount > 0) {
                                                activeState.currentIndex.toFloat() / activeState.totalCount.toFloat()
                                            } else {
                                                0f
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp),
                                        strokeCap = StrokeCap.Round,
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.cache_running_progress,
                                            activeState.currentIndex,
                                            activeState.totalCount,
                                            activeState.currentAppLabel,
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }

                        is CacheCleaningState.Completed -> {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(
                                                if (activeState.wasCancelled) R.string.cache_completed_cancelled
                                                else R.string.cache_completed_title,
                                            ),
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Text(
                                            text = stringResource(
                                                R.string.cache_completed_body,
                                                formatBytes(context, activeState.freedBytes),
                                                activeState.clearedCount,
                                                activeState.skippedCount,
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                    TextButton(onClick = viewModel::dismissCompletedBanner) {
                                        Text(text = stringResource(R.string.action_close))
                                    }
                                }
                            }
                        }

                        CacheCleaningState.Idle -> {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, semantics.hairline),
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.cache_assistant_header),
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Text(
                                            text = stringResource(
                                                if (uiState.isAssistantEnabled) R.string.cache_assistant_ready
                                                else R.string.cache_assistant_setup_hint,
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (!uiState.isAssistantEnabled) {
                                        TextButton(onClick = { showAssistantRationale = true }) {
                                            Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(text = stringResource(R.string.action_open_settings))
                                        }
                                    } else {
                                        Icon(
                                            imageVector = Icons.Outlined.CheckCircle,
                                            contentDescription = null,
                                            tint = semantics.healthy,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (uiState.isLoading) {
                    item {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), strokeCap = StrokeCap.Round)
                    }
                } else {
                    item {
                        val allSelected = uiState.appCaches.isNotEmpty() &&
                            uiState.selectedCount == uiState.appCaches.size
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = "${stringResource(R.string.cache_total_header)}: ${formatBytes(context, uiState.totalCacheBytes)}",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.cache_selected_summary,
                                        uiState.selectedCount,
                                        uiState.appCaches.size,
                                        formatBytes(context, uiState.selectedCacheBytes),
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = viewModel::refresh) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.action_rescan))
                                }
                                TextButton(onClick = viewModel::toggleSelectAll) {
                                    Text(text = stringResource(R.string.cache_select_all))
                                }
                                Checkbox(
                                    checked = allSelected,
                                    onCheckedChange = { viewModel.toggleSelectAll() },
                                )
                            }
                        }
                    }

                    if (uiState.appCaches.isEmpty()) {
                        item {
                            Text(
                                text = stringResource(R.string.cache_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        items(items = uiState.appCaches, key = { it.info.packageName }) { item ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.togglePackageSelection(item.info.packageName) },
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, semantics.hairline),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Checkbox(
                                        checked = item.isSelected,
                                        onCheckedChange = { viewModel.togglePackageSelection(item.info.packageName) },
                                    )
                                    AppIconImage(
                                        packageName = item.info.packageName,
                                        contentDescription = item.info.appLabel,
                                        size = 36.dp,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.info.appLabel,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = stringResource(
                                                R.string.cache_row_subtitle,
                                                formatBytes(context, item.info.cacheBytes),
                                                formatBytes(context, item.info.appBytes + item.info.dataBytes),
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(
                                        onClick = { openAppInfoSettings(context, item.info.packageName) },
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                            contentDescription = stringResource(R.string.action_app_info),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (uiState.hasUsageAccess &&
            uiState.appCaches.isNotEmpty() &&
            uiState.cleaningState !is CacheCleaningState.Running
        ) {
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, semantics.hairline),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            R.string.junk_selected_summary,
                            uiState.selectedCount,
                            formatBytes(context, uiState.selectedCacheBytes),
                        ),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Button(
                        onClick = {
                            when {
                                uiState.shizukuStatus is ShizukuStatus.Ready -> viewModel.clearAllViaShizuku()
                                uiState.isAssistantEnabled -> viewModel.startOneClickClean()
                                else -> showAssistantRationale = true
                            }
                        },
                        enabled = uiState.selectedCount > 0 && !uiState.isShizukuCleaning,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(
                            imageVector = if (uiState.shizukuStatus is ShizukuStatus.Ready) {
                                Icons.Outlined.Bolt
                            } else {
                                Icons.Outlined.CleaningServices
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (uiState.shizukuStatus is ShizukuStatus.Ready) {
                                stringResource(R.string.shizuku_instant_clear_cta)
                            } else {
                                stringResource(R.string.cache_clear_all_cta, formatBytes(context, uiState.selectedCacheBytes))
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShizukuStatusCard(
    status: ShizukuStatus,
    totalCacheBytes: Long,
    isShizukuCleaning: Boolean,
    onInstantClear: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
) {
    val context = LocalContext.current
    val semantics = LocalCyphoraColors.current
    val ready = status is ShizukuStatus.Ready

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (ready) semantics.healthy.copy(alpha = 0.5f) else semantics.hairline,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Bolt,
                        contentDescription = null,
                        tint = if (ready) semantics.healthy else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(R.string.shizuku_mode_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (ready) semantics.healthy.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        text = when (status) {
                            is ShizukuStatus.Ready -> stringResource(R.string.shizuku_status_ready)
                            ShizukuStatus.PermissionRequired -> stringResource(R.string.shizuku_status_permission)
                            ShizukuStatus.ServiceNotRunning -> stringResource(R.string.shizuku_status_stopped)
                            ShizukuStatus.NotInstalled -> stringResource(R.string.shizuku_status_missing)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (ready) semantics.healthy else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            Text(
                text = when (status) {
                    is ShizukuStatus.Ready -> stringResource(R.string.shizuku_ready_desc)
                    ShizukuStatus.PermissionRequired -> stringResource(R.string.shizuku_permission_desc)
                    ShizukuStatus.ServiceNotRunning -> stringResource(R.string.shizuku_stopped_desc)
                    ShizukuStatus.NotInstalled -> stringResource(R.string.shizuku_missing_desc)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (isShizukuCleaning) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), strokeCap = StrokeCap.Round)
            } else {
                when (status) {
                    is ShizukuStatus.Ready -> {
                        Button(
                            onClick = onInstantClear,
                            enabled = totalCacheBytes >= 0L,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Outlined.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (totalCacheBytes > 0L) {
                                    stringResource(R.string.shizuku_clear_amount, formatBytes(context, totalCacheBytes))
                                } else {
                                    stringResource(R.string.shizuku_instant_clear_cta)
                                },
                            )
                        }
                    }

                    ShizukuStatus.PermissionRequired -> {
                        OutlinedButton(onClick = onRequestPermission, shape = RoundedCornerShape(10.dp)) {
                            Text(text = stringResource(R.string.shizuku_grant_button))
                        }
                    }

                    ShizukuStatus.ServiceNotRunning,
                    ShizukuStatus.NotInstalled -> {
                        OutlinedButton(onClick = onOpenShizuku, shape = RoundedCornerShape(10.dp)) {
                            Text(
                                text = stringResource(
                                    if (status == ShizukuStatus.ServiceNotRunning) R.string.shizuku_open_app
                                    else R.string.shizuku_get_app,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}
