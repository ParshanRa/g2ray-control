package com.g2ray.control.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.g2ray.control.data.GitHubApi
import com.g2ray.control.model.BalancerMode
import com.g2ray.control.model.CodespaceInfo
import com.g2ray.control.model.CodespaceRegion
import com.g2ray.control.model.GitHubAccount
import com.g2ray.control.model.PortCheckResult
import com.g2ray.control.model.RelayProfile
import com.g2ray.control.model.UsageInfo
import com.g2ray.control.ui.theme.AmberWarn
import com.g2ray.control.ui.theme.CoralRed
import com.g2ray.control.ui.theme.Emerald
import com.g2ray.control.ui.theme.FrostedCard
import com.g2ray.control.ui.theme.GoldText
import com.g2ray.control.ui.theme.PeriwinkleText
import com.g2ray.control.ui.theme.TextPrimary
import com.g2ray.control.ui.theme.TextSecondary
import com.g2ray.control.ui.theme.VioletAccent
import com.g2ray.control.ui.theme.accentTone
import com.g2ray.control.ui.theme.borderTone
import com.g2ray.control.ui.theme.cardElevatedBg
import com.g2ray.control.ui.theme.sheetBg
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

@Composable
fun QuotaProgressCard(
    account: GitHubAccount,
    usage: UsageInfo,
    isConnected: Boolean,
    onCalibrateClick: () -> Unit,
    onAccountClick: () -> Unit
) {
    val totalHours = (usage.limitCoreHours / 2.0).coerceAtLeast(1.0)
    val usedHours = (usage.usedCoreHours / 2.0).coerceIn(0.0, totalHours)
    val remainingHours = (totalHours - usedHours).coerceAtLeast(0.0)
    val remainingRatio = (remainingHours / totalHours).toFloat().coerceIn(0f, 1f)
    val animatedRemaining by animateFloatAsState(targetValue = remainingRatio, label = "remainingBar")

    val barColors = when {
        remainingRatio <= 0.15f -> listOf(CoralRed, Color(0xFFF97316))
        remainingRatio <= 0.40f -> listOf(AmberWarn, GoldText)
        isConnected -> listOf(GoldText, Color(0xFFFFE4B8))
        else -> listOf(PeriwinkleText, VioletAccent)
    }

    Surface(
        onClick = onCalibrateClick,
        color = FrostedCard,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, borderTone(isConnected)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${String.format(Locale.US, "%.1f", remainingHours)} ساعت باقی‌مانده از ۶۰ ساعت",
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "مصرف‌شده: ${String.format(Locale.US, "%.1f", usedHours)} ساعت (${String.format(Locale.US, "%.1f", usage.usedCoreHours)} core-hrs)",
                        color = TextSecondary,
                        fontSize = 10.sp
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        onClick = onAccountClick,
                        color = Color(0x1EFFFFFF),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, borderTone(isConnected))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccountCircle,
                                contentDescription = null,
                                tint = accentTone(isConnected),
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "@${account.username}",
                                color = TextPrimary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "تنظیم دستی سهمیه",
                        tint = TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x22FFFFFF))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedRemaining)
                        .height(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Brush.horizontalGradient(barColors))
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServersSheet(
    isConnected: Boolean,
    codespaces: List<CodespaceInfo>,
    selectedCodespaceName: String?,
    isCreatingRegion: Boolean,
    actionInProgress: Map<String, Boolean>,
    portChecks: Map<String, PortCheckResult>,
    hasSavedUuid: (CodespaceInfo) -> Boolean,
    onSelectAndConnect: (CodespaceInfo) -> Unit,
    onSelectOnly: (CodespaceInfo) -> Unit,
    onSwitchOrCreateRegion: (CodespaceRegion) -> Unit,
    onDeleteCodespace: (CodespaceInfo) -> Unit,
    onProvisionNew: () -> Unit,
    onPowerToggle: (CodespaceInfo) -> Unit,
    onCopyDomain: (CodespaceInfo) -> Unit,
    onCheckPort: (CodespaceInfo) -> Unit,
    onEditUuid: (CodespaceInfo) -> Unit,
    onDismiss: () -> Unit
) {
    val expandedAdvanced = remember { mutableStateMapOf<String, Boolean>() }
    val uriHandler = LocalUriHandler.current
    val accent = accentTone(isConnected)
    val cardBg = cardElevatedBg(isConnected)
    val border = borderTone(isConnected)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = sheetBg(isConnected),
        contentColor = TextPrimary
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("انتخاب سرور و کشور", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = TextPrimary)
                        Text("بین مناطق جغرافیایی یا سرورهای خود جابه‌جا شوید", fontSize = 11.sp, color = TextSecondary)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = onProvisionNew,
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF0E102B)),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("ساخت خودکار", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(12.dp))

                // 2x2 Country / Region Switcher
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("تغییر سریع کشور (منطقه سرور):", color = TextSecondary, fontSize = 11.sp)
                    if (isCreatingRegion) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp, color = accent)
                            Spacer(Modifier.width(5.dp))
                            Text("در حال ساخت...", color = accent, fontSize = 11.sp)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                val regions = CodespaceRegion.entries
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    regions.chunked(2).forEach { rowRegions ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowRegions.forEach { region ->
                                val matching = codespaces.firstOrNull { it.region == region }
                                val isCurrentRegion = matching != null && matching.name == selectedCodespaceName
                                Surface(
                                    onClick = { onSwitchOrCreateRegion(region) },
                                    enabled = !isCreatingRegion,
                                    color = when {
                                        isCurrentRegion -> accent.copy(alpha = 0.2f)
                                        matching != null -> Emerald.copy(alpha = 0.1f)
                                        else -> cardBg
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        when {
                                            isCurrentRegion -> accent
                                            matching != null -> Emerald.copy(alpha = 0.5f)
                                            else -> border
                                        }
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(region.flag, fontSize = 16.sp)
                                        Spacer(Modifier.width(7.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = region.labelFa,
                                                color = TextPrimary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (matching != null) "موجود • انتخاب" else "+ ساخت در این کشور",
                                                color = if (matching != null) Emerald else TextSecondary,
                                                fontSize = 9.sp,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))

                if (codespaces.isEmpty()) {
                    Surface(
                        color = cardBg,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "هنوز سروری روی این حساب ایجاد نشده است.",
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "دکمه «ساخت خودکار» در بالا را بزنید تا مخزن خصوصی و سرور گیت‌هاب شما به‌صورت خودکار ساخته شود.",
                                color = TextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(codespaces, key = { it.name }) { cs ->
                            val isSelected = cs.name == selectedCodespaceName
                            val isActing = actionInProgress[cs.name] == true
                            val isExpanded = expandedAdvanced[cs.name] == true
                            val portCheck = portChecks[cs.name] ?: PortCheckResult.Idle
                            val (statusLabel, statusColor) = when {
                                cs.isAvailable -> "آماده" to Emerald
                                cs.isShutdown -> "خاموش" to TextSecondary
                                cs.state.contains("Start", ignoreCase = true) -> "در حال راه‌اندازی..." to AmberWarn
                                cs.state.contains("Stop", ignoreCase = true) -> "در حال توقف..." to AmberWarn
                                else -> cs.state to accent
                            }

                            Surface(
                                color = if (isSelected) accent.copy(alpha = 0.12f) else cardBg,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, if (isSelected) accent else border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onSelectOnly(cs) },
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                            Icon(
                                                imageVector = if (isSelected) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked,
                                                contentDescription = null,
                                                tint = if (isSelected) accent else TextSecondary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Column {
                                                Text(
                                                    text = "${cs.region?.flag ?: ""} ${cs.displayName}".trim(),
                                                    color = TextPrimary,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 15.sp
                                                )
                                                Text(
                                                    text = "${cs.region?.labelFa ?: cs.repoFullName} • ${cs.cpus} هسته / ${cs.memoryGb} GB",
                                                    color = TextSecondary,
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }

                                        Surface(
                                            color = statusColor.copy(alpha = 0.16f),
                                            shape = RoundedCornerShape(50),
                                            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f))
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(6.dp)
                                                        .clip(CircleShape)
                                                        .background(statusColor)
                                                )
                                                Spacer(Modifier.width(5.dp))
                                                Text(statusLabel, color = statusColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }

                                    Spacer(Modifier.height(10.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Button(
                                            onClick = { onSelectAndConnect(cs) },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = accent,
                                                contentColor = Color(0xFF0E102B)
                                            ),
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("انتخاب و اتصال", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }

                                        OutlinedButton(
                                            onClick = { expandedAdvanced[cs.name] = !isExpanded },
                                            border = BorderStroke(1.dp, border),
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                        ) {
                                            Text("تنظیمات پیشرفته", color = TextSecondary, fontSize = 11.sp)
                                            Spacer(Modifier.width(4.dp))
                                            Icon(
                                                imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                                contentDescription = null,
                                                tint = TextSecondary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }

                                    AnimatedVisibility(visible = isExpanded) {
                                        Column {
                                            Spacer(Modifier.height(12.dp))
                                            HorizontalDivider(color = border)
                                            Spacer(Modifier.height(12.dp))

                                            // Modern 2-Column Action Grid
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                ModernActionTile(
                                                    modifier = Modifier.weight(1f),
                                                    icon = Icons.Rounded.NetworkCheck,
                                                    title = "بررسی پورت ۸۰۸۰",
                                                    subtitle = when (portCheck) {
                                                        PortCheckResult.Checking -> "در حال بررسی..."
                                                        PortCheckResult.Ready -> "آماده و عمومی"
                                                        PortCheckResult.Private -> "خصوصی (Private)"
                                                        is PortCheckResult.Unreachable -> "عدم دسترسی"
                                                        PortCheckResult.Idle -> "لمس برای تست"
                                                    },
                                                    accent = when (portCheck) {
                                                        PortCheckResult.Ready -> Emerald
                                                        PortCheckResult.Private -> AmberWarn
                                                        is PortCheckResult.Unreachable -> CoralRed
                                                        else -> accent
                                                    },
                                                    borderColor = border,
                                                    enabled = portCheck !is PortCheckResult.Checking,
                                                    onClick = { onCheckPort(cs) }
                                                )
                                                ModernActionTile(
                                                    modifier = Modifier.weight(1f),
                                                    icon = if (cs.isAvailable) Icons.Rounded.PowerSettingsNew else Icons.Rounded.PlayArrow,
                                                    title = if (cs.isAvailable) "توقف سرور" else "راه‌اندازی سرور",
                                                    subtitle = if (isActing) "در حال ارسال..." else if (cs.isAvailable) "خاموش دستی" else "روشن دستی",
                                                    accent = if (cs.isAvailable) CoralRed else Emerald,
                                                    borderColor = border,
                                                    enabled = !isActing && !cs.isTransitioning,
                                                    onClick = { onPowerToggle(cs) }
                                                )
                                            }

                                            Spacer(Modifier.height(8.dp))

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                ModernActionTile(
                                                    modifier = Modifier.weight(1f),
                                                    icon = Icons.Rounded.Key,
                                                    title = "شناسه UUID",
                                                    subtitle = if (hasSavedUuid(cs)) "ثبت‌شده" else "دریافت خودکار",
                                                    accent = GoldText,
                                                    borderColor = border,
                                                    onClick = { onEditUuid(cs) }
                                                )
                                                ModernActionTile(
                                                    modifier = Modifier.weight(1f),
                                                    icon = Icons.Rounded.ContentCopy,
                                                    title = "کپی نشانی دامنه",
                                                    subtitle = cs.domain,
                                                    accent = accent,
                                                    borderColor = border,
                                                    onClick = { onCopyDomain(cs) }
                                                )
                                            }

                                            Spacer(Modifier.height(8.dp))

                                            ModernActionTile(
                                                modifier = Modifier.fillMaxWidth(),
                                                icon = Icons.Rounded.DeleteOutline,
                                                title = "حذف کامل این سرور",
                                                subtitle = "حذف دائم Codespace از گیت‌هاب (فایل‌های مخزن حفظ می‌شوند)",
                                                accent = CoralRed,
                                                borderColor = border,
                                                enabled = !isActing,
                                                onClick = { onDeleteCodespace(cs) }
                                            )

                                            Spacer(Modifier.height(8.dp))

                                            // GitHub Idle Timeout Card (honest explanation + direct link to GitHub setting)
                                            Surface(
                                                color = Color(0x14FFFFFF),
                                                shape = RoundedCornerShape(14.dp),
                                                border = BorderStroke(1.dp, border),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(12.dp)) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Icon(Icons.Rounded.Timer, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                                                            Spacer(Modifier.width(6.dp))
                                                            Text("زمان Idle گیت‌هاب: ${cs.idleTimeoutMinutes} دقیقه", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                                        }
                                                        TextButton(
                                                            onClick = { uriHandler.openUri("https://github.com/settings/codespaces") },
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                                        ) {
                                                            Text("تنظیم در گیت‌هاب", color = accent, fontSize = 11.sp)
                                                            Spacer(Modifier.width(3.dp))
                                                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = accent, modifier = Modifier.size(12.dp))
                                                        }
                                                    }
                                                    Text(
                                                        text = "گیت‌هاب تغییر زمان Idle سرورهای ساخته شده را از API نمی‌پذیرد (فقط برای سرورهای جدید یا از تنظیمات گیت‌هاب اعمال می‌شود). زمان توقف خودکار پس از قطع VPN را در بخش تنظیمات برنامه تغییر دهید.",
                                                        color = TextSecondary,
                                                        fontSize = 10.sp,
                                                        lineHeight = 15.sp
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModernActionTile(
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    borderColor: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = Color(0x16FFFFFF),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                }
                Spacer(Modifier.width(7.dp))
                Text(title, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                color = TextSecondary,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BalancerSheet(
    isConnected: Boolean,
    balancerMode: BalancerMode,
    accounts: List<GitHubAccount>,
    allCodespaces: Map<String, List<CodespaceInfo>>,
    accountUsage: Map<String, Double>,
    selectedKeys: Set<String>,
    isLoadingNodes: Boolean,
    onSelectMode: (BalancerMode) -> Unit,
    onToggleNodeKey: (String) -> Unit,
    onRefreshAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = accentTone(isConnected)
    val cardBg = cardElevatedBg(isConnected)
    val border = borderTone(isConnected)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = sheetBg(isConnected),
        contentColor = TextPrimary
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("بالانسر و مدیریت چند اکانت", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = TextPrimary)
                        Text("ترکیب و توزیع بار بین چند حساب گیت‌هاب", fontSize = 11.sp, color = TextSecondary)
                    }
                    TextButton(onClick = onRefreshAll) {
                        Text(if (isLoadingNodes) "در حال بارگذاری..." else "بروزرسانی همه", color = accent, fontSize = 12.sp)
                    }
                }

                Spacer(Modifier.height(12.dp))

                ModeChoiceCard(
                    title = "تک‌سرور (حالت عادی)",
                    subtitle = "اتصال فقط به سرور انتخاب‌شده در حساب فعال",
                    icon = Icons.Rounded.Public,
                    selected = balancerMode == BalancerMode.SINGLE,
                    accent = accent,
                    cardBg = cardBg,
                    borderColor = border,
                    onClick = { onSelectMode(BalancerMode.SINGLE) }
                )

                Spacer(Modifier.height(8.dp))

                ModeChoiceCard(
                    title = "توزیع هوشمند سهمیه (چند اکانت)",
                    subtitle = "هنگام اتصال، به‌صورت خودکار اکانتی با بیشترین سهمیه باقی‌مانده انتخاب می‌شود",
                    icon = Icons.Rounded.AutoAwesome,
                    selected = balancerMode == BalancerMode.SMART_QUOTA,
                    accent = Emerald,
                    cardBg = cardBg,
                    borderColor = border,
                    onClick = { onSelectMode(BalancerMode.SMART_QUOTA) }
                )

                Spacer(Modifier.height(8.dp))

                ModeChoiceCard(
                    title = "بالانسر هم‌زمان Xray (Multi-Node)",
                    subtitle = "اتصال هم‌زمان به چند سرور و انتخاب سریع‌ترین مسیر با leastPing",
                    icon = Icons.Rounded.Balance,
                    selected = balancerMode == BalancerMode.MULTI_XRAY,
                    accent = GoldText,
                    cardBg = cardBg,
                    borderColor = border,
                    onClick = { onSelectMode(BalancerMode.MULTI_XRAY) }
                )

                AnimatedVisibility(visible = balancerMode == BalancerMode.MULTI_XRAY) {
                    Column {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "سرورهای مورد نظر برای بالانسر را تیک بزنید (${selectedKeys.size} مورد انتخاب شده):",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                        Spacer(Modifier.height(8.dp))

                        if (isLoadingNodes && allCodespaces.isEmpty()) {
                            Row(
                                modifier = Modifier.padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                                Spacer(Modifier.width(8.dp))
                                Text("در حال دریافت سرورهای همه‌ی اکانت‌ها...", color = TextSecondary, fontSize = 12.sp)
                            }
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                accounts.forEach { acc ->
                                    val list = allCodespaces[acc.id].orEmpty()
                                    val remHrs = ((120.0 - (accountUsage[acc.id] ?: 0.0)) / 2.0).coerceAtLeast(0.0)
                                    items(list, key = { "${acc.id}::${it.name}" }) { cs ->
                                        val nodeKey = "${acc.id}::${cs.name}"
                                        val checked = nodeKey in selectedKeys
                                        Surface(
                                            onClick = { onToggleNodeKey(nodeKey) },
                                            color = if (checked) GoldText.copy(alpha = 0.14f) else cardBg,
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(1.dp, if (checked) GoldText else border),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = if (checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                                                    contentDescription = null,
                                                    tint = if (checked) GoldText else TextSecondary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Spacer(Modifier.width(10.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "${cs.displayName} (@${acc.username})",
                                                        color = TextPrimary,
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontSize = 13.sp
                                                    )
                                                    Text(
                                                        text = "باقیمانده: ${String.format(Locale.US, "%.1f", remHrs)}h • ${if (cs.isAvailable) "روشن" else "خاموش"}",
                                                        color = TextSecondary,
                                                        fontSize = 11.sp
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RelaysSheet(
    isConnected: Boolean,
    relayEnabled: Boolean,
    relays: List<RelayProfile>,
    activeRelayId: String?,
    onSetRelayEnabled: (Boolean) -> Unit,
    onSelectRelay: (RelayProfile) -> Unit,
    onDeleteRelay: (RelayProfile) -> Unit,
    onImportFile: () -> Unit,
    onImportSub: () -> Unit,
    onAddLink: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = accentTone(isConnected)
    val cardBg = cardElevatedBg(isConnected)
    val border = borderTone(isConnected)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = sheetBg(isConnected),
        contentColor = TextPrimary
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text("نوع اتصال به سرور گیت‌هاب", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "در هر دو حالت، IP نهایی اینترنت شما همان IP سرور گیت‌هاب خواهد بود.",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
                Spacer(Modifier.height(14.dp))

                ModeChoiceCard(
                    title = "اتصال مستقیم (پیشنهادی)",
                    subtitle = "مناسب شبکه‌هایی که دسترسی به گیت‌هاب مستقیم باز است",
                    icon = Icons.Rounded.Public,
                    selected = !relayEnabled,
                    accent = accent,
                    cardBg = cardBg,
                    borderColor = border,
                    onClick = {
                        onSetRelayEnabled(false)
                        onDismiss()
                    }
                )

                Spacer(Modifier.height(8.dp))

                ModeChoiceCard(
                    title = "اتصال از طریق سرور واسط (Relay)",
                    subtitle = "مناسب شبکه‌هایی که دامنه‌ی app.github.dev محدود شده است",
                    icon = Icons.Rounded.Route,
                    selected = relayEnabled,
                    accent = GoldText,
                    cardBg = cardBg,
                    borderColor = border,
                    onClick = { onSetRelayEnabled(true) }
                )

                AnimatedVisibility(visible = relayEnabled) {
                    Column {
                        Spacer(Modifier.height(14.dp))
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
                                Text("فایل", color = TextPrimary, fontSize = 12.sp)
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
                                Text("اشتراک", color = TextPrimary, fontSize = 12.sp)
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
                                Text("لینک", color = TextPrimary, fontSize = 12.sp)
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        if (relays.isEmpty()) {
                            Text(
                                text = "لطفاً یک فایل متنی یا لینک vless:// سرور واسط خودتان را از دکمه‌های بالا اضافه نمایید.",
                                color = TextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(relays, key = { it.id }) { relay ->
                                    val isSelected = relay.id == activeRelayId
                                    Surface(
                                        onClick = { onSelectRelay(relay) },
                                        color = if (isSelected) GoldText.copy(alpha = 0.14f) else cardBg,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, if (isSelected) GoldText else border),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = if (isSelected) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked,
                                                contentDescription = null,
                                                tint = if (isSelected) GoldText else TextSecondary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = relay.name,
                                                    color = TextPrimary,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 13.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${relay.host} • ${relay.network} / ${relay.security}",
                                                    color = TextSecondary,
                                                    fontSize = 11.sp,
                                                    fontFamily = FontFamily.Monospace
                                                )
                                            }
                                            IconButton(onClick = { onDeleteRelay(relay) }) {
                                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "حذف", tint = CoralRed)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeChoiceCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    accent: Color,
    cardBg: Color,
    borderColor: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = if (selected) accent.copy(alpha = 0.14f) else cardBg,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, if (selected) accent else borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (selected) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (selected) accent else TextSecondary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(subtitle, color = TextSecondary, fontSize = 11.sp)
            }
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutoProvisionDialog(
    isConnected: Boolean,
    token: String,
    username: String,
    initialRegion: CodespaceRegion = CodespaceRegion.EUROPE_WEST,
    onDismiss: () -> Unit,
    onCreated: (CodespaceInfo, String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val suffix = remember { UUID.randomUUID().toString().substring(0, 4) }
    var repoName by remember { mutableStateOf("g2ray-node-$suffix") }
    var idleMinutes by remember { mutableStateOf(30) }
    var selectedRegion by remember { mutableStateOf(initialRegion) }
    var progressText by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val isRunning = progressText != null
    val accent = accentTone(isConnected)

    AlertDialog(
        onDismissRequest = { if (!isRunning) onDismiss() },
        containerColor = sheetBg(isConnected),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = GoldText)
                Spacer(Modifier.width(8.dp))
                Text("ایجاد خودکار سرور خصوصی", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        },
        text = {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "برنامه به‌صورت خودکار یک مخزن خصوصی در حساب @$username ایجاد کرده، پیکربندی Xray با شناسه UUID یکتا و حالت سرعت بالای آپلود را بارگذاری می‌کند و سرور Codespace را در کشور انتخابی آماده می‌سازد.",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                    OutlinedTextField(
                        value = repoName,
                        onValueChange = { repoName = it },
                        enabled = !isRunning,
                        label = { Text("نام مخزن خصوصی") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("کشور / منطقه سرور:", color = TextSecondary, fontSize = 12.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        CodespaceRegion.entries.forEach { reg ->
                            FilterChip(
                                selected = selectedRegion == reg,
                                enabled = !isRunning,
                                onClick = { selectedRegion = reg },
                                label = { Text("${reg.flag} ${reg.labelFa}", fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = accent.copy(alpha = 0.22f),
                                    selectedLabelColor = accent
                                )
                            )
                        }
                    }
                    Text("زمان عدم فعالیت پیش‌فرض (Idle Timeout):", color = TextSecondary, fontSize = 12.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(15, 30, 60, 120, 240).forEach { mins ->
                            FilterChip(
                                selected = idleMinutes == mins,
                                enabled = !isRunning,
                                onClick = { idleMinutes = mins },
                                label = { Text("${mins} دقیقه") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = accent.copy(alpha = 0.22f),
                                    selectedLabelColor = accent
                                )
                            )
                        }
                    }
                    if (progressText != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                            Spacer(Modifier.width(8.dp))
                            Text(progressText!!, color = accent, fontSize = 12.sp)
                        }
                    }
                    if (error != null) {
                        Text(error!!, color = CoralRed, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isRunning && repoName.isNotBlank(),
                onClick = {
                    scope.launch {
                        error = null
                        progressText = "در حال آغاز عملیات..."
                        val result = GitHubApi.provisionPrivateCodespace(
                            token = token,
                            username = username,
                            repoName = repoName,
                            idleMinutes = idleMinutes,
                            geo = selectedRegion.geo,
                            onProgress = { stepMsg -> progressText = stepMsg }
                        )
                        progressText = null
                        result.onSuccess { (cs, uuid) -> onCreated(cs, uuid) }
                            .onFailure { err -> error = err.message ?: "خطا در ایجاد سرور" }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF0E102B))
            ) {
                Text("ایجاد سرور", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isRunning) {
                Text("انصراف", color = TextSecondary)
            }
        }
    )
}

@Composable
fun ImportLinksDialog(
    isConnected: Boolean,
    onDismiss: () -> Unit,
    onImport: (String) -> Unit
) {
    var text by remember { mutableStateOf("") }
    val accent = accentTone(isConnected)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = sheetBg(isConnected),
        title = { Text("ثبت لینک VLESS واسط", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "یک یا چند نشانی vless:// (هر نشانی در یک سطر) یا متن Base64 اشتراک را وارد نمایید:",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("vless://...") },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = text.isNotBlank(),
                onClick = { onImport(text) },
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF0E102B))
            ) {
                Text("ثبت", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("انصراف", color = TextSecondary)
            }
        }
    )
}

@Composable
fun ImportSubscriptionDialog(
    isConnected: Boolean,
    onDismiss: () -> Unit,
    onImportedText: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val accent = accentTone(isConnected)

    AlertDialog(
        onDismissRequest = { if (!isLoading) onDismiss() },
        containerColor = sheetBg(isConnected),
        title = { Text("دریافت لینک اشتراک (Subscription)", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "نشانی Subscription یا فایل متنی حاوی لینک‌های vless:// را وارد کنید:",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = {
                            url = it
                            error = null
                        },
                        label = { Text("https://...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (error != null) {
                        Text(error!!, color = CoralRed, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isLoading && url.isNotBlank(),
                onClick = {
                    scope.launch {
                        isLoading = true
                        error = null
                        GitHubApi.fetchTextUrl(url)
                            .onSuccess { body -> onImportedText(body) }
                            .onFailure { err -> error = err.message ?: "خطا در دریافت نشانی" }
                        isLoading = false
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF0E102B))
            ) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                }
                Text("دریافت", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isLoading) {
                Text("انصراف", color = TextSecondary)
            }
        }
    )
}

@Composable
fun UuidDialog(
    isConnected: Boolean,
    codespace: CodespaceInfo,
    initialUuid: String,
    token: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var uuid by remember { mutableStateOf(initialUuid) }
    var isFetching by remember { mutableStateOf(false) }
    var statusNote by remember { mutableStateOf<String?>(null) }
    val accent = accentTone(isConnected)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = sheetBg(isConnected),
        title = { Text("شناسه UUID سرور", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "در صورت دسترسی توکن به مخزن، شناسه UUID به‌صورت خودکار دریافت می‌شود؛ در غیر این صورت می‌توانید آن را به‌صورت دستی وارد نمایید:",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = uuid,
                        onValueChange = { uuid = it },
                        label = { Text("VLESS UUID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        enabled = !isFetching && codespace.repoFullName.isNotBlank() && token.isNotBlank(),
                        onClick = {
                            scope.launch {
                                isFetching = true
                                statusNote = null
                                val fetched = GitHubApi.fetchRepoUuid(token, codespace.repoFullName)
                                if (fetched != null) {
                                    uuid = fetched
                                    statusNote = "شناسه UUID با موفقیت از مخزن دریافت شد"
                                } else {
                                    statusNote = "دریافت خودکار انجام نشد (عدم دسترسی repo یا نبود فایل)"
                                }
                                isFetching = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (isFetching) "در حال دریافت..." else "دریافت خودکار از مخزن", color = accent)
                    }
                    if (statusNote != null) {
                        Text(text = statusNote!!, color = TextSecondary, fontSize = 11.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(uuid.trim()) },
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF0E102B))
            ) {
                Text("ذخیره", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("انصراف", color = TextSecondary)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSwitcherSheet(
    isConnected: Boolean,
    accounts: List<GitHubAccount>,
    activeAccountId: String?,
    onSelect: (GitHubAccount) -> Unit,
    onDelete: (GitHubAccount) -> Unit,
    onAddNew: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = accentTone(isConnected)
    val cardBg = cardElevatedBg(isConnected)
    val border = borderTone(isConnected)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = sheetBg(isConnected),
        contentColor = TextPrimary
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = "انتخاب حساب کاربری گیت‌هاب",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = TextPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "هر حساب کاربری دارای ۶۰ ساعت (۱۲۰ ساعت‌هسته) سهمیه ماهانه مستقل است.",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                Spacer(Modifier.height(14.dp))

                if (accounts.isEmpty()) {
                    Text(
                        text = "تاکنون حسابی ثبت نشده است.",
                        color = TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    accounts.forEach { acc ->
                        val isActive = acc.id == activeAccountId
                        Surface(
                            onClick = { onSelect(acc) },
                            color = if (isActive) accent.copy(alpha = 0.14f) else cardBg,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, if (isActive) accent else border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isActive) Icons.Rounded.CheckCircle else Icons.Rounded.AccountCircle,
                                    contentDescription = null,
                                    tint = if (isActive) GoldText else TextSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (acc.label.isNotBlank()) acc.label else "@${acc.username}",
                                        color = TextPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = "@${acc.username}",
                                        color = TextSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                                IconButton(onClick = { onDelete(acc) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "حذف حساب",
                                        tint = CoralRed
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = border)
                Spacer(Modifier.height(12.dp))

                Button(
                    onClick = onAddNew,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = Color(0xFF0E102B)
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Icon(imageVector = Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(text = "افزودن حساب جدید", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddAccountDialog(
    isConnected: Boolean,
    onDismiss: () -> Unit,
    onAccountAdded: (GitHubAccount) -> Unit
) {
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current

    var label by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var showManualToken by remember { mutableStateOf(false) }
    var showTokenText by remember { mutableStateOf(false) }
    var isChecking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val accent = accentTone(isConnected)
    val border = borderTone(isConnected)

    fun validateAndSave(rawToken: String) {
        val clean = rawToken.trim()
        if (clean.isBlank()) {
            error = "لطفاً توکن دسترسی را وارد نمایید"
            return
        }
        scope.launch {
            isChecking = true
            error = null
            GitHubApi.validateToken(clean)
                .onSuccess { username ->
                    onAccountAdded(
                        GitHubAccount(
                            id = UUID.randomUUID().toString(),
                            label = label.trim(),
                            username = username,
                            token = clean
                        )
                    )
                }
                .onFailure { err ->
                    error = err.message ?: "توکن تایید نشد"
                }
            isChecking = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isChecking) onDismiss() },
        containerColor = sheetBg(isConnected),
        titleContentColor = TextPrimary,
        textContentColor = TextPrimary,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Security, contentDescription = null, tint = accent)
                Spacer(Modifier.width(8.dp))
                Text(text = "اتصال سریع حساب گیت‌هاب", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        },
        text = {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "با لمس دکمه زیر، صفحه تأیید مجوزهای گیت‌هاب با دسترسی‌های مورد نیاز به‌صورت آماده باز می‌شود. پس از زدن Generate token آن را کپی کرده و دکمه «خواندن از کلیپ‌بورد» را بزنید:",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("codespace", "repo", "user / billing").forEach { scopeLabel ->
                            Surface(
                                color = accent.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = scopeLabel,
                                    color = accent,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Button(
                        enabled = !isChecking,
                        onClick = {
                            uriHandler.openUri(
                                "https://github.com/settings/tokens/new?description=G2Ray+Control&scopes=codespace,repo,user"
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF0E102B)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("تأیید و دریافت مجوز از گیت‌هاب", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    OutlinedButton(
                        enabled = !isChecking,
                        onClick = {
                            val clipText = clipboard.getText()?.text?.trim().orEmpty()
                            if (clipText.isBlank()) {
                                error = "موردی در کلیپ‌بورد یافت نشد"
                            } else {
                                token = clipText
                                validateAndSave(clipText)
                            }
                        },
                        border = BorderStroke(1.dp, border),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                    ) {
                        if (isChecking) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = accent)
                            Spacer(Modifier.width(6.dp))
                        } else {
                            Icon(Icons.Rounded.ContentPaste, contentDescription = null, tint = GoldText, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                        }
                        Text("خواندن خودکار توکن از کلیپ‌بورد و اتصال", color = TextPrimary, fontSize = 12.sp)
                    }

                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text("عنوان دلخواه (اختیاری)") },
                        placeholder = { Text("مثال: حساب اول") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = if (showManualToken) "بستن ورود دستی توکن ▴" else "ورود دستی توکن ▾",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        modifier = Modifier.clickable { showManualToken = !showManualToken }
                    )

                    AnimatedVisibility(visible = showManualToken) {
                        OutlinedTextField(
                            value = token,
                            onValueChange = {
                                token = it
                                error = null
                            },
                            label = { Text("GitHub Token (ghp_...)") },
                            singleLine = true,
                            visualTransformation = if (showTokenText) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showTokenText = !showTokenText }) {
                                    Icon(
                                        imageVector = if (showTokenText) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = null
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (error != null) {
                        Text(text = error!!, color = CoralRed, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            if (showManualToken || token.isNotBlank()) {
                Button(
                    enabled = !isChecking && token.isNotBlank(),
                    onClick = { validateAndSave(token) },
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF0E102B))
                ) {
                    Text("بررسی و اتصال", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isChecking) {
                Text("بستن", color = TextSecondary)
            }
        }
    )
}

@Composable
fun CalibrateUsageDialog(
    isConnected: Boolean,
    currentHours: Double,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit
) {
    var input by remember { mutableStateOf(String.format(Locale.US, "%.1f", currentHours)) }
    val accent = accentTone(isConnected)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = sheetBg(isConnected),
        title = { Text("تنظیم دستی میزان مصرف ماهانه", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "در صورت محدودیت دسترسی توکن به بخش Billing، می‌توانید میزان مصرف فعلی (بر حسب core-hours از ۱۲۰) را از پنل گیت‌هاب وارد نمایید:",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        label = { Text("مصرف فعلی (از ۱۲۰ core-hours)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = input.replace(',', '.').toDoubleOrNull()
                    if (parsed != null) onSave(parsed.coerceAtLeast(0.0))
                },
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF0E102B))
            ) {
                Text("ذخیره", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("انصراف", color = TextSecondary)
            }
        }
    )
}

fun formatDuration(totalSeconds: Long): String {
    val hrs = totalSeconds / 3600
    val mins = (totalSeconds % 3600) / 60
    val secs = totalSeconds % 60
    return if (hrs > 0) {
        String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

fun formatSpeed(bytesPerSec: Long): String {
    return when {
        bytesPerSec >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB/s", bytesPerSec / (1024.0 * 1024.0))
        bytesPerSec >= 1024L -> String.format(Locale.US, "%.1f KB/s", bytesPerSec / 1024.0)
        else -> "$bytesPerSec B/s"
    }
}

fun formatBytes(bytes: Long): String {
    return when {
        bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}
