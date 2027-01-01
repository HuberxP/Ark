package com.huberxp.ark

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

private val outfit = FontFamily(
    Font(R.font.outfit_regular, FontWeight.Normal),
    Font(R.font.outfit_semibold, FontWeight.Medium),
    Font(R.font.outfit_semibold, FontWeight.SemiBold),
    Font(R.font.outfit_bold, FontWeight.Bold),
)

/** Los tamaños de Material con la letra Outfit en toda la app. */
val tipografia = Typography().run {
    copy(
        headlineSmall = headlineSmall.copy(fontFamily = outfit),
        titleLarge = titleLarge.copy(fontFamily = outfit, fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.copy(fontFamily = outfit),
        titleSmall = titleSmall.copy(fontFamily = outfit),
        bodyLarge = bodyLarge.copy(fontFamily = outfit),
        bodyMedium = bodyMedium.copy(fontFamily = outfit),
        bodySmall = bodySmall.copy(fontFamily = outfit),
        labelLarge = labelLarge.copy(fontFamily = outfit),
        labelMedium = labelMedium.copy(fontFamily = outfit),
        labelSmall = labelSmall.copy(fontFamily = outfit),
    )
}
