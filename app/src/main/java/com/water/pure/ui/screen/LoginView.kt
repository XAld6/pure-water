package com.water.pure.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.water.pure.ui.UiState
import com.water.pure.ui.component.LiquidGlass
import com.water.pure.ui.component.LiquidGlassButton
import com.water.pure.ui.component.MascotState
import com.water.pure.ui.component.WaterMascot
import com.water.pure.ui.theme.LocalGlassColors
import com.water.pure.util.SmsCodeExtractor

/**
 * 登录视图。
 *
 * 设计要点：
 * 1. **吉祥物彩蛋**（参考哔哩哔哩登录页）：输入手机号时小滴看着你，
 *    输入验证码时它自觉捂上眼睛 —— 「我不看你的密码」的隐私隐喻。
 * 2. **液态玻璃卡片**：表单放在半透明玻璃上，背景水波渐变透出。
 * 3. **内联反馈**：发送成功/失败/登录结果都在卡片内直接可见，
 *    不依赖可能被遮挡的 Snackbar。
 */
@Composable
fun LoginView(
    state: UiState,
    onPhoneChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onSendCode: () -> Unit,
    onLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalGlassColors.current
    val codeSent = state.sentTo == state.phone
    val countdown = state.smsSeconds

    // 验证码聚焦状态：聚焦时吉祥物捂眼睛
    var codeFocused by remember { mutableStateOf(false) }

    // 吉祥物状态机
    val mascotState = when {
        state.loggedIn -> MascotState.Happy
        codeFocused || state.code.isNotEmpty() -> MascotState.Covering
        state.phone.isNotEmpty() -> MascotState.Watching
        else -> MascotState.Idle
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        glass.waveStart.copy(alpha = 0.18f),
                        MaterialTheme.colorScheme.background,
                    ),
                ),
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(16.dp))

            // 吉祥物
            WaterMascot(
                state = mascotState,
                lookProgress = state.phone.length / 11f,
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = "纯净饮水",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(28.dp))

            // 液态玻璃表单卡
            LiquidGlass(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(22.dp)) {
                    OutlinedTextField(
                        value = state.phone,
                        onValueChange = onPhoneChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("手机号") },
                        placeholder = { Text("11 位手机号") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.35f),
                        ),
                    )
                    Spacer(Modifier.height(12.dp))

                    LiquidGlassButton(
                        onClick = onSendCode,
                        enabled = !state.sendingCode && countdown == 0 && state.phone.length == 11,
                        modifier = Modifier.fillMaxWidth(),
                        accent = glass.waveEnd,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = when {
                                    state.sendingCode -> "发送中…"
                                    countdown > 0 -> "已发送，${countdown}s 后可重发"
                                    else -> "获取验证码"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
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
                                Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = glass.money,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.size(6.dp))
                            Text(
                                text = "验证码已发送，注意查收短信",
                                style = MaterialTheme.typography.bodySmall,
                                color = glass.money,
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    OutlinedTextField(
                        value = state.code,
                        onValueChange = { raw ->
                            // 兼容粘贴完整短信原文，优先提取独立 4–6 位验证码，避免混入「5 分钟」等数字
                            val digits = SmsCodeExtractor.extract(raw)
                            val changed = digits != state.code
                            onCodeChange(digits)
                            // 填满 6 位自动提交，省一次点击；内容未变化时不重复提交
                            if (changed && digits.length == 6 && !state.loggingIn && state.phone.length == 11) {
                                onLogin()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { codeFocused = it.isFocused },
                        singleLine = true,
                        label = { Text("验证码") },
                        placeholder = { Text("短信里的 4-6 位数字") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.35f),
                        ),
                    )

                    Spacer(Modifier.height(18.dp))

                    LiquidGlassButton(
                        onClick = onLogin,
                        enabled = !state.loggingIn && state.phone.length == 11 && state.code.length in 4..6,
                        modifier = Modifier.fillMaxWidth(),
                        accent = MaterialTheme.colorScheme.primary,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (state.loggingIn) "登录中…" else "登录",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    state.loginError?.let { errorText ->
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.size(6.dp))
                            Text(
                                text = errorText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            Text(
                text = "登录后可查询设备、接水和核对订单。凭证加密保存在本机。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
