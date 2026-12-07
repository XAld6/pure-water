package com.water.pure.ui.screen

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.water.pure.ui.designsystem.AppleCard
import com.water.pure.ui.designsystem.AppleCircleIconButton
import com.water.pure.ui.designsystem.AppleDivider
import com.water.pure.ui.designsystem.AppleEmptyState
import com.water.pure.ui.designsystem.AppleInsetGroup
import com.water.pure.ui.designsystem.AppleLoadingState
import com.water.pure.ui.theme.LocalAppleColors

/**
 * 扫码识别设备页（扫码完成后自动添加并直达接水确认抽屉）。
 */
@Composable
fun ScanScreen(
    onResult: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val apple = LocalAppleColors.current
    val context = LocalContext.current
    BackHandler(onBack = onClose)

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var launched by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> hasPermission = granted }

    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (contents.isNullOrBlank()) onClose() else onResult(contents)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    LaunchedEffect(hasPermission, launched) {
        if (hasPermission && !launched) {
            launched = true
            scanLauncher.launch(
                ScanOptions().apply {
                    setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    setPrompt("将饮水机二维码置于取景框内")
                    setBeepEnabled(false)
                    setOrientationLocked(true)
                    setCaptureActivity(PortraitCaptureActivity::class.java)
                },
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(apple.canvas)
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "扫描设备二维码",
                style = MaterialTheme.typography.headlineSmall,
                color = apple.labelPrimary,
                fontWeight = FontWeight.Bold,
            )
            AppleCircleIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "关闭",
                onClick = onClose,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            if (!hasPermission) {
                AppleCard {
                    AppleEmptyState(
                        title = "需要相机权限",
                        description = "仅用于扫描饮水机二维码，不会拍摄或上传任何照片。",
                        icon = Icons.Rounded.QrCodeScanner,
                        actionLabel = "前往权限设置",
                        onAction = {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null),
                                ),
                            )
                        },
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AppleLoadingState("正在启动相机…")
                    Spacer(Modifier.height(12.dp))
                    AppleInsetGroup {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "扫码小贴士",
                                style = MaterialTheme.typography.titleSmall,
                                color = apple.labelPrimary,
                            )
                            Spacer(Modifier.height(10.dp))
                            TipRow("屏幕过亮", "饮水机电子屏发白时可略微侧倾避开高光")
                            AppleDivider(startIndent = 0.dp, modifier = Modifier.padding(vertical = 8.dp))
                            TipRow("保持距离", "距离二维码约 15–20 厘米，确保完整入框")
                            AppleDivider(startIndent = 0.dp, modifier = Modifier.padding(vertical = 8.dp))
                            TipRow("识别即接水", "扫码成功后会自动打开接水确认抽屉")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TipRow(title: String, desc: String) {
    val apple = LocalAppleColors.current
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = apple.accent,
            modifier = Modifier.width(78.dp),
        )
        Text(
            text = desc,
            style = MaterialTheme.typography.bodySmall,
            color = apple.labelSecondary,
            modifier = Modifier.weight(1f),
        )
    }
}
