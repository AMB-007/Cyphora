package com.shieldguard.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shieldguard.app.domain.repository.PreferencesRepository
import com.shieldguard.app.ui.navigation.CyphoraAppRoot
import com.shieldguard.app.ui.theme.CyphoraTheme
import com.shieldguard.app.worker.ShizukuCacheCleaner
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var preferencesRepository: PreferencesRepository

    @Inject
    lateinit var shizukuCacheCleaner: ShizukuCacheCleaner

    private val pendingApkUriFlow = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        shizukuCacheCleaner.ensureInitialized()
        handleIncomingIntent(intent)

        setContent {
            val prefs by preferencesRepository.observePreferences()
                .collectAsStateWithLifecycle(
                    initialValue = com.shieldguard.app.domain.model.SecurityPreferences(),
                )
            val pendingApkUri by pendingApkUriFlow.collectAsStateWithLifecycle()

            CyphoraTheme(dynamicColor = prefs.useDynamicColor) {
                CyphoraAppRoot(
                    pendingApkUri = pendingApkUri,
                    onConsumePendingApkUri = { pendingApkUriFlow.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        shizukuCacheCleaner.refreshStatus()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val uri = intent.data ?: return
            pendingApkUriFlow.value = uri.toString()
        }
    }
}
