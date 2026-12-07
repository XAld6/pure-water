package com.water.pure.ui.screen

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import com.water.pure.ui.UiState
import com.water.pure.ui.component.LiquidGlass
import java.math.BigDecimal

/**
 * 设置页：登录、显示与隐私。
 *
 * 相比原项目：
 * - 原项目把「查看 Token」做成首页显眼按钮，等于鼓励用户截图分享凭证；
 *   本设计移除该入口，凭证只供请求层使用。
 * - 新增单价换算设置，让「估算水量」可按学校实际价格校准。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: UiState,
    onPhoneChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onSendCode: () -> Unit,
    onLogin: () -> Unit,
    onLogout: () -> Unit,
    onNormalPriceChange: (Double) -> Unit,
    onHotPriceChange: (Double) -> Unit,
    onShowEstimateChange: (Boolean) -> Unit,
    onThemeModeChange: (Int) -> Unit,
    onAfterPayConsentChange: (Boolean) -> Unit,
    onUsePointsChange: (Boolean) -> Unit,
    onClearOrders: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmLogout by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var normalText by remember { mutableStateOf(formatPriceText(state.normalPrice)) }
    var hotText by remember { mutableStateOf(formatPriceText(state.hotPrice)) }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("设置", style = MaterialTheme.typography.titleLarge) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
    ) { padding ->
        if (state.authChecking) {
            Box(modifier = Modifier.fillMaxSize().padding(padding))
            return@Scaffold
        }
        // 未登录：整页显示带吉祥物的登录视图
        if (!state.loggedIn) {
            Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                LoginView(
                    state = state,
                    onPhoneChange = onPhoneChange,
                    onCodeChange = onCodeChange,
                    onSendCode = onSendCode,
                    onLogin = onLogin,
                )
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 账号（已登录）
            item(key = "account") {
                SettingsCard(title = "账号") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("已登录", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = "凭证已加密保存在本机",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedButton(
                            onClick = { confirmLogout = true },
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("退出")
                        }
                    }
                }
            }

            // 支付与扣款：先享后付（小额免密）与积分抵扣都必须由用户显式开启
            item(key = "payment") {
                SettingsCard(title = "支付与扣款") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("允许先享后付（小额免密）", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = "仅对当前账号生效，默认关闭。关闭后不再申请免密支付，" +
                                    "但不会解除已在平台开通的协议。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.size(12.dp))
                        Switch(
                            checked = state.afterPayConsented,
                            onCheckedChange = onAfterPayConsentChange,
                            enabled = state.loggedIn,
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("使用积分抵扣", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = "关闭后，下单不再携带积分优惠，实付金额可能变高。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.size(12.dp))
                        Switch(
                            checked = state.usePoints,
                            onCheckedChange = onUsePointsChange,
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "这两项都只影响下一次接水，可在接水确认面板里调整。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 显示
            item(key = "display") {
                SettingsCard(title = "显示") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.DarkMode, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.size(10.dp))
                            Text("主题", style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        val labels = listOf("跟随系统", "浅色", "深色")
                        labels.forEachIndexed { index, label ->
                            SegmentedButton(
                                selected = state.themeMode == index,
                                onClick = { onThemeModeChange(index) },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = labels.size),
                            ) {
                                Text(label)
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.WaterDrop, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.size(10.dp))
                            Column {
                                Text("显示估算水量", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = "按单价换算，仅供参考",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Switch(
                            checked = state.showWaterEstimate,
                            onCheckedChange = onShowEstimateChange,
                        )
                    }

                    if (state.showWaterEstimate) {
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
                            text = "设备名含「开水」按开水价计，其余按直饮水价计。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }

            // 数据
            item(key = "data") {
                SettingsCard(title = "数据") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("本地接水记录", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = "共 ${state.orders.size} 条，仅保存在本机",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedButton(
                            onClick = { confirmClear = true },
                            enabled = state.orders.isNotEmpty() && !state.syncingOrders && !state.sessionBusy,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("清空")
                        }
                    }
                }
            }

            // 隐私说明（默认折叠，减少首屏信息量）
            item(key = "privacy") {
                var expanded by remember { mutableStateOf(false) }

                LiquidGlass(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { expanded = !expanded },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "隐私与安全",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            // 折叠态给出摘要，展开后显示详情
                            if (!expanded) {
                                Text(
                                    text = "加密 · 无广告 · 无追踪",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.size(6.dp))
                            }
                            Icon(
                                imageVector = if (expanded) Icons.Outlined.ExpandLess
                                else Icons.Outlined.ExpandMore,
                                contentDescription = if (expanded) "收起" else "展开",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        AnimatedVisibility(
                            visible = expanded,
                            enter = androidx.compose.animation.expandVertically() +
                                androidx.compose.animation.fadeIn(),
                            exit = androidx.compose.animation.shrinkVertically() +
                                androidx.compose.animation.fadeOut(),
                        ) {
                            Column(modifier = Modifier.padding(top = 14.dp)) {
                                InfoLine(Icons.Outlined.Security, "凭证加密存储", "凭证使用 Android Keystore 管理的密钥加密后保存在本机。")
                                Spacer(Modifier.height(10.dp))
                                InfoLine(Icons.Outlined.Info, "只连官方服务器", "本应用仅请求 userapi.qiekj.com，不含任何第三方统计与广告 SDK。")
                                Spacer(Modifier.height(10.dp))
                                InfoLine(Icons.Outlined.WaterDrop, "不采集定位", "接水前只向平台上报设备标识用于风控校验，不申请、不上传地理位置权限与坐标。")
                                Spacer(Modifier.height(10.dp))
                                InfoLine(Icons.Outlined.WaterDrop, "无广告", "不加载任何开屏、弹窗或支付后跳转广告。")
                            }
                        }
                    }
                }
            }

            item(key = "about") {
                Text(
                    // 版本号从 BuildConfig 读取，与 Gradle 配置自动同步，
                    // 避免硬编码导致界面版本与实际安装包不一致
                    text = "纯净饮水 v${com.water.pure.BuildConfig.VERSION_NAME} · 非官方客户端，仅供个人学习使用",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
        }
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("退出登录？") },
            text = { Text("退出后需要重新用手机号登录。本地接水记录会保留。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmLogout = false
                    onLogout()
                }) { Text("退出") }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogout = false }) { Text("取消") }
            },
            shape = RoundedCornerShape(20.dp),
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空本地记录？") },
            text = { Text("此操作不可撤销，服务端的历史订单不受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    onClearOrders()
                }) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("取消") }
            },
            shape = RoundedCornerShape(20.dp),
        )
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
        LiquidGlass(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
            Column(modifier = Modifier.padding(18.dp)) { content() }
        }
    }
}

@Composable
private fun InfoLine(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 单价输入框 */
@Composable
private fun PriceField(
    label: String,
    text: String,
    onTextChange: (String) -> Unit,
    onValidValue: (Double) -> Unit,
    hint: String,
) {
    val parsed = text.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val isError = parsed == null

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = text,
                onValueChange = { newText ->
                    onTextChange(newText)
                    newText.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }?.let(onValidValue)
                },
                modifier = Modifier.width(120.dp),
                singleLine = true,
                isError = isError,
                suffix = { Text(hint, style = MaterialTheme.typography.bodySmall) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(12.dp),
            )
        }
        if (isError) {
            Text(
                text = "请输入大于 0 的数字，当前仍沿用上次有效单价",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

private fun formatPriceText(value: Double): String =
    BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
