package com.g2ray.control.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import com.g2ray.control.MainActivity
import com.g2ray.control.R
import com.g2ray.control.data.AccountStore
import com.g2ray.control.data.GitHubApi
import com.g2ray.control.model.PortCheckResult
import com.g2ray.control.util.NetworkUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import org.json.JSONArray
import org.json.JSONObject

data class ConnectNodeInput(
    val token: String,
    val codespaceName: String,
    val repoFullName: String,
    val domain: String,
    val knownUuid: String = ""
)

class G2RayVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connectJob: Job? = null
    private var statsJob: Job? = null
    private var delayedStopJob: Job? = null

    private var coreController: CoreController? = null
    private var tunInterface: ParcelFileDescriptor? = null

    private var currentNodes: List<ConnectNodeInput> = emptyList()

    private val callbackHandler = object : CoreCallbackHandler {
        override fun startup(): Long = 0L
        override fun shutdown(): Long = 0L
        override fun onEmitStatus(status: Long, msg: String?): Long {
            val clean = msg?.trim().orEmpty()
            if (clean.isNotBlank() && (clean.contains("error", ignoreCase = true) || clean.contains("fail", ignoreCase = true))) {
                VpnState.update { cur ->
                    if (cur.lastError.isNullOrBlank()) cur.copy(lastError = clean.take(180)) else cur
                }
            }
            return 0L
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CONNECT -> {
                val token = intent.getStringExtra(EXTRA_TOKEN).orEmpty()
                val csName = intent.getStringExtra(EXTRA_CODESPACE_NAME).orEmpty()
                val repoFullName = intent.getStringExtra(EXTRA_REPO_FULL_NAME).orEmpty()
                val domain = intent.getStringExtra(EXTRA_DOMAIN).orEmpty()
                val knownUuid = intent.getStringExtra(EXTRA_KNOWN_UUID).orEmpty()
                if (token.isBlank() || csName.isBlank() || domain.isBlank()) {
                    startForegroundCompat("خطا در اطلاعات سرور", isPendingStop = false)
                    VpnState.resetDisconnected("اطلاعات سرور کامل نیست")
                    stopForegroundCompat()
                    stopSelf()
                    return START_NOT_STICKY
                }
                startConnectNodes(
                    listOf(ConnectNodeInput(token, csName, repoFullName, domain, knownUuid))
                )
            }

            ACTION_CONNECT_BALANCED -> {
                val rawJson = intent.getStringExtra(EXTRA_NODES_JSON).orEmpty()
                val parsed = parseNodesJson(rawJson)
                if (parsed.isEmpty()) {
                    startForegroundCompat("خطا در اطلاعات بالانسر", isPendingStop = false)
                    VpnState.resetDisconnected("سروری برای بالانسر انتخاب نشده است")
                    stopForegroundCompat()
                    stopSelf()
                    return START_NOT_STICKY
                }
                startConnectNodes(parsed)
            }

            ACTION_DISCONNECT -> {
                connectJob?.cancel()
                serviceScope.launch {
                    val autoStop = AccountStore(applicationContext).isAutoStopOnDisconnect()
                    disconnectWithGracePeriod(scheduleAutoStop = autoStop)
                }
            }

            ACTION_STOP_SERVER_NOW -> {
                connectJob?.cancel()
                delayedStopJob?.cancel()
                delayedStopJob = null
                serviceScope.launch {
                    stopServerNowInternal()
                }
            }

            ACTION_PING -> {
                serviceScope.launch {
                    val ctrl = coreController
                    if (ctrl != null && ctrl.isRunning) {
                        VpnState.update { it.copy(isPinging = true) }
                        val delayMs = runCatching {
                            ctrl.measureDelay("https://www.google.com/generate_204")
                        }.getOrDefault(-1L)
                        VpnState.update {
                            it.copy(
                                isPinging = false,
                                pingMs = if (delayMs >= 0) delayMs else null
                            )
                        }
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startConnectNodes(nodes: List<ConnectNodeInput>) {
        delayedStopJob?.cancel()
        delayedStopJob = null
        VpnState.update {
            it.copy(pendingStopAtMillis = null, pendingStopCodespaceName = null)
        }
        val label = if (nodes.size > 1) "${nodes.size} سرور (بالانسر)" else nodes.first().codespaceName
        startForegroundCompat("در حال آماده‌سازی $label...", isPendingStop = false)
        connectJob?.cancel()
        connectJob = serviceScope.launch {
            connectNodesFlow(nodes)
        }
    }

    private suspend fun connectNodesFlow(nodes: List<ConnectNodeInput>) {
        stopCoreAndTun()
        currentNodes = nodes
        val store = AccountStore(applicationContext)
        val connectStartMs = System.currentTimeMillis()
        val label = if (nodes.size > 1) "بالانسر (${nodes.size} سرور)" else nodes.first().codespaceName

        try {
            VpnState.update {
                it.copy(
                    status = VpnStatus.STARTING_CODESPACE,
                    activeCodespaceName = nodes.first().codespaceName,
                    activeDomain = nodes.first().domain,
                    statusMessage = "در حال بررسی وضعیت $label...",
                    pendingStopAtMillis = null,
                    pendingStopCodespaceName = null,
                    lastError = null,
                    pingMs = null
                )
            }
            updateNotification("در حال آماده‌سازی $label...", isPendingStop = false)

            val useRelay = store.isRelayEnabled()
            val relayUri = store.getActiveRelayUri()
            val allowLan = store.isAllowLan()

            // 1. Start all selected nodes in parallel and resolve their UUIDs
            val resolvedNodes = coroutineScope {
                nodes.map { node ->
                    async {
                        var csInfo = GitHubApi.getCodespace(node.token, node.codespaceName).getOrThrow()
                        if (!csInfo.isAvailable) {
                            VpnState.update {
                                it.copy(statusMessage = "در حال راه‌اندازی ${node.codespaceName}...")
                            }
                            if (csInfo.isShutdown) {
                                GitHubApi.startCodespace(node.token, node.codespaceName).getOrThrow()
                            }
                            var ready = false
                            for (attempt in 1..30) {
                                delay(3000)
                                csInfo = GitHubApi.getCodespace(node.token, node.codespaceName).getOrThrow()
                                if (csInfo.isAvailable) {
                                    ready = true
                                    break
                                }
                                VpnState.update {
                                    it.copy(statusMessage = "در حال آماده‌سازی سرور (${attempt * 3} ثانیه)...")
                                }
                            }
                            if (!ready) {
                                throw IllegalStateException("زمان آماده‌سازی ${node.codespaceName} به پایان رسید")
                            }
                            VpnState.update {
                                it.copy(statusMessage = "بررسی آماده بودن سرویس Xray روی ${node.codespaceName}...")
                            }
                            if (useRelay) {
                                delay(4000)
                            } else {
                                for (i in 1..7) {
                                    if (GitHubApi.checkPort8080(node.codespaceName) == PortCheckResult.Ready) break
                                    delay(2500)
                                }
                            }
                        }

                        val repoMeta = GitHubApi.fetchRepoXrayMeta(node.token, node.repoFullName)
                        val uuid = node.knownUuid.takeIf { it.isNotBlank() }
                            ?: store.getCodespaceUuid(node.codespaceName)
                            ?: repoMeta.uuid?.also {
                                store.setCodespaceUuid(node.codespaceName, it)
                            }
                            ?: throw IllegalStateException(
                                "شناسه UUID سرور ${node.codespaceName} یافت نشد؛ از تنظیمات سرور وارد کنید"
                            )

                        val userPref = store.getXhttpMode()
                        val effectiveMode = if (userPref == "auto") "packet-up" else userPref

                        G2RayNodeConfig(
                            domain = node.domain,
                            uuid = uuid,
                            xhttpMode = effectiveMode
                        )
                    }
                }.awaitAll()
            }

            VpnState.update {
                it.copy(
                    status = VpnStatus.CONNECTING,
                    statusMessage = "در حال برقراری تونل امن Xray..."
                )
            }
            updateNotification("در حال اتصال به $label...", isPendingStop = false)

            val configJson = XrayConfigBuilder.buildBalancedConfig(
                nodes = resolvedNodes,
                useRelay = useRelay,
                relayVlessUri = relayUri,
                allowLan = allowLan
            ).getOrThrow()

            val builder = Builder()
                .setSession("G2Ray Control")
                .setMtu(1500)
                .addAddress("10.10.14.1", 30)
                .addRoute("0.0.0.0", 0)
                .addDnsServer("1.1.1.1")
                .addDnsServer("8.8.8.8")
                .addDisallowedApplication(packageName)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setMetered(false)
            }

            val tun = builder.establish()
                ?: throw IllegalStateException("ایجاد رابط شبکه VPN انجام نشد")
            tunInterface = tun

            Libv2ray.initCoreEnv(filesDir.absolutePath, "")
            val ctrl = Libv2ray.newCoreController(callbackHandler)
            ctrl.startLoop(configJson, tun.fd)
            coreController = ctrl

            val elapsedMs = System.currentTimeMillis() - connectStartMs
            if (elapsedMs < 750L) {
                delay(750L - elapsedMs)
            }

            val connectedMsg = buildString {
                if (resolvedNodes.size > 1) {
                    append("بالانسر هوشمند (${resolvedNodes.size} سرور)")
                } else {
                    append("تونل Xray فعال است")
                }
                if (useRelay) append(" • با واسط")
            }

            VpnState.update {
                it.copy(
                    status = VpnStatus.CONNECTED,
                    activeCodespaceName = nodes.first().codespaceName,
                    activeDomain = nodes.first().domain,
                    statusMessage = connectedMsg,
                    uplinkBytesPerSec = 0L,
                    downlinkBytesPerSec = 0L,
                    totalUplinkBytes = 0L,
                    totalDownlinkBytes = 0L,
                    pendingStopAtMillis = null,
                    pendingStopCodespaceName = null,
                    lastError = null
                )
            }
            val lanIp = if (allowLan) NetworkUtils.getPrimaryLanIp() else null
            val notifText = if (allowLan) {
                if (lanIp != null) "متصل به $label • LAN: $lanIp:${XrayConfigBuilder.HTTP_PORT}"
                else "متصل به $label • اشتراک‌گذاری LAN فعال"
            } else {
                "متصل به $label • پروکسی :${XrayConfigBuilder.SOCKS_PORT}"
            }
            updateNotification(notifText, isPendingStop = false)
            startStatsLoop()
            serviceScope.launch {
                delay(1200)
                val activeCtrl = coreController
                if (activeCtrl != null && activeCtrl.isRunning) {
                    VpnState.update { it.copy(isPinging = true) }
                    val delayMs = runCatching {
                        activeCtrl.measureDelay("https://www.google.com/generate_204")
                    }.getOrDefault(-1L)
                    VpnState.update {
                        it.copy(
                            isPinging = false,
                            pingMs = if (delayMs >= 0) delayMs else null
                        )
                    }
                }
            }
        } catch (e: Exception) {
            stopCoreAndTun()
            VpnState.resetDisconnected(e.message ?: "خطا در برقراری اتصال")
            stopForegroundCompat()
            stopSelf()
        }
    }

    private fun startStatsLoop() {
        statsJob?.cancel()
        statsJob = serviceScope.launch {
            while (isActive && coreController?.isRunning == true) {
                delay(2500)
                val raw = runCatching { coreController?.queryAllOutboundTrafficStats().orEmpty() }
                    .getOrDefault("")
                if (raw.isNotBlank()) {
                    var upDelta = 0L
                    var downDelta = 0L
                    raw.split(";").forEach { entry ->
                        if (entry.isBlank()) return@forEach
                        val parts = entry.split(",")
                        if (parts.size == 3 && parts[0].startsWith("g2ray-exit")) {
                            val value = parts[2].toLongOrNull() ?: 0L
                            when (parts[1]) {
                                "uplink" -> upDelta += value
                                "downlink" -> downDelta += value
                            }
                        }
                    }
                    VpnState.update { cur ->
                        cur.copy(
                            uplinkBytesPerSec = (upDelta * 10L) / 25L,
                            downlinkBytesPerSec = (downDelta * 10L) / 25L,
                            totalUplinkBytes = cur.totalUplinkBytes + upDelta,
                            totalDownlinkBytes = cur.totalDownlinkBytes + downDelta
                        )
                    }
                }
            }
        }
    }

    private fun disconnectWithGracePeriod(scheduleAutoStop: Boolean) {
        stopCoreAndTun()
        val nodes = currentNodes
        val store = AccountStore(applicationContext)
        val graceMinutes = store.getGraceStopMinutes()
        val graceMillis = graceMinutes * 60_000L

        if (scheduleAutoStop && nodes.isNotEmpty()) {
            val stopAt = System.currentTimeMillis() + graceMillis
            val label = if (nodes.size > 1) "${nodes.size} سرور" else nodes.first().codespaceName
            VpnState.resetDisconnected(
                pendingStopAtMillis = stopAt,
                pendingStopCodespaceName = label
            )
            startForegroundCompat(
                text = "توقف خودکار $label تا $graceMinutes دقیقه دیگر",
                isPendingStop = true
            )
            delayedStopJob?.cancel()
            delayedStopJob = serviceScope.launch {
                delay(graceMillis)
                nodes.forEach { n ->
                    GitHubApi.stopCodespace(n.token, n.codespaceName)
                }
                currentNodes = emptyList()
                VpnState.resetDisconnected()
                stopForegroundCompat()
                stopSelf()
            }
        } else {
            currentNodes = emptyList()
            VpnState.resetDisconnected()
            stopForegroundCompat()
            stopSelf()
        }
    }

    private suspend fun stopServerNowInternal() {
        VpnState.update {
            it.copy(
                status = VpnStatus.STOPPING,
                statusMessage = "در حال توقف فوری سرور..."
            )
        }
        stopCoreAndTun()
        val nodes = currentNodes
        nodes.forEach { n ->
            GitHubApi.stopCodespace(n.token, n.codespaceName)
        }
        currentNodes = emptyList()
        VpnState.resetDisconnected()
        stopForegroundCompat()
        stopSelf()
    }

    private fun stopCoreAndTun() {
        statsJob?.cancel()
        statsJob = null
        runCatching { coreController?.stopLoop() }
        coreController = null
        runCatching { tunInterface?.close() }
        tunInterface = null
    }

    override fun onRevoke() {
        connectJob?.cancel()
        val autoStop = AccountStore(applicationContext).isAutoStopOnDisconnect()
        disconnectWithGracePeriod(scheduleAutoStop = autoStop)
    }

    override fun onDestroy() {
        delayedStopJob?.cancel()
        stopCoreAndTun()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "G2Ray VPN Status",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "نمایش وضعیت اتصال و کنترل سریع G2Ray"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String, isPendingStop: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val actionIntent = PendingIntent.getService(
            this,
            if (isPendingStop) 2 else 1,
            Intent(this, G2RayVpnService::class.java).setAction(
                if (isPendingStop) ACTION_STOP_SERVER_NOW else ACTION_DISCONNECT
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        return builder
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("G2Ray Control")
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(
                Notification.Action.Builder(
                    null,
                    if (isPendingStop) "توقف فوری سرور" else "قطع اتصال",
                    actionIntent
                ).build()
            )
            .build()
    }

    private fun startForegroundCompat(text: String, isPendingStop: Boolean) {
        val notif = buildNotification(text, isPendingStop)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun updateNotification(text: String, isPendingStop: Boolean) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID, buildNotification(text, isPendingStop))
    }

    private fun stopForegroundCompat() {
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun parseNodesJson(raw: String): List<ConnectNodeInput> {
        return runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<ConnectNodeInput>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val token = obj.optString("token")
                val csName = obj.optString("codespaceName")
                val domain = obj.optString("domain")
                if (token.isNotBlank() && csName.isNotBlank() && domain.isNotBlank()) {
                    list.add(
                        ConnectNodeInput(
                            token = token,
                            codespaceName = csName,
                            repoFullName = obj.optString("repoFullName"),
                            domain = domain,
                            knownUuid = obj.optString("knownUuid")
                        )
                    )
                }
            }
            list
        }.getOrDefault(emptyList())
    }

    companion object {
        private const val CHANNEL_ID = "g2ray_vpn_channel"
        private const val NOTIF_ID = 4041

        const val ACTION_CONNECT = "com.g2ray.control.action.CONNECT"
        const val ACTION_CONNECT_BALANCED = "com.g2ray.control.action.CONNECT_BALANCED"
        const val ACTION_DISCONNECT = "com.g2ray.control.action.DISCONNECT"
        const val ACTION_STOP_SERVER_NOW = "com.g2ray.control.action.STOP_SERVER_NOW"
        const val ACTION_PING = "com.g2ray.control.action.PING"

        const val EXTRA_TOKEN = "extra_token"
        const val EXTRA_CODESPACE_NAME = "extra_cs_name"
        const val EXTRA_REPO_FULL_NAME = "extra_repo_full_name"
        const val EXTRA_DOMAIN = "extra_domain"
        const val EXTRA_KNOWN_UUID = "extra_known_uuid"
        const val EXTRA_NODES_JSON = "extra_nodes_json"

        fun connect(
            context: Context,
            token: String,
            codespaceName: String,
            repoFullName: String,
            domain: String,
            knownUuid: String = ""
        ) {
            val intent = Intent(context, G2RayVpnService::class.java).apply {
                action = ACTION_CONNECT
                putExtra(EXTRA_TOKEN, token)
                putExtra(EXTRA_CODESPACE_NAME, codespaceName)
                putExtra(EXTRA_REPO_FULL_NAME, repoFullName)
                putExtra(EXTRA_DOMAIN, domain)
                putExtra(EXTRA_KNOWN_UUID, knownUuid)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun connectBalanced(context: Context, nodes: List<ConnectNodeInput>) {
            val arr = JSONArray()
            nodes.forEach { n ->
                arr.put(
                    JSONObject().apply {
                        put("token", n.token)
                        put("codespaceName", n.codespaceName)
                        put("repoFullName", n.repoFullName)
                        put("domain", n.domain)
                        put("knownUuid", n.knownUuid)
                    }
                )
            }
            val intent = Intent(context, G2RayVpnService::class.java).apply {
                action = ACTION_CONNECT_BALANCED
                putExtra(EXTRA_NODES_JSON, arr.toString())
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun disconnect(context: Context) {
            val intent = Intent(context, G2RayVpnService::class.java).setAction(ACTION_DISCONNECT)
            context.startService(intent)
        }

        fun stopServerNow(context: Context) {
            val intent = Intent(context, G2RayVpnService::class.java).setAction(ACTION_STOP_SERVER_NOW)
            context.startService(intent)
        }

        fun ping(context: Context) {
            val intent = Intent(context, G2RayVpnService::class.java).setAction(ACTION_PING)
            context.startService(intent)
        }
    }
}
