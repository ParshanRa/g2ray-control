package com.g2ray.control.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.g2ray.control.data.AccountStore
import com.g2ray.control.data.GitHubApi
import com.g2ray.control.model.BalancerMode
import com.g2ray.control.model.CodespaceInfo
import com.g2ray.control.model.CodespaceRegion
import com.g2ray.control.model.PortCheckResult
import com.g2ray.control.model.PublicIpInfo
import com.g2ray.control.model.UsageInfo
import com.g2ray.control.model.UsageSource
import com.g2ray.control.ui.theme.CoralRed
import com.g2ray.control.ui.theme.FrostedCard
import com.g2ray.control.ui.theme.GoldText
import com.g2ray.control.ui.theme.PeriwinkleText
import com.g2ray.control.ui.theme.TextPrimary
import com.g2ray.control.ui.theme.TextSecondary
import com.g2ray.control.ui.theme.accentTone
import com.g2ray.control.ui.theme.borderTone
import com.g2ray.control.util.NetworkUtils
import com.g2ray.control.vpn.ConnectNodeInput
import com.g2ray.control.vpn.G2RayVpnService
import com.g2ray.control.vpn.VlessUriParser
import com.g2ray.control.vpn.VpnState
import com.g2ray.control.vpn.VpnStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun MainScreen(accountStore: AccountStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current

    val vpnState by VpnState.state.collectAsState()
    val isConnected = vpnState.status == VpnStatus.CONNECTED

    var showSettingsScreen by remember { mutableStateOf(false) }

    var accounts by remember { mutableStateOf(accountStore.getAccounts()) }
    var activeAccountId by remember {
        mutableStateOf(
            accountStore.getActiveAccountId()?.takeIf { id -> accounts.any { it.id == id } }
                ?: accounts.firstOrNull()?.id
        )
    }
    val activeAccount = accounts.firstOrNull { it.id == activeAccountId }

    var codespaces by remember { mutableStateOf<List<CodespaceInfo>>(emptyList()) }
    var selectedCodespaceName by remember(activeAccountId) {
        mutableStateOf(activeAccountId?.let { accountStore.getSelectedCodespaceName(it) })
    }
    val selectedCodespace = codespaces.firstOrNull { it.name == selectedCodespaceName }
        ?: codespaces.firstOrNull()

    var usageInfo by remember {
        mutableStateOf(UsageInfo(0.0, 120.0, UsageSource.LOCAL_ESTIMATE, 0))
    }
    var publicIpInfo by remember { mutableStateOf<PublicIpInfo?>(null) }
    var isDetectingIp by remember { mutableStateOf(false) }

    var relays by remember { mutableStateOf(accountStore.getRelays()) }
    var activeRelayId by remember { mutableStateOf(accountStore.getActiveRelayId()) }
    var relayEnabled by remember { mutableStateOf(accountStore.isRelayEnabled()) }
    var autoStopOnDisconnect by remember { mutableStateOf(accountStore.isAutoStopOnDisconnect()) }
    var graceStopMinutes by remember { mutableIntStateOf(accountStore.getGraceStopMinutes()) }
    var xhttpMode by remember { mutableStateOf(accountStore.getXhttpMode()) }
    var allowLan by remember { mutableStateOf(accountStore.isAllowLan()) }
    var lanIp by remember { mutableStateOf(NetworkUtils.getPrimaryLanIp()) }
    val activeRelay = relays.firstOrNull { it.id == activeRelayId } ?: relays.firstOrNull()

    var balancerMode by remember { mutableStateOf(accountStore.getBalancerMode()) }
    var balancerSelectedKeys by remember { mutableStateOf(accountStore.getBalancerSelectedKeys()) }
    val allAccountCodespaces = remember { mutableStateMapOf<String, List<CodespaceInfo>>() }
    val allAccountUsage = remember { mutableStateMapOf<String, Double>() }
    var isLoadingAllNodes by remember { mutableStateOf(false) }

    val actionInProgress = remember { mutableStateMapOf<String, Boolean>() }
    val portChecks = remember { mutableStateMapOf<String, PortCheckResult>() }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    var showServersSheet by remember { mutableStateOf(false) }
    var showRelaysSheet by remember { mutableStateOf(false) }
    var showBalancerSheet by remember { mutableStateOf(false) }
    var showAccountSheet by remember { mutableStateOf(false) }
    var showAddAccountDialog by remember { mutableStateOf(false) }
    var showCalibrateDialog by remember { mutableStateOf(false) }
    var showAutoProvisionDialog by remember { mutableStateOf(false) }
    var autoProvisionRegion by remember { mutableStateOf(CodespaceRegion.EUROPE_WEST) }
    var isCreatingRegion by remember { mutableStateOf(false) }
    var showImportLinksDialog by remember { mutableStateOf(false) }
    var showImportSubDialog by remember { mutableStateOf(false) }
    var uuidDialogCodespace by remember { mutableStateOf<CodespaceInfo?>(null) }
    var pendingConnectAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    BackHandler(enabled = showSettingsScreen) {
        showSettingsScreen = false
    }

    fun importRawRelayText(rawText: String) {
        val links = VlessUriParser.extractVlessLinks(rawText)
        if (links.isEmpty()) {
            scope.launch { snackbarHostState.showSnackbar("هیچ نشانی vless:// معتبری یافت نشد") }
            return
        }
        val parsed = links.mapNotNull { VlessUriParser.parseMetadata(it).getOrNull() }
        if (parsed.isEmpty()) {
            scope.launch { snackbarHostState.showSnackbar("ساختار لینک‌های یافت‌شده معتبر نبود") }
            return
        }
        relays = accountStore.addRelays(parsed)
        activeRelayId = accountStore.getActiveRelayId()
        relayEnabled = true
        accountStore.setRelayEnabled(true)
        scope.launch {
            snackbarHostState.showSnackbar("${parsed.size} سرور واسط با موفقیت افزوده و فعال شد")
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val content = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (content.isNullOrBlank()) {
                scope.launch { snackbarHostState.showSnackbar("فایل انتخاب‌شده خالی یا غیرقابل خواندن بود") }
            } else {
                importRawRelayText(content)
            }
        }
    }

    suspend fun loadAllAccountsNodes() {
        if (accounts.isEmpty()) return
        isLoadingAllNodes = true
        coroutineScope {
            accounts.map { acc ->
                async {
                    GitHubApi.listCodespaces(acc.token).onSuccess { list ->
                        allAccountCodespaces[acc.id] = list
                    }
                    val apiUsage = GitHubApi.fetchMonthlyUsage(acc.token, acc.username)
                    if (apiUsage != null) {
                        accountStore.setLocalUsageCoreHours(acc.id, apiUsage)
                        allAccountUsage[acc.id] = apiUsage
                    } else {
                        allAccountUsage[acc.id] = accountStore.getLocalUsageCoreHours(acc.id)
                    }
                }
            }.awaitAll()
        }
        isLoadingAllNodes = false
    }

    fun launchSingleCodespace(accId: String, token: String, cs: CodespaceInfo) {
        selectedCodespaceName = cs.name
        accountStore.setSelectedCodespaceName(accId, cs.name)
        val knownUuid = accountStore.getCodespaceUuid(cs.name).orEmpty()
        G2RayVpnService.connect(
            context = context,
            token = token,
            codespaceName = cs.name,
            repoFullName = cs.repoFullName,
            domain = cs.domain,
            knownUuid = knownUuid
        )
    }

    fun executeConnectWithBalancer(explicitCodespace: CodespaceInfo? = null) {
        val acc = activeAccount ?: return
        if (explicitCodespace != null) {
            launchSingleCodespace(acc.id, acc.token, explicitCodespace)
            return
        }

        when (balancerMode) {
            BalancerMode.SINGLE -> {
                val cs = selectedCodespace
                if (cs != null) launchSingleCodespace(acc.id, acc.token, cs)
                else showAutoProvisionDialog = true
            }

            BalancerMode.SMART_QUOTA -> {
                scope.launch {
                    loadAllAccountsNodes()
                    val candidate = accounts
                        .mapNotNull { a ->
                            val list = allAccountCodespaces[a.id].orEmpty()
                            val preferred = accountStore.getSelectedCodespaceName(a.id)
                            val cs = list.firstOrNull { it.name == preferred } ?: list.firstOrNull()
                            if (cs != null) Triple(a, cs, allAccountUsage[a.id] ?: 0.0) else null
                        }
                        .minByOrNull { it.third } // Lowest used core-hours = highest remaining quota

                    if (candidate != null) {
                        val (bestAcc, bestCs, _) = candidate
                        accountStore.setActiveAccountId(bestAcc.id)
                        activeAccountId = bestAcc.id
                        launchSingleCodespace(bestAcc.id, bestAcc.token, bestCs)
                    } else {
                        showAutoProvisionDialog = true
                    }
                }
            }

            BalancerMode.MULTI_XRAY -> {
                scope.launch {
                    if (allAccountCodespaces.isEmpty()) loadAllAccountsNodes()
                    val nodes = ArrayList<ConnectNodeInput>()
                    accounts.forEach { a ->
                        val list = allAccountCodespaces[a.id].orEmpty()
                        list.forEach { cs ->
                            if ("${a.id}::${cs.name}" in balancerSelectedKeys) {
                                nodes.add(
                                    ConnectNodeInput(
                                        token = a.token,
                                        codespaceName = cs.name,
                                        repoFullName = cs.repoFullName,
                                        domain = cs.domain,
                                        knownUuid = accountStore.getCodespaceUuid(cs.name).orEmpty()
                                    )
                                )
                            }
                        }
                    }
                    if (nodes.isEmpty()) {
                        snackbarHostState.showSnackbar("در بخش بالانسر حداقل یک سرور را انتخاب کنید")
                        showBalancerSheet = true
                    } else {
                        G2RayVpnService.connectBalanced(context, nodes)
                    }
                }
            }
        }
    }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val action = pendingConnectAction
        pendingConnectAction = null
        if (result.resultCode == Activity.RESULT_OK && action != null) {
            action()
        } else if (action != null) {
            scope.launch { snackbarHostState.showSnackbar("مجوز VPN صادر نشد") }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        val action = pendingConnectAction ?: return@rememberLauncherForActivityResult
        val prepareIntent = VpnService.prepare(context)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            pendingConnectAction = null
            action()
        }
    }

    fun requestVpnAction(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pendingConnectAction = action
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        val prepareIntent = VpnService.prepare(context)
        if (prepareIntent != null) {
            pendingConnectAction = action
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            action()
        }
    }

    suspend fun refreshPublicIp() {
        isDetectingIp = true
        publicIpInfo = GitHubApi.fetchPublicIp(viaLocalHttpProxy = vpnState.status == VpnStatus.CONNECTED)
        isDetectingIp = false
    }

    suspend fun refreshActiveAccount() {
        val acc = activeAccount ?: run {
            codespaces = emptyList()
            usageInfo = UsageInfo(0.0, 120.0, UsageSource.LOCAL_ESTIMATE, 0)
            return
        }
        GitHubApi.listCodespaces(acc.token).onSuccess { list ->
            codespaces = list
            allAccountCodespaces[acc.id] = list
            if (selectedCodespaceName == null || list.none { it.name == selectedCodespaceName }) {
                val first = list.firstOrNull()?.name
                selectedCodespaceName = first
                accountStore.setSelectedCodespaceName(acc.id, first)
            }
            val activeCores = list.filter { it.isAvailable }.sumOf { it.cpus }
            val apiUsage = GitHubApi.fetchMonthlyUsage(acc.token, acc.username)
            usageInfo = if (apiUsage != null) {
                accountStore.setLocalUsageCoreHours(acc.id, apiUsage)
                allAccountUsage[acc.id] = apiUsage
                UsageInfo(apiUsage, 120.0, UsageSource.GITHUB_API, activeCores)
            } else {
                val local = accountStore.getLocalUsageCoreHours(acc.id)
                allAccountUsage[acc.id] = local
                UsageInfo(local, 120.0, UsageSource.LOCAL_ESTIMATE, activeCores)
            }
        }.onFailure { err ->
            snackbarHostState.showSnackbar(err.message ?: "خطا در دریافت لیست سرورها از گیت‌هاب")
        }
    }

    LaunchedEffect(activeAccountId) {
        portChecks.clear()
        refreshActiveAccount()
    }

    LaunchedEffect(vpnState.status) {
        if (vpnState.status == VpnStatus.CONNECTED || vpnState.status == VpnStatus.DISCONNECTED) {
            if (activeAccount != null) refreshActiveAccount()
            publicIpInfo = null
            if (vpnState.status == VpnStatus.CONNECTED) delay(800)
            refreshPublicIp()
        }
    }

    val hasRunning = codespaces.any { it.isAvailable }
    val hasPendingStop = vpnState.pendingStopAtMillis != null
    LaunchedEffect(activeAccountId, hasRunning, hasPendingStop) {
        while (hasRunning || hasPendingStop) {
            delay(1000)
            nowMillis = System.currentTimeMillis()
            if (activeAccount != null && hasRunning && (nowMillis / 1000L) % 15L == 0L) {
                val activeCores = codespaces.filter { it.isAvailable }.sumOf { it.cpus }
                if (activeCores > 0 && usageInfo.source == UsageSource.LOCAL_ESTIMATE) {
                    val updated = accountStore.addLocalUsageCoreHours(activeAccount.id, (15.0 / 3600.0) * activeCores)
                    usageInfo = usageInfo.copy(usedCoreHours = updated, activeCores = activeCores)
                }
            }
        }
    }

    val hasTransitioning = codespaces.any { it.isTransitioning }
    LaunchedEffect(activeAccountId, hasTransitioning) {
        while (activeAccount != null && hasTransitioning) {
            delay(5000)
            refreshActiveAccount()
        }
    }

    val scrollState = rememberScrollState()
    val border = borderTone(isConnected)
    val accent = accentTone(isConnected)

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        StarfieldBackground(status = vpnState.status) {
            Scaffold(
                containerColor = Color.Transparent,
                snackbarHost = { SnackbarHost(snackbarHostState) }
            ) { innerPadding ->
                if (showSettingsScreen) {
                    SettingsScreen(
                        isConnected = isConnected,
                        account = activeAccount,
                        usageInfo = usageInfo,
                        balancerMode = balancerMode,
                        relayEnabled = relayEnabled,
                        relayCount = relays.size,
                        autoStopOnDisconnect = autoStopOnDisconnect,
                        graceStopMinutes = graceStopMinutes,
                        xhttpMode = xhttpMode,
                        allowLan = allowLan,
                        lanIp = lanIp,
                        onBack = { showSettingsScreen = false },
                        onOpenAccounts = { showAccountSheet = true },
                        onOpenBalancer = {
                            scope.launch { loadAllAccountsNodes() }
                            showBalancerSheet = true
                        },
                        onOpenProvision = {
                            autoProvisionRegion = CodespaceRegion.EUROPE_WEST
                            showAutoProvisionDialog = true
                        },
                        onToggleAutoStop = { checked ->
                            autoStopOnDisconnect = checked
                            accountStore.setAutoStopOnDisconnect(checked)
                        },
                        onChangeGraceMinutes = { mins ->
                            graceStopMinutes = mins
                            accountStore.setGraceStopMinutes(mins)
                        },
                        onChangeXhttpMode = { mode ->
                            xhttpMode = mode
                            accountStore.setXhttpMode(mode)
                        },
                        onToggleAllowLan = { checked ->
                            allowLan = checked
                            accountStore.setAllowLan(checked)
                            lanIp = NetworkUtils.getPrimaryLanIp()
                            if (isConnected) {
                                scope.launch {
                                    snackbarHostState.showSnackbar("برای اعمال تغییر اشتراک‌گذاری LAN، اتصال را قطع و دوباره وصل کنید")
                                }
                            }
                        },
                        onRefreshLanIp = {
                            lanIp = NetworkUtils.getPrimaryLanIp()
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    if (lanIp != null) "نشانی شبکه محلی: $lanIp"
                                    else "هیچ اتصال وای‌فای یا هات‌اسپاتی شناسایی نشد"
                                )
                            }
                        },
                        onCalibrateUsage = { showCalibrateDialog = true },
                        onOpenRelays = { showRelaysSheet = true },
                        onImportFile = { filePickerLauncher.launch(arrayOf("text/*", "*/*")) },
                        onImportSub = { showImportSubDialog = true },
                        onAddLink = { showImportLinksDialog = true },
                        onCopyProxy = { addr ->
                            clipboard.setText(AnnotatedString(addr))
                            scope.launch { snackbarHostState.showSnackbar("کپی شد: $addr") }
                        }
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .verticalScroll(scrollState)
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Top Bar
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                FourPointStarLogo(size = 28.dp, tint = accent)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "G2Ray",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp
                                )
                            }

                            Surface(
                                onClick = { showSettingsScreen = true },
                                color = FrostedCard,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, border),
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Settings,
                                        contentDescription = "تنظیمات",
                                        tint = TextPrimary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }

                        if (activeAccount == null) {
                            Spacer(Modifier.height(64.dp))
                            OnboardingGlassCard(onAddAccount = { showAddAccountDialog = true })
                        } else {
                            Spacer(Modifier.height(8.dp))

                            // Centerpiece 3D Celestial Power Orb
                            CelestialPowerOrb(
                                status = vpnState.status,
                                enabled = true,
                                onClick = {
                                    if (vpnState.status != VpnStatus.DISCONNECTED) {
                                        G2RayVpnService.disconnect(context)
                                    } else {
                                        requestVpnAction { executeConnectWithBalancer() }
                                    }
                                }
                            )

                            // Animated Status & Subtitle
                            AnimatedContent(
                                targetState = vpnState.status,
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                label = "statusTextAnim"
                            ) { status ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    when (status) {
                                        VpnStatus.CONNECTED -> {
                                            Text(
                                                text = "محافظت‌شده",
                                                color = GoldText,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 26.sp
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = vpnState.statusMessage,
                                                color = TextSecondary,
                                                fontSize = 12.sp,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                        VpnStatus.STARTING_CODESPACE, VpnStatus.CONNECTING, VpnStatus.STOPPING -> {
                                            Text(
                                                text = if (status == VpnStatus.STOPPING) "در حال توقف" else "در حال اتصال",
                                                color = PeriwinkleText,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 24.sp
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = vpnState.statusMessage,
                                                color = TextSecondary,
                                                fontSize = 12.sp,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                        VpnStatus.DISCONNECTED -> {
                                            if (vpnState.lastError != null) {
                                                Text(
                                                    text = vpnState.lastError!!,
                                                    color = CoralRed,
                                                    fontSize = 12.sp,
                                                    textAlign = TextAlign.Center,
                                                    modifier = Modifier.padding(horizontal = 12.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))

                            // Live IP Display
                            Text(
                                text = if (isConnected) "آی‌پی VPN" else "آی‌پی شما",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                if (publicIpInfo != null && !isDetectingIp) {
                                    Text(
                                        text = "${publicIpInfo!!.countryFlag}  ${publicIpInfo!!.ip}",
                                        color = TextPrimary,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Medium,
                                        fontFamily = FontFamily.Monospace
                                    )
                                } else {
                                    Text(
                                        text = if (isDetectingIp) "در حال شناسایی..." else "نامشخص",
                                        color = TextSecondary,
                                        fontSize = 15.sp
                                    )
                                }
                                IconButton(
                                    onClick = { scope.launch { refreshPublicIp() } },
                                    enabled = !isDetectingIp,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "بروزرسانی آی‌پی",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }

                            if (isConnected) {
                                Text(
                                    text = when {
                                        vpnState.isPinging -> "در حال اندازه‌گیری تأخیر..."
                                        vpnState.pingMs != null -> "${vpnState.pingMs} ms • لمس برای تست مجدد"
                                        else -> "لمس برای تست پینگ"
                                    },
                                    color = TextPrimary.copy(alpha = 0.9f),
                                    fontSize = 12.sp,
                                    modifier = Modifier
                                        .clickable(enabled = !vpnState.isPinging) { G2RayVpnService.ping(context) }
                                        .padding(horizontal = 10.dp, vertical = 2.dp)
                                )
                                Text(
                                    text = "↓ ${formatSpeed(vpnState.downlinkBytesPerSec)}  •  ↑ ${formatSpeed(vpnState.uplinkBytesPerSec)}",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            } else if (vpnState.pendingStopAtMillis != null) {
                                val remainingSec = ((vpnState.pendingStopAtMillis!! - nowMillis) / 1000L).coerceAtLeast(0L)
                                Spacer(Modifier.height(6.dp))
                                Surface(
                                    color = FrostedCard,
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(1.dp, border)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = "توقف خودکار سرور تا ${formatDuration(remainingSec)} دیگر",
                                            color = GoldText,
                                            fontSize = 11.sp
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            text = "توقف فوری",
                                            color = CoralRed,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.clickable { G2RayVpnService.stopServerNow(context) }
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(14.dp))

                            // 60-Hour Remaining Quota Bar + Quick Account Switch
                            QuotaProgressCard(
                                account = activeAccount,
                                usage = usageInfo,
                                isConnected = isConnected,
                                onCalibrateClick = { showCalibrateDialog = true },
                                onAccountClick = { showAccountSheet = true }
                            )

                            Spacer(Modifier.height(10.dp))

                            // Bottom Frosted Glass Dock (Server, Route, Balancer)
                            Surface(
                                color = FrostedCard,
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    DockRow(
                                        label = "سرور",
                                        value = selectedCodespace?.let {
                                            "${it.region?.flag ?: ""} ${it.displayName}".trim()
                                        } ?: "ایجاد خودکار سرور خصوصی",
                                        subValue = selectedCodespace?.let {
                                            val loc = it.region?.labelFa ?: "${it.cpus} هسته"
                                            if (it.isAvailable) "آماده • $loc" else "خاموش • $loc"
                                        } ?: "لمس کنید",
                                        onClick = { showServersSheet = true }
                                    )
                                    HorizontalDivider(color = border, thickness = 0.8.dp)
                                    DockRow(
                                        label = "مسیر",
                                        value = if (relayEnabled && activeRelay != null) "واسط • ${activeRelay.name}" else "اتصال مستقیم",
                                        subValue = if (relayEnabled && activeRelay != null) activeRelay.host else "خروج مستقیم از گیت‌هاب",
                                        onClick = { showRelaysSheet = true }
                                    )
                                    HorizontalDivider(color = border, thickness = 0.8.dp)
                                    DockRow(
                                        label = "بالانسر",
                                        value = when (balancerMode) {
                                            BalancerMode.SINGLE -> "تک‌سرور (${accounts.size} حساب)"
                                            BalancerMode.SMART_QUOTA -> "توزیع هوشمند سهمیه (${accounts.size} حساب)"
                                            BalancerMode.MULTI_XRAY -> "هم‌زمان Xray (${balancerSelectedKeys.size} سرور)"
                                        },
                                        subValue = "مدیریت و ترکیب چند حساب گیت‌هاب",
                                        onClick = {
                                            scope.launch { loadAllAccountsNodes() }
                                            showBalancerSheet = true
                                        }
                                    )
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                        }
                    }
                }
            }
        }

        if (showServersSheet && activeAccount != null) {
            ServersSheet(
                isConnected = isConnected,
                codespaces = codespaces,
                selectedCodespaceName = selectedCodespace?.name,
                isCreatingRegion = isCreatingRegion,
                actionInProgress = actionInProgress,
                portChecks = portChecks,
                hasSavedUuid = { cs -> !accountStore.getCodespaceUuid(cs.name).isNullOrBlank() },
                onSelectAndConnect = { cs ->
                    selectedCodespaceName = cs.name
                    accountStore.setSelectedCodespaceName(activeAccount.id, cs.name)
                    showServersSheet = false
                    requestVpnAction { executeConnectWithBalancer(explicitCodespace = cs) }
                },
                onSelectOnly = { cs ->
                    selectedCodespaceName = cs.name
                    accountStore.setSelectedCodespaceName(activeAccount.id, cs.name)
                    showServersSheet = false
                },
                onSwitchOrCreateRegion = { region ->
                    val existing = codespaces.firstOrNull { it.region == region }
                    if (existing != null) {
                        selectedCodespaceName = existing.name
                        accountStore.setSelectedCodespaceName(activeAccount.id, existing.name)
                        showServersSheet = false
                        scope.launch {
                            snackbarHostState.showSnackbar("سرور ${region.flag} ${region.labelFa} انتخاب شد")
                        }
                    } else {
                        val existingRepo = codespaces.firstOrNull { it.repoFullName.isNotBlank() }?.repoFullName
                        if (existingRepo == null) {
                            autoProvisionRegion = region
                            showServersSheet = false
                            showAutoProvisionDialog = true
                        } else {
                            scope.launch {
                                isCreatingRegion = true
                                GitHubApi.createCodespaceInExistingRepo(
                                    token = activeAccount.token,
                                    repoFullName = existingRepo,
                                    geo = region.geo
                                ).onSuccess { newCs ->
                                    val repoUuid = GitHubApi.fetchRepoUuid(activeAccount.token, existingRepo)
                                    if (!repoUuid.isNullOrBlank()) {
                                        accountStore.setCodespaceUuid(newCs.name, repoUuid)
                                    }
                                    selectedCodespaceName = newCs.name
                                    accountStore.setSelectedCodespaceName(activeAccount.id, newCs.name)
                                    refreshActiveAccount()
                                    snackbarHostState.showSnackbar("سرور ${region.flag} ${region.labelFa} ساخته و انتخاب شد")
                                }.onFailure { err ->
                                    snackbarHostState.showSnackbar(err.message ?: "خطا در ساخت سرور منطقه")
                                }
                                isCreatingRegion = false
                            }
                        }
                    }
                },
                onDeleteCodespace = { cs ->
                    scope.launch {
                        actionInProgress[cs.name] = true
                        GitHubApi.deleteCodespace(activeAccount.token, cs.name)
                            .onSuccess {
                                if (selectedCodespaceName == cs.name) {
                                    selectedCodespaceName = null
                                    accountStore.setSelectedCodespaceName(activeAccount.id, null)
                                }
                                refreshActiveAccount()
                                snackbarHostState.showSnackbar("سرور ${cs.displayName} حذف شد")
                            }
                            .onFailure { err ->
                                snackbarHostState.showSnackbar(err.message ?: "خطا در حذف سرور")
                            }
                        actionInProgress[cs.name] = false
                    }
                },
                onProvisionNew = {
                    autoProvisionRegion = CodespaceRegion.EUROPE_WEST
                    showServersSheet = false
                    showAutoProvisionDialog = true
                },
                onPowerToggle = { cs ->
                    scope.launch {
                        actionInProgress[cs.name] = true
                        val res = if (cs.isAvailable) {
                            GitHubApi.stopCodespace(activeAccount.token, cs.name)
                        } else {
                            GitHubApi.startCodespace(activeAccount.token, cs.name)
                        }
                        res.onSuccess {
                            if (cs.isAvailable) portChecks.remove(cs.name)
                            refreshActiveAccount()
                        }.onFailure { err ->
                            snackbarHostState.showSnackbar(err.message ?: "خطا در تغییر وضعیت سرور")
                        }
                        actionInProgress[cs.name] = false
                    }
                },
                onCopyDomain = { cs ->
                    clipboard.setText(AnnotatedString(cs.domain))
                    scope.launch { snackbarHostState.showSnackbar("نشانی سرور کپی شد") }
                },
                onCheckPort = { cs ->
                    scope.launch {
                        portChecks[cs.name] = PortCheckResult.Checking
                        portChecks[cs.name] = GitHubApi.checkPort8080(cs.name)
                    }
                },
                onEditUuid = { cs -> uuidDialogCodespace = cs },
                onDismiss = { showServersSheet = false }
            )
        }

        if (showBalancerSheet) {
            BalancerSheet(
                isConnected = isConnected,
                balancerMode = balancerMode,
                accounts = accounts,
                allCodespaces = allAccountCodespaces,
                accountUsage = allAccountUsage,
                selectedKeys = balancerSelectedKeys,
                isLoadingNodes = isLoadingAllNodes,
                onSelectMode = { mode ->
                    balancerMode = mode
                    accountStore.setBalancerMode(mode)
                    if (mode == BalancerMode.MULTI_XRAY && allAccountCodespaces.isEmpty()) {
                        scope.launch { loadAllAccountsNodes() }
                    }
                },
                onToggleNodeKey = { key ->
                    val next = balancerSelectedKeys.toMutableSet()
                    if (key in next) next.remove(key) else next.add(key)
                    balancerSelectedKeys = next
                    accountStore.setBalancerSelectedKeys(next)
                },
                onRefreshAll = { scope.launch { loadAllAccountsNodes() } },
                onDismiss = { showBalancerSheet = false }
            )
        }

        if (showRelaysSheet) {
            RelaysSheet(
                isConnected = isConnected,
                relayEnabled = relayEnabled,
                relays = relays,
                activeRelayId = activeRelay?.id,
                onSetRelayEnabled = { enabled ->
                    relayEnabled = enabled
                    accountStore.setRelayEnabled(enabled)
                },
                onSelectRelay = { relay ->
                    activeRelayId = relay.id
                    accountStore.setActiveRelayId(relay.id)
                    relayEnabled = true
                    accountStore.setRelayEnabled(true)
                    showRelaysSheet = false
                },
                onDeleteRelay = { relay ->
                    relays = accountStore.removeRelay(relay.id)
                    activeRelayId = accountStore.getActiveRelayId()
                    if (relays.isEmpty()) {
                        relayEnabled = false
                        accountStore.setRelayEnabled(false)
                    }
                },
                onImportFile = { filePickerLauncher.launch(arrayOf("text/*", "*/*")) },
                onImportSub = { showImportSubDialog = true },
                onAddLink = { showImportLinksDialog = true },
                onDismiss = { showRelaysSheet = false }
            )
        }

        if (showAccountSheet) {
            AccountSwitcherSheet(
                isConnected = isConnected,
                accounts = accounts,
                activeAccountId = activeAccountId,
                onSelect = { acc ->
                    accountStore.setActiveAccountId(acc.id)
                    activeAccountId = acc.id
                    showAccountSheet = false
                },
                onDelete = { acc ->
                    accountStore.removeAccount(acc.id)
                    accounts = accountStore.getAccounts()
                    activeAccountId = accountStore.getActiveAccountId()
                },
                onAddNew = {
                    showAccountSheet = false
                    showAddAccountDialog = true
                },
                onDismiss = { showAccountSheet = false }
            )
        }

        if (showAddAccountDialog) {
            AddAccountDialog(
                isConnected = isConnected,
                onDismiss = { showAddAccountDialog = false },
                onAccountAdded = { newAccount ->
                    accountStore.saveAccount(newAccount)
                    accounts = accountStore.getAccounts()
                    activeAccountId = accountStore.getActiveAccountId()
                    showAddAccountDialog = false
                }
            )
        }

        if (showCalibrateDialog && activeAccount != null) {
            CalibrateUsageDialog(
                isConnected = isConnected,
                currentHours = usageInfo.usedCoreHours,
                onDismiss = { showCalibrateDialog = false },
                onSave = { newHours ->
                    accountStore.setLocalUsageCoreHours(activeAccount.id, newHours)
                    usageInfo = usageInfo.copy(usedCoreHours = newHours)
                    showCalibrateDialog = false
                }
            )
        }

        if (showAutoProvisionDialog && activeAccount != null) {
            AutoProvisionDialog(
                isConnected = isConnected,
                token = activeAccount.token,
                username = activeAccount.username,
                initialRegion = autoProvisionRegion,
                onDismiss = { showAutoProvisionDialog = false },
                onCreated = { createdCs, uuid ->
                    accountStore.setCodespaceUuid(createdCs.name, uuid)
                    selectedCodespaceName = createdCs.name
                    accountStore.setSelectedCodespaceName(activeAccount.id, createdCs.name)
                    showAutoProvisionDialog = false
                    scope.launch {
                        snackbarHostState.showSnackbar("سرور خصوصی ${createdCs.name} با موفقیت ایجاد شد")
                        refreshActiveAccount()
                    }
                }
            )
        }

        if (showImportLinksDialog) {
            ImportLinksDialog(
                isConnected = isConnected,
                onDismiss = { showImportLinksDialog = false },
                onImport = { text ->
                    showImportLinksDialog = false
                    importRawRelayText(text)
                }
            )
        }

        if (showImportSubDialog) {
            ImportSubscriptionDialog(
                isConnected = isConnected,
                onDismiss = { showImportSubDialog = false },
                onImportedText = { body ->
                    showImportSubDialog = false
                    importRawRelayText(body)
                }
            )
        }

        uuidDialogCodespace?.let { cs ->
            UuidDialog(
                isConnected = isConnected,
                codespace = cs,
                initialUuid = accountStore.getCodespaceUuid(cs.name).orEmpty(),
                token = activeAccount?.token.orEmpty(),
                onDismiss = { uuidDialogCodespace = null },
                onSave = { newUuid ->
                    accountStore.setCodespaceUuid(cs.name, newUuid)
                    uuidDialogCodespace = null
                    scope.launch { snackbarHostState.showSnackbar("شناسه UUID ذخیره شد") }
                }
            )
        }
    }
}

@Composable
private fun DockRow(
    label: String,
    value: String,
    subValue: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = TextSecondary,
            fontSize = 13.sp,
            modifier = Modifier.width(62.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = value,
                color = TextPrimary,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subValue.isNotBlank()) {
                Text(
                    text = subValue,
                    color = TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = null,
            tint = TextSecondary,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun OnboardingGlassCard(onAddAccount: () -> Unit) {
    Surface(
        color = FrostedCard,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, borderTone(false)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            FourPointStarLogo(size = 48.dp, tint = PeriwinkleText)
            Spacer(Modifier.height(16.dp))
            Text(
                text = "خوش آمدید",
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "برای آغاز، حساب کاربری گیت‌هاب خود را اضافه نمایید. برنامه به‌صورت خودکار سرور خصوصی شما را ایجاد کرده و اتصال امن Xray را برقرار می‌سازد.",
                color = TextSecondary,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(22.dp))
            Button(
                onClick = onAddAccount,
                colors = ButtonDefaults.buttonColors(
                    containerColor = PeriwinkleText,
                    contentColor = Color(0xFF0E102B)
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(imageVector = Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("افزودن حساب کاربری گیت‌هاب", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}
