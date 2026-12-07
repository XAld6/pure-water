package com.water.pure.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.water.pure.BuildConfig
import com.water.pure.data.SettingsStore
import com.water.pure.ui.UiState
import com.water.pure.ui.designsystem.AppleDivider
import com.water.pure.ui.designsystem.AppleIconBadge
import com.water.pure.ui.designsystem.AppleInsetGroup
import com.water.pure.ui.designsystem.AppleLargeHeader
import com.water.pure.ui.designsystem.AppleSectionHeader
import com.water.pure.ui.designsystem.AppleSegmentedControl
import com.water.pure.ui.designsystem.AppleSwitch
import com.water.pure.ui.designsystem.AppleTonalButton
import com.water.pure.ui.theme.LocalAppleColors
import com.water.pure.ui.theme.tabular
import java.math.BigDecimal
import java.util.Locale

/**
 * 设置页：纯正 Apple iOS Settings Grouped Inset List。
 */
@Composable
fun SettingsScreen(
    state: UiState,
    modifier: Modifier = Modifier,
    onPhoneChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onSendCode: () -> Unit,
    onLogin: () -> Unit,
    onLogout: () -> Unit,
    onOpenGoalSheet: () -> Unit,
    onNormalPriceChange: (Double) -> Unit,
    onHotPriceChange: (Double) -> Unit,
    onShowEstimateChange: (Boolean) -> Unit,
    onThemeModeChange: (Int) -> Unit,
    onAfterPayConsentChange: (Boolean) -> Unit,
    onUsePointsChange: (Boolean) -> Unit,
    onAutoCheckUpdateChange: (Boolean) -> Unit,
    onCheckUpdate: () -> Unit,
    onExportCsv: () -> Unit,
    onClearOrders: () -> Unit,
    notificationsAllowed: Boolean = true,
    onNotifyDailyReminderChange: (Boolean) -> Unit = {},
    onReminderTimeChange: (Int) -> Unit = {},
    onNotifyLowBalanceChange: (Boolean) -> Unit = {},
    onNotifyPourAlertsChange: (Boolean) -> Unit = {},
    onOpenNotificationSettings: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    onDiscardUpdate: () -> Unit = {},
) {
    val apple = LocalAppleColors.current
    var confirmLogout by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var privacyExpanded by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var normalText by remember { mutableStateOf(formatPriceText(state.normalPrice)) }
    var hotText by remember { mutableStateOf(formatPriceText(state.hotPrice)) }

    if (state.authChecking) {
        Box(modifier = modifier.fillMaxSize().background(apple.canvas))
        return
    }

    if (!state.loggedIn) {
        LoginView(
            state = state,
            onPhoneChange = onPhoneChange,
            onCodeChange = onCodeChange,
            onSendCode = onSendCode,
            onLogin = onLogin,
            onCheckUpdate = onCheckUpdate,
            modifier = modifier,
        )
        return
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(apple.canvas),
        contentPadding = PaddingValues(bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header") {
            AppleLargeHeader(title = "设置", eyebrow = "偏好与账户")
        }

        // 1. 账号卡片
        item(key = "account") {
            AppleInsetGroup(modifier = Modifier.padding(horizontal = 20.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(apple.accent.copy(alpha = if (apple.isDark) 0.22f else 0.12f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = apple.accent,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Spacer(Modifier.width(13.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "已登录账号",
                            style = MaterialTheme.typography.titleMedium,
                            color = apple.labelPrimary,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "凭证经 Keystore AES-GCM 加密保存在本机",
                            style = MaterialTheme.typography.bodySmall,
                            color = apple.labelSecondary,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    AppleTonalButton(
                        text = "退出",
                        onClick = { confirmLogout = true },
                        icon = Icons.AutoMirrored.Rounded.Logout,
                        tint = apple.red,
                        height = 36.dp,
                        cornerRadius = 18.dp,
                    )
                }
            }
        }

        // 2. 饮水目标与水价校准
        item(key = "hydration_group") {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                AppleSectionHeader("饮水与水价")
                Spacer(Modifier.height(4.dp))
                AppleInsetGroup {
                    SettingsNavRow(
                        icon = Icons.Rounded.TrackChanges,
                        badgeColor = apple.aqua,
                        title = "每日饮水目标",
                        trailingText = "${state.dailyGoalMl} mL",
                        onClick = onOpenGoalSheet,
                    )
                    AppleDivider(startIndent = 58.dp)
                    SettingsNavRow(
                        icon = Icons.Rounded.NotificationsActive,
                        badgeColor = apple.orange,
                        title = "低余额预警",
                        trailingText = if (state.lowBalanceThresholdYuan <= 0.0) "关闭"
                        else "≤ ¥%.0f".format(Locale.ROOT, state.lowBalanceThresholdYuan),
                        onClick = onOpenGoalSheet,
                    )
                    AppleDivider(startIndent = 58.dp)
                    SettingsSwitchRow(
                        icon = Icons.Rounded.WaterDrop,
                        badgeColor = apple.teal,
                        title = "显示估算水量",
                        subtitle = "按学校实际水价换算，仅供参考",
                        checked = state.showWaterEstimate,
                        onCheckedChange = onShowEstimateChange,
                    )

                    AnimatedVisibility(visible = state.showWaterEstimate) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                        ) {
                            AppleDivider(startIndent = 0.dp)
                            Spacer(Modifier.height(12.dp))
                            PriceField(
                                label = "直饮水单价",
                                text = normalText,
                                onTextChange = { normalText = it },
                                onValidValue = onNormalPriceChange,
                                hint = "元/升",
                            )
                            Spacer(Modifier.height(10.dp))
                            PriceField(
                                label = "开水单价",
                                text = hotText,
                                onTextChange = { hotText = it },
                                onValidValue = onHotPriceChange,
                                hint = "元/升",
                            )
                            Text(
                                text = "设备名含「开水/热水」按开水价计，其余按直饮水价计。",
                                style = MaterialTheme.typography.bodySmall,
                                color = apple.labelTertiary,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
            }
        }

        // 3. 通知提醒
        item(key = "notification_group") {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                AppleSectionHeader("通知")
                Spacer(Modifier.height(4.dp))
                AppleInsetGroup {
                    if (!notificationsAllowed) {
                        SettingsNavRow(
                            icon = Icons.Rounded.NotificationsActive,
                            badgeColor = apple.red,
                            title = "系统未允许通知",
                            titleColor = apple.red,
                            trailingText = "去开启",
                            onClick = onOpenNotificationSettings,
                        )
                        AppleDivider(startIndent = 58.dp)
                    }
                    SettingsSwitchRow(
                        icon = Icons.Rounded.NotificationsActive,
                        badgeColor = apple.orange,
                        title = "每日饮水目标提醒",
                        subtitle = "到点提醒，达标当天不再打扰",
                        checked = state.notifyDailyReminder,
                        onCheckedChange = onNotifyDailyReminderChange,
                    )
                    AnimatedVisibility(visible = state.notifyDailyReminder) {
                        SettingsNavRow(
                            icon = Icons.Rounded.Schedule,
                            badgeColor = apple.orange,
                            title = "提醒时刻",
                            trailingText = SettingsStore.formatMinuteOfDay(state.reminderMinuteOfDay),
                            onClick = { showTimePicker = true },
                        )
                    }
                    AppleDivider(startIndent = 58.dp)
                    SettingsSwitchRow(
                        icon = Icons.Rounded.CreditCard,
                        badgeColor = apple.red,
                        title = "余额跌破预警线提醒",
                        subtitle = "每次接水结算后核对余额，间隔至少 12 小时",
                        checked = state.notifyLowBalance,
                        onCheckedChange = onNotifyLowBalanceChange,
                    )
                    AppleDivider(startIndent = 58.dp)
                    SettingsSwitchRow(
                        icon = Icons.Rounded.WaterDrop,
                        badgeColor = apple.aqua,
                        title = "接水完成与异常提醒",
                        subtitle = "接好水时震动提醒；接水中断或结算不明时提醒回机旁核对",
                        checked = state.notifyPourAlerts,
                        onCheckedChange = onNotifyPourAlertsChange,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (notificationsAllowed) {
                        "通知只在本机生成，不经过任何服务器。"
                    } else {
                        "开启任一开关后需要授予系统通知权限；未授权时开关会记住你的选择但不会推送。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = apple.labelTertiary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }

        // 4. 支付与授权
        item(key = "payment_group") {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                AppleSectionHeader("支付与授权")
                Spacer(Modifier.height(4.dp))
                AppleInsetGroup {
                    SettingsSwitchRow(
                        icon = Icons.Rounded.CreditCard,
                        badgeColor = apple.green,
                        title = "允许先享后付（小额免密）",
                        subtitle = "按当前账号隔离保存，默认关闭；关闭不影响已在支付平台开通的协议",
                        checked = state.afterPayConsented,
                        onCheckedChange = onAfterPayConsentChange,
                    )
                    AppleDivider(startIndent = 58.dp)
                    SettingsSwitchRow(
                        icon = Icons.Rounded.ConfirmationNumber,
                        badgeColor = apple.indigo,
                        title = "使用积分抵扣",
                        subtitle = "关闭后接水下单不再携带积分优惠",
                        checked = state.usePoints,
                        onCheckedChange = onUsePointsChange,
                    )
                }
            }
        }

        // 4. 外观主题
        item(key = "appearance_group") {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                AppleSectionHeader("外观")
                Spacer(Modifier.height(4.dp))
                AppleInsetGroup {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppleIconBadge(icon = Icons.Rounded.DarkMode, tint = apple.indigo)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "深浅色外观",
                                style = MaterialTheme.typography.bodyLarge,
                                color = apple.labelPrimary,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        AppleSegmentedControl(
                            items = listOf(0, 1, 2),
                            selected = state.themeMode,
                            label = {
                                when (it) {
                                    1 -> "浅色"
                                    2 -> "深色"
                                    else -> "跟随系统"
                                }
                            },
                            onSelect = onThemeModeChange,
                        )
                    }
                }
            }
        }

        // 5. 数据与隐私
        item(key = "data_privacy_group") {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                AppleSectionHeader("数据与隐私")
                Spacer(Modifier.height(4.dp))
                AppleInsetGroup {
                    SettingsNavRow(
                        icon = Icons.Rounded.FileDownload,
                        badgeColor = apple.accent,
                        title = "导出账单 CSV",
                        trailingText = "${state.orders.size} 条",
                        enabled = state.orders.isNotEmpty(),
                        onClick = onExportCsv,
                    )
                    AppleDivider(startIndent = 58.dp)
                    SettingsNavRow(
                        icon = Icons.Rounded.DeleteOutline,
                        badgeColor = apple.red,
                        title = "清空本地接水记录",
                        titleColor = if (state.orders.isNotEmpty()) apple.red else apple.labelTertiary,
                        trailingText = "",
                        enabled = state.orders.isNotEmpty() && !state.syncingOrders && !state.sessionBusy,
                        onClick = { confirmClear = true },
                    )
                    AppleDivider(startIndent = 58.dp)
                    SettingsNavRow(
                        icon = Icons.Rounded.BugReport,
                        badgeColor = apple.indigo,
                        title = "诊断信息",
                        trailingText = "协议 / 会话 / 错误码",
                        onClick = onOpenDiagnostics,
                    )
                    AppleDivider(startIndent = 58.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { privacyExpanded = !privacyExpanded }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppleIconBadge(icon = Icons.Rounded.Shield, tint = apple.green)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "隐私与安全承诺",
                                style = MaterialTheme.typography.bodyLarge,
                                color = apple.labelPrimary,
                            )
                            if (!privacyExpanded) {
                                Text(
                                    text = "本地加密 · 零广告 · 不采集定位",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = apple.labelSecondary,
                                )
                            }
                        }
                        Icon(
                            imageVector = if (privacyExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (privacyExpanded) "收起" else "展开",
                            tint = apple.labelTertiary,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    AnimatedVisibility(
                        visible = privacyExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            AppleDivider(startIndent = 0.dp)
                            PrivacyItem(Icons.Rounded.Shield, "硬件级密钥保护", "凭证采用 Android Keystore AES-GCM 加密，不落入系统日志。")
                            PrivacyItem(Icons.Rounded.Public, "透明的直连边界", "饮水与账号接口仅直连 userapi.qiekj.com；版本更新仅向 Gitee 公开仓库查询发布信息，不上传任何账号或设备数据，且可随时关闭。")
                            PrivacyItem(Icons.Rounded.WaterDrop, "零定位零开屏", "不申请定位权限、不上传经纬度，无开屏与支付后跳转广告。")
                            PrivacyItem(Icons.Rounded.Widgets, "小组件带来的三项权限", "桌面小组件由 Glance 驱动，其渲染会话运行在 AndroidX WorkManager 上，因此系统清单会多出 WAKE_LOCK、ACCESS_NETWORK_STATE、FOREGROUND_SERVICE；它们只用于小组件渲染，不用于后台接水，也不上传任何数据。")
                        }
                    }
                }
            }
        }

        // 6. 软件更新
        item(key = "update_group") {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                AppleSectionHeader("软件更新")
                Spacer(Modifier.height(4.dp))
                AppleInsetGroup {
                    val update = state.availableUpdate
                    SettingsNavRow(
                        icon = Icons.Rounded.SystemUpdate,
                        badgeColor = apple.accent,
                        title = "检查更新",
                        trailingText = when {
                            state.checkingUpdate -> "检查中…"
                            update != null -> "新版 ${update.tagName}"
                            else -> "v${BuildConfig.VERSION_NAME}"
                        },
                        trailingColor = if (update != null && !state.checkingUpdate) apple.red else null,
                        showTrailingDot = update != null && !state.checkingUpdate,
                        enabled = !state.checkingUpdate,
                        onClick = onCheckUpdate,
                    )
                    AppleDivider(startIndent = 58.dp)
                    SettingsSwitchRow(
                        icon = Icons.Rounded.Autorenew,
                        badgeColor = apple.green,
                        title = "启动时自动检查更新",
                        subtitle = "每 12 小时最多静默查询一次 Gitee 公开版本",
                        checked = state.autoCheckUpdate,
                        onCheckedChange = onAutoCheckUpdateChange,
                    )
                    if (state.updateApkReady || state.updateDownloading) {
                        AppleDivider(startIndent = 58.dp)
                        SettingsNavRow(
                            icon = Icons.Rounded.DeleteOutline,
                            badgeColor = apple.labelSecondary,
                            title = "清理已下载安装包",
                            trailingText = state.updateApkVersionName?.let { "v$it" } ?: "已下载",
                            enabled = !state.updateDownloading,
                            onClick = onDiscardUpdate,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "新版本在应用内下载并校验签名，完成后由系统安装器覆盖安装，不再跳转浏览器。",
                    style = MaterialTheme.typography.bodySmall,
                    color = apple.labelTertiary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }

        // 7. 极简苹果风页脚
        item(key = "footer") {
            Text(
                text = "纯净饮水 v${BuildConfig.VERSION_NAME}\n非官方开源客户端 · 仅供个人学习使用",
                style = MaterialTheme.typography.bodySmall,
                color = apple.labelTertiary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
    }

    if (showTimePicker) {
        ReminderTimeDialog(
            initialMinuteOfDay = state.reminderMinuteOfDay,
            onConfirm = { minuteOfDay ->
                showTimePicker = false
                onReminderTimeChange(minuteOfDay)
            },
            onDismiss = { showTimePicker = false },
        )
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = apple.card,
            title = { Text("退出登录？", color = apple.labelPrimary) },
            text = { Text("退出后需要重新通过手机验证码登录，本地历史记录会安全保留。", color = apple.labelSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    confirmLogout = false
                    onLogout()
                }) { Text("退出", color = apple.red, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogout = false }) { Text("取消", color = apple.accent) }
            },
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = apple.card,
            title = { Text("清空本地记录？", color = apple.labelPrimary) },
            text = { Text("此操作仅清除本机缓存的订单历史，不影响服务端数据，随时可重新同步。", color = apple.labelSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    onClearOrders()
                }) { Text("清空", color = apple.red, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("取消", color = apple.accent) }
            },
        )
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    badgeColor: Color,
    title: String,
    trailingText: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    titleColor: Color? = null,
    trailingColor: Color? = null,
    showTrailingDot: Boolean = false,
) {
    val apple = LocalAppleColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppleIconBadge(icon = icon, tint = badgeColor.copy(alpha = if (enabled) 1f else 0.38f))
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = (titleColor ?: apple.labelPrimary).copy(alpha = if (enabled) 1f else 0.4f),
            modifier = Modifier.weight(1f),
        )
        if (showTrailingDot) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(apple.red),
            )
            Spacer(Modifier.width(6.dp))
        }
        if (trailingText.isNotEmpty()) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.bodyMedium.tabular(),
                color = (trailingColor ?: apple.labelSecondary).copy(alpha = if (enabled) 1f else 0.4f),
                fontWeight = if (trailingColor != null) FontWeight.SemiBold else FontWeight.Normal,
            )
            Spacer(Modifier.width(4.dp))
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = apple.labelTertiary.copy(alpha = if (enabled) 1f else 0.35f),
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    badgeColor: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val apple = LocalAppleColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppleIconBadge(icon = icon, tint = badgeColor)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = apple.labelPrimary,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = apple.labelSecondary,
            )
        }
        AppleSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PrivacyItem(icon: ImageVector, title: String, desc: String) {
    val apple = LocalAppleColors.current
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = apple.accent,
            modifier = Modifier.padding(top = 2.dp).size(17.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = apple.labelPrimary)
            Text(desc, style = MaterialTheme.typography.bodySmall, color = apple.labelSecondary)
        }
    }
}

@Composable
private fun PriceField(
    label: String,
    text: String,
    onTextChange: (String) -> Unit,
    onValidValue: (Double) -> Unit,
    hint: String,
) {
    val apple = LocalAppleColors.current
    val parsed = text.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val isError = parsed == null

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = apple.labelPrimary,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = text,
                onValueChange = { newText ->
                    onTextChange(newText)
                    newText.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }?.let(onValidValue)
                },
                modifier = Modifier.width(130.dp),
                singleLine = true,
                isError = isError,
                textStyle = MaterialTheme.typography.bodyMedium.tabular(),
                suffix = { Text(hint, style = MaterialTheme.typography.labelSmall, color = apple.labelSecondary) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = apple.accent,
                    unfocusedBorderColor = apple.separator,
                    focusedContainerColor = apple.cardSecondary,
                    unfocusedContainerColor = apple.cardSecondary,
                ),
            )
        }
        if (isError) {
            Text(
                text = "请输入大于 0 的数字，当前沿用上次有效单价",
                style = MaterialTheme.typography.bodySmall,
                color = apple.red,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

private fun formatPriceText(value: Double): String =
    BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

/**
 * 每日提醒时刻选择器：24 小时制，任意时刻可选。
 *
 * 【为什么不保留预设档位】提醒时刻取决于作息（有人 6 点起床喝水，有人 23 点还在赶论文），
 * 四个固定档位覆盖不了；这里用系统时间选择器，选完立即重排闹钟。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReminderTimeDialog(
    initialMinuteOfDay: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val apple = LocalAppleColors.current
    val safe = initialMinuteOfDay.coerceIn(0, 24 * 60 - 1)
    val pickerState = rememberTimePickerState(
        initialHour = safe / 60,
        initialMinute = safe % 60,
        is24Hour = true,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = apple.card,
        title = { Text("选择提醒时刻", color = apple.labelPrimary) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TimePicker(state = pickerState)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "每天 %s 提醒；当天已达标则不打扰".format(
                        Locale.ROOT,
                        SettingsStore.formatMinuteOfDay(pickerState.hour * 60 + pickerState.minute),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = apple.labelSecondary,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(pickerState.hour * 60 + pickerState.minute) }) {
                Text("确定", color = apple.accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = apple.accent) }
        },
    )
}
