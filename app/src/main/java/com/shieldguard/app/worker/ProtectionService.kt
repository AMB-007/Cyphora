package com.shieldguard.app.worker

import android.app.Service
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.shieldguard.app.data.scanner.PackageInfoProvider
import com.shieldguard.app.di.IoDispatcher
import com.shieldguard.app.domain.repository.PreferencesRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineDispatcher
import javax.inject.Inject

/**
 * Foreground service hosting the dynamic [PackageAddedReceiver] for real-time app install scanning.
 */
@AndroidEntryPoint
class ProtectionService : Service() {

    @Inject
    lateinit var notificationHelper: NotificationHelper

    @Inject
    lateinit var preferencesRepository: PreferencesRepository

    @Inject
    lateinit var packageInfoProvider: PackageInfoProvider

    @Inject
    lateinit var workScheduler: WorkScheduler

    @Inject
    @IoDispatcher
    lateinit var ioDispatcher: CoroutineDispatcher

    private var packageAddedReceiver: PackageAddedReceiver? = null
    private var isReceiverRegistered = false

    override fun onCreate() {
        super.onCreate()
        val notification = notificationHelper.buildProtectionServiceNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NotificationHelper.PROTECTION_SERVICE_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(
                NotificationHelper.PROTECTION_SERVICE_NOTIFICATION_ID,
                notification,
            )
        }

        val receiver = PackageAddedReceiver(
            preferencesRepository = preferencesRepository,
            packageInfoProvider = packageInfoProvider,
            workScheduler = workScheduler,
            ioDispatcher = ioDispatcher,
        )
        val filter = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(
            this,
            receiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED,
        )
        packageAddedReceiver = receiver
        isReceiverRegistered = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        if (isReceiverRegistered) {
            packageAddedReceiver?.let { receiver ->
                runCatching { unregisterReceiver(receiver) }
            }
            isReceiverRegistered = false
            packageAddedReceiver = null
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
