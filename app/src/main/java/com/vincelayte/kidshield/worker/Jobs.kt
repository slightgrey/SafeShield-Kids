package com.vincelayte.kidshield.worker

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.vincelayte.kidshield.blocklist.Updater
import com.vincelayte.kidshield.data.Prefs
import com.vincelayte.kidshield.update.AppUpdater
import com.vincelayte.kidshield.vpn.FilterVpnService
import com.vincelayte.kidshield.vpn.VpnState

/**
 * Background jobs via JobScheduler (what WorkManager uses underneath; no extra dependency).
 * Jobs are persisted across reboots.
 */
object Jobs {
    private const val WATCHDOG_ID = 1001
    private const val UPDATE_ID = 1002
    const val UPDATE_NOW_ID = 1003
    private const val RESTART_ID = 1004

    fun scheduleAll(context: Context) {
        val js = context.getSystemService(JobScheduler::class.java)
        if (js.getPendingJob(WATCHDOG_ID) == null) {
            js.schedule(
                JobInfo.Builder(WATCHDOG_ID, ComponentName(context, WatchdogJob::class.java))
                    .setPeriodic(15 * 60_000L)
                    .setPersisted(true)
                    .build(),
            )
        }
        if (js.getPendingJob(UPDATE_ID) == null) {
            js.schedule(
                JobInfo.Builder(UPDATE_ID, ComponentName(context, BlocklistUpdateJob::class.java))
                    .setPeriodic(7 * 24 * 60 * 60_000L)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build(),
            )
        }
    }

    fun updateNow(context: Context) {
        context.getSystemService(JobScheduler::class.java).schedule(
            JobInfo.Builder(UPDATE_NOW_ID, ComponentName(context, BlocklistUpdateJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setOverrideDeadline(0)
                .build(),
        )
    }

    /**
     * One-shot watchdog run a few seconds from now. Called when the process crashes:
     * HyperOS doesn't restart a crashed sticky service, and the periodic watchdog can be 15 min away.
     */
    fun restartSoon(context: Context) {
        context.getSystemService(JobScheduler::class.java).schedule(
            JobInfo.Builder(RESTART_ID, ComponentName(context, WatchdogJob::class.java))
                .setMinimumLatency(1_000)
                .setOverrideDeadline(10_000)
                .build(),
        )
    }

    fun cancelAll(context: Context) = context.getSystemService(JobScheduler::class.java).cancelAll()
}

/** Restarts the VPN if the system killed it (FR-12). */
class WatchdogJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Prefs.init(this)
        if (Prefs.setupComplete && !VpnState.isRunning) FilterVpnService.start(this)
        return false
    }

    override fun onStopJob(params: JobParameters) = false
}

/** Weekly blocklist download (FR-8), plus a check for a new app version. */
class BlocklistUpdateJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Prefs.init(this)
        Thread({
            Updater.run(applicationContext)
            if (params.jobId != Jobs.UPDATE_NOW_ID) AppUpdater.checkAndNotify(applicationContext)
            jobFinished(params, false)
        }, "blocklist-update").start()
        return true
    }

    override fun onStopJob(params: JobParameters) = true
}
