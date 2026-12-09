package com.shieldguard.app.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.shieldguard.app.R
import com.shieldguard.app.di.IoDispatcher
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Handles Wireless Debugging 6-digit pairing codes typed directly into Cyphora's notification
 * shade reply field while Android Settings -> "Pair device with pairing code" remains open.
 */
@AndroidEntryPoint
class AdbPairingReceiver : BroadcastReceiver() {

    @Inject
    lateinit var localAdbCacheCleaner: LocalAdbCacheCleaner

    @Inject
    lateinit var notificationHelper: NotificationHelper

    @Inject
    @IoDispatcher
    lateinit var ioDispatcher: CoroutineDispatcher

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_SUBMIT_PAIRING_CODE) return
        val remoteResults = RemoteInput.getResultsFromIntent(intent) ?: return
        val code = remoteResults.getCharSequence(EXTRA_PAIRING_CODE)?.toString().orEmpty()
        val hostExtra = intent.getStringExtra(EXTRA_HOST)
        val portExtra = intent.getIntExtra(EXTRA_PORT, -1).takeIf { it > 0 }

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + ioDispatcher).launch {
            try {
                val res = localAdbCacheCleaner.pairWithCode(
                    pairingCode = code,
                    overrideHost = hostExtra,
                    overridePort = portExtra,
                )
                res.fold(
                    onSuccess = {
                        notificationHelper.postWirelessAdbPairingResultNotification(
                            success = true,
                            message = context.getString(R.string.adb_notif_pair_success_body),
                        )
                    },
                    onFailure = { err ->
                        notificationHelper.postWirelessAdbPairingResultNotification(
                            success = false,
                            message = err.message ?: context.getString(R.string.adb_notif_pair_failed_body),
                        )
                    },
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_SUBMIT_PAIRING_CODE = "com.shieldguard.app.ACTION_SUBMIT_ADB_PAIRING_CODE"
        const val EXTRA_PAIRING_CODE = "extra_adb_pairing_code"
        const val EXTRA_HOST = "extra_adb_host"
        const val EXTRA_PORT = "extra_adb_port"
    }
}
