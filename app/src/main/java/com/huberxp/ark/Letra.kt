package com.huberxp.ark

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

private val chakra = FontFamily(
    Font(R.font.chakra_petch_medium, FontWeight.Normal),
    Font(R.font.chakra_petch_semibold, FontWeight.Medium),
    Font(R.font.chakra_petch_semibold, FontWeight.SemiBold),
    Font(R.font.chakra_petch_bold, FontWeight.Bold),
)

/** Los tamaños de Material con la letra Chakra Petch en toda la app. */
val tipografia = Typography().run {
    copy(
        headlineSmall = headlineSmall.copy(fontFamily = chakra, fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(fontFamily = chakra, fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.copy(fontFamily = chakra, fontWeight = FontWeight.Bold),
        titleSmall = titleSmall.copy(fontFamily = chakra),
        bodyLarge = bodyLarge.copy(fontFamily = chakra),
        bodyMedium = bodyMedium.copy(fontFamily = chakra),
        bodySmall = bodySmall.copy(fontFamily = chakra),
        labelLarge = labelLarge.copy(fontFamily = chakra),
        labelMedium = labelMedium.copy(fontFamily = chakra),
        labelSmall = labelSmall.copy(fontFamily = chakra),
    )
}
