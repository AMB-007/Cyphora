package com.shieldguard.app.data.scanner

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class NotificationListenerSnapshot(
    val enabledPackages: Set<String> = emptySet(),
    val declaredPackages: Set<String> = emptySet(),
) {
    fun isDeclared(packageName: String): Boolean = packageName in declaredPackages
    fun isEnabled(packageName: String): Boolean = packageName in enabledPackages
}

/**
 * Detects packages declaring or actively granted [Manifest.permission.BIND_NOTIFICATION_LISTENER_SERVICE],
 * using lightweight [PackageManager.queryIntentServices] instead of dumping all package manifests over Binder.
 */
@Singleton
class NotificationListenerDetector @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun captureSnapshot(): NotificationListenerSnapshot {
        val enabled = runCatching {
            NotificationManagerCompat.getEnabledListenerPackages(context).toSet()
        }.getOrDefault(emptySet())

        val pm = context.packageManager
        val listenerIntent = Intent(NotificationListenerService.SERVICE_INTERFACE)
        @Suppress("DEPRECATION")
        val resolvedServices = runCatching {
            val flags = PackageManager.MATCH_DISABLED_COMPONENTS
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentServices(
                    listenerIntent,
                    PackageManager.ResolveInfoFlags.of(flags.toLong()),
                )
            } else {
                pm.queryIntentServices(listenerIntent, flags)
            }
        }.getOrDefault(emptyList())

        val declared = resolvedServices
            .mapNotNull { info ->
                val svc = info.serviceInfo ?: return@mapNotNull null
                if (svc.permission == Manifest.permission.BIND_NOTIFICATION_LISTENER_SERVICE) {
                    svc.packageName
                } else {
                    null
                }
            }
            .toSet()

        return NotificationListenerSnapshot(
            enabledPackages = enabled,
            declaredPackages = declared,
        )
    }

    fun declaresNotificationListener(pkgInfo: PackageInfo): Boolean =
        pkgInfo.services?.any { service ->
            service.permission == Manifest.permission.BIND_NOTIFICATION_LISTENER_SERVICE
        } == true
}
