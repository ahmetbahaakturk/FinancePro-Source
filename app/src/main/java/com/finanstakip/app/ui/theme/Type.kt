package com.finanstakip.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private fun recordText(size: Int, height: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = FontFamily.Default,
    fontSize = size.sp,
    lineHeight = height.sp,
    fontWeight = weight,
    letterSpacing = 0.sp,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)

val Typography = Typography(
    headlineLarge = recordText(28, 34, FontWeight.SemiBold),
    headlineMedium = recordText(26, 31, FontWeight.SemiBold),
    headlineSmall = recordText(22, 27, FontWeight.SemiBold),
    titleLarge = recordText(20, 24, FontWeight.SemiBold),
    titleMedium = recordText(16, 20, FontWeight.SemiBold),
    titleSmall = recordText(14, 18, FontWeight.SemiBold),
    bodyLarge = recordText(16, 21),
    bodyMedium = recordText(14, 19),
    bodySmall = recordText(12, 16),
    labelLarge = recordText(13, 17, FontWeight.SemiBold),
    labelMedium = recordText(12, 16, FontWeight.Medium),
    labelSmall = recordText(11, 14),
)
