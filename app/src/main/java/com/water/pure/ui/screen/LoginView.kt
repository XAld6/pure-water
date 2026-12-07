package com.water.pure.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.water.pure.BuildConfig
import com.water.pure.ui.UiState
import com.water.pure.ui.designsystem.AppleCard
import com.water.pure.ui.designsystem.ApplePrimaryButton
import com.water.pure.ui.designsystem.AppleTonalButton
import com.water.pure.ui.designsystem.OpticalWaterEmblem
import com.water.pure.ui.theme.LocalAppleColors
import com.water.pure.ui.theme.tabular
import com.water.pure.util.SmsCodeExtractor

/**
 * Apple ID / iCloud 风格极简登录页。
 *
 * - 顶部柔和环境光晕 + 光学水波徽章（替代旧版简笔画水滴）
 * - 纯净分组表单卡片 + 粘贴完整短信智能提取验证码 + 6 位自动提交
 * - 内联状态与错误反馈，登录成功后自动切回首页接水台
 */
@Composable
fun LoginView(
    state: UiState,
    onPhoneChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onSendCode: () -> Unit,
    onLogin: () -> Unit,
    onCheckUpdate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val apple = LocalAppleColors.current
    val codeSent = state.sentTo == state.phone && state.phone.isNotEmpty()
    val countdown = state.smsSeconds

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(apple.canvas),
    ) {
        // 顶部柔和极淡环境光晕（仅点缀，不喧宾夺主）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            apple.aqua.copy(alpha = if (apple.isDark) 0.14f else 0.12f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 24.dp)
                .padding(top = 42.dp, bottom = 120.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            OpticalWaterEmblem(size = 86.dp, animated = true)

            Spacer(Modifier.height(18.dp))

            Text(
                text = "纯净饮水",
                style = MaterialTheme.typography.displaySmall,
                color = apple.labelPrimary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "清爽、可靠、无广告的饮水客户端",
                style = MaterialTheme.typography.bodyMedium,
                color = apple.labelSecondary,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(30.dp))

            AppleCard(cornerRadius = 24.dp) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = "手机号登录",
                        style = MaterialTheme.typography.titleMedium,
                        color = apple.labelPrimary,
                    )
                    Spacer(Modifier.height(14.dp))

                    OutlinedTextField(
                        value = state.phone,
                        onValueChange = onPhoneChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.tabular(),
                        label = { Text("手机号") },
                        placeholder = { Text("输入 11 位手机号") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = apple.accent,
                            unfocusedBorderColor = apple.separator,
                            focusedContainerColor = apple.cardSecondary,
                            unfocusedContainerColor = apple.cardSecondary,
                        ),
                    )

                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = state.code,
                            onValueChange = { raw ->
                                val digits = SmsCodeExtractor.extract(raw)
                                val changed = digits != state.code
                                onCodeChange(digits)
                                if (changed && digits.length == 6 && !state.loggingIn && state.phone.length == 11) {
                                    onLogin()
                                }
                            },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.tabular(),
                            label = { Text("验证码") },
                            placeholder = { Text("4-6 位数字") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = apple.accent,
                                unfocusedBorderColor = apple.separator,
                                focusedContainerColor = apple.cardSecondary,
                                unfocusedContainerColor = apple.cardSecondary,
                            ),
                        )

                        AppleTonalButton(
                            text = when {
                                state.sendingCode -> "发送中"
                                countdown > 0 -> "${countdown}s"
                                else -> "获取验证码"
                            },
                            onClick = onSendCode,
                            enabled = !state.sendingCode && countdown == 0 && state.phone.length == 11,
                            height = 54.dp,
                            cornerRadius = 14.dp,
                        )
                    }

                    AnimatedVisibility(
                        visible = codeSent && state.loginError == null,
                        enter = fadeIn(),
                        exit = fadeOut(),
                    ) {
                        Row(
                            modifier = Modifier.padding(top = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = apple.green,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "验证码已发送，可直接粘贴完整短信自动识别",
                                style = MaterialTheme.typography.bodySmall,
                                color = apple.green,
                            )
                        }
                    }

                    state.loginError?.let { errorText ->
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = apple.red,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = errorText,
                                style = MaterialTheme.typography.bodySmall,
                                color = apple.red,
                            )
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    ApplePrimaryButton(
                        text = if (state.loggingIn) "登录中…" else "登录",
                        onClick = onLogin,
                        enabled = !state.loggingIn && state.phone.length == 11 && state.code.length in 4..6,
                        loading = state.loggingIn,
                        modifier = Modifier.fillMaxWidth(),
                        height = 52.dp,
                        cornerRadius = 15.dp,
                    )
                }
            }

            Spacer(Modifier.height(22.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = apple.labelTertiary,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "凭证经系统 Keystore 加密保存在本机，仅直连官方服务",
                    style = MaterialTheme.typography.bodySmall,
                    color = apple.labelTertiary,
                    fontWeight = FontWeight.Normal,
                )
            }

            Spacer(Modifier.height(12.dp))

            val pending = state.availableUpdate
            Text(
                text = when {
                    state.checkingUpdate -> "正在检查更新…"
                    pending != null -> "发现新版本 ${pending.tagName} · 点此更新"
                    else -> "v${BuildConfig.VERSION_NAME} · 检查更新"
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (pending != null) apple.accent else apple.labelSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !state.checkingUpdate, onClick = onCheckUpdate)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}
