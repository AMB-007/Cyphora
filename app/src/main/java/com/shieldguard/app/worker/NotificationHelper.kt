package com.shieldguard.app.worker

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.shieldguard.app.MainActivity
import com.shieldguard.app.R
import com.shieldguard.app.domain.model.ThreatFinding
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NotificationHelper @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun ensureChannelsCreated() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val protectionChannel = NotificationChannel(
            CHANNEL_REALTIME_PROTECTION,
            context.getString(R.string.channel_realtime_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.channel_realtime_description)
            setShowBadge(false)
        }

        val alertsChannel = NotificationChannel(
            CHANNEL_SCAN_ALERTS,
            context.getString(R.string.channel_alerts_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.channel_alerts_description)
        }

        manager.createNotificationChannel(protectionChannel)
        manager.createNotificationChannel(alertsChannel)
    }

    fun buildProtectionServiceNotification(): Notification {
        ensureChannelsCreated()
        val openAppIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(context, CHANNEL_REALTIME_PROTECTION)
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setContentTitle(context.getString(R.string.notification_protection_title))
            .setContentText(context.getString(R.string.notification_protection_body))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppIntent)
            .build()
    }

    fun postPackageThreatNotification(finding: ThreatFinding) {
        if (!canPostNotifications()) return
        ensureChannelsCreated()

        val notificationId = THREAT_NOTIFICATION_BASE_ID +
            (finding.packageName.hashCode() and 0x0FFF)

        val openAppIntent = PendingIntent.getActivity(
            context,
            notificationId,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val uninstallIntent = Intent(
            Intent.ACTION_DELETE,
            Uri.fromParts("package", finding.packageName, null),
        ).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val uninstallPendingIntent = PendingIntent.getActivity(
            context,
            notificationId + 10_000,
            uninstallIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val whitelistIntent = Intent(context, ThreatNotificationActionReceiver::class.java).apply {
            action = ThreatNotificationActionReceiver.ACTION_WHITELIST_PACKAGE
            putExtra(ThreatNotificationActionReceiver.EXTRA_PACKAGE_NAME, finding.packageName)
            putExtra(ThreatNotificationActionReceiver.EXTRA_APP_LABEL, finding.appLabel)
            putExtra(ThreatNotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val whitelistPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId + 20_000,
            whitelistIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val summary = finding.reasons.firstOrNull()
            ?: context.getString(R.string.notification_threat_fallback_body, finding.severity.name)

        val notification = NotificationCompat.Builder(context, CHANNEL_SCAN_ALERTS)
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setContentTitle(
                context.getString(
                    R.string.notification_threat_title,
                    finding.appLabel,
                    finding.severity.name,
                ),
            )
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .addAction(
                0,
                context.getString(R.string.action_uninstall),
                uninstallPendingIntent,
            )
            .addAction(
                0,
                context.getString(R.string.action_whitelist),
                whitelistPendingIntent,
            )
            .build()

        notifySafely(notificationId, notification)
    }

    fun postScheduledScanAlert(newFindingsCount: Int, topFindingLabel: String) {
        if (!canPostNotifications()) return
        ensureChannelsCreated()

        val openAppIntent = PendingIntent.getActivity(
            context,
            SCHEDULED_SCAN_NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val body = context.resources.getQuantityString(
            R.plurals.notification_scheduled_body,
            newFindingsCount,
            newFindingsCount,
            topFindingLabel,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_SCAN_ALERTS)
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setContentTitle(context.getString(R.string.notification_scheduled_title))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .build()

        notifySafely(SCHEDULED_SCAN_NOTIFICATION_ID, notification)
    }

    fun cancelNotification(notificationId: Int) {
        NotificationManagerCompat.from(context).cancel(notificationId)
    }

    fun postWirelessAdbPairingNotification(
        discoveredHost: String?,
        discoveredPort: Int?,
    ) {
        if (!canPostNotifications()) return
        ensureChannelsCreated()

        val remoteInput = RemoteInput.Builder(AdbPairingReceiver.EXTRA_PAIRING_CODE)
            .setLabel(context.getString(R.string.adb_notif_input_hint))
            .build()

        val replyIntent = Intent(context, AdbPairingReceiver::class.java).apply {
            action = AdbPairingReceiver.ACTION_SUBMIT_PAIRING_CODE
            if (!discoveredHost.isNullOrBlank()) {
                putExtra(AdbPairingReceiver.EXTRA_HOST, discoveredHost)
            }
            if (discoveredPort != null && discoveredPort > 0) {
                putExtra(AdbPairingReceiver.EXTRA_PORT, discoveredPort)
            }
        }
        val replyFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val replyPendingIntent = PendingIntent.getBroadcast(
            context,
            ADB_PAIRING_NOTIFICATION_ID,
            replyIntent,
            replyFlags,
        )

        val actionText = if (discoveredPort != null && discoveredPort > 0) {
            context.getString(R.string.adb_notif_enter_code_action)
        } else {
            context.getString(R.string.adb_notif_enter_code_waiting_action)
        }

        val replyAction = NotificationCompat.Action.Builder(
            R.drawable.ic_shield_notification,
            actionText,
            replyPendingIntent,
        )
            .addRemoteInput(remoteInput)
            .setAllowGeneratedReplies(false)
            .build()

        val title = if (discoveredPort != null && discoveredPort > 0) {
            context.getString(R.string.adb_notif_found_title, discoveredPort)
        } else {
            context.getString(R.string.adb_notif_searching_title)
        }
        val body = if (discoveredPort != null && discoveredPort > 0) {
            context.getString(R.string.adb_notif_found_body)
        } else {
            context.getString(R.string.adb_notif_searching_body)
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_SCAN_ALERTS)
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(replyAction)
            .build()

        notifySafely(ADB_PAIRING_NOTIFICATION_ID, notification)
    }

    fun postWirelessAdbPairingResultNotification(
        success: Boolean,
        message: String,
    ) {
        if (!canPostNotifications()) return
        ensureChannelsCreated()

        val openAppIntent = PendingIntent.getActivity(
            context,
            ADB_PAIRING_NOTIFICATION_ID + 1,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = if (success) {
            context.getString(R.string.adb_notif_pair_success_title)
        } else {
            context.getString(R.string.adb_notif_pair_failed_title)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_SCAN_ALERTS)
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setContentTitle(title)
            .setContentText(message)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openAppIntent)
            .build()

        notifySafely(ADB_PAIRING_NOTIFICATION_ID, notification)
    }

    fun cancelWirelessAdbPairingNotification() {
        cancelNotification(ADB_PAIRING_NOTIFICATION_ID)
    }

    fun canPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @Suppress("MissingPermission")
    private fun notifySafely(id: Int, notification: Notification) {
        if (!canPostNotifications()) return
        runCatching {
            NotificationManagerCompat.from(context).notify(id, notification)
        }
    }

    companion object {
        const val CHANNEL_REALTIME_PROTECTION = "cyphora_realtime_protection"
        const val CHANNEL_SCAN_ALERTS = "cyphora_scan_alerts"
        const val PROTECTION_SERVICE_NOTIFICATION_ID = 1001
        const val SCHEDULED_SCAN_NOTIFICATION_ID = 1002
        const val ADB_PAIRING_NOTIFICATION_ID = 1003
        const val THREAT_NOTIFICATION_BASE_ID = 2000
    }
}
