package com.vincelayte.kidshield.admin

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.os.Build
import android.os.UserManager
import android.util.Log

/** Device Admin / Device Owner helpers (FR-13, FR-17). */
object DeviceOwner {
    private const val TAG = "KidShield"

    private fun dpm(context: Context) = context.getSystemService(DevicePolicyManager::class.java)

    fun isAdminActive(context: Context) = dpm(context).isAdminActive(AdminReceiver.component(context))

    fun isDeviceOwner(context: Context) = dpm(context).isDeviceOwnerApp(context.packageName)

    /** Maximum lock when KidShield is Device Owner (set via `dpm set-device-owner`). */
    fun applyIfOwner(context: Context) {
        if (!isDeviceOwner(context)) return
        val dpm = dpm(context)
        val admin = AdminReceiver.component(context)
        val pkg = context.packageName
        runCatching { dpm.setUninstallBlocked(admin, pkg, true) }.onFailure { Log.w(TAG, "setUninstallBlocked", it) }
        // lockdown=false: KidShield routes only DNS, and lockdown blocks all non-VPN traffic.
        runCatching { dpm.setAlwaysOnVpnPackage(admin, pkg, false) }.onFailure { Log.w(TAG, "setAlwaysOnVpnPackage", it) }
        runCatching { dpm.addUserRestriction(admin, UserManager.DISALLOW_CONFIG_VPN) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { dpm.addUserRestriction(admin, UserManager.DISALLOW_CONFIG_PRIVATE_DNS) }
        }
        // Disables "Force stop" and "Clear data" for KidShield. HyperOS ignores the plain
        // device-admin protection, and a force stop turns filtering off until the app is reopened.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { dpm.setUserControlDisabledPackages(admin, listOf(pkg)) }
                .onFailure { Log.w(TAG, "setUserControlDisabledPackages", it) }
        }
    }

    /**
     * Parent-initiated removal: undoes every lock so the app can be uninstalled.
     * Device Owner status is cleared last (it can't be re-set without ADB).
     */
    @Suppress("DEPRECATION") // clearDeviceOwnerApp: the only way for a DO to release itself
    fun releaseAll(context: Context) {
        val dpm = dpm(context)
        val admin = AdminReceiver.component(context)
        val pkg = context.packageName
        if (isDeviceOwner(context)) {
            runCatching { dpm.setUninstallBlocked(admin, pkg, false) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching { dpm.setUserControlDisabledPackages(admin, emptyList()) }
            }
            runCatching { dpm.setAlwaysOnVpnPackage(admin, null, false) }
            runCatching { dpm.clearUserRestriction(admin, UserManager.DISALLOW_CONFIG_VPN) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching { dpm.clearUserRestriction(admin, UserManager.DISALLOW_CONFIG_PRIVATE_DNS) }
            }
            runCatching { dpm.clearDeviceOwnerApp(pkg) }
        }
        if (isAdminActive(context)) runCatching { dpm.removeActiveAdmin(admin) }
    }
}
