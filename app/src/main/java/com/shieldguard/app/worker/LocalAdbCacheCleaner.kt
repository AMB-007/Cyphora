package com.shieldguard.app.worker

import android.content.Context
import android.os.Build
import com.shieldguard.app.data.scanner.CacheStatsProvider
import com.shieldguard.app.di.IoDispatcher
import com.shieldguard.app.domain.model.AdbCacheCleanResult
import com.shieldguard.app.domain.model.LocalAdbStatus
import com.shieldguard.app.domain.repository.PreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.AdbAuthenticationFailedException
import io.github.muntashirakon.adb.AdbPairingRequiredException
import io.github.muntashirakon.adb.LocalServices
import io.github.muntashirakon.adb.android.AdbMdns
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.security.PrivateKey
import java.security.cert.Certificate
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

/**
 * Self-contained on-device Wireless Debugging client backed by TLS 1.3 + SPAKE2+ (`libadb-android`).
 * Replaces the need to install an external Shizuku manager app while staying strictly on local
 * device addresses (`isLoopbackAddress || isSiteLocalAddress`).
 */
@Singleton
class LocalAdbCacheCleaner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val keyStoreManager: AdbKeyStoreManager,
    private val preferencesRepository: PreferencesRepository,
    private val cacheStatsProvider: CacheStatsProvider,
    private val notificationHelper: NotificationHelper,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private val _status = MutableStateFlow<LocalAdbStatus>(
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            LocalAdbStatus.UnsupportedApi
        } else {
            LocalAdbStatus.NeedsPairing
        },
    )
    val status: StateFlow<LocalAdbStatus> = _status.asStateFlow()

    @Volatile
    private var pairingMdns: AdbMdns? = null

    @Volatile
    private var discoveredPairingHost: String? = null

    @Volatile
    private var discoveredPairingPort: Int? = null

    private val adbConnectionManager: AbsAdbConnectionManager by lazy {
        object : AbsAdbConnectionManager() {
            override fun getPrivateKey(): PrivateKey =
                keyStoreManager.getOrCreateIdentity().privateKey

            override fun getCertificate(): Certificate =
                keyStoreManager.getOrCreateIdentity().certificate

            override fun getDeviceName(): String = "Cyphora"

            override fun close() {
                runCatching { disconnect() }
            }
        }.apply {
            setApi(Build.VERSION.SDK_INT)
            setTimeout(7L, TimeUnit.SECONDS)
            setThrowOnUnauthorised(true)
        }
    }

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            scope.launch {
                refreshStatus()
            }
        }
    }

    suspend fun refreshStatus() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            _status.value = LocalAdbStatus.UnsupportedApi
            return
        }
        val current = _status.value
        if (current is LocalAdbStatus.PairingListening) return

        val paired = preferencesRepository.observePreferences().first().localAdbPaired
        _status.value = if (paired) LocalAdbStatus.PairedReady else LocalAdbStatus.NeedsPairing
    }

    fun startPairingSession(postShadeNotification: Boolean = true) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            _status.value = LocalAdbStatus.UnsupportedApi
            return
        }
        stopPairingDiscoveryOnly()

        discoveredPairingHost = null
        discoveredPairingPort = null
        _status.value = LocalAdbStatus.PairingListening(null, null)

        if (postShadeNotification) {
            notificationHelper.postWirelessAdbPairingNotification(null, null)
        }

        val mdns = AdbMdns(
            context,
            AdbMdns.SERVICE_TYPE_TLS_PAIRING,
        ) { inetAddress, port ->
            if (inetAddress != null && port > 0 && isAllowedLocalAddress(inetAddress)) {
                val host = inetAddress.hostAddress
                discoveredPairingHost = host
                discoveredPairingPort = port
                _status.value = LocalAdbStatus.PairingListening(host, port)
                if (postShadeNotification) {
                    notificationHelper.postWirelessAdbPairingNotification(host, port)
                }
            }
        }
        pairingMdns = mdns
        runCatching { mdns.start() }
    }

    fun stopPairingSession(cancelNotification: Boolean = true) {
        stopPairingDiscoveryOnly()
        if (cancelNotification) {
            notificationHelper.cancelWirelessAdbPairingNotification()
        }
        scope.launch {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                _status.value = LocalAdbStatus.UnsupportedApi
            } else {
                val paired = preferencesRepository.observePreferences().first().localAdbPaired
                _status.value = if (paired) LocalAdbStatus.PairedReady else LocalAdbStatus.NeedsPairing
            }
        }
    }

    suspend fun pairWithCode(
        pairingCode: String,
        overrideHost: String? = null,
        overridePort: Int? = null,
    ): Result<Unit> = withContext(ioDispatcher) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return@withContext Result.failure(
                IllegalStateException("Wireless Debugging pairing requires Android 11 or newer."),
            )
        }
        val cleanCode = pairingCode.trim()
        if (!isValidPairingCode(cleanCode)) {
            return@withContext Result.failure(
                IllegalArgumentException("Enter the 6-digit Wireless Debugging pairing code."),
            )
        }

        val targetPort = overridePort ?: discoveredPairingPort
        if (targetPort == null || targetPort !in 1..65535) {
            return@withContext Result.failure(
                IllegalStateException(
                    "Pairing port not detected yet. Keep Android's 'Pair device with pairing code' dialog open or enter the port number manually.",
                ),
            )
        }

        val targetHost = (overrideHost?.takeIf { it.isNotBlank() }
            ?: discoveredPairingHost
            ?: LOOPBACK_IPV4)

        val resolvedAddr = runCatching { InetAddress.getByName(targetHost) }.getOrNull()
        if (resolvedAddr == null || !isAllowedLocalAddress(resolvedAddr)) {
            return@withContext Result.failure(
                SecurityException("Refused non-local ADB host: $targetHost"),
            )
        }

        runCatching {
            val paired = adbConnectionManager.pair(targetHost, targetPort, cleanCode)
            check(paired) { "Pairing was rejected by adbd. Check the 6-digit code and port." }
            preferencesRepository.setLocalAdbPaired(true)
            stopPairingDiscoveryOnly()
            notificationHelper.cancelWirelessAdbPairingNotification()
            _status.value = LocalAdbStatus.PairedReady
        }
    }

    suspend fun clearAllAppCachesInstant(): AdbCacheCleanResult = withContext(ioDispatcher) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return@withContext AdbCacheCleanResult(
                success = false,
                freedBytes = 0L,
                appsRemainingWithCache = 0,
                message = "Built-in Wireless ADB requires Android 11 or newer.",
            )
        }

        val beforeApps = cacheStatsProvider.queryAppCaches()
        val beforeTotal = beforeApps.sumOf { it.cacheBytes }

        try {
            if (!adbConnectionManager.isConnected) {
                val connected = adbConnectionManager.connectTls(context, CONNECT_TIMEOUT_MS)
                if (!connected) {
                    return@withContext AdbCacheCleanResult(
                        success = false,
                        freedBytes = 0L,
                        appsRemainingWithCache = beforeApps.size,
                        message = "Could not connect to local Wireless Debugging. Make sure Wireless Debugging is turned ON in Developer Options.",
                    )
                }
            }

            adbConnectionManager.openStream(
                LocalServices.SHELL,
                "pm",
                "trim-caches",
                TRIM_TARGET_BYTES_STRING,
            ).use { stream ->
                stream.openInputStream().use { input ->
                    val buf = ByteArray(1024)
                    val out = ByteArrayOutputStream()
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buf)
                        if (read <= 0) break
                        out.write(buf, 0, read)
                    }
                }
            }

            delay(500L)
            val afterApps = cacheStatsProvider.queryAppCaches()
            val afterTotal = afterApps.sumOf { it.cacheBytes }
            val freed = (beforeTotal - afterTotal).coerceAtLeast(0L)

            AdbCacheCleanResult(
                success = true,
                freedBytes = freed,
                appsRemainingWithCache = afterApps.size,
                message = "Cleared app caches across device via built-in Wireless ADB.",
            )
        } catch (pairingErr: AdbPairingRequiredException) {
            preferencesRepository.setLocalAdbPaired(false)
            _status.value = LocalAdbStatus.NeedsPairing
            AdbCacheCleanResult(
                success = false,
                freedBytes = 0L,
                appsRemainingWithCache = beforeApps.size,
                message = pairingErr.message ?: "Device pairing was reset. Pair once with Wireless Debugging.",
                needsRePairing = true,
            )
        } catch (authErr: AdbAuthenticationFailedException) {
            preferencesRepository.setLocalAdbPaired(false)
            _status.value = LocalAdbStatus.NeedsPairing
            AdbCacheCleanResult(
                success = false,
                freedBytes = 0L,
                appsRemainingWithCache = beforeApps.size,
                message = authErr.message ?: "ADB TLS authorization failed. Re-pair with Wireless Debugging.",
                needsRePairing = true,
            )
        } catch (t: Throwable) {
            AdbCacheCleanResult(
                success = false,
                freedBytes = 0L,
                appsRemainingWithCache = beforeApps.size,
                message = t.message
                    ?: "Ensure Wireless Debugging is toggled ON in Developer Options.",
            )
        }
    }

    suspend fun unpair() = withContext(ioDispatcher) {
        stopPairingDiscoveryOnly()
        notificationHelper.cancelWirelessAdbPairingNotification()
        runCatching { adbConnectionManager.disconnect() }
        keyStoreManager.resetIdentity()
        preferencesRepository.setLocalAdbPaired(false)
        _status.value = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            LocalAdbStatus.UnsupportedApi
        } else {
            LocalAdbStatus.NeedsPairing
        }
    }

    private fun stopPairingDiscoveryOnly() {
        pairingMdns?.let { active ->
            runCatching { active.stop() }
        }
        pairingMdns = null
    }

    companion object {
        private const val LOOPBACK_IPV4 = "127.0.0.1"
        private const val CONNECT_TIMEOUT_MS = 7_500L
        private const val TRIM_TARGET_BYTES_STRING = "10995116277760"

        fun isValidPairingCode(raw: String): Boolean {
            val trimmed = raw.trim()
            return trimmed.length == 6 && trimmed.all { it.isDigit() }
        }

        fun isAllowedLocalAddress(address: InetAddress): Boolean =
            address.isLoopbackAddress || address.isSiteLocalAddress
    }
}
