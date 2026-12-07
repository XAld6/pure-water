package com.water.pure.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.water.pure.data.DiagnosticsReport
import com.water.pure.ui.designsystem.AppleCircleIconButton
import com.water.pure.ui.designsystem.AppleDivider
import com.water.pure.ui.designsystem.AppleInsetGroup
import com.water.pure.ui.designsystem.AppleKeyValueRow
import com.water.pure.ui.designsystem.AppleSectionHeader
import com.water.pure.ui.designsystem.AppleTonalButton
import com.water.pure.ui.theme.LocalAppleColors
import com.water.pure.ui.theme.tabular
import com.water.pure.util.DateFormats

/**
 * 诊断信息页：协议版本、账号命名空间（脱敏）、结算闸门状态、通知状态与最近错误码。
 *
 * 设计目的是「反馈问题时一次性给全」：以前用户只能说「接水卡住了」，
 * 现在把协议版本、会话阶段、是否已提交结算、服务端错误码都摊开，便于定位。
 * 这里不展示 token、手机号与完整订单号。
 */
@Composable
fun DiagnosticsScreen(
    report: DiagnosticsReport,
    onCopy: (String) -> Unit,
    onClear: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val apple = LocalAppleColors.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(apple.canvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "诊断信息",
                    style = MaterialTheme.typography.headlineSmall,
                    color = apple.labelPrimary,
                    modifier = Modifier.weight(1f),
                )
                AppleCircleIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "关闭",
                    onClick = onClose,
                    tint = apple.labelSecondary,
                )
            }
        }

        item(key = "app") {
            Column {
                AppleSectionHeader("应用与协议")
                Spacer(Modifier.height(4.dp))
                AppleInsetGroup {
                    AppleKeyValueRow("应用版本", "${report.appVersion} (${report.versionCode})")
                    AppleDivider(startIndent = 16.dp)
                    AppleKeyValueRow("构建类型", report.buildType)
                    AppleDivider(startIndent = 16.dp)
                    AppleKeyValueRow("协议版本", report.protocolVersion)
                    AppleDivider(startIndent = 16.dp)
                    AppleKeyValueRow("接口域名", report.apiHost)
                }
            }
        }

        item(key = "account") {
            Column {
                AppleSectionHeader("账号与支付")
                Spacer(Modifier.height(4.dp))
                AppleInsetGroup {
                    AppleKeyValueRow("登录状态", if (report.loggedIn) "已登录" else "未登录")
                    AppleDivider(startIndent = 16.dp)
                    AppleKeyValueRow("账号命名空间", report.accountScopeMasked)
                    AppleDivider(startIndent = 16.dp)
                    AppleKeyValueRow("先享后付授权", if (report.afterPayConsented) "已开启" else "未开启")
                    AppleDivider(startIndent = 16.dp)
                    AppleKeyValueRow("积分抵扣", if (report.usePoints) "已开启" else "未开启")
                }
            }
        }

        item(key = "data") {
            Column {
                AppleSectionHeader("本机数据与通知")
                Spacer(Modifier.height(4.dp))
                AppleInsetGroup {
                    AppleKeyValueRow("本地订单", "${report.orderCount} 条")
                    AppleDivider(startIndent = 16.dp)
                    AppleKeyValueRow("手动补水", "${report.manualEntryCount} 条")
                    AppleDivider(startIndent = 16.dp)
                    AppleKeyValueRow(
                        "系统通知权限",
                        if (report.notificationsAllowed) "已授权" else "未授权",
                        valueColor = if (report.notificationsAllowed) apple.green else apple.red,
                    )
                    AppleDivider(startIndent = 16.dp)
                    AppleKeyValueRow("每日提醒", if (report.notifyDailyReminder) "开" else "关")
                    AppleDivider(startIndent = 16.dp)
                    AppleKeyValueRow("余额提醒", if (report.notifyLowBalance) "开" else "关")
                    AppleDivider(startIndent = 16.dp)
                    AppleKeyValueRow("接水提醒", if (report.notifyPourAlerts) "开" else "关")
                }
            }
        }

        item(key = "sessions") {
            Column {
                AppleSectionHeader("未结算会话（${report.sessions.size}）")
                Spacer(Modifier.height(4.dp))
                AppleInsetGroup {
                    if (report.sessions.isEmpty()) {
                        Text(
                            text = "当前没有未结算的接水会话",
                            style = MaterialTheme.typography.bodyMedium,
                            color = apple.labelSecondary,
                            modifier = Modifier.padding(16.dp),
                        )
                    } else {
                        report.sessions.forEachIndexed { index, line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall,
                                color = apple.labelPrimary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            )
                            if (index < report.sessions.lastIndex) AppleDivider(startIndent = 16.dp)
                        }
                    }
                }
            }
        }

        item(key = "errors") {
            Column {
                AppleSectionHeader("最近错误（${report.recentErrors.size}）")
                Spacer(Modifier.height(4.dp))
                AppleInsetGroup {
                    if (report.recentErrors.isEmpty()) {
                        Text(
                            text = "暂无错误记录",
                            style = MaterialTheme.typography.bodyMedium,
                            color = apple.labelSecondary,
                            modifier = Modifier.padding(16.dp),
                        )
                    } else {
                        report.recentErrors.reversed().forEachIndexed { index, entry ->
                            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                                Text(
                                    text = "${DateFormats.formatDateTime(entry.at)} · ${entry.kind}" +
                                        (entry.code?.let { " · code=$it" } ?: ""),
                                    style = MaterialTheme.typography.labelMedium.tabular(),
                                    color = apple.labelSecondary,
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = entry.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = apple.labelPrimary,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                            if (index < report.recentErrors.lastIndex) AppleDivider(startIndent = 16.dp)
                        }
                    }
                }
            }
        }

        item(key = "actions") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppleTonalButton(
                    text = "复制诊断信息",
                    onClick = { onCopy(report.toShareText()) },
                    icon = Icons.Rounded.ContentCopy,
                    modifier = Modifier.fillMaxWidth(),
                    height = 46.dp,
                )
                AppleTonalButton(
                    text = "清空错误记录",
                    onClick = onClear,
                    icon = Icons.Rounded.DeleteOutline,
                    tint = apple.red,
                    modifier = Modifier.fillMaxWidth(),
                    height = 46.dp,
                )
                Text(
                    text = "诊断信息已脱敏：不包含 token、手机号与完整订单号，可放心粘贴到问题反馈中。",
                    style = MaterialTheme.typography.bodySmall,
                    color = apple.labelTertiary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}
