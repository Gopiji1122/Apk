package com.example.security

import android.Manifest
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.text.TextUtils
import androidx.core.content.ContextCompat
import com.example.R

data class PermissionChecklistState(
    val cameraGranted: Boolean = false,
    val deviceAdminGranted: Boolean = false,
    val usageAccessGranted: Boolean = false,
    val notificationsGranted: Boolean = false,
    val batteryOptimizationIgnored: Boolean = false,
    val fingerprintAccessibilityEnabled: Boolean = false
) {
    val grantedCount: Int
        get() = listOf(
            cameraGranted,
            deviceAdminGranted,
            usageAccessGranted,
            notificationsGranted,
            batteryOptimizationIgnored
        ).count { it }

    val totalCount: Int = 5
    val allGranted: Boolean get() = grantedCount == totalCount
}

object PermissionHelper {

    fun checkAll(context: Context): PermissionChecklistState = PermissionChecklistState(
        cameraGranted = hasCameraPermission(context),
        deviceAdminGranted = isDeviceAdminActive(context),
        usageAccessGranted = hasUsageStatsPermission(context),
        notificationsGranted = hasNotificationsPermission(context),
        batteryOptimizationIgnored = isIgnoringBatteryOptimizations(context),
        fingerprintAccessibilityEnabled = isFingerprintAccessibilityEnabled(context)
    )

    fun hasCameraPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    fun hasNotificationsPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    fun getDeviceAdminComponent(context: Context): ComponentName =
        ComponentName(context, GuardDeviceAdminReceiver::class.java)

    fun isDeviceAdminActive(context: Context): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return false
        return dpm.isAdminActive(getDeviceAdminComponent(context))
    }

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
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
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun isFingerprintAccessibilityEnabled(context: Context): Boolean {
        return runCatching {
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val targetShort = "${context.packageName}/${FingerprintAccessibilityService::class.java.name}"
            val targetCanonical = ComponentName(context, FingerprintAccessibilityService::class.java)
                .flattenToShortString()
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val entry = splitter.next()
                if (entry.equals(targetShort, ignoreCase = true) ||
                    entry.equals(targetCanonical, ignoreCase = true)
                ) {
                    return true
                }
            }
            false
        }.getOrDefault(false)
    }

    fun buildDeviceAdminIntent(context: Context): Intent =
        Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, getDeviceAdminComponent(context))
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                context.getString(R.string.device_admin_description)
            )
        }

    fun buildUsageAccessIntent(context: Context): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }

    @SuppressLint("BatteryLife")
    fun buildIgnoreBatteryOptimizationIntent(context: Context): Intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
        }

    fun buildAccessibilitySettingsIntent(): Intent =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)

    fun deactivateDeviceAdminAndUninstall(context: Context) {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val component = getDeviceAdminComponent(context)
        if (dpm != null && dpm.isAdminActive(component)) {
            runCatching { dpm.removeActiveAdmin(component) }
        }
        val uninstallIntent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(uninstallIntent) }
    }
}
