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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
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
import com.shieldguard.app.ui.theme.LocalCyphoraColors

@Composable
fun JunkCleanerScreen(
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
            JunkCategory.TEMP_LOG_BACKUP to false,
            JunkCategory.EMPTY_FOLDERS to false,
            JunkCategory.THUMBNAILS to false,
        )
    }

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

    val groupedByCategory = remember(state.items) {
        JunkCategory.entries.associateWith { cat ->
            state.items.filter { it.category == cat }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (!state.hasStorageAccess) {
                item(key = "storage_perm") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, LocalCyphoraColors.current.hairline),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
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
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text(text = stringResource(R.string.action_open_settings))
                                }
                            } else {
                                Button(
                                    onClick = { showRationaleDialog = true },
                                    shape = RoundedCornerShape(10.dp),
                                ) {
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
                item(key = "scan_cta") {
                    val isScanning = state.scanState is JunkScanState.Scanning
                    if (isScanning) {
                        val scanning = state.scanState as JunkScanState.Scanning
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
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
                                    strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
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
                                    shape = RoundedCornerShape(12.dp),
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
                            enabled = !state.isDeleting,
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(vertical = 13.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(imageVector = Icons.Rounded.CleaningServices, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.junk_scan_start),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            if (state.isDeleting) {
                item(key = "deleting_progress") {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.junk_deleting_progress, state.selectedCount),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                            )
                        }
                    }
                }
            }

            state.errorMessage?.let { errorMsg ->
                item(key = "delete_error") {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                        ),
                    ) {
                        Text(
                            text = errorMsg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }

            state.deleteReport?.let { report ->
                item(key = "delete_report") {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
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
                                FilledTonalButton(
                                    onClick = viewModel::startScan,
                                    shape = RoundedCornerShape(12.dp),
                                ) {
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
                    item(key = "idle_card") {
                        OutlinedCard(
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            colors = CardDefaults.outlinedCardColors(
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
                    item(key = "scan_error") {
                        Card(
                            shape = RoundedCornerShape(16.dp),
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
                        item(key = "empty_result") {
                            OutlinedCard(
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                colors = CardDefaults.outlinedCardColors(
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
                        // Visual proportional breakdown bar
                        item(key = "breakdown_bar") {
                            val totalBytes = state.items.sumOf { it.sizeBytes }.coerceAtLeast(1L)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                            ) {
                                val standardCategories = listOf(
                                    JunkCategory.OBSOLETE_APKS,
                                    JunkCategory.TEMP_LOG_BACKUP,
                                    JunkCategory.THUMBNAILS,
                                    JunkCategory.EMPTY_FOLDERS,
                                )
                                standardCategories.forEach { cat ->
                                    val catBytes = groupedByCategory[cat]?.sumOf { it.sizeBytes } ?: 0L
                                    val weight = (catBytes.toFloat() / totalBytes.toFloat())
                                    if (weight > 0.01f) {
                                        val segColor = when (cat) {
                                            JunkCategory.OBSOLETE_APKS -> MaterialTheme.colorScheme.primary
                                            JunkCategory.TEMP_LOG_BACKUP -> MaterialTheme.colorScheme.secondary
                                            JunkCategory.THUMBNAILS -> MaterialTheme.colorScheme.tertiary
                                            JunkCategory.EMPTY_FOLDERS -> MaterialTheme.colorScheme.outline
                                            else -> MaterialTheme.colorScheme.outlineVariant
                                        }
                                        Box(
                                            modifier = Modifier
                                                .weight(weight)
                                                .fillMaxHeight()
                                                .background(segColor),
                                        )
                                    }
                                }
                            }
                        }

                        // Flattened lazy category headers + lazy item rows (zero O(N) layout spikes)
                        listOf(
                            JunkCategory.OBSOLETE_APKS,
                            JunkCategory.TEMP_LOG_BACKUP,
                            JunkCategory.THUMBNAILS,
                            JunkCategory.EMPTY_FOLDERS,
                        ).forEach { category ->
                            val categoryItems = groupedByCategory[category].orEmpty()
                            if (categoryItems.isNotEmpty()) {
                                val isExpanded = expandedCategories[category] == true
                                item(key = "cat_header_${category.name}") {
                                    JunkCategoryHeaderCard(
                                        category = category,
                                        items = categoryItems,
                                        expanded = isExpanded,
                                        onToggleExpand = {
                                            expandedCategories[category] = !isExpanded
                                        },
                                        onToggleCategorySelect = {
                                            viewModel.toggleCategorySelection(category)
                                        },
                                    )
                                }
                                if (isExpanded) {
                                    items(
                                        items = categoryItems,
                                        key = { "${category.name}_${it.path}" },
                                    ) { item ->
                                        JunkItemRow(
                                            item = item,
                                            onToggle = { viewModel.toggleItemSelection(item.path) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                is JunkScanState.Scanning -> Unit
            }
        }

        if (state.items.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                tonalElevation = 4.dp,
            ) {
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
                        shape = RoundedCornerShape(14.dp),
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
private fun JunkCategoryHeaderCard(
    category: JunkCategory,
    items: List<JunkItem>,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onToggleCategorySelect: () -> Unit,
) {
    val context = LocalContext.current
    val categoryTitle = when (category) {
        JunkCategory.OBSOLETE_APKS -> stringResource(R.string.junk_cat_obsolete_apks)
        JunkCategory.TEMP_LOG_BACKUP -> stringResource(R.string.junk_cat_temp_logs)
        JunkCategory.EMPTY_FOLDERS -> stringResource(R.string.junk_cat_empty_folders)
        JunkCategory.THUMBNAILS -> stringResource(R.string.junk_cat_thumbnails)
        else -> category.name
    }
    val categoryIcon = when (category) {
        JunkCategory.OBSOLETE_APKS -> Icons.Rounded.Android
        JunkCategory.TEMP_LOG_BACKUP -> Icons.Rounded.Description
        JunkCategory.EMPTY_FOLDERS -> Icons.Rounded.FolderOff
        JunkCategory.THUMBNAILS -> Icons.Rounded.PhotoLibrary
        else -> Icons.Rounded.FolderOpen
    }
    val iconTint = when (category) {
        JunkCategory.OBSOLETE_APKS -> MaterialTheme.colorScheme.primary
        JunkCategory.TEMP_LOG_BACKUP -> MaterialTheme.colorScheme.secondary
        JunkCategory.EMPTY_FOLDERS -> MaterialTheme.colorScheme.tertiary
        JunkCategory.THUMBNAILS -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val totalBytes = items.sumOf { it.sizeBytes }
    val selectedCount = items.count { it.isSelected }
    val triState = when (selectedCount) {
        0 -> ToggleableState.Off
        items.size -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }

    OutlinedCard(
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleExpand),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TriStateCheckbox(
                state = triState,
                onClick = onToggleCategorySelect,
            )
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = iconTint.copy(alpha = 0.14f),
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = categoryIcon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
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
    }
}

@Composable
private fun JunkItemRow(
    item: JunkItem,
    onToggle: () -> Unit,
) {
    val context = LocalContext.current
    OutlinedCard(
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp)
            .clickable(onClick = onToggle),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = item.isSelected,
                onCheckedChange = { onToggle() },
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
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
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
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

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
