package com.vincelayte.kidshield.vpn

/** In-process status shared between the VPN service and the parent UI. */
object VpnState {
    enum class Status(val label: String) {
        STOPPED("Off"),
        RUNNING("Active"),
        NEEDS_PERMISSION("Off — VPN permission missing"),
        REVOKED("Off — another VPN took over or permission was revoked"),
        ERROR("Off — could not start"),
    }

    @Volatile var status: Status = Status.STOPPED
    @Volatile var detail: String = ""
    /** Android 10+ only; null when unknown. */
    @Volatile var alwaysOn: Boolean? = null
    @Volatile var lockdown: Boolean? = null
    @Volatile var networkFallback: Boolean = false

    val isRunning get() = status == Status.RUNNING
}
