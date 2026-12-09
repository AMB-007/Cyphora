package com.shieldguard.app.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.shieldguard.app.di.IoDispatcher
import com.shieldguard.app.domain.repository.PreferencesRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {

    @Inject
    lateinit var preferencesRepository: PreferencesRepository

    @Inject
    lateinit var workScheduler: WorkScheduler

    @Inject
    @IoDispatcher
    lateinit var ioDispatcher: CoroutineDispatcher

    override fun onReceive(context: Context?, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + ioDispatcher).launch {
            try {
                val prefs = preferencesRepository.observePreferences().first()
                if (prefs.scheduledScanEnabled) {
                    workScheduler.schedulePeriodicScan(prefs.scheduledInterval)
                }
                if (prefs.realTimeProtectionEnabled) {
                    workScheduler.startProtectionService()
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
