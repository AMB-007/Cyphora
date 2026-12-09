package com.shieldguard.app.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.shieldguard.app.di.IoDispatcher
import com.shieldguard.app.domain.repository.WhitelistRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class ThreatNotificationActionReceiver : BroadcastReceiver() {

    @Inject
    lateinit var whitelistRepository: WhitelistRepository

    @Inject
    lateinit var notificationHelper: NotificationHelper

    @Inject
    @IoDispatcher
    lateinit var ioDispatcher: CoroutineDispatcher

    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action != ACTION_WHITELIST_PACKAGE) return
        val packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME) ?: return
        val appLabel = intent.getStringExtra(EXTRA_APP_LABEL) ?: packageName
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + ioDispatcher).launch {
            try {
                whitelistRepository.addToWhitelist(packageName, appLabel)
                if (notificationId != -1) {
                    notificationHelper.cancelNotification(notificationId)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_WHITELIST_PACKAGE = "com.shieldguard.app.ACTION_WHITELIST_PACKAGE"
        const val EXTRA_PACKAGE_NAME = "extra_package_name"
        const val EXTRA_APP_LABEL = "extra_app_label"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    }
}
