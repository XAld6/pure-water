package com.water.pure.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * 清爽水蓝色板。
 *
 * 设计语言：玻璃感 + 水波渐变 + 柔和层次。
 * 主色取自清澈水体的青蓝色，辅助色取自气泡泡沫的浅青与暖阳高光。
 */
// Light
val primaryLight = Color(0xFF0277BD)          // 深水蓝
val onPrimaryLight = Color(0xFFFFFFFF)
val primaryContainerLight = Color(0xFFB3E5FC) // 浅水蓝
val onPrimaryContainerLight = Color(0xFF003D5B)
val secondaryLight = Color(0xFF4A8A9E)         // 青灰
val onSecondaryLight = Color(0xFFFFFFFF)
val secondaryContainerLight = Color(0xFFD4EEF5)
val onSecondaryContainerLight = Color(0xFF0E3B47)
val tertiaryLight = Color(0xFF5A7C9C)          // 雾蓝
val onTertiaryLight = Color(0xFFFFFFFF)
val tertiaryContainerLight = Color(0xFFDEEBF7)
val onTertiaryContainerLight = Color(0xFF17364F)
val errorLight = Color(0xFFBA1A1A)
val onErrorLight = Color(0xFFFFFFFF)
val errorContainerLight = Color(0xFFFFDAD6)
val onErrorContainerLight = Color(0xFF410002)
val backgroundLight = Color(0xFFF2F9FC)        // 极浅蓝白
val onBackgroundLight = Color(0xFF0E1A21)
val surfaceLight = Color(0xFFFFFFFF)
val onSurfaceLight = Color(0xFF0E1A21)
val surfaceVariantLight = Color(0xFFDCE9EF)
val onSurfaceVariantLight = Color(0xFF3F5A66)
val outlineLight = Color(0xFF6D8B99)
val outlineVariantLight = Color(0xFFBDCDD5)
val scrimLight = Color(0xFF000000)
val inverseSurfaceLight = Color(0xFF28343A)
val inverseOnSurfaceLight = Color(0xFFEDF4F7)
val inversePrimaryLight = Color(0xFF81D4FA)
val surfaceDimLight = Color(0xFFD2DEE4)
val surfaceBrightLight = Color(0xFFFFFFFF)
val surfaceContainerLowestLight = Color(0xFFFFFFFF)
val surfaceContainerLowLight = Color(0xFFF2F9FC)
val surfaceContainerLight = Color(0xFFEBF3F7)
val surfaceContainerHighLight = Color(0xFFE3EDF2)
val surfaceContainerHighestLight = Color(0xFFDBE7ED)

// Dark
val primaryDark = Color(0xFF81D4FA)
val onPrimaryDark = Color(0xFF00334D)
val primaryContainerDark = Color(0xFF004E72)
val onPrimaryContainerDark = Color(0xFFB3E5FC)
val secondaryDark = Color(0xFFB2D2DD)
val onSecondaryDark = Color(0xFF1C3943)
val secondaryContainerDark = Color(0xFF335361)
val onSecondaryContainerDark = Color(0xFFD4EEF5)
val tertiaryDark = Color(0xFFC2D6E9)
val onTertiaryDark = Color(0xFF2B4358)
val tertiaryContainerDark = Color(0xFF425C73)
val onTertiaryContainerDark = Color(0xFFDEEBF7)
val errorDark = Color(0xFFFFB4AB)
val onErrorDark = Color(0xFF690005)
val errorContainerDark = Color(0xFF93000A)
val onErrorContainerDark = Color(0xFFFFDAD6)
val backgroundDark = Color(0xFF0B1216)
val onBackgroundDark = Color(0xFFDCE7ED)
val surfaceDark = Color(0xFF121B20)
val onSurfaceDark = Color(0xFFDCE7ED)
val surfaceVariantDark = Color(0xFF3F5A66)
val onSurfaceVariantDark = Color(0xFFBDCDD5)
val outlineDark = Color(0xFF76939F)
val outlineVariantDark = Color(0xFF3F5A66)
val scrimDark = Color(0xFF000000)
val inverseSurfaceDark = Color(0xFFDCE7ED)
val inverseOnSurfaceDark = Color(0xFF28343A)
val inversePrimaryDark = Color(0xFF0277BD)
val surfaceDimDark = Color(0xFF0B1216)
val surfaceBrightDark = Color(0xFF29363C)
val surfaceContainerLowestDark = Color(0xFF070C0F)
val surfaceContainerLowDark = Color(0xFF0F171B)
val surfaceContainerDark = Color(0xFF131C21)
val surfaceContainerHighDark = Color(0xFF1B262B)
val surfaceContainerHighestDark = Color(0xFF243036)

/** 玻璃卡片背景（半透明） */
val glassLight = Color(0xCCFFFFFF)
val glassDark = Color(0xCC1B262B)

/** 水波渐变起止色 */
val waveStartLight = Color(0xFF4FC3F7)
val waveEndLight = Color(0xFF0277BD)
val waveStartDark = Color(0xFF0288D1)
val waveEndDark = Color(0xFF01579B)

/**
 * 承载白色大字的「深水」渐变。
 *
 * 【为什么单独定义】余额卡与接水面板会在渐变上放白色数字。
 * 浅色主题的 waveStart(#4FC3F7) 上白字对比度只有约 2.1:1，读不清；
 * 这里统一用更深的蓝（白字对比度 ≥ 4.5:1），视觉上仍然是水色。
 */
val heroStartLight = Color(0xFF0277BD)
val heroEndLight = Color(0xFF01579B)
val heroStartDark = Color(0xFF01579B)
val heroEndDark = Color(0xFF003A5C)

/** 气泡高光 */
val bubbleHighlight = Color(0xFFFFFFFF)

/** 金额正向色 */
val moneyGreenLight = Color(0xFF00897B)
val moneyGreenDark = Color(0xFF4DB6AC)
