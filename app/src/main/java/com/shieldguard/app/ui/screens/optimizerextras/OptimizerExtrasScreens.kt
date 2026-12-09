package com.shieldguard.app.ui.screens.optimizerextras

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shieldguard.app.R
import com.shieldguard.app.domain.model.DeleteReport
import com.shieldguard.app.domain.model.DuplicateScanState
import com.shieldguard.app.domain.model.LargeFileKind
import com.shieldguard.app.domain.model.LargeFileScanState
import com.shieldguard.app.domain.model.MessengerCategory
import com.shieldguard.app.domain.model.MessengerMediaScanState
import com.shieldguard.app.ui.components.PermissionRationaleDialog
import com.shieldguard.app.ui.components.formatBytes
import com.shieldguard.app.ui.theme.LocalCyphoraColors

@Composable
fun DuplicateFinderScreen(
    snackbarHostState: SnackbarHostState,
    viewModel: OptimizerExtrasViewModel,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val semantics = LocalCyphoraColors.current
    var showConfirmDelete by remember { mutableStateOf(false) }

    SyncStorageAccessOnResume(onRefresh = { viewModel.refreshStorageBreakdown() })

    if (showConfirmDelete) {
        ConfirmDeleteDialog(
            count = uiState.selectedDuplicatePaths.size,
            sizeText = formatBytes(context, uiState.selectedDuplicateBytes),
            onConfirm = {
                showConfirmDelete = false
                viewModel.deleteSelectedDuplicates()
            },
            onDismiss = { showConfirmDelete = false },
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!uiState.hasStorageAccess) {
                item { StorageAccessPromptCard(onGranted = { viewModel.refreshStorageBreakdown() }) }
            } else {
                item {
                    ActionScanCard(
                        title = stringResource(R.string.dup_title),
                        subtitle = stringResource(R.string.dup_subtitle),
                        buttonText = stringResource(R.string.dup_scan_button),
                        isScanning = uiState.duplicateState is DuplicateScanState.Scanning,
                        onScan = viewModel::scanDuplicates,
                    )
                }

                uiState.lastDeleteReport?.let { report ->
                    item {
                        DeleteResultBanner(
                            report = report,
                            onRescan = viewModel::scanDuplicates,
                            onDismiss = viewModel::dismissDeleteReport,
                        )
                    }
                }

                when (val state = uiState.duplicateState) {
                    is DuplicateScanState.Scanning -> {
                        item {
                            ScanningStatusCard(
                                primary = stringResource(R.string.dup_scanning_progress, state.filesEvaluated),
                                secondary = state.currentPath,
                            )
                        }
                    }

                    is DuplicateScanState.Result -> {
                        if (state.groups.isEmpty()) {
                            item {
                                EmptyScanCard(
                                    icon = Icons.Outlined.FileCopy,
                                    title = stringResource(R.string.dup_empty_title),
                                    body = stringResource(R.string.dup_empty_body),
                                )
                            }
                        } else {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.dup_found_summary,
                                            state.groups.size,
                                            formatBytes(context, state.totalReclaimableBytes),
                                        ),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    TextButton(onClick = viewModel::selectAllRecommendedDuplicateCopies) {
                                        Text(text = stringResource(R.string.dup_select_copies))
                                    }
                                }
                            }

                            items(items = state.groups, key = { "${it.sha256}_${it.sizeBytes}" }) { group ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, semantics.hairline),
                                ) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = "${group.entries.size} copies · ${formatBytes(context, group.sizeBytes)} each",
                                                style = MaterialTheme.typography.titleSmall,
                                            )
                                            Text(
                                                text = group.sha256.take(10),
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        HorizontalDivider(color = semantics.hairline)
                                        group.entries.forEach { entry ->
                                            val checked = entry.path in uiState.selectedDuplicatePaths
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { viewModel.toggleDuplicateSelection(entry.path) }
                                                    .padding(vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Checkbox(
                                                    checked = checked,
                                                    onCheckedChange = { viewModel.toggleDuplicateSelection(entry.path) },
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    ) {
                                                        Text(
                                                            text = entry.name,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f, fill = false),
                                                        )
                                                        if (entry.isRecommendedKeep) {
                                                            Surface(
                                                                shape = RoundedCornerShape(4.dp),
                                                                color = semantics.healthy.copy(alpha = 0.14f),
                                                            ) {
                                                                Text(
                                                                    text = stringResource(R.string.dup_keep_badge),
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = semantics.healthy,
                                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                                )
                                                            }
                                                        }
                                                    }
                                                    Text(
                                                        text = entry.path,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    is DuplicateScanState.Error -> {
                        item { ErrorSurface(state.message) }
                    }

                    DuplicateScanState.Idle -> Unit
                }
            }
        }

        if (uiState.selectedDuplicatePaths.isNotEmpty() && !uiState.isDeleting) {
            BottomDeleteBar(
                selectedCount = uiState.selectedDuplicatePaths.size,
                selectedSizeText = formatBytes(context, uiState.selectedDuplicateBytes),
                onDelete = { showConfirmDelete = true },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
fun LargeFileExplorerScreen(
    snackbarHostState: SnackbarHostState,
    viewModel: OptimizerExtrasViewModel,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val semantics = LocalCyphoraColors.current
    var showConfirmDelete by remember { mutableStateOf(false) }

    SyncStorageAccessOnResume(onRefresh = { viewModel.refreshStorageBreakdown() })

    if (showConfirmDelete) {
        ConfirmDeleteDialog(
            count = uiState.selectedLargePaths.size,
            sizeText = formatBytes(context, uiState.selectedLargeBytes),
            onConfirm = {
                showConfirmDelete = false
                viewModel.deleteSelectedLargeFiles()
            },
            onDismiss = { showConfirmDelete = false },
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!uiState.hasStorageAccess) {
                item { StorageAccessPromptCard(onGranted = { viewModel.refreshStorageBreakdown() }) }
            } else {
                item {
                    ActionScanCard(
                        title = stringResource(R.string.large_title),
                        subtitle = stringResource(R.string.large_subtitle),
                        buttonText = stringResource(R.string.large_scan_button),
                        isScanning = uiState.largeFileState is LargeFileScanState.Scanning,
                        onScan = viewModel::scanLargeFiles,
                    )
                }

                uiState.lastDeleteReport?.let { report ->
                    item {
                        DeleteResultBanner(
                            report = report,
                            onRescan = viewModel::scanLargeFiles,
                            onDismiss = viewModel::dismissDeleteReport,
                        )
                    }
                }

                when (val state = uiState.largeFileState) {
                    is LargeFileScanState.Scanning -> {
                        item {
                            ScanningStatusCard(
                                primary = stringResource(R.string.large_scanning_progress, state.filesEvaluated),
                                secondary = state.currentPath,
                            )
                        }
                    }

                    is LargeFileScanState.Result -> {
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    FilterChip(
                                        selected = uiState.largeKindFilter == null,
                                        onClick = { viewModel.setLargeKindFilter(null) },
                                        label = { Text(stringResource(R.string.auditor_filter_all)) },
                                    )
                                }
                                listOf(
                                    LargeFileKind.VIDEO to R.string.large_kind_video,
                                    LargeFileKind.ARCHIVE_APK to R.string.large_kind_archive,
                                    LargeFileKind.DOCUMENT to R.string.large_kind_doc,
                                    LargeFileKind.AUDIO to R.string.large_kind_audio,
                                ).forEach { (kind, labelRes) ->
                                    item {
                                        FilterChip(
                                            selected = uiState.largeKindFilter == kind,
                                            onClick = { viewModel.setLargeKindFilter(kind) },
                                            label = { Text(stringResource(labelRes)) },
                                        )
                                    }
                                }
                            }
                        }

                        val filtered = state.items.filter {
                            uiState.largeKindFilter == null || it.kind == uiState.largeKindFilter
                        }

                        if (filtered.isEmpty()) {
                            item {
                                EmptyScanCard(
                                    icon = Icons.Outlined.FolderOpen,
                                    title = stringResource(R.string.large_empty_title),
                                    body = stringResource(R.string.large_empty_body),
                                )
                            }
                        } else {
                            items(items = filtered, key = { it.item.path }) { entry ->
                                val checked = entry.item.path in uiState.selectedLargePaths
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.toggleLargeSelection(entry.item.path) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, semantics.hairline),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = { viewModel.toggleLargeSelection(entry.item.path) },
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = entry.item.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = entry.folderDisplay,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Text(
                                            text = formatBytes(context, entry.item.sizeBytes),
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    is LargeFileScanState.Error -> {
                        item { ErrorSurface(state.message) }
                    }

                    LargeFileScanState.Idle -> Unit
                }
            }
        }

        if (uiState.selectedLargePaths.isNotEmpty() && !uiState.isDeleting) {
            BottomDeleteBar(
                selectedCount = uiState.selectedLargePaths.size,
                selectedSizeText = formatBytes(context, uiState.selectedLargeBytes),
                onDelete = { showConfirmDelete = true },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
fun MessengerCleanerScreen(
    snackbarHostState: SnackbarHostState,
    viewModel: OptimizerExtrasViewModel,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val semantics = LocalCyphoraColors.current
    var showConfirmDelete by remember { mutableStateOf(false) }

    SyncStorageAccessOnResume(onRefresh = { viewModel.refreshStorageBreakdown() })

    if (showConfirmDelete) {
        ConfirmDeleteDialog(
            count = uiState.selectedMessengerPaths.size,
            sizeText = formatBytes(context, uiState.selectedMessengerBytes),
            onConfirm = {
                showConfirmDelete = false
                viewModel.deleteSelectedMessengerMedia()
            },
            onDismiss = { showConfirmDelete = false },
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!uiState.hasStorageAccess) {
                item { StorageAccessPromptCard(onGranted = { viewModel.refreshStorageBreakdown() }) }
            } else {
                item {
                    ActionScanCard(
                        title = stringResource(R.string.msg_title),
                        subtitle = stringResource(R.string.msg_subtitle),
                        buttonText = stringResource(R.string.msg_scan_button),
                        isScanning = uiState.messengerState is MessengerMediaScanState.Scanning,
                        onScan = viewModel::scanMessengerMedia,
                    )
                }

                uiState.lastDeleteReport?.let { report ->
                    item {
                        DeleteResultBanner(
                            report = report,
                            onRescan = viewModel::scanMessengerMedia,
                            onDismiss = viewModel::dismissDeleteReport,
                        )
                    }
                }

                when (val state = uiState.messengerState) {
                    is MessengerMediaScanState.Scanning -> {
                        item {
                            ScanningStatusCard(
                                primary = stringResource(R.string.msg_scanning_progress, state.itemsFound),
                                secondary = state.currentPath,
                            )
                        }
                    }

                    is MessengerMediaScanState.Result -> {
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    FilterChip(
                                        selected = uiState.messengerFilter == null,
                                        onClick = { viewModel.setMessengerFilter(null) },
                                        label = { Text(stringResource(R.string.auditor_filter_all)) },
                                    )
                                }
                                MessengerCategory.entries.forEach { cat ->
                                    val count = state.items.count { it.category == cat }
                                    if (count > 0) {
                                        item {
                                            FilterChip(
                                                selected = uiState.messengerFilter == cat,
                                                onClick = { viewModel.setMessengerFilter(cat) },
                                                label = { Text("${messengerCategoryLabel(cat)} ($count)") },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        val filtered = state.items.filter {
                            uiState.messengerFilter == null || it.category == uiState.messengerFilter
                        }

                        if (filtered.isEmpty()) {
                            item {
                                EmptyScanCard(
                                    icon = Icons.Outlined.ChatBubbleOutline,
                                    title = stringResource(R.string.msg_empty_title),
                                    body = stringResource(R.string.msg_empty_body),
                                )
                            }
                        } else {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${filtered.size} files · ${formatBytes(context, filtered.sumOf { it.item.sizeBytes })}",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    TextButton(onClick = viewModel::toggleSelectVisibleMessengerItems) {
                                        Text(text = stringResource(R.string.cache_select_all))
                                    }
                                }
                            }

                            items(items = filtered, key = { it.item.path }) { entry ->
                                val checked = entry.item.path in uiState.selectedMessengerPaths
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.toggleMessengerSelection(entry.item.path) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, semantics.hairline),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = { viewModel.toggleMessengerSelection(entry.item.path) },
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = entry.item.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = messengerCategoryLabel(entry.category),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Text(
                                            text = formatBytes(context, entry.item.sizeBytes),
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    is MessengerMediaScanState.Error -> {
                        item { ErrorSurface(state.message) }
                    }

                    MessengerMediaScanState.Idle -> Unit
                }
            }
        }

        if (uiState.selectedMessengerPaths.isNotEmpty() && !uiState.isDeleting) {
            BottomDeleteBar(
                selectedCount = uiState.selectedMessengerPaths.size,
                selectedSizeText = formatBytes(context, uiState.selectedMessengerBytes),
                onDelete = { showConfirmDelete = true },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun messengerCategoryLabel(cat: MessengerCategory): String = when (cat) {
    MessengerCategory.WHATSAPP_VOICE -> stringResource(R.string.msg_cat_wa_voice)
    MessengerCategory.WHATSAPP_STATUSES -> stringResource(R.string.msg_cat_wa_status)
    MessengerCategory.WHATSAPP_SENT -> stringResource(R.string.msg_cat_wa_sent)
    MessengerCategory.WHATSAPP_MEDIA -> stringResource(R.string.msg_cat_wa_media)
    MessengerCategory.TELEGRAM_MEDIA -> stringResource(R.string.msg_cat_tg_media)
    MessengerCategory.TELEGRAM_DOCUMENTS -> stringResource(R.string.msg_cat_tg_docs)
}

@Composable
private fun SyncStorageAccessOnResume(onRefresh: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onRefresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

@Composable
private fun StorageAccessPromptCard(onGranted: () -> Unit) {
    val context = LocalContext.current
    val semantics = LocalCyphoraColors.current
    var showDisclosure by remember { mutableStateOf(false) }

    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { onGranted() }

    val allFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { onGranted() }

    if (showDisclosure) {
        PermissionRationaleDialog(
            title = stringResource(R.string.junk_rationale_title),
            body = stringResource(R.string.junk_rationale_body),
            confirmText = stringResource(R.string.action_grant_access),
            onConfirm = {
                showDisclosure = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:${context.packageName}"),
                    )
                    runCatching { allFilesLauncher.launch(intent) }
                        .onFailure {
                            allFilesLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                        }
                } else {
                    legacyPermissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE,
                        ),
                    )
                }
            },
            onDismiss = { showDisclosure = false },
        )
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, semantics.hairline),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.junk_permission_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) R.string.junk_permission_body_all_files
                    else R.string.junk_permission_body_legacy,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = { showDisclosure = true },
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(text = stringResource(R.string.action_grant_access))
            }
        }
    }
}

@Composable
private fun ActionScanCard(
    title: String,
    subtitle: String,
    buttonText: String,
    isScanning: Boolean,
    onScan: () -> Unit,
) {
    val semantics = LocalCyphoraColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, semantics.hairline),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onScan,
                enabled = !isScanning,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = buttonText)
            }
        }
    }
}

@Composable
private fun ScanningStatusCard(primary: String, secondary: String) {
    val semantics = LocalCyphoraColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, semantics.hairline),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = primary, style = MaterialTheme.typography.titleSmall)
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), strokeCap = StrokeCap.Round)
            if (secondary.isNotBlank()) {
                Text(
                    text = secondary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun EmptyScanCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
) {
    val semantics = LocalCyphoraColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, semantics.hairline),
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(26.dp), tint = semantics.healthy)
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ErrorSurface(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Composable
private fun DeleteResultBanner(
    report: DeleteReport,
    onRescan: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.junk_delete_result_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = stringResource(
                    R.string.junk_delete_result_body,
                    report.deletedCount,
                    formatBytes(context, report.freedBytes),
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onRescan) {
                    Text(text = stringResource(R.string.action_rescan))
                }
                TextButton(onClick = onDismiss) {
                    Text(text = stringResource(R.string.action_close))
                }
            }
        }
    }
}

@Composable
private fun BottomDeleteBar(
    selectedCount: Int,
    selectedSizeText: String,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantics = LocalCyphoraColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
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
                text = stringResource(R.string.junk_selected_summary, selectedCount, selectedSizeText),
                style = MaterialTheme.typography.titleSmall,
            )
            Button(
                onClick = onDelete,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            ) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.junk_clean_selected))
            }
        }
    }
}

@Composable
private fun ConfirmDeleteDialog(
    count: Int,
    sizeText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.junk_confirm_delete_title)) },
        text = { Text(text = stringResource(R.string.junk_confirm_delete_body, count, sizeText)) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            ) {
                Text(text = stringResource(R.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}
