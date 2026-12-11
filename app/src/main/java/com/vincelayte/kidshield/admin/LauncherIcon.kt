package com.vincelayte.kidshield.admin

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.vincelayte.kidshield.data.Prefs

/** Shows/hides the launcher icon by toggling the `.Launcher` activity-alias (FR-15). */
object LauncherIcon {
    private fun alias(context: Context) = ComponentName(context.packageName, "${context.packageName}.Launcher")

    fun setHidden(context: Context, hidden: Boolean) {
        context.packageManager.setComponentEnabledSetting(
            alias(context),
            if (hidden) PackageManager.COMPONENT_ENABLED_STATE_DISABLED else PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        Prefs.iconHidden = hidden
    }

    fun isHidden(context: Context) =
        context.packageManager.getComponentEnabledSetting(alias(context)) == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
}
