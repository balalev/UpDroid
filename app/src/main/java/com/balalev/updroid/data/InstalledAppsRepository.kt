package com.balalev.updroid.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import com.balalev.updroid.domain.model.InstalledApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class InstalledAppsRepository(private val context: Context) {

    suspend fun getInstalledApps(includeSystemApps: Boolean): List<InstalledApp> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }

            packages.mapNotNull { pkgInfo ->
                val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                    (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0

                if (!includeSystemApps && isSystem) return@mapNotNull null

                val label = runCatching {
                    pm.getApplicationLabel(appInfo).toString()
                }.getOrDefault(pkgInfo.packageName)

                val installer = runCatching {
                    pm.getInstallSourceInfo(pkgInfo.packageName).installingPackageName
                }.getOrNull()

                InstalledApp(
                    packageName = pkgInfo.packageName,
                    name = label,
                    versionName = pkgInfo.versionName ?: "0",
                    versionCode = pkgInfo.longVersionCode,
                    isSystemApp = isSystem,
                    installerPackage = installer,
                    lastUpdateTime = pkgInfo.lastUpdateTime
                )
            }.sortedBy { it.name.lowercase() }
        }

    fun getDeviceAbis(): List<String> = Build.SUPPORTED_ABIS.toList()
}
