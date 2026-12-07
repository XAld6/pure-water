package com.water.pure.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.water.pure.data.BalanceData
import com.water.pure.data.DeviceItem

/**
 * 接水前的确认面板。
 *
 * 【为什么需要它】
 * 早期版本点「开始接水」直接进入流程，用户在过程中才发现：
 *  - 平台替自己开通了先享后付（小额免密支付）通道；
 *  - 积分被自动抵扣；
 *  - 余额不足却已经启动设备。
 *
 * 现在把三件事摊开在用户面前：设备、余额、两项开关。
 * 资金授权（免密支付）必须是**明示同意**，默认关闭。
 */
@Composable
fun PourConfirmDialog(
    device: DeviceItem,
    balance: BalanceData?,
    afterPayConsented: Boolean,
    usePoints: Boolean,
    onConfirm: (allowAfterPay: Boolean, usePoints: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var allowAfterPay by remember(device.key) { mutableStateOf(afterPayConsented) }
    var points by remember(device.key) { mutableStateOf(usePoints) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = { Text("开始接水") },
        text = {
            Column {
                Text(
                    text = device.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                device.shopName?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(Modifier.height(12.dp))

                if (balance != null) {
                    DataRow("小票余额", "¥${balance.ticketText}")
                    DataRow("可用积分", balance.pointsText)
                } else {
                    Text(
                        text = "余额尚未加载，接水前建议先刷新。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(Modifier.height(12.dp))

                SwitchRow(
                    title = "使用积分抵扣",
                    description = "关闭后本笔接水不会用积分抵扣。",
                    checked = points,
                    onCheckedChange = { points = it },
                )

                Spacer(Modifier.height(8.dp))

                SwitchRow(
                    title = "同意使用先享后付通道",
                    description = "接水需要平台的小额免密支付通道。只有打开这个开关，本应用才会向平台申请开通；" +
                        "你随时可以在支付宝「支付设置 → 免密支付/自动扣款」里关闭。" +
                        "若关闭后解锁失败提示需要开通，可回到这里打开。",
                    checked = allowAfterPay,
                    onCheckedChange = { allowAfterPay = it },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(allowAfterPay, points) }) { Text("开始接水") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun SwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** 支付通道说明卡（设置页复用） */
@Composable
fun PaymentNotice(text: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.size(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
