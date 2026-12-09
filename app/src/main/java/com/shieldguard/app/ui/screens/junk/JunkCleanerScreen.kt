package com.shieldguard.app.ui.screens.junk

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shieldguard.app.R
import com.shieldguard.app.domain.model.ApkInstallStatus
import com.shieldguard.app.domain.model.JunkCategory
import com.shieldguard.app.domain.model.JunkItem
import com.shieldguard.app.domain.model.JunkScanState
import com.shieldguard.app.ui.components.PermissionRationaleDialog
import com.shieldguard.app.ui.components.formatBytes
import com.shieldguard.app.ui.components.openAppInfoSettings

@Composable
fun JunkCleanerScreen(
    onOpenAppCacheInspector: () -> Unit,
    viewModel: JunkCleanerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var showRationaleDialog by rememberSaveable { mutableStateOf(false) }
    var showConfirmDeleteDialog by rememberSaveable { mutableStateOf(false) }
    val expandedCategories = remember {
        mutableStateMapOf(
            JunkCategory.OBSOLETE_APKS to true,
            JunkCategory.TEMP_LOG_BACKUP to true,
            JunkCategory.EMPTY_FOLDERS to false,
            JunkCategory.THUMBNAILS to false,
        )
    }

    // Re-check Environment.isExternalStorageManager() / permissions when returning from Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissionState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val allFilesSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        viewModel.refreshPermissionState()
    }

    val legacyPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val allGranted = results.values.all { it }
        if (allGranted) {
            viewModel.refreshPermissionState()
        } else {
            val activity = context.findActivity()
            val canShowRationale = activity != null && (
                ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                ) || ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                )
                )
            viewModel.markLegacyPermissionDenied(permanentlyDenied = !canShowRationale)
        }
    }

    fun launchStoragePermissionRequest() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val packageSpecific = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.fromParts("package", context.packageName, null),
            )
            val fallbackAllFiles = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
            val targetIntent = if (packageSpecific.resolveActivity(context.packageManager) != null) {
                packageSpecific
            } else {
                fallbackAllFiles
            }
            allFilesSettingsLauncher.launch(targetIntent)
        } else {
            legacyPermissionsLauncher.launch(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                ),
            )
        }
    }

    if (showRationaleDialog) {
        PermissionRationaleDialog(
            title = stringResource(R.string.junk_rationale_title),
            body = stringResource(R.string.junk_rationale_body),
            confirmText = stringResource(R.string.action_grant_access),
            onConfirm = {
                showRationaleDialog = false
                launchStoragePermissionRequest()
            },
            onDismiss = { showRationaleDialog = false },
        )
    }

    if (showConfirmDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmDeleteDialog = false },
            title = { Text(text = stringResource(R.string.junk_confirm_delete_title)) },
            text = {
                Text(
                    text = stringResource(
                        R.string.junk_confirm_delete_body,
                        state.selectedCount,
                        formatBytes(context, state.selectedBytes),
                    ),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDeleteDialog = false
                        viewModel.deleteSelected()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(text = stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDeleteDialog = false }) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            },
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            item {
                OutlinedButton(
                    onClick = onOpenAppCacheInspector,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(imageVector = Icons.Rounded.Storage, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.junk_open_cache_inspector))
                }
            }

            if (!state.hasStorageAccess) {
                item {
                    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.junk_permission_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    stringResource(R.string.junk_permission_body_all_files)
                                } else {
                                    stringResource(R.string.junk_permission_body_legacy)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (state.legacyPermissionPermanentlyDenied) {
                                Text(
                                    text = stringResource(R.string.junk_permission_denied_permanent),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                )
                                FilledTonalButton(
                                    onClick = { openAppInfoSettings(context, context.packageName) },
                                ) {
                                    Text(text = stringResource(R.string.action_open_settings))
                                }
                            } else {
                                Button(onClick = { showRationaleDialog = true }) {
                                    Icon(
                                        imageVector = Icons.Rounded.FolderOpen,
                                        contentDescription = null,
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(text = stringResource(R.string.action_grant_access))
                                }
                            }
                        }
                    }
                }
            } else {
                item {
                    val isScanning = state.scanState is JunkScanState.Scanning
                    if (isScanning) {
                        val scanning = state.scanState as JunkScanState.Scanning
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                            ),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.junk_scanning_found,
                                        scanning.itemsFound,
                                        formatBytes(context, scanning.bytesFound),
                                    ),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                LinearProgressIndicator(
                                    progress = { scanning.progress.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Text(
                                    text = scanning.currentPath,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                FilledTonalButton(
                                    onClick = viewModel::cancelScan,
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(imageVector = Icons.Rounded.Stop, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(text = stringResource(R.string.dashboard_stop_scan))
                                }
                            }
                        }
                    } else {
                        Button(
                            onClick = viewModel::startScan,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(imageVector = Icons.Rounded.CleaningServices, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(R.string.junk_scan_start))
                        }
                    }
                }
            }

            state.deleteReport?.let { report ->
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                        ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.junk_delete_result_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                text = stringResource(
                                    R.string.junk_delete_result_body,
                                    report.deletedCount,
                                    formatBytes(context, report.freedBytes),
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            if (report.failedItems.isNotEmpty()) {
                                Text(
                                    text = stringResource(
                                        R.string.junk_delete_result_failed,
                                        report.failedItems.size,
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(onClick = viewModel::startScan) {
                                    Text(text = stringResource(R.string.action_rescan))
                                }
                                TextButton(onClick = viewModel::dismissDeleteReport) {
                                    Text(text = stringResource(R.string.action_close))
                                }
                            }
                        }
                    }
                }
            }

            when (val scan = state.scanState) {
                JunkScanState.Idle -> if (state.hasStorageAccess && state.deleteReport == null) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            ),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.junk_idle_title),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = stringResource(R.string.junk_idle_body),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                is JunkScanState.Error -> {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                            ),
                        ) {
                            Text(
                                text = scan.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                }

                is JunkScanState.Result -> {
                    if (state.items.isEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                ),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.junk_empty_title),
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        text = stringResource(R.string.junk_empty_body),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    } else {
                        JunkCategory.entries.forEach { category ->
                            val categoryItems = state.items.filter { it.category == category }
                            if (categoryItems.isNotEmpty()) {
                                item(key = "cat_${category.name}") {
                                    JunkCategoryCard(
                                        category = category,
                                        items = categoryItems,
                                        expanded = expandedCategories[category] == true,
                                        onToggleExpand = {
                                            expandedCategories[category] =
                                                !(expandedCategories[category] ?: false)
                                        },
                                        onToggleCategorySelect = {
                                            viewModel.toggleCategorySelection(category)
                                        },
                                        onToggleItemSelect = viewModel::toggleItemSelection,
                                    )
                                }
                            }
                        }
                    }
                }

                is JunkScanState.Scanning -> Unit
            }
        }

        if (state.items.isNotEmpty()) {
            Surface(tonalElevation = 3.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(
                            R.string.junk_selected_summary,
                            state.selectedCount,
                            formatBytes(context, state.selectedBytes),
                        ),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Button(
                        onClick = { showConfirmDeleteDialog = true },
                        enabled = state.selectedCount > 0 && !state.isDeleting,
                    ) {
                        Icon(imageVector = Icons.Rounded.DeleteSweep, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.junk_clean_selected))
                    }
                }
            }
        }
    }
}

@Composable
private fun JunkCategoryCard(
    category: JunkCategory,
    items: List<JunkItem>,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onToggleCategorySelect: () -> Unit,
    onToggleItemSelect: (String) -> Unit,
) {
    val context = LocalContext.current
    val categoryTitle = when (category) {
        JunkCategory.OBSOLETE_APKS -> stringResource(R.string.junk_cat_obsolete_apks)
        JunkCategory.TEMP_LOG_BACKUP -> stringResource(R.string.junk_cat_temp_logs)
        JunkCategory.EMPTY_FOLDERS -> stringResource(R.string.junk_cat_empty_folders)
        JunkCategory.THUMBNAILS -> stringResource(R.string.junk_cat_thumbnails)
    }
    val totalBytes = items.sumOf { it.sizeBytes }
    val selectedCount = items.count { it.isSelected }
    val triState = when (selectedCount) {
        0 -> ToggleableState.Off
        items.size -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }

    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TriStateCheckbox(
                    state = triState,
                    onClick = onToggleCategorySelect,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = categoryTitle,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = stringResource(
                            R.string.junk_cat_summary,
                            items.size,
                            formatBytes(context, totalBytes),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onToggleExpand) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                    )
                }
            }

            if (expanded) {
                HorizontalDivider()
                items.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleItemSelect(item.path) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = item.isSelected,
                            onCheckedChange = { onToggleItemSelect(item.path) },
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = item.path,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            item.apkStatus?.let { status ->
                                val statusLabel = when (status) {
                                    ApkInstallStatus.INSTALLED_SAME_OR_OLDER ->
                                        stringResource(R.string.junk_apk_same_or_older)
                                    ApkInstallStatus.INSTALLED_NEWER_VERSION ->
                                        stringResource(R.string.junk_apk_newer)
                                    ApkInstallStatus.NOT_INSTALLED ->
                                        stringResource(R.string.junk_apk_not_installed)
                                }
                                AssistChip(
                                    onClick = {},
                                    label = { Text(text = statusLabel) },
                                )
                            }
                        }
                        if (item.sizeBytes > 0L) {
                            Text(
                                text = formatBytes(context, item.sizeBytes),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
