package com.shieldguard.app.ui.screens.cache

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.storage.StorageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.shieldguard.app.domain.model.AppCacheInfo
import com.shieldguard.app.ui.components.AppIconImage
import com.shieldguard.app.ui.components.PermissionRationaleDialog
import com.shieldguard.app.ui.components.formatBytes
import com.shieldguard.app.ui.components.openAppInfoSettings
import com.shieldguard.app.ui.theme.LocalCyphoraColors

@Composable
fun AppCacheScreen(
    viewModel: AppCacheViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val semantics = LocalCyphoraColors.current
    var showUsageRationale by rememberSaveable { mutableStateOf(false) }
    var showAllFilesRationale by rememberSaveable { mutableStateOf(false) }
    var beforeSystemPromptBytes by remember { mutableLongStateOf(0L) }

    val allFilesSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        viewModel.refresh()
    }

    val systemClearCacheLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        viewModel.onSystemCachePromptCompleted(
            beforeTotalBytes = beforeSystemPromptBytes,
            wasCanceled = result.resultCode == Activity.RESULT_CANCELED,
        )
    }

    val triggerQuickClear = remember(
        uiState.supportsSystemCachePrompt,
        uiState.hasStorageAccess,
        uiState.totalCacheBytes,
        systemClearCacheLauncher,
    ) {
        {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if (!uiState.hasStorageAccess) {
                    showAllFilesRationale = true
                } else {
                    beforeSystemPromptBytes = uiState.totalCacheBytes
                    val intent = Intent(StorageManager.ACTION_CLEAR_APP_CACHE)
                    runCatching { systemClearCacheLauncher.launch(intent) }
                }
            }
        }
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

    if (showAllFilesRationale) {
        PermissionRationaleDialog(
            title = stringResource(R.string.cache_all_files_rationale_title),
            body = stringResource(R.string.cache_all_files_rationale_body),
            confirmText = stringResource(R.string.action_grant_access),
            onConfirm = {
                showAllFilesRationale = false
                launchAllFilesSettings(context, allFilesSettingsLauncher)
            },
            onDismiss = { showAllFilesRationale = false },
        )
    }

    val showBottomBar = uiState.supportsSystemCachePrompt &&
        uiState.hasUsageAccess &&
        uiState.appCaches.isNotEmpty()

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 14.dp,
                bottom = if (showBottomBar) 96.dp else 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                QuickClearHeroCard(
                    supportsSystemCachePrompt = uiState.supportsSystemCachePrompt,
                    hasStorageAccess = uiState.hasStorageAccess,
                    totalCacheBytes = uiState.totalCacheBytes,
                    onFreeCaches = triggerQuickClear,
                )
            }

            uiState.systemPromptOutcome?.let { outcome ->
                item {
                    QuickClearOutcomeBanner(
                        outcome = outcome,
                        onDismiss = viewModel::dismissSystemPromptBanner,
                    )
                }
            }

            if (!uiState.hasUsageAccess) {
                item {
                    UsageAccessPromptCard(onGrantClick = { showUsageRationale = true })
                }
            } else {
                uiState.errorMessage?.let { errorMsg ->
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                        ) {
                            Text(
                                text = errorMsg,
                                modifier = Modifier.padding(14.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }

                if (uiState.isLoading) {
                    item {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            strokeCap = StrokeCap.Round,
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
                                text = "${stringResource(R.string.cache_total_header)}: ${formatBytes(context, uiState.totalCacheBytes)}",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            IconButton(onClick = viewModel::refresh) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = stringResource(R.string.action_rescan),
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
                        itemsIndexed(
                            items = uiState.appCaches,
                            key = { index, item -> "${index}_${item.packageName}" },
                        ) { _, app ->
                            AppCacheRowCard(
                                app = app,
                                onOpenAppInfo = { openAppInfoSettings(context, app.packageName) },
                            )
                        }
                    }
                }
            }
        }

        if (showBottomBar) {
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
                            R.string.cache_total_summary,
                            uiState.appCaches.size,
                            formatBytes(context, uiState.totalCacheBytes),
                        ),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Button(
                        onClick = triggerQuickClear,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CleaningServices,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                if (uiState.hasStorageAccess) R.string.cache_system_prompt_button
                                else R.string.cache_system_grant_and_free,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickClearHeroCard(
    supportsSystemCachePrompt: Boolean,
    hasStorageAccess: Boolean,
    totalCacheBytes: Long,
    onFreeCaches: () -> Unit,
) {
    val context = LocalContext.current
    val semantics = LocalCyphoraColors.current
    val isReady = supportsSystemCachePrompt && hasStorageAccess

    val badgeLabel = when {
        !supportsSystemCachePrompt -> stringResource(R.string.cache_status_unsupported)
        hasStorageAccess -> stringResource(R.string.cache_status_ready)
        else -> stringResource(R.string.cache_status_storage_needed)
    }

    val badgeContainerColor = when {
        isReady -> semantics.healthy.copy(alpha = 0.16f)
        supportsSystemCachePrompt -> semantics.attention.copy(alpha = 0.16f)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val badgeTextColor = when {
        isReady -> semantics.healthy
        supportsSystemCachePrompt -> semantics.attention
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CleaningServices,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.cache_system_prompt_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = badgeContainerColor,
                ) {
                    Text(
                        text = badgeLabel,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeTextColor,
                    )
                }
            }

            Text(
                text = stringResource(
                    if (supportsSystemCachePrompt) R.string.cache_system_prompt_desc
                    else R.string.cache_system_prompt_unsupported_desc,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (supportsSystemCachePrompt) {
                Button(
                    onClick = onFreeCaches,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CleaningServices,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    val buttonLabel = when {
                        !hasStorageAccess -> stringResource(R.string.cache_system_grant_and_free)
                        totalCacheBytes > 0L -> "${stringResource(R.string.cache_system_prompt_button)} (${formatBytes(context, totalCacheBytes)})"
                        else -> stringResource(R.string.cache_system_prompt_button)
                    }
                    Text(text = buttonLabel)
                }
            }
        }
    }
}

@Composable
private fun QuickClearOutcomeBanner(
    outcome: SystemCachePromptOutcome,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = if (!outcome.wasCanceled) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (!outcome.wasCanceled) {
                    stringResource(
                        R.string.cache_system_prompt_result,
                        formatBytes(context, outcome.freedBytes),
                    )
                } else {
                    stringResource(R.string.cache_system_prompt_canceled)
                },
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_close))
            }
        }
    }
}

@Composable
private fun UsageAccessPromptCard(
    onGrantClick: () -> Unit,
) {
    val semantics = LocalCyphoraColors.current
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
                onClick = onGrantClick,
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(text = stringResource(R.string.action_grant_access))
            }
        }
    }
}

@Composable
private fun AppCacheRowCard(
    app: AppCacheInfo,
    onOpenAppInfo: () -> Unit,
) {
    val context = LocalContext.current
    val semantics = LocalCyphoraColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenAppInfo),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, semantics.hairline),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AppIconImage(
                packageName = app.packageName,
                contentDescription = app.appLabel,
                size = 36.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.appLabel,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(
                        R.string.cache_row_subtitle,
                        formatBytes(context, app.cacheBytes),
                        formatBytes(context, app.appBytes + app.dataBytes),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onOpenAppInfo) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = stringResource(R.string.action_app_info),
                )
            }
        }
    }
}

private fun launchAllFilesSettings(
    context: Context,
    launcher: ActivityResultLauncher<Intent>,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    val packageSpecific = Intent(
        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
        Uri.fromParts("package", context.packageName, null),
    )
    val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
    val target = if (packageSpecific.resolveActivity(context.packageManager) != null) {
        packageSpecific
    } else {
        fallback
    }
    runCatching { launcher.launch(target) }
}
