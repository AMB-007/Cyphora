package com.shieldguard.app.data.scanner

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.InputMethodManager
import androidx.core.content.pm.PackageInfoCompat
import com.shieldguard.app.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class GrantedPermissionEntry(
    val permission: String,
    val isGranted: Boolean,
)

/**
 * Compat-normalized snapshot of an installed package used by [AppThreatEvaluator] and unit tests.
 */
data class InspectedPackageInfo(
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val versionCode: Long,
    val isSystemApp: Boolean,
    val baseApkPath: String?,
    val splitApkPaths: List<String>,
    val requestedPermissions: List<GrantedPermissionEntry>,
    val servicePermissions: List<String>,
    val hasAccessibilityServiceDeclared: Boolean,
    val isAccessibilityServiceEnabled: Boolean,
    val isOverlayOpAllowed: Boolean,
    val isOverlayGranted: Boolean,
    val hasLauncherActivity: Boolean,
    val isLauncherComponentDisabled: Boolean,
    val isKnownHeadlessLegit: Boolean,
    val installingPackageName: String?,
    val initiatingPackageName: String?,
    val originatingPackageName: String?,
    val isActiveDeviceAdmin: Boolean,
) {
    fun hasGrantedPermission(permission: String): Boolean =
        requestedPermissions.any { it.permission == permission && it.isGranted }

    fun hasRequestedPermission(permission: String): Boolean =
        requestedPermissions.any { it.permission == permission }
}

interface PackageInfoProvider {
    val selfPackageName: String
    suspend fun getInstalledPackages(): List<InspectedPackageInfo>
    suspend fun getPackage(packageName: String): InspectedPackageInfo?
}

@Singleton
class AndroidPackageInfoProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : PackageInfoProvider {

    override val selfPackageName: String
        get() = context.packageName

    override suspend fun getInstalledPackages(): List<InspectedPackageInfo> =
        withContext(ioDispatcher) {
            val pm = context.packageManager
            val env = captureSystemSnapshot(pm)
            val packages = getInstalledPackageInfosCompat(pm)
            packages.mapNotNull { pkgInfo ->
                runCatching { buildInspectedInfo(pm, pkgInfo, env) }.getOrNull()
            }
        }

    override suspend fun getPackage(packageName: String): InspectedPackageInfo? =
        withContext(ioDispatcher) {
            val pm = context.packageManager
            val pkgInfo = getPackageInfoCompat(pm, packageName) ?: return@withContext null
            val env = captureSystemSnapshot(pm)
            runCatching { buildInspectedInfo(pm, pkgInfo, env) }.getOrNull()
        }

    private data class SystemSnapshot(
        val enabledA11yPackages: Set<String>,
        val enabledLauncherPackages: Set<String>,
        val disabledLauncherPackages: Set<String>,
        val activeAdminPackages: Set<String>,
        val inputMethodPackages: Set<String>,
        val widgetProviderPackages: Set<String>,
    )

    private fun captureSystemSnapshot(pm: PackageManager): SystemSnapshot {
        val accessibilityManager =
            context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val enabledA11y = runCatching {
            accessibilityManager
                ?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                ?.mapNotNull { it.resolveInfo?.serviceInfo?.packageName }
                ?.toSet()
                .orEmpty()
        }.getOrDefault(emptySet())

        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val enabledLaunchers = runCatching {
            queryIntentActivitiesCompat(pm, launcherIntent, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .toSet()
        }.getOrDefault(emptySet())

        val allLauncherComponents = runCatching {
            queryIntentActivitiesCompat(pm, launcherIntent, PackageManager.MATCH_DISABLED_COMPONENTS)
        }.getOrDefault(emptyList())

        val disabledLaunchers = allLauncherComponents
            .filter { resolveInfo ->
                val activityInfo = resolveInfo.activityInfo ?: return@filter false
                val pkg = activityInfo.packageName
                if (pkg in enabledLaunchers) return@filter false
                val component = ComponentName(pkg, activityInfo.name)
                val setting = runCatching { pm.getComponentEnabledSetting(component) }
                    .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
                setting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
                    setting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER ||
                    !activityInfo.enabled
            }
            .mapNotNull { it.activityInfo?.packageName }
            .toSet()

        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val activeAdmins = runCatching {
            dpm?.activeAdmins?.map { it.packageName }?.toSet().orEmpty()
        }.getOrDefault(emptySet())

        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        val imePackages = runCatching {
            imm?.inputMethodList?.mapNotNull { it.packageName }?.toSet().orEmpty()
        }.getOrDefault(emptySet())

        val appWidgetManager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull()
        val widgetPackages = runCatching {
            appWidgetManager?.installedProviders?.mapNotNull { it.provider?.packageName }?.toSet().orEmpty()
        }.getOrDefault(emptySet())

        return SystemSnapshot(
            enabledA11yPackages = enabledA11y,
            enabledLauncherPackages = enabledLaunchers,
            disabledLauncherPackages = disabledLaunchers,
            activeAdminPackages = activeAdmins,
            inputMethodPackages = imePackages,
            widgetProviderPackages = widgetPackages,
        )
    }

    private fun buildInspectedInfo(
        pm: PackageManager,
        pkgInfo: PackageInfo,
        snapshot: SystemSnapshot,
    ): InspectedPackageInfo {
        val appInfo = pkgInfo.applicationInfo
        val packageName = pkgInfo.packageName
        val appLabel = appInfo?.let {
            runCatching { pm.getApplicationLabel(it).toString() }.getOrNull()
        } ?: packageName
        val isSystemApp = appInfo != null && (
            (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            )

        val reqPerms = pkgInfo.requestedPermissions.orEmpty()
        val reqFlags = pkgInfo.requestedPermissionsFlags
        val permEntries = reqPerms.mapIndexed { idx, perm ->
            val flag = reqFlags?.getOrNull(idx) ?: 0
            val granted = (flag and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
            GrantedPermissionEntry(permission = perm, isGranted = granted)
        }

        val servicePermissions = pkgInfo.services.orEmpty().mapNotNull { it.permission }
        val hasA11yDeclared = servicePermissions.any { it == Manifest.permission.BIND_ACCESSIBILITY_SERVICE }
        val isA11yEnabled = packageName in snapshot.enabledA11yPackages

        val overlayOpAllowed = isOverlayAppOpAllowed(appInfo?.uid, packageName)
        val manifestOverlayGranted = permEntries.any {
            it.permission == Manifest.permission.SYSTEM_ALERT_WINDOW && it.isGranted
        }

        val hasHeadlessService = servicePermissions.any { it in LEGITIMATE_HEADLESS_SERVICE_PERMISSIONS }
        val isKnownHeadlessLegit = packageName in snapshot.inputMethodPackages ||
            packageName in snapshot.widgetProviderPackages ||
            packageName in KNOWN_ACCESSIBILITY_HELPER_PACKAGES ||
            hasHeadlessService

        val installSource = getInstallSourceCompat(pm, packageName)

        return InspectedPackageInfo(
            packageName = packageName,
            appLabel = appLabel,
            versionName = pkgInfo.versionName ?: "unknown",
            versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo),
            isSystemApp = isSystemApp,
            baseApkPath = appInfo?.sourceDir,
            splitApkPaths = appInfo?.splitSourceDirs?.toList().orEmpty(),
            requestedPermissions = permEntries,
            servicePermissions = servicePermissions,
            hasAccessibilityServiceDeclared = hasA11yDeclared,
            isAccessibilityServiceEnabled = isA11yEnabled,
            isOverlayOpAllowed = overlayOpAllowed,
            isOverlayGranted = overlayOpAllowed || manifestOverlayGranted,
            hasLauncherActivity = packageName in snapshot.enabledLauncherPackages,
            isLauncherComponentDisabled = packageName in snapshot.disabledLauncherPackages,
            isKnownHeadlessLegit = isKnownHeadlessLegit,
            installingPackageName = installSource.installingPackageName,
            initiatingPackageName = installSource.initiatingPackageName,
            originatingPackageName = installSource.originatingPackageName,
            isActiveDeviceAdmin = packageName in snapshot.activeAdminPackages,
        )
    }

    private fun isOverlayAppOpAllowed(uid: Int?, packageName: String): Boolean {
        if (uid == null) return false
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        return runCatching {
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, uid, packageName)
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, uid, packageName)
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    private data class InstallSourceCompat(
        val installingPackageName: String?,
        val initiatingPackageName: String?,
        val originatingPackageName: String?,
    )

    private fun getInstallSourceCompat(pm: PackageManager, packageName: String): InstallSourceCompat {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val info = pm.getInstallSourceInfo(packageName)
                InstallSourceCompat(
                    installingPackageName = info.installingPackageName,
                    initiatingPackageName = info.initiatingPackageName,
                    originatingPackageName = info.originatingPackageName,
                )
            }.getOrDefault(InstallSourceCompat(null, null, null))
        } else {
            @Suppress("DEPRECATION")
            val installer = runCatching { pm.getInstallerPackageName(packageName) }.getOrNull()
            InstallSourceCompat(
                installingPackageName = installer,
                initiatingPackageName = installer,
                originatingPackageName = null,
            )
        }
    }

    private fun getInstalledPackageInfosCompat(pm: PackageManager): List<PackageInfo> {
        val basicInfos = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }
        }.getOrDefault(emptyList())

        return basicInfos.map { baseInfo ->
            val appInfo = baseInfo.applicationInfo
            val isSystem = appInfo != null && (
                (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                    (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                )
            if (isSystem) {
                baseInfo
            } else {
                getPackageInfoCompat(pm, baseInfo.packageName) ?: baseInfo
            }
        }
    }

    private fun getPackageInfoCompat(pm: PackageManager, packageName: String): PackageInfo? {
        val flags = PACKAGE_QUERY_FLAGS
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, flags)
            }
        }.getOrNull()
    }

    private fun queryIntentActivitiesCompat(
        pm: PackageManager,
        intent: Intent,
        flags: Int,
    ): List<ResolveInfo> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, flags)
        }
    }

    companion object {
        @Suppress("DEPRECATION")
        private const val PACKAGE_QUERY_FLAGS =
            PackageManager.GET_PERMISSIONS or
                PackageManager.GET_SERVICES

        /**
         * Headless system-bound service permissions that legitimately do not declare a launcher icon:
         * keyboards (IME), live wallpapers, autofill providers, print services, screensavers,
         * voice interaction assistants, and notification listeners.
         */
        private val LEGITIMATE_HEADLESS_SERVICE_PERMISSIONS = setOf(
            Manifest.permission.BIND_INPUT_METHOD,
            Manifest.permission.BIND_WALLPAPER,
            Manifest.permission.BIND_AUTOFILL_SERVICE,
            Manifest.permission.BIND_PRINT_SERVICE,
            Manifest.permission.BIND_DREAM_SERVICE,
            Manifest.permission.BIND_VOICE_INTERACTION,
            Manifest.permission.BIND_NOTIFICATION_LISTENER_SERVICE,
            Manifest.permission.BIND_DEVICE_ADMIN,
        )

        private val KNOWN_ACCESSIBILITY_HELPER_PACKAGES = setOf(
            "com.google.android.marvin.talkback",
            "com.google.android.apps.accessibility.voiceaccess",
            "com.google.android.apps.accessibility.switchaccess",
            "com.samsung.accessibility",
        )
    }
}
