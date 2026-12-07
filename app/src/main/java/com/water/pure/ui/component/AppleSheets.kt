package com.water.pure.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.water.pure.data.ApkVerification
import com.water.pure.data.BalanceData
import com.water.pure.data.BillingValues
import com.water.pure.data.DeviceItem
import com.water.pure.data.ManualHydrationEntry
import com.water.pure.data.ManualHydrationStore
import com.water.pure.data.OrderRecord
import com.water.pure.data.ReleaseUpdate
import com.water.pure.data.SettingsStore
import com.water.pure.domain.HydrationInsights
import com.water.pure.ui.designsystem.AppleDivider
import com.water.pure.ui.designsystem.AppleInsetGroup
import com.water.pure.ui.designsystem.AppleKeyValueRow
import com.water.pure.ui.designsystem.ApplePrimaryButton
import com.water.pure.ui.designsystem.AppleSheetHeader
import com.water.pure.ui.designsystem.AppleStatusPill
import com.water.pure.ui.designsystem.AppleSwitch
import com.water.pure.ui.designsystem.AppleTonalButton
import com.water.pure.ui.designsystem.OpticalWaterEmblem
import com.water.pure.ui.theme.LocalAppleColors
import com.water.pure.ui.theme.tabular
import com.water.pure.util.DateFormats
import com.water.pure.util.DurationFormat
import java.util.Locale

/**
 * 接水确认底部抽屉（替代旧版 AlertDialog）。
 * 保持资金授权明示同意与余额零值拦截红线，用 Apple Sheet 清晰呈现设备、余额与两项开关。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PourConfirmSheet(
    device: DeviceItem,
    balance: BalanceData?,
    lowBalance: Boolean,
    afterPayConsented: Boolean,
    usePoints: Boolean,
    onConfirm: (allowAfterPay: Boolean, usePoints: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val apple = LocalAppleColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var allowAfterPay by remember(device.key) { mutableStateOf(afterPayConsented) }
    var points by remember(device.key) { mutableStateOf(usePoints) }
    val ticketCents = balance?.ticketCents
    val noUsableBalance = ticketCents != null && ticketCents <= 0L && !points
    val isHot = SettingsStore.isHotWater(device.displayName) ||
        SettingsStore.isHotWater(device.goodsName.orEmpty())

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = apple.canvas,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = apple.separator) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            AppleSheetHeader(
                title = "确认接水",
                subtitle = device.shopName?.takeIf { it.isNotBlank() },
                onClose = onDismiss,
            )

            // 设备与余额信息卡
            AppleInsetGroup {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = device.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = apple.labelPrimary,
                        )
                        if (device.alias != null && !device.goodsName.isNullOrBlank() && device.alias != device.goodsName) {
                            Text(
                                text = device.goodsName,
                                style = MaterialTheme.typography.bodySmall,
                                color = apple.labelSecondary,
                            )
                        }
                    }
                    AppleStatusPill(
                        text = if (isHot) "开水" else "直饮水",
                        tint = if (isHot) apple.orange else apple.aqua,
                    )
                }

                if (balance != null) {
                    AppleDivider()
                    AppleKeyValueRow(
                        label = "小票余额",
                        value = "¥${balance.ticketText}",
                        valueColor = if (lowBalance || (ticketCents != null && ticketCents <= 0L)) apple.orange else apple.labelPrimary,
                        emphasize = true,
                    )
                    AppleDivider()
                    AppleKeyValueRow(
                        label = "可用积分",
                        value = balance.pointsText,
                    )
                } else {
                    AppleDivider()
                    Text(
                        text = "余额尚未加载，接水前建议先刷新余额。",
                        style = MaterialTheme.typography.bodySmall,
                        color = apple.labelSecondary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // 支付选项组
            AppleInsetGroup {
                SheetSwitchRow(
                    title = "使用积分抵扣",
                    description = "关闭后本笔接水不携带积分优惠。",
                    checked = points,
                    onCheckedChange = { points = it },
                )
                AppleDivider()
                SheetSwitchRow(
                    title = "允许先享后付（小额免密）",
                    description = "开启后本次接水向平台申请小额免密支付并仅为当前账号记住选择；关闭不影响已在支付平台签约的协议。",
                    checked = allowAfterPay,
                    onCheckedChange = { allowAfterPay = it },
                )
            }

            if (noUsableBalance) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(apple.red.copy(alpha = if (apple.isDark) 0.18f else 0.10f))
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = apple.red,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "小票余额为 0 且已关闭积分抵扣，无法接水。请开启积分抵扣或到官方客户端充值。",
                        style = MaterialTheme.typography.bodySmall,
                        color = apple.red,
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            ApplePrimaryButton(
                text = "开始接水",
                onClick = { onConfirm(allowAfterPay, points) },
                enabled = !noUsableBalance,
                icon = Icons.Rounded.WaterDrop,
                modifier = Modifier.fillMaxWidth(),
                height = 52.dp,
            )
        }
    }
}

/**
 * 订单明细电子收据底部抽屉（Apple Wallet 交易详情风格）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrderDetailSheet(
    order: OrderRecord,
    displayName: String,
    normalPrice: Double,
    hotPrice: Double,
    showWaterEstimate: Boolean,
    onCopyOrderNo: (String) -> Unit,
    onShareReceipt: () -> Unit,
    onDismiss: () -> Unit,
) {
    val apple = LocalAppleColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val rate = if (SettingsStore.isHotWater(order.goodsName)) hotPrice else normalPrice
    val liters = BillingValues.estimatedLiters(order.originPrice, rate)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = apple.canvas,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = apple.separator) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            AppleSheetHeader(
                title = "消费凭证",
                subtitle = displayName,
                onClose = onDismiss,
            )

            // 居中大额收据头
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "¥",
                        style = MaterialTheme.typography.headlineSmall,
                        color = apple.labelPrimary,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = order.paidYuan?.let { "%.2f".format(Locale.ROOT, it) } ?: "待确认",
                        style = MaterialTheme.typography.displayLarge.tabular(),
                        color = apple.labelPrimary,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (order.timeUnknown) "完成时间未知"
                    else DateFormats.formatDateTime(order.completedAt),
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = apple.labelSecondary,
                )
            }

            Spacer(Modifier.height(14.dp))

            AppleInsetGroup {
                if (order.originPrice != "-") {
                    AppleKeyValueRow("订单原价", "¥${order.originPrice}")
                    AppleDivider()
                }
                if (order.ticketCost != "-") {
                    AppleKeyValueRow("小票抵扣", "-¥${order.ticketCost}", valueColor = apple.green)
                    AppleDivider()
                }
                if (order.integralCost != "-") {
                    AppleKeyValueRow("积分抵扣", "-¥${order.integralCost}", valueColor = apple.green)
                    AppleDivider()
                }
                order.otherPromotions.forEach { promo ->
                    AppleKeyValueRow(
                        label = "优惠（类型 ${promo.promotionType ?: "-"}）",
                        value = promo.discountAmount?.let { "-¥$it" } ?: "-",
                        valueColor = apple.green,
                    )
                    AppleDivider()
                }
                if (order.durationSeconds > 0) {
                    val dur = if (order.durationSeconds >= 60) {
                        "${DurationFormat.formatDuration(order.durationSeconds)}（${order.durationSeconds}秒）"
                    } else {
                        "${order.durationSeconds} 秒"
                    }
                    AppleKeyValueRow("接水时长", dur)
                    AppleDivider()
                }
                if (showWaterEstimate && liters != null) {
                    AppleKeyValueRow("估算水量", "约 %.2f 升".format(Locale.ROOT, liters), valueColor = apple.aqua)
                    AppleDivider()
                }
                AppleKeyValueRow("订单号", order.orderNo)
            }

            Spacer(Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AppleTonalButton(
                    text = "复制订单号",
                    onClick = { onCopyOrderNo(order.orderNo) },
                    icon = Icons.Rounded.ContentCopy,
                    modifier = Modifier.weight(1f),
                    height = 48.dp,
                )
                ApplePrimaryButton(
                    text = "分享凭证",
                    onClick = onShareReceipt,
                    icon = Icons.Rounded.Share,
                    modifier = Modifier.weight(1f),
                    height = 48.dp,
                )
            }
        }
    }
}

/**
 * 设备管理底部抽屉：替代杂乱堆砌在设备卡片上的编辑/置顶/删除图标。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceManageSheet(
    device: DeviceItem,
    isDefault: Boolean,
    usage: HydrationInsights.DeviceUsage?,
    onSaveAlias: (String) -> Unit,
    onSetDefault: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val apple = LocalAppleColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var alias by remember(device.key) { mutableStateOf(device.alias.orEmpty()) }
    var confirmRemove by remember(device.key) { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = apple.canvas,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = apple.separator) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            AppleSheetHeader(
                title = device.displayName,
                subtitle = device.shopName?.takeIf { it.isNotBlank() }
                    ?: device.goodsName?.takeIf { it != device.displayName },
                onClose = onDismiss,
            )

            if (usage != null) {
                AppleInsetGroup {
                    AppleKeyValueRow("累计接水", "${usage.count} 次")
                    AppleDivider()
                    AppleKeyValueRow("累计实付", "¥%.2f".format(Locale.ROOT, usage.totalYuan))
                    usage.lastUsedAt?.let { lastAt ->
                        AppleDivider()
                        AppleKeyValueRow("上次使用", DateFormats.formatMonthDayTime(lastAt))
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            // 别名编辑卡
            AppleInsetGroup {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "自定义名称（如「宿舍一楼」「图书馆 3F」）",
                        style = MaterialTheme.typography.labelMedium,
                        color = apple.labelSecondary,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = alias,
                        onValueChange = { alias = it.take(24) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text(device.goodsName ?: "留空恢复默认名称") },
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = apple.accent,
                            unfocusedBorderColor = apple.separator,
                            focusedContainerColor = apple.cardSecondary,
                            unfocusedContainerColor = apple.cardSecondary,
                        ),
                    )
                    Spacer(Modifier.height(12.dp))
                    ApplePrimaryButton(
                        text = "保存名称",
                        onClick = { onSaveAlias(alias.trim()) },
                        modifier = Modifier.fillMaxWidth(),
                        height = 46.dp,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AppleTonalButton(
                    text = if (isDefault) "已是常用主设备" else "设为常用主设备",
                    onClick = onSetDefault,
                    enabled = !isDefault,
                    icon = if (isDefault) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    tint = if (isDefault) apple.orange else apple.accent,
                    modifier = Modifier.weight(1f),
                    height = 46.dp,
                )
                if (device.manual) {
                    AppleTonalButton(
                        text = if (confirmRemove) "再次点击确认移除" else "移除设备",
                        onClick = {
                            if (confirmRemove) onRemove() else confirmRemove = true
                        },
                        icon = Icons.Rounded.DeleteOutline,
                        tint = apple.red,
                        modifier = Modifier.weight(1f),
                        height = 46.dp,
                    )
                }
            }
        }
    }
}

/**
 * 每日饮水目标 & 低余额提醒设置抽屉。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HydrationGoalSheet(
    dailyGoalMl: Int,
    lowBalanceThresholdYuan: Double,
    onSelectGoalMl: (Int) -> Unit,
    onSelectLowBalanceThreshold: (Double) -> Unit,
    onDismiss: () -> Unit,
) {
    val apple = LocalAppleColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val goalPresets = listOf(1000, 1500, 2000, 2500, 3000)
    val alertPresets = listOf(0.0 to "关闭", 1.0 to "¥1", 2.0 to "¥2", 5.0 to "¥5", 10.0 to "¥10")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = apple.canvas,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = apple.separator) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
        ) {
            AppleSheetHeader(
                title = "饮水目标与余额提醒",
                subtitle = "按个人习惯定制首页圆环与低余额提示",
                onClose = onDismiss,
            )

            AppleInsetGroup {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "每日饮水目标",
                            style = MaterialTheme.typography.titleSmall,
                            color = apple.labelPrimary,
                        )
                        Text(
                            text = "${dailyGoalMl} mL",
                            style = MaterialTheme.typography.titleSmall.tabular(),
                            color = apple.aqua,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        goalPresets.forEach { preset ->
                            PresetChip(
                                label = "${preset} mL",
                                selected = dailyGoalMl == preset,
                                accent = apple.aqua,
                                onClick = { onSelectGoalMl(preset) },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            AppleInsetGroup {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "低余额预警阈值",
                            style = MaterialTheme.typography.titleSmall,
                            color = apple.labelPrimary,
                        )
                        Text(
                            text = if (lowBalanceThresholdYuan <= 0.0) "已关闭"
                            else "≤ ¥%.0f 提示".format(Locale.ROOT, lowBalanceThresholdYuan),
                            style = MaterialTheme.typography.titleSmall.tabular(),
                            color = apple.orange,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        alertPresets.forEach { (value, label) ->
                            PresetChip(
                                label = label,
                                selected = kotlin.math.abs(lowBalanceThresholdYuan - value) < 0.01,
                                accent = apple.orange,
                                onClick = { onSelectLowBalanceThreshold(value) },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            ApplePrimaryButton(
                text = "完成",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                height = 48.dp,
            )
        }
    }
}

@Composable
private fun PresetChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    val apple = LocalAppleColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) accent else apple.fillSecondary,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.tabular(),
            color = if (selected) Color.White else apple.labelPrimary,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun SheetSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val apple = LocalAppleColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = apple.labelPrimary,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = apple.labelSecondary,
            )
        }
        AppleSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/**
 * Apple 软件更新底部抽屉：展示新版本对比、更新日志，并通过系统浏览器直链下载 APK。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateAvailableSheet(
    update: ReleaseUpdate,
    currentVersion: String,
    downloading: Boolean = false,
    progress: Int = 0,
    downloadedBytes: Long = 0L,
    totalBytes: Long = 0L,
    downloadError: String? = null,
    apkReady: Boolean = false,
    canInstallPackages: Boolean = true,
    onStartDownload: () -> Unit = {},
    onCancelDownload: () -> Unit = {},
    onInstall: () -> Unit = {},
    onOpenInstallSettings: () -> Unit = {},
    onDownloadApk: () -> Unit,
    onOpenReleasePage: () -> Unit,
    onIgnoreVersion: () -> Unit,
    onDismiss: () -> Unit,
) {
    val apple = LocalAppleColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = apple.canvas,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = apple.separator) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
        ) {
            AppleSheetHeader(
                title = "发现新版本",
                subtitle = update.publishedDate?.let { "发布于 $it · Gitee Releases" } ?: "来自 Gitee Releases",
                onClose = onDismiss,
            )

            // 版本总览头
            AppleInsetGroup {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OpticalWaterEmblem(size = 54.dp, animated = false)
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = update.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = apple.labelPrimary,
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AppleStatusPill(
                                text = "v${currentVersion.substringBefore('-')} → ${update.tagName}",
                                tint = apple.accent,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // 更新内容日志
            AppleInsetGroup {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "更新内容",
                        style = MaterialTheme.typography.labelMedium,
                        color = apple.labelSecondary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = update.notes,
                        style = MaterialTheme.typography.bodyMedium,
                        color = apple.labelPrimary,
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            if (downloading) {
                AppleInsetGroup {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "正在下载",
                                style = MaterialTheme.typography.labelMedium,
                                color = apple.labelSecondary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = if (progress >= 0) "$progress%" else "已下载",
                                style = MaterialTheme.typography.labelMedium,
                                color = apple.accent,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        if (progress >= 0) {
                            LinearProgressIndicator(
                                progress = { progress / 100f },
                                modifier = Modifier.fillMaxWidth().height(6.dp),
                                color = apple.accent,
                                trackColor = apple.separator,
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(6.dp),
                                color = apple.accent,
                                trackColor = apple.separator,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (totalBytes > 0L) {
                                    "${ApkVerification.formatBytes(downloadedBytes)} / ${ApkVerification.formatBytes(totalBytes)}"
                                } else {
                                    ApkVerification.formatBytes(downloadedBytes)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = apple.labelTertiary,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "取消下载",
                                style = MaterialTheme.typography.bodySmall,
                                color = apple.labelSecondary,
                                modifier = Modifier.clickable { onCancelDownload() },
                            )
                        }
                    }
                }
            } else {
                ApplePrimaryButton(
                    text = when {
                        apkReady && canInstallPackages -> "安装更新"
                        apkReady -> "去允许安装"
                        downloadError != null -> "重试应用内更新"
                        update.apkDownloadUrl == null -> "前往下载页面"
                        else -> "立即更新"
                    },
                    onClick = when {
                        apkReady && canInstallPackages -> onInstall
                        apkReady -> onOpenInstallSettings
                        downloadError != null -> onStartDownload
                        update.apkDownloadUrl == null -> onDownloadApk
                        else -> onStartDownload
                    },
                    icon = when {
                        apkReady && canInstallPackages -> Icons.Rounded.SystemUpdate
                        apkReady -> Icons.Rounded.Lock
                        downloadError != null -> Icons.Rounded.Refresh
                        else -> Icons.Rounded.Download
                    },
                    modifier = Modifier.fillMaxWidth(),
                    height = 52.dp,
                )

                val hint = when {
                    downloadError != null -> downloadError
                    apkReady && !canInstallPackages -> "系统尚未允许本应用安装应用，开启后返回点击安装"
                    apkReady -> "已校验签名，仅需在系统弹窗里确认覆盖安装"
                    !update.apkFileName.isNullOrBlank() -> {
                        val size = update.apkSizeBytes?.let { " · ${ApkVerification.formatBytes(it)}" }
                        "应用内下载安装，无需跳转浏览器${size ?: ""}"
                    }
                    else -> null
                }
                if (hint != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (downloadError != null) apple.red else apple.labelTertiary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.CenterHorizontally),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AppleTonalButton(
                    text = "浏览器下载",
                    onClick = onDownloadApk,
                    icon = Icons.Rounded.OpenInNew,
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                )
                AppleTonalButton(
                    text = "Release 详情",
                    onClick = onOpenReleasePage,
                    icon = Icons.Rounded.OpenInNew,
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                )
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = "暂不提示此版本",
                style = MaterialTheme.typography.bodySmall,
                color = apple.labelSecondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onIgnoreVersion() }
                    .padding(vertical = 10.dp)
                    .align(Alignment.CenterHorizontally),
            )
        }
    }
}

/**
 * 手动补水底部抽屉：记录饮水机之外的饮水（瓶装水、宿舍水壶等）。
 *
 * 只写本机，不产生订单、不触碰任何资金接口；写盘失败时如实提示，不假装已记录。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ManualHydrationSheet(
    todayMl: Int?,
    manualMl: Int,
    goalMl: Int,
    entriesToday: List<ManualHydrationEntry>,
    onAdd: (Int) -> Unit,
    onRemove: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val apple = LocalAppleColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = apple.canvas,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = apple.separator) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
        ) {
            AppleSheetHeader(
                title = "手动补水",
                subtitle = "瓶装水、宿舍水壶等饮水机之外的水也计入今日进度",
                onClose = onDismiss,
            )

            AppleInsetGroup {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "今日进度",
                            style = MaterialTheme.typography.titleSmall,
                            color = apple.labelPrimary,
                        )
                        Text(
                            text = if (todayMl != null) "$todayMl / $goalMl mL" else "尚无记录",
                            style = MaterialTheme.typography.titleSmall.tabular(),
                            color = apple.aqua,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (manualMl > 0) "其中手动记录 $manualMl mL" else "还没有手动记录",
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = apple.labelSecondary,
                    )
                    Spacer(Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ManualHydrationStore.PRESET_ML.forEach { preset ->
                            PresetChip(
                                label = "+$preset mL",
                                selected = false,
                                accent = apple.aqua,
                                onClick = { onAdd(preset) },
                            )
                        }
                    }
                }
            }

            if (entriesToday.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                AppleInsetGroup {
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        entriesToday.forEachIndexed { index, entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WaterDrop,
                                    contentDescription = null,
                                    tint = apple.aqua,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = "${entry.milliliters} mL",
                                    style = MaterialTheme.typography.bodyLarge.tabular(),
                                    color = apple.labelPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = DateFormats.formatClock(entry.id),
                                    style = MaterialTheme.typography.bodyMedium.tabular(),
                                    color = apple.labelSecondary,
                                )
                                Spacer(Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onRemove(entry.id) }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "删除这条记录",
                                        tint = apple.red,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            if (index < entriesToday.lastIndex) {
                                AppleDivider(startIndent = 44.dp)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            ApplePrimaryButton(
                text = "完成",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                height = 48.dp,
            )
        }
    }
}
