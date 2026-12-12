package com.example.security

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager

data class TrackedAppInfo(
    val packageName: String,
    val label: String
)

object AppUsageTracker {

    private val IGNORED_PACKAGES = setOf(
        "com.android.systemui",
        "android"
    )

    fun queryOpenedApps(
        context: Context,
        startTimeMs: Long,
        endTimeMs: Long
    ): List<String> {
        if (endTimeMs <= startTimeMs) return emptyList()
        if (!PermissionHelper.hasUsageStatsPermission(context)) return emptyList()

        val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyList()

        val events = runCatching {
            usageStatsManager.queryEvents(startTimeMs, endTimeMs)
        }.getOrNull() ?: return emptyList()

        val openedApps = mutableListOf<String>()
        val event = UsageEvents.Event()
        var lastPkg: String? = null

        @Suppress("DEPRECATION")
        val moveToForegroundCode = UsageEvents.Event.MOVE_TO_FOREGROUND

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == moveToForegroundCode) {
                val pkg = event.packageName ?: continue
                if (pkg == context.packageName || pkg in IGNORED_PACKAGES) continue
                if (pkg != lastPkg) {
                    openedApps.add(pkg)
                    lastPkg = pkg
                }
            }
        }
        return openedApps
    }

    fun resolveAppLabel(context: Context, packageName: String): TrackedAppInfo {
        val pm = context.packageManager
        val label = runCatching {
            val appInfo = pm.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
            pm.getApplicationLabel(appInfo).toString()
        }.getOrElse {
            packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }
        return TrackedAppInfo(packageName = packageName, label = label)
    }
}
