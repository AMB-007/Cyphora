package com.shieldguard.app.ui.screens.cache

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Pin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shieldguard.app.R
import com.shieldguard.app.domain.model.LocalAdbStatus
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
    var showManualPairingDialog by remember { mutableStateOf(false) }

    val openDeveloperSettings = remember(context) {
        {
            val devIntent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(devIntent) }
                .onFailure {
                    runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        viewModel.startLocalAdbPairingSession(withNotification = true)
        openDeveloperSettings()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(uiState.localAdbStatus) {
        if (uiState.localAdbStatus is LocalAdbStatus.PairedReady && showManualPairingDialog) {
            showManualPairingDialog = false
        }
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

    if (showManualPairingDialog) {
        ManualWirelessAdbPairingDialog(
            status = uiState.localAdbStatus,
            isBusy = uiState.isAdbPairingBusy,
            errorMessage = uiState.adbPairingError,
            onOpenDevOptions = { openDeveloperSettings() },
            onSubmit = { code, port -> viewModel.submitLocalAdbPairing(code, port) },
            onDismiss = {
                showManualPairingDialog = false
                viewModel.stopLocalAdbPairingSession()
            },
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
            // 1. Primary Built-In Wireless ADB Power Card (Zero Extra Apps)
            item {
                LocalAdbPowerCard(
                    status = uiState.localAdbStatus,
                    totalCacheBytes = uiState.totalCacheBytes,
                    isCleaning = uiState.isLocalAdbCleaning,
                    onInstantClear = viewModel::clearAllViaLocalAdb,
                    onPairViaNotification = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (!granted) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                return@LocalAdbPowerCard
                            }
                        }
                        viewModel.startLocalAdbPairingSession(withNotification = true)
                        openDeveloperSettings()
                    },
                    onOpenManualPair = {
                        viewModel.startLocalAdbPairingSession(withNotification = false)
                        showManualPairingDialog = true
                    },
                    onUnpair = viewModel::unpairLocalAdb,
                )
            }

            uiState.lastAdbResult?.let { res ->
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
                                        if (res.success) R.string.adb_result_success_title
                                        else R.string.adb_result_failed_title,
                                    ),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                )
                                TextButton(onClick = viewModel::dismissLocalAdbResult) {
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

            // 2. Shizuku / Sui Optional Secondary Power Mode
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
                // 3. Accessibility Fallback Assistant
                item {
                    when (val activeState = uiState.cleaningState) {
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
                                uiState.localAdbStatus is LocalAdbStatus.PairedReady -> viewModel.clearAllViaLocalAdb()
                                uiState.shizukuStatus is ShizukuStatus.Ready -> viewModel.clearAllViaShizuku()
                                uiState.isAssistantEnabled -> viewModel.startOneClickClean()
                                else -> showAssistantRationale = true
                            }
                        },
                        enabled = uiState.selectedCount > 0 && !uiState.isLocalAdbCleaning && !uiState.isShizukuCleaning,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        val isInstantMode = uiState.localAdbStatus is LocalAdbStatus.PairedReady ||
                            uiState.shizukuStatus is ShizukuStatus.Ready
                        Icon(
                            imageVector = if (isInstantMode) Icons.Outlined.Bolt else Icons.Outlined.CleaningServices,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when {
                                uiState.localAdbStatus is LocalAdbStatus.PairedReady ->
                                    stringResource(R.string.adb_instant_clear_cta)
                                uiState.shizukuStatus is ShizukuStatus.Ready ->
                                    stringResource(R.string.shizuku_instant_clear_cta)
                                else ->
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
private fun LocalAdbPowerCard(
    status: LocalAdbStatus,
    totalCacheBytes: Long,
    isCleaning: Boolean,
    onInstantClear: () -> Unit,
    onPairViaNotification: () -> Unit,
    onOpenManualPair: () -> Unit,
    onUnpair: () -> Unit,
) {
    val context = LocalContext.current
    val semantics = LocalCyphoraColors.current
    val isReady = status is LocalAdbStatus.PairedReady

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (isReady) semantics.healthy.copy(alpha = 0.55f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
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
                        imageVector = Icons.Outlined.WifiTethering,
                        contentDescription = null,
                        tint = if (isReady) semantics.healthy else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(R.string.adb_mode_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (isReady) semantics.healthy.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        text = when (status) {
                            is LocalAdbStatus.PairedReady -> stringResource(R.string.adb_status_ready)
                            is LocalAdbStatus.PairingListening -> stringResource(R.string.adb_status_listening)
                            LocalAdbStatus.NeedsPairing -> stringResource(R.string.adb_status_needs_pair)
                            LocalAdbStatus.UnsupportedApi -> stringResource(R.string.adb_status_unsupported)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isReady) semantics.healthy else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            Text(
                text = when (status) {
                    LocalAdbStatus.PairedReady -> stringResource(R.string.adb_ready_desc)
                    is LocalAdbStatus.PairingListening -> {
                        if (status.discoveredPort != null) {
                            stringResource(R.string.adb_listening_found_desc, status.discoveredPort)
                        } else {
                            stringResource(R.string.adb_listening_waiting_desc)
                        }
                    }
                    LocalAdbStatus.NeedsPairing -> stringResource(R.string.adb_needs_pair_desc)
                    LocalAdbStatus.UnsupportedApi -> stringResource(R.string.adb_unsupported_desc)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (isCleaning) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), strokeCap = StrokeCap.Round)
            } else {
                when (status) {
                    LocalAdbStatus.PairedReady -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = onInstantClear,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Outlined.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (totalCacheBytes > 0L) {
                                        stringResource(R.string.adb_clear_amount, formatBytes(context, totalCacheBytes))
                                    } else {
                                        stringResource(R.string.adb_instant_clear_cta)
                                    },
                                )
                            }
                            TextButton(onClick = onUnpair) {
                                Text(text = stringResource(R.string.adb_unpair_button))
                            }
                        }
                    }

                    LocalAdbStatus.NeedsPairing,
                    is LocalAdbStatus.PairingListening -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onPairViaNotification,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Outlined.NotificationsActive, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = stringResource(R.string.adb_pair_notif_button), maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onOpenManualPair,
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(Icons.Outlined.Pin, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = stringResource(R.string.adb_pair_code_button), maxLines = 1)
                            }
                        }
                    }

                    LocalAdbStatus.UnsupportedApi -> Unit
                }
            }
        }
    }
}

@Composable
private fun ManualWirelessAdbPairingDialog(
    status: LocalAdbStatus,
    isBusy: Boolean,
    errorMessage: String?,
    onOpenDevOptions: () -> Unit,
    onSubmit: (code: String, port: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var codeText by remember { mutableStateOf("") }
    var portText by remember { mutableStateOf("") }

    LaunchedEffect(status) {
        if (status is LocalAdbStatus.PairingListening && status.discoveredPort != null && portText.isBlank()) {
            portText = status.discoveredPort.toString()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.adb_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.adb_dialog_instructions),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (status is LocalAdbStatus.PairingListening && status.discoveredPort != null) {
                    Text(
                        text = stringResource(R.string.adb_dialog_port_detected, status.discoveredPort),
                        style = MaterialTheme.typography.labelMedium,
                        color = LocalCyphoraColors.current.healthy,
                    )
                }
                OutlinedTextField(
                    value = codeText,
                    onValueChange = { next ->
                        if (next.length <= 6 && next.all(Char::isDigit)) {
                            codeText = next
                        }
                    },
                    label = { Text(text = stringResource(R.string.adb_dialog_code_label)) },
                    placeholder = { Text("123456") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { next ->
                        if (next.length <= 5 && next.all(Char::isDigit)) {
                            portText = next
                        }
                    },
                    label = { Text(text = stringResource(R.string.adb_dialog_port_label)) },
                    placeholder = { Text(stringResource(R.string.adb_dialog_port_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                HorizontalDivider(color = LocalCyphoraColors.current.hairline)
                TextButton(onClick = onOpenDevOptions) {
                    Text(text = stringResource(R.string.adb_dialog_open_dev_settings))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(codeText, portText) },
                enabled = codeText.length == 6 && !isBusy,
            ) {
                Text(
                    text = if (isBusy) stringResource(R.string.adb_pairing_busy)
                    else stringResource(R.string.action_confirm),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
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
            modifier = Modifier.padding(14.dp),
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
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.shizuku_mode_title),
                        style = MaterialTheme.typography.titleSmall,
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
                        OutlinedButton(
                            onClick = onInstantClear,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Outlined.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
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
                        TextButton(onClick = onOpenShizuku) {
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
