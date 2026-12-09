package com.shieldguard.app.data.scanner

import android.Manifest
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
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
 * which allows continuous reading of incoming OTPs, banking alerts, and messages.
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
        val installed = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_SERVICES.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(PackageManager.GET_SERVICES)
            }
        }.getOrDefault(emptyList())

        val declared = installed.mapNotNull { pkgInfo ->
            if (declaresNotificationListener(pkgInfo)) pkgInfo.packageName else null
        }.toSet()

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
