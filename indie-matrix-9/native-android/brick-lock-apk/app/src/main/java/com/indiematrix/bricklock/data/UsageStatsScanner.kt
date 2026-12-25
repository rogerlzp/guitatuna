package com.indiematrix.bricklock.data

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import java.util.Calendar

data class ScannedAppItem(
    val packageName: String,
    val appName: String,
    val category: String,
    val emoji: String,
    val todayMinutes: Int,
    val isInstalledOnDevice: Boolean,
    val isBlocked: Boolean,
    val isDemoUsage: Boolean
)

data class UsageScanResult(
    val hasUsagePermission: Boolean,
    val isUsingDemoRanking: Boolean,
    val totalTodayScreenMinutes: Int,
    val installedCount: Int,
    val apps: List<ScannedAppItem>
)

object UsageStatsScanner {

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        if (mode == AppOpsManager.MODE_ALLOWED) return true
        if (mode == AppOpsManager.MODE_DEFAULT) {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return false
            val now = System.currentTimeMillis()
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 86_400_000L * 3, now)
            return !stats.isNullOrEmpty()
        }
        return false
    }

    fun openUsageAccessSettings(context: Context) {
        val specific = Intent(
            Settings.ACTION_USAGE_ACCESS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val generic = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(specific) }
            .onFailure { runCatching { context.startActivity(generic) } }
    }

    fun resolveDefaultLauncherPackages(context: Context): Set<String> {
        val pm = context.packageManager
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val infos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(homeIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(homeIntent, 0)
        }
        return infos.mapNotNull { it.activityInfo?.packageName }.toSet()
    }

    fun resolveAppLabel(context: Context, packageName: String): String {
        val preset = BrickLockRepository.PRESET_BLACKHOLE_CATALOG.firstOrNull { it.packageName == packageName }
        val pm = context.packageManager
        val installedName = runCatching {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            pm.getApplicationLabel(appInfo).toString()
        }.getOrNull()
        return installedName?.takeIf { it.isNotBlank() } ?: preset?.displayName ?: packageName
    }

    fun scanAppsAndTodayUsage(context: Context, blockedPackages: Set<String>): UsageScanResult {
        val hasPerm = hasUsageStatsPermission(context)
        val pm = context.packageManager
        val homePackages = resolveDefaultLauncherPackages(context)
        val selfPkg = context.packageName

        // 1. 扫描本机所有桌面可启动的真实安装应用
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, 0)
        }

        val installedMap = linkedMapOf<String, String>()
        for (ri in resolveInfos) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == selfPkg || pkg in homePackages || pkg == "com.android.settings") continue
            if (!installedMap.containsKey(pkg)) {
                val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
                installedMap[pkg] = label.ifBlank { pkg }
            }
        }

        // 2. 读取今日 00:00 至今的真实 UsageStatsManager 前台分钟数
        val realUsageMinutesMap = mutableMapOf<String, Int>()
        if (hasPerm) {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            if (usm != null) {
                val cal = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val startOfDay = cal.timeInMillis
                val now = System.currentTimeMillis()
                val aggregated = runCatching {
                    usm.queryAndAggregateUsageStats(startOfDay, now)
                }.getOrNull().orEmpty()

                for ((pkg, usage) in aggregated) {
                    val minutes = (usage.totalTimeInForeground / 60_000L).toInt()
                    if (minutes > 0) {
                        realUsageMinutesMap[pkg] = minutes
                    }
                }
            }
        }

        val presetByPkg = BrickLockRepository.PRESET_BLACKHOLE_CATALOG.associateBy { it.packageName }
        val useDemoFallback = !hasPerm

        val mergedList = mutableListOf<ScannedAppItem>()
        val seenPackages = mutableSetOf<String>()

        // 先合并本机已安装的真实应用
        for ((pkg, label) in installedMap) {
            seenPackages.add(pkg)
            val preset = presetByPkg[pkg]
            val minutes = if (!useDemoFallback) {
                realUsageMinutesMap[pkg] ?: 0
            } else {
                preset?.demoDailyMinutes ?: 8
            }
            mergedList.add(
                ScannedAppItem(
                    packageName = pkg,
                    appName = label,
                    category = preset?.category ?: "本机已装应用",
                    emoji = preset?.emoji ?: "APP",
                    todayMinutes = minutes,
                    isInstalledOnDevice = true,
                    isBlocked = pkg in blockedPackages,
                    isDemoUsage = useDemoFallback
                )
            )
        }

        // 补充预置高频短视频/游戏黑名单（即便测试机未安装也可预先勾选封锁 & 展示排行兜底）
        for (preset in BrickLockRepository.PRESET_BLACKHOLE_CATALOG) {
            if (preset.packageName in seenPackages) continue
            val minutes = if (!useDemoFallback) {
                realUsageMinutesMap[preset.packageName] ?: 0
            } else {
                preset.demoDailyMinutes
            }
            mergedList.add(
                ScannedAppItem(
                    packageName = preset.packageName,
                    appName = preset.displayName,
                    category = "${preset.category} · 预置黑洞库",
                    emoji = preset.emoji,
                    todayMinutes = minutes,
                    isInstalledOnDevice = false,
                    isBlocked = preset.packageName in blockedPackages,
                    isDemoUsage = useDemoFallback
                )
            )
        }

        val sorted = mergedList.sortedWith(
            compareByDescending<ScannedAppItem> { it.todayMinutes }
                .thenByDescending { it.isInstalledOnDevice }
                .thenByDescending { it.isBlocked }
                .thenBy { it.appName }
        )

        val totalMinutes = if (!useDemoFallback) {
            realUsageMinutesMap.values.sum()
        } else {
            BrickLockRepository.PRESET_BLACKHOLE_CATALOG.sumOf { it.demoDailyMinutes }
        }

        return UsageScanResult(
            hasUsagePermission = hasPerm,
            isUsingDemoRanking = useDemoFallback,
            totalTodayScreenMinutes = totalMinutes,
            installedCount = installedMap.size,
            apps = sorted
        )
    }
}
