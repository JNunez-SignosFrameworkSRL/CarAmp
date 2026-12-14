package com.junior0310.caramp.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import com.junior0310.caramp.R

class CoreFont(
    val fontName: String,
    val fontFamily: () -> FontFamily,
) {
    companion object {
        fun fromValue(fontName: String, fontFamily: FontFamily) = CoreFont(
            fontName = fontName,
            fontFamily = { fontFamily }
        )
    }
}

object CoreBuiltinFonts {
    val Inter = CoreFont.fromValue(
        fontName = "Inter",
        fontFamily = FontFamily(
            Font(R.font.inter_regular, FontWeight.Normal),
            Font(R.font.inter_bold, FontWeight.Bold),
        ),
    )

    val Poppins = CoreFont.fromValue(
        fontName = "Poppins",
        fontFamily = FontFamily(
            Font(R.font.roboto_regular, FontWeight.Normal),
            Font(R.font.roboto_bold, FontWeight.Bold)
        ),
    )

    val DMSans = CoreFont.fromValue(
        fontName = "DM Sans",
        fontFamily = FontFamily(
            Font(R.font.dmsans_regular, FontWeight.Normal),
            Font(R.font.dmsans_bold, FontWeight.Bold)
        ),
    )

    val Roboto = CoreFont.fromValue(
        fontName = "Roboto",
        fontFamily = FontFamily(
            Font(R.font.roboto_regular, FontWeight.Normal),
            Font(R.font.roboto_bold, FontWeight.Bold)
        ),
    )

    val ProductSans = CoreFont.fromValue(
        fontName = "Product Sans",
        fontFamily = FontFamily(
            Font(R.font.productsans_regular, FontWeight.Normal),
            Font(R.font.productsans_bold, FontWeight.Bold)
        ),
    )

    // BigCar: Oxanium — techy display font (variable weight axis).
    @OptIn(ExperimentalTextApi::class)
    val Oxanium = CoreFont.fromValue(
        fontName = "Oxanium",
        fontFamily = FontFamily(
            Font(
                R.font.oxanium,
                FontWeight.Normal,
                variationSettings = FontVariation.Settings(FontVariation.weight(400)),
            ),
            Font(
                R.font.oxanium,
                FontWeight.Bold,
                variationSettings = FontVariation.Settings(FontVariation.weight(700)),
            ),
        ),
    )
}

object CoreTypography {
    val defaultFont = CoreBuiltinFonts.Inter
    val all = mapOf(
        CoreBuiltinFonts.Inter.fontName to CoreBuiltinFonts.Inter,
        CoreBuiltinFonts.Poppins.fontName to CoreBuiltinFonts.Poppins,
        CoreBuiltinFonts.DMSans.fontName to CoreBuiltinFonts.DMSans,
        CoreBuiltinFonts.Roboto.fontName to CoreBuiltinFonts.Roboto,
        CoreBuiltinFonts.ProductSans.fontName to CoreBuiltinFonts.ProductSans,
        CoreBuiltinFonts.Oxanium.fontName to CoreBuiltinFonts.Oxanium,
    )

    fun resolveFont(name: String?) = all[name] ?: defaultFont

    fun toTypography(font: CoreFont, textDirection: TextDirection): Typography {
        val fontFamily = font.fontFamily()
        return Typography().run {
            copy(
                displayLarge = displayLarge.copy(
                    fontFamily = fontFamily,
                    textDirection = textDirection,
                ),
                displayMedium = displayMedium.copy(
                    fontFamily = fontFamily,
                    textDirection = textDirection,
                ),
                displaySmall = displaySmall.copy(
                    fontFamily = fontFamily,
                    textDirection = textDirection,
                ),
                headlineLarge = headlineLarge.copy(
                    fontFamily = fontFamily,
                    textDirection = textDirection,
                ),
                headlineMedium = headlineMedium.copy(
                    fontFamily = fontFamily,
                    textDirection = textDirection,
                ),
                headlineSmall = headlineSmall.copy(
                    fontFamily = fontFamily,
                    textDirection = textDirection,
                ),
                titleLarge = titleLarge.copy(
                    fontFamily = fontFamily,
                    textDirection = textDirection,
                ),
                titleMedium = titleMedium.copy(
                    fontFamily = fontFamily,
                    textDirection = textDirection,
                ),
                titleSmall = titleSmall.copy(
                    fontFamily = fontFamily,
                    textDirection = textDirection,
                ),
                bodyLarge = bodyLarge.copy(
                    fontFamily = fontFamily,
                    textDirection = textDirection,
                ),
                bodyMedium = bodyMedium.copy(
                    fontFamily = fontFamily,
                    textDirection = textDirection,
                ),
                bodySmall = bodySmall.copy(
                    fontFamily = fontFamily,
                    textDirection = textDirection,
                ),
                labelLarge = labelLarge.copy(
                    fontFamily = fontFamily,
                    textDirection = textDirection,
                ),
                labelMedium = labelMedium.copy(
                    fontFamily = fontFamily,
                    textDirection = textDirection,
                ),
                labelSmall = labelSmall.copy(
                    fontFamily = fontFamily,
                    textDirection = textDirection,
                ),
            )
        }
    }
}
