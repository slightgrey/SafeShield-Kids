package com.vincelayte.kidshield.vpn

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import android.util.Log
import com.vincelayte.kidshield.BuildConfig
import com.vincelayte.kidshield.R
import com.vincelayte.kidshield.blocklist.BlocklistStore
import com.vincelayte.kidshield.blocklist.BuiltinLists
import com.vincelayte.kidshield.blocklist.Verdict
import com.vincelayte.kidshield.data.Pause
import com.vincelayte.kidshield.data.Prefs
import com.vincelayte.kidshield.data.Stats
import com.vincelayte.kidshield.dns.Dns
import com.vincelayte.kidshield.dns.DnsQuestion
import com.vincelayte.kidshield.dns.IpPacket
import com.vincelayte.kidshield.dns.PacketBuilder
import com.vincelayte.kidshield.ui.MainActivity
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.IOException
import java.security.SecureRandom
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Local DNS-filtering VPN (PRD §6). Only the fake DNS server and known public DNS / DoH IPs
 * are routed into the tun; all other traffic bypasses it.
 *
 *  - UDP/53  → filtered: blocked (0.0.0.0 / :: / empty), SafeSearch rewrite, or forwarded.
 *  - any TCP → TCP RST (DoH, DoT, DNS-over-TCP fail fast and fall back to plain DNS).
 *  - other UDP → ICMP port unreachable (e.g. HTTP/3 DoH).
 */
class FilterVpnService : VpnService() {

    companion object {
        private const val TAG = "KidShield"
        const val ACTION_START = "com.vincelayte.kidshield.action.START"
        const val ACTION_STOP = "com.vincelayte.kidshield.action.STOP"

        const val ADDR_V4 = "10.111.222.2"
        const val DNS_V4 = "10.111.222.1"
        const val ADDR_V6 = "fd00::2"
        const val DNS_V6 = "fd00::1"
        private const val MTU = 1500

        /** Starts protection if VPN consent was given. Safe to call from the background. */
        fun start(context: Context): Boolean {
            if (prepare(context) != null) {
                VpnState.status = VpnState.Status.NEEDS_PERMISSION
                return false
            }
            return try {
                context.startForegroundService(Intent(context, FilterVpnService::class.java).setAction(ACTION_START))
                true
            } catch (e: Exception) { // e.g. ForegroundServiceStartNotAllowedException
                Log.w(TAG, "Could not start VPN service", e)
                false
            }
        }

        fun stop(context: Context) = send(context, ACTION_STOP)

        /**
         * Re-creates the tun interface. Android keeps a DNS cache per network, so a new VPN
         * network makes list changes and pause/resume take effect immediately.
         */
        fun reload(context: Context) {
            if (VpnState.isRunning) send(context, ACTION_RELOAD)
        }

        private fun send(context: Context, action: String) {
            try {
                context.startService(Intent(context, FilterVpnService::class.java).setAction(action))
            } catch (e: Exception) {
                Log.w(TAG, "Could not send $action", e)
            }
        }

        /** Reads Always-on / lockdown from the running service (Android 10+). */
        fun refreshState() {
            val svc = instance ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && VpnState.isRunning) {
                VpnState.alwaysOn = svc.isAlwaysOn
                VpnState.lockdown = svc.isLockdownEnabled
            }
        }

        const val ACTION_RELOAD = "com.vincelayte.kidshield.action.RELOAD"
        @Volatile private var instance: FilterVpnService? = null
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val pauseEnded = Runnable { reloadNow() }

    private fun reloadNow() {
        if (tun != null) shutdown(VpnState.Status.RUNNING)
        establish()
        schedulePauseEnd()
    }

    private fun schedulePauseEnd() {
        handler.removeCallbacks(pauseEnded)
        if (Pause.isPaused()) handler.postDelayed(pauseEnded, Pause.remainingMs() + 1000)
    }

    private var tun: ParcelFileDescriptor? = null
    private var tunOut: FileOutputStream? = null
    private var stopPipe: Array<FileDescriptor>? = null
    private var loopThread: Thread? = null
    private lateinit var upstream: UpstreamResolver
    private lateinit var executor: ThreadPoolExecutor
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val random = SecureRandom()

    override fun onCreate() {
        super.onCreate()
        instance = this
        Prefs.init(this)
        Pause.load(this)
        BlocklistStore.loadAsync(this)
        upstream = UpstreamResolver(this)
        executor = ThreadPoolExecutor(
            4, 32, 30, TimeUnit.SECONDS, ArrayBlockingQueue(256),
            { r -> Thread(r, "dns").apply { isDaemon = true } },
            ThreadPoolExecutor.DiscardOldestPolicy(),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown(VpnState.Status.STOPPED)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        // ACTION_START, the system's Always-on start (action android.net.VpnService),
        // or a sticky restart (null intent). Go foreground first: startForegroundService requires it.
        goForeground()
        if (intent?.action == ACTION_RELOAD && tun != null) {
            reloadNow()
            return START_STICKY
        }
        schedulePauseEnd()
        if (tun == null) {
            if (prepare(this) != null) {
                VpnState.status = VpnState.Status.NEEDS_PERMISSION
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            if (!establish()) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    private fun goForeground() {
        val n = Notifications.protection(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                startForeground(Notifications.ID_PROTECTION, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
            } catch (e: Exception) {
                // Not (yet) eligible for systemExempted — fall back to specialUse.
                startForeground(Notifications.ID_PROTECTION, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            }
        } else {
            startForeground(Notifications.ID_PROTECTION, n)
        }
    }

    @Synchronized
    private fun establish(): Boolean {
        try {
            val b = Builder()
                .setSession(getString(R.string.app_name))
                .setMtu(MTU)
                .setBlocking(false)
                .addAddress(ADDR_V4, 32)
                .addAddress(ADDR_V6, 128)
                .addDnsServer(DNS_V4)
                .addDnsServer(DNS_V6)
                .addRoute(DNS_V4, 32)
                .addRoute(DNS_V6, 128)
                .setConfigureIntent( // Settings → VPN → gear opens the PIN screen (FR-16)
                    PendingIntent.getActivity(
                        this, 0, Intent(this, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
            for (route in BuiltinLists.ROUTED_V4 + BuiltinLists.ROUTED_V6) {
                val (addr, prefix) = route.split('/')
                b.addRoute(addr, prefix.toInt())
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) b.setMetered(false)

            val pfd = b.establish() ?: run {
                VpnState.status = VpnState.Status.NEEDS_PERMISSION
                return false
            }
            tun = pfd
            tunOut = FileOutputStream(pfd.fileDescriptor)
            val pipe = Os.pipe()
            stopPipe = pipe
            loopThread = Thread({ runLoop(pfd.fileDescriptor, pipe[0]) }, "tun-loop").apply { start() }
            registerNetworkCallback()
            VpnState.status = VpnState.Status.RUNNING
            VpnState.detail = ""
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                VpnState.alwaysOn = isAlwaysOn
                VpnState.lockdown = isLockdownEnabled
            }
            if (BuildConfig.DEBUG) Log.d(TAG, "VPN established")
            return true
        } catch (e: Exception) {
            Log.e(TAG, "establish failed", e)
            VpnState.status = VpnState.Status.ERROR
            VpnState.detail = e.message ?: e.javaClass.simpleName
            closeTun()
            return false
        }
    }

    private fun runLoop(fd: FileDescriptor, stopFd: FileDescriptor) {
        val buf = ByteArray(32767)
        val pollTun = StructPollfd().apply { this.fd = fd; events = OsConstants.POLLIN.toShort() }
        val pollStop = StructPollfd().apply { this.fd = stopFd; events = OsConstants.POLLIN.toShort() }
        val fds = arrayOf(pollTun, pollStop)
        try {
            while (true) {
                pollTun.revents = 0
                pollStop.revents = 0
                try {
                    Os.poll(fds, -1)
                } catch (e: ErrnoException) {
                    if (e.errno == OsConstants.EINTR) continue
                    throw e
                }
                if (pollStop.revents.toInt() != 0) break
                val rev = pollTun.revents.toInt()
                if (rev and (OsConstants.POLLERR or OsConstants.POLLHUP or OsConstants.POLLNVAL) != 0) break
                if (rev and OsConstants.POLLIN == 0) continue
                while (true) {
                    val n = try {
                        Os.read(fd, buf, 0, buf.size)
                    } catch (e: ErrnoException) {
                        if (e.errno == OsConstants.EAGAIN) 0 else throw e
                    }
                    if (n <= 0) break
                    handlePacket(buf, n)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "tun loop stopped", e)
        }
        if (BuildConfig.DEBUG) Log.d(TAG, "tun loop exit")
    }

    private fun handlePacket(buf: ByteArray, n: Int) {
        val p = IpPacket.parse(buf, n) ?: return
        when {
            p.isUdp && p.destinationPort() == 53 -> {
                val copy = IpPacket.parse(buf.copyOf(n)) ?: return
                executor.execute { handleDns(copy) }
            }
            p.isTcp -> PacketBuilder.tcpReset(p)?.let(::write)
            p.isUdp -> write(PacketBuilder.portUnreachable(p))
        }
    }

    private fun handleDns(p: IpPacket) {
        try {
            val d = p.data
            val off = p.udpPayloadOffset
            val len = p.udpPayloadLength
            val q = Dns.parseQuery(d, off, len) ?: return
            if (!BlocklistStore.loaded) BlocklistStore.awaitLoaded(5_000)
            val verdict = BlocklistStore.policy.decide(q.name, Pause.isPaused())
            if (BuildConfig.DEBUG) Log.d(TAG, "DNS ${q.name} type=${q.type} → $verdict") // debug builds only (§8)
            val reply = when (verdict) {
                Verdict.Block -> {
                    Stats.recordBlocked()
                    Dns.blockedResponse(d, off, q)
                }
                Verdict.BlockAd -> {
                    Stats.recordAdBlocked()
                    Dns.blockedResponse(d, off, q)
                }
                Verdict.NxDomain -> Dns.errorResponse(d, off, q, Dns.RCODE_NXDOMAIN)
                is Verdict.Rewrite -> safeSearchAnswer(d, off, q, verdict.target)
                Verdict.Forward -> upstream.resolve(Dns.withEdns(d, off, len, q))
                    ?: Dns.errorResponse(d, off, q, Dns.RCODE_SERVFAIL)
            }
            VpnState.networkFallback = upstream.usingNetworkFallback
            write(PacketBuilder.udpReply(p, reply))
        } catch (e: Exception) {
            Log.w(TAG, "DNS handling failed", e)
        }
    }

    /** Answers a search/video host with the safe host's addresses (FR-2). */
    private fun safeSearchAnswer(d: ByteArray, off: Int, q: DnsQuestion, target: String): ByteArray {
        if (q.type != Dns.TYPE_A && q.type != Dns.TYPE_AAAA) {
            // HTTPS/SVCB etc. could point elsewhere: answer "no records" for the rewritten name.
            return Dns.errorResponse(d, off, q, Dns.RCODE_NOERROR)
        }
        val id = random.nextInt(0x10000)
        val resp = upstream.resolve(Dns.buildQuery(id, target, q.type))
            ?: return Dns.errorResponse(d, off, q, Dns.RCODE_SERVFAIL)
        val answers = Dns.parseAnswers(resp, resp.size, id, q.type)
            ?: return Dns.errorResponse(d, off, q, Dns.RCODE_SERVFAIL)
        return Dns.addressResponse(d, off, q, q.type, answers.records, answers.minTtl.coerceIn(60, 3600))
    }

    private fun write(packet: ByteArray) {
        val out = tunOut ?: return
        synchronized(out) {
            try {
                out.write(packet)
            } catch (_: IOException) {
                // tun closed or queue full: drop
            }
        }
    }

    private fun registerNetworkCallback() {
        val cm = getSystemService(ConnectivityManager::class.java)
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = upstream.onNetworkChanged()
            override fun onLost(network: Network) = upstream.onNetworkChanged()
        }
        try {
            cm.registerNetworkCallback(
                // Default requests include NOT_VPN, so this tracks the real (underlying) networks.
                NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(),
                cb,
            )
            networkCallback = cb
        } catch (e: Exception) {
            Log.w(TAG, "network callback failed", e)
        }
    }

    @Synchronized
    private fun shutdown(status: VpnState.Status) {
        networkCallback?.let {
            try { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } catch (_: Exception) {}
        }
        networkCallback = null
        stopPipe?.let { pipe ->
            try { Os.write(pipe[1], byteArrayOf(1), 0, 1) } catch (_: Exception) {}
        }
        loopThread?.join(1000)
        loopThread = null
        closeTun()
        Stats.save()
        if (VpnState.status != VpnState.Status.REVOKED || status == VpnState.Status.REVOKED) VpnState.status = status
    }

    private fun closeTun() {
        try { tun?.close() } catch (_: IOException) {}
        tun = null
        tunOut = null
        stopPipe?.forEach { try { Os.close(it) } catch (_: Exception) {} }
        stopPipe = null
    }

    /** Another VPN took over or consent was revoked (FR-12): can't be undone silently. */
    override fun onRevoke() {
        Log.w(TAG, "VPN revoked")
        shutdown(VpnState.Status.REVOKED)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onRevoke()
    }

    override fun onDestroy() {
        instance = null
        handler.removeCallbacks(pauseEnded)
        shutdown(if (VpnState.status == VpnState.Status.REVOKED) VpnState.Status.REVOKED else VpnState.Status.STOPPED)
        executor.shutdownNow()
        super.onDestroy()
    }
}
