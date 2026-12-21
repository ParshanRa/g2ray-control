package com.g2ray.control.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.g2ray.control.model.BalancerMode
import com.g2ray.control.model.GitHubAccount
import com.g2ray.control.model.UsageInfo
import com.g2ray.control.ui.theme.Emerald
import com.g2ray.control.ui.theme.FrostedCard
import com.g2ray.control.ui.theme.GoldText
import com.g2ray.control.ui.theme.PeriwinkleText
import com.g2ray.control.ui.theme.TextPrimary
import com.g2ray.control.ui.theme.TextSecondary
import com.g2ray.control.ui.theme.accentTone
import com.g2ray.control.ui.theme.borderTone
import com.g2ray.control.vpn.XrayConfigBuilder
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    isConnected: Boolean,
    account: GitHubAccount?,
    usageInfo: UsageInfo,
    balancerMode: BalancerMode,
    relayEnabled: Boolean,
    relayCount: Int,
    autoStopOnDisconnect: Boolean,
    graceStopMinutes: Int,
    xhttpMode: String,
    allowLan: Boolean,
    lanIp: String?,
    onBack: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenBalancer: () -> Unit,
    onOpenProvision: () -> Unit,
    onToggleAutoStop: (Boolean) -> Unit,
    onChangeGraceMinutes: (Int) -> Unit,
    onChangeXhttpMode: (String) -> Unit,
    onToggleAllowLan: (Boolean) -> Unit,
    onRefreshLanIp: () -> Unit,
    onCalibrateUsage: () -> Unit,
    onOpenRelays: () -> Unit,
    onImportFile: () -> Unit,
    onImportSub: () -> Unit,
    onAddLink: () -> Unit,
    onCopyProxy: (String) -> Unit
) {
    val accent = accentTone(isConnected)
    val border = borderTone(isConnected)

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = TextPrimary
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "بازگشت",
                            tint = TextPrimary
                        )
                    }
                },
                title = {
                    Text(
                        text = "تنظیمات و راهنمای اتصال",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Account Section
            item {
                SettingsGlassSection(title = "حساب کاربری گیت‌هاب", borderColor = border) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Rounded.AccountCircle,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = account?.let {
                                        if (it.label.isNotBlank()) it.label else "@${it.username}"
                                    } ?: "حسابی ثبت نشده است",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                                val remainingHrs = ((usageInfo.limitCoreHours - usageInfo.usedCoreHours) / 2.0).coerceAtLeast(0.0)
                                Text(
                                    text = account?.let { "@${it.username} • باقیمانده: ${String.format(Locale.US, "%.1f", remainingHrs)} از ۶۰ ساعت" }
                                        ?: "برای شروع یک حساب گیت‌هاب اضافه کنید",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = onOpenAccounts,
                            border = BorderStroke(1.dp, border),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("تغییر / افزودن", color = TextPrimary, fontSize = 12.sp)
                        }
                    }
                    if (account != null) {
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = border)
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onCalibrateUsage() },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("تنظیم دستی میزان مصرف ماهانه", color = TextPrimary, fontSize = 13.sp)
                            Text(
                                text = "${String.format(Locale.US, "%.1f", usageInfo.usedCoreHours)} core-hrs",
                                color = accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // 2. Multi-Account Balancer & Server Automation
            item {
                SettingsGlassSection(title = "بالانسر چند اکانت و مدیریت سرور", borderColor = border) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenBalancer() },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Balance, contentDescription = null, tint = GoldText, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text("حالت بالانسر چند اکانت", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    text = when (balancerMode) {
                                        BalancerMode.SINGLE -> "تک‌سرور (عادی)"
                                        BalancerMode.SMART_QUOTA -> "توزیع هوشمند سهمیه بین اکانت‌ها"
                                        BalancerMode.MULTI_XRAY -> "بالانسر هم‌زمان Xray (leastPing)"
                                    },
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        Text("پیکربندی", color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }

                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = border)
                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleAutoStop(!autoStopOnDisconnect) },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "توقف خودکار سرور پس از قطع VPN",
                                color = TextPrimary,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "پس از قطع اتصال، برنامه به مدت انتخاب‌شده صبر می‌کند و در صورت عدم اتصال مجدد، سرور را خاموش می‌نماید.",
                                color = TextSecondary,
                                fontSize = 11.sp,
                                lineHeight = 16.sp
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = autoStopOnDisconnect,
                            onCheckedChange = onToggleAutoStop,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color(0xFF10132E),
                                checkedTrackColor = accent
                            )
                        )
                    }

                    AnimatedVisibility(visible = autoStopOnDisconnect) {
                        Column {
                            Spacer(Modifier.height(10.dp))
                            Text("مدت مکث پیش از توقف سرور:", color = TextSecondary, fontSize = 12.sp)
                            Spacer(Modifier.height(6.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(5, 15, 30, 60).forEach { mins ->
                                    FilterChip(
                                        selected = graceStopMinutes == mins,
                                        onClick = { onChangeGraceMinutes(mins) },
                                        label = { Text("$mins دقیقه") },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = accent.copy(alpha = 0.22f),
                                            selectedLabelColor = accent
                                        )
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = border)
                    Spacer(Modifier.height(12.dp))

                    Text("حالت انتقال XHTTP (سرعت آپلود):", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "در حالت خودکار، از packet-up بهینه‌شده برای بیشترین سازگاری روی تمام گوشی‌ها و اپراتورها استفاده می‌شود. حالت‌های stream-up و stream-one آزمایشی هستند.",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(
                            "auto" to "خودکار (سازگار و پیشنهادی)",
                            "packet-up" to "Packet-Up",
                            "stream-up" to "Stream-Up (آزمایشی)",
                            "stream-one" to "Stream-One (آزمایشی)"
                        ).forEach { (modeKey, modeLabel) ->
                            FilterChip(
                                selected = xhttpMode == modeKey,
                                onClick = { onChangeXhttpMode(modeKey) },
                                label = { Text(modeLabel, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = accent.copy(alpha = 0.22f),
                                    selectedLabelColor = accent
                                )
                            )
                        }
                    }

                    if (account != null) {
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = onOpenProvision,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accent,
                                contentColor = Color(0xFF0E102B)
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("ایجاد خودکار سرور خصوصی جدید", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }

            // 3. Relay Configuration
            item {
                SettingsGlassSection(title = "سرور واسط (Relay)", borderColor = border) {
                    Text(
                        text = "در صورتی که دسترسی مستقیم به دامنه‌ی app.github.dev در شبکه شما محدود است، می‌توانید ترافیک را از طریق یک سرور واسط VLESS عبور دهید. نشانی IP نهایی همچنان متعلق به سرور گیت‌هاب خواهد بود.",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 17.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onImportFile,
                            border = BorderStroke(1.dp, border),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.FileOpen, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("افزودن فایل", color = TextPrimary, fontSize = 11.sp, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onImportSub,
                            border = BorderStroke(1.dp, border),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.UploadFile, contentDescription = null, tint = GoldText, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("لینک اشتراک", color = TextPrimary, fontSize = 11.sp, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onAddLink,
                            border = BorderStroke(1.dp, border),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = Emerald, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("ثبت لینک", color = TextPrimary, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onOpenRelays,
                        border = BorderStroke(1.dp, border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (relayEnabled) "مدیریت سرورهای واسط ($relayCount مورد فعال)" else "مدیریت سرورهای واسط ($relayCount مورد ذخیره)",
                            color = TextPrimary,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            // 4. Local Proxy Ports & LAN Sharing
            item {
                SettingsGlassSection(title = "پروکسی محلی و اشتراک‌گذاری در شبکه (LAN)", borderColor = border) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleAllowLan(!allowLan) },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "اشتراک‌گذاری در شبکه محلی (LAN / هات‌اسپات)",
                                color = TextPrimary,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "با فعال‌سازی این گزینه، دستگاه‌های متصل به همان وای‌فای یا هات‌اسپات می‌توانند از پروکسی این گوشی استفاده نمایند.",
                                color = TextSecondary,
                                fontSize = 11.sp,
                                lineHeight = 16.sp
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = allowLan,
                            onCheckedChange = onToggleAllowLan,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color(0xFF10132E),
                                checkedTrackColor = accent
                            )
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = border)
                    Spacer(Modifier.height(10.dp))

                    Text(
                        text = "درگاه‌های محلی (روی همین دستگاه):",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ProxyCopyChip(
                            label = "SOCKS5",
                            address = "127.0.0.1:${XrayConfigBuilder.SOCKS_PORT}",
                            accent = accent,
                            borderColor = border,
                            modifier = Modifier.weight(1f),
                            onClick = { onCopyProxy("127.0.0.1:${XrayConfigBuilder.SOCKS_PORT}") }
                        )
                        ProxyCopyChip(
                            label = "HTTP",
                            address = "127.0.0.1:${XrayConfigBuilder.HTTP_PORT}",
                            accent = accent,
                            borderColor = border,
                            modifier = Modifier.weight(1f),
                            onClick = { onCopyProxy("127.0.0.1:${XrayConfigBuilder.HTTP_PORT}") }
                        )
                    }

                    AnimatedVisibility(visible = allowLan) {
                        Column {
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (lanIp != null) "نشانی اشتراک‌گذاری LAN (وای‌فای / هات‌اسپات):"
                                    else "وای‌فای یا هات‌اسپات فعال نیست (درگاه روی 0.0.0.0 آماده است):",
                                    color = GoldText,
                                    fontSize = 11.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = onRefreshLanIp,
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "بروزرسانی آی‌پی LAN",
                                        tint = accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            val hostIp = lanIp ?: "0.0.0.0"
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                ProxyCopyChip(
                                    label = "LAN SOCKS5",
                                    address = "$hostIp:${XrayConfigBuilder.SOCKS_PORT}",
                                    accent = GoldText,
                                    borderColor = border,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onCopyProxy("$hostIp:${XrayConfigBuilder.SOCKS_PORT}") }
                                )
                                ProxyCopyChip(
                                    label = "LAN HTTP",
                                    address = "$hostIp:${XrayConfigBuilder.HTTP_PORT}",
                                    accent = GoldText,
                                    borderColor = border,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onCopyProxy("$hostIp:${XrayConfigBuilder.HTTP_PORT}") }
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "توجه: تغییر این گزینه پس از قطع و اتصال مجدد اعمال می‌شود.",
                                color = TextSecondary,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }

            // 5. Connection Guide
            item {
                SettingsGlassSection(title = "راهنمای اتصال", icon = Icons.AutoMirrored.Rounded.MenuBook, borderColor = border) {
                    GuideStepItem(
                        step = "۱",
                        title = "اتصال سریع حساب گیت‌هاب",
                        description = "در پنجره افزودن حساب، دکمه «تأیید و دریافت مجوز از گیت‌هاب» را بزنید تا مجوزهای codespace، repo و user به‌صورت آماده انتخاب شوند. پس از ساخت توکن، آن را کپی کرده و دکمه «خواندن از کلیپ‌بورد» را لمس کنید.",
                        accent = accent
                    )
                    Spacer(Modifier.height(12.dp))
                    GuideStepItem(
                        step = "۲",
                        title = "ایجاد خودکار سرور خصوصی",
                        description = "در بخش انتخاب سرور، گزینه «ساخت خودکار» را بزنید تا یک مخزن خصوصی و سرور Codespace با شناسه یکتا به‌صورت خودکار روی حساب شما آماده شود.",
                        accent = accent
                    )
                    Spacer(Modifier.height(12.dp))
                    GuideStepItem(
                        step = "۳",
                        title = "انتخاب مسیر یا بالانسر چند اکانت",
                        description = "می‌توانید به‌صورت مستقیم یا با واسط VLESS متصل شوید. با افزودن ۲ یا ۳ حساب در «بالانسر چند اکانت»، می‌توانید از مجموع ۱۲۰ تا ۱۸۰ ساعت سهمیه ماهانه به‌صورت هوشمند یا هم‌زمان استفاده نمایید.",
                        accent = accent
                    )
                    Spacer(Modifier.height(12.dp))
                    GuideStepItem(
                        step = "۴",
                        title = "مدیریت زمان توقف سرور",
                        description = "هنگام قطع VPN، سرور بلافاصله خاموش نمی‌شود بلکه بر اساس زمان مکث انتخاب‌شده (پیش‌فرض ۵ دقیقه) منتظر می‌ماند تا در صورت اتصال مجدد بدون تأخیر وصل شوید.",
                        accent = accent
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsGlassSection(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    borderColor: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        color = FrostedCard,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(icon, contentDescription = null, tint = GoldText, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = title,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun ProxyCopyChip(
    label: String,
    address: String,
    accent: Color,
    borderColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = Color(0x18FFFFFF),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(label, color = TextSecondary, fontSize = 10.sp)
                Text(address, color = TextPrimary, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
            Icon(Icons.Rounded.ContentCopy, contentDescription = "کپی", tint = accent, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun GuideStepItem(step: String, title: String, description: String, accent: Color) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Text(step, color = accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Spacer(Modifier.height(3.dp))
            Text(description, color = TextSecondary, fontSize = 11.sp, lineHeight = 17.sp)
        }
    }
}
