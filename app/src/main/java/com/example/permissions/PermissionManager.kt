package com.example.permissions

import android.Manifest
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat

data class PermissionHealthItem(
    val id: String,
    val title: String,
    val rationale: String,
    val isGranted: Boolean,
    val fallbackNote: String
)

/**
 * JIT Permission Matrix + OEM Autostart / Battery Optimization / Special Access deep-link helper.
 * Never requests permissions in bulk at startup; surfaces exact status & degraded fallbacks honestly.
 */
object PermissionManager {

    fun isGranted(context: Context, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    fun isNotificationGranted(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            isGranted(context, Manifest.permission.POST_NOTIFICATIONS)
        } else true
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun canDrawOverlays(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun isDndPolicyGranted(context: Context): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        return nm.isNotificationPolicyAccessGranted
    }

    fun canScheduleExactAlarms(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
            am.canScheduleExactAlarms()
        } else true
    }

    @Suppress("DEPRECATION")
    fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(),
            context.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun nearbyRuntimePermissions(): Array<String> {
        val list = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            list += Manifest.permission.BLUETOOTH_SCAN
            list += Manifest.permission.BLUETOOTH_CONNECT
            list += Manifest.permission.BLUETOOTH_ADVERTISE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list += Manifest.permission.NEARBY_WIFI_DEVICES
        }
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) {
            list += Manifest.permission.ACCESS_FINE_LOCATION
        }
        return list.toTypedArray()
    }

    fun buildMatrix(context: Context): List<PermissionHealthItem> = listOf(
        PermissionHealthItem(
            id = "notifications",
            title = "Notifications (API 33+)",
            rationale = "Required for instant message, friend request, and incoming call alerts.",
            isGranted = isNotificationGranted(context),
            fallbackNote = "Degraded: messages only update while app is open."
        ),
        PermissionHealthItem(
            id = "microphone",
            title = "Microphone",
            rationale = "Requested JIT for voice notes and WebRTC voice/video calls.",
            isGranted = isGranted(context, Manifest.permission.RECORD_AUDIO),
            fallbackNote = "Degraded: text & media messaging remain fully functional."
        ),
        PermissionHealthItem(
            id = "camera",
            title = "Camera",
            rationale = "Requested JIT for WebRTC video calls and QR code scanning.",
            isGranted = isGranted(context, Manifest.permission.CAMERA),
            fallbackNote = "Degraded: audio calls and manual invite codes remain functional."
        ),
        PermissionHealthItem(
            id = "nearby",
            title = "Nearby (Bluetooth / Wi-Fi Direct)",
            rationale = "Requested JIT for NEXORA AIR offline peer discovery.",
            isGranted = nearbyRuntimePermissions().all { isGranted(context, it) },
            fallbackNote = "Degraded: offline nearby radar disabled; internet chats unaffected."
        ),
        PermissionHealthItem(
            id = "battery",
            title = "Unrestricted Battery",
            rationale = "Prevents OEM background killing of Realtime & WorkManager sync.",
            isGranted = isIgnoringBatteryOptimizations(context),
            fallbackNote = "Degraded: delivery may pause in aggressive Doze."
        ),
        PermissionHealthItem(
            id = "overlay",
            title = "Display Over Other Apps",
            rationale = "Optional for floating call bubble and quick reply overlay.",
            isGranted = canDrawOverlays(context),
            fallbackNote = "Degraded: standard notifications used instead."
        ),
        PermissionHealthItem(
            id = "dnd",
            title = "Do Not Disturb Policy Access",
            rationale = "Optional for NEXORA Smart DND mode.",
            isGranted = isDndPolicyGranted(context),
            fallbackNote = "Degraded: Smart DND toggle stays in-app only."
        ),
        PermissionHealthItem(
            id = "exact_alarm",
            title = "Exact Alarms (API 31+)",
            rationale = "Enables on-time scheduled messages.",
            isGranted = canScheduleExactAlarms(context),
            fallbackNote = "Degraded: scheduled messages deliver via 15-min WorkManager window."
        ),
        PermissionHealthItem(
            id = "usage",
            title = "Usage Access (Optional)",
            rationale = "Optional diagnostic telemetry for background delivery health.",
            isGranted = hasUsageAccess(context),
            fallbackNote = "Degraded: Net Guard uses ConnectivityManager metrics only."
        )
    )

    fun openBatteryOptimizationIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun openOverlaySettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun openDndPolicyIntent(): Intent =
        Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun openExactAlarmIntent(context: Context): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun openUsageAccessIntent(): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun openAppSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun prepareVpnIntent(context: Context): Intent? = VpnService.prepare(context)

    fun openShizukuInstallOrLaunchIntent(context: Context): Intent {
        val launch = context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
        return launch?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /**
     * Best-effort OEM Autostart intent lookup for Xiaomi, Honor/Huawei, Oppo, Vivo, Samsung.
     * Falls back safely to App Info if OEM component is absent.
     */
    fun openOemAutostartIntent(context: Context): Intent {
        val candidates = listOf(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            ComponentName("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            ComponentName("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity")
        )
        for (cn in candidates) {
            val intent = Intent().setComponent(cn).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (context.packageManager.resolveActivity(intent, 0) != null) {
                return intent
            }
        }
        return openAppSettingsIntent(context)
    }
}
