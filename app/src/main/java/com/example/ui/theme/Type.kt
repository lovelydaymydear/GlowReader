package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

val LiterataFontFamily = FontFamily(Font(R.font.literata, FontWeight.Normal))
val LoraFontFamily = FontFamily(Font(R.font.lora, FontWeight.Normal))
val MerriweatherFontFamily = FontFamily(Font(R.font.merriweather, FontWeight.Normal))
val CrimsonProFontFamily = FontFamily(Font(R.font.crimson_pro, FontWeight.Normal))
val CormorantGaramondFontFamily = FontFamily(Font(R.font.cormorant_garamond, FontWeight.Normal))
val PlusJakartaSansFontFamily = FontFamily(Font(R.font.plus_jakarta_sans, FontWeight.Normal))
val NunitoFontFamily = FontFamily(Font(R.font.nunito, FontWeight.Normal))
val JetBrainsMonoFontFamily = FontFamily(Font(R.font.jetbrains_mono, FontWeight.Normal))
val InterFontFamily = FontFamily(Font(R.font.inter, FontWeight.Normal))
val OutfitFontFamily = FontFamily(Font(R.font.outfit, FontWeight.Normal))
val SpaceGroteskFontFamily = FontFamily(Font(R.font.space_grotesk, FontWeight.Normal))
val ManropeFontFamily = FontFamily(Font(R.font.manrope, FontWeight.Normal))
val DmSansFontFamily = FontFamily(Font(R.font.dm_sans, FontWeight.Normal))

enum class ReaderFontOption(
    val displayName: String,
    val styleTag: String,
    val fontFamily: FontFamily
) {
    LITERATA("Literata", "Serifa editorial", LiterataFontFamily),
    LORA("Lora", "Literária clássica", LoraFontFamily),
    MERRIWEATHER("Merriweather", "Alta legibilidade", MerriweatherFontFamily),
    CRIMSON_PRO("Crimson Pro", "Livro impresso", CrimsonProFontFamily),
    CORMORANT("Cormorant", "Elegante", CormorantGaramondFontFamily),
    JAKARTA("Jakarta Sans", "Sans moderna", PlusJakartaSansFontFamily),
    NUNITO("Nunito", "Suave e limpa", NunitoFontFamily),
    MONO("JetBrains Mono", "Monoespaçada", JetBrainsMonoFontFamily)
}

enum class UiFontOption(
    val displayName: String,
    val styleTag: String,
    val fontFamily: FontFamily
) {
    SYSTEM_DEFAULT("Glow Padrão", "Lora + Jakarta", PlusJakartaSansFontFamily),
    INTER("Inter", "Clean e precisa", InterFontFamily),
    JAKARTA("Plus Jakarta", "Moderna e fluida", PlusJakartaSansFontFamily),
    OUTFIT("Outfit", "Geométrica suave", OutfitFontFamily),
    MANROPE("Manrope", "Nitidez moderna", ManropeFontFamily),
    DM_SANS("DM Sans", "Compacta editorial", DmSansFontFamily),
    SPACE_GROTESK("Space Grotesk", "Visual futurista", SpaceGroteskFontFamily),
    NUNITO("Nunito", "Arredondada leve", NunitoFontFamily),
    LORA("Lora", "Clássica literária", LoraFontFamily),
    LITERATA("Literata", "Editorial serifada", LiterataFontFamily),
    MONO("JetBrains Mono", "Estilo técnico", JetBrainsMonoFontFamily)
}

fun buildAppTypography(
    uiFontOption: UiFontOption = UiFontOption.SYSTEM_DEFAULT,
    uiFontScale: Float = 1.0f
): Typography {
    val s = uiFontScale.safeFiniteCoerced(1.0f, 0.80f, 1.40f)
    val displayFamily = if (uiFontOption == UiFontOption.SYSTEM_DEFAULT) LoraFontFamily else uiFontOption.fontFamily
    val uiFamily = uiFontOption.fontFamily
    val monoOrUi = if (uiFontOption == UiFontOption.SYSTEM_DEFAULT) JetBrainsMonoFontFamily else uiFontOption.fontFamily

    return Typography(
        displaySmall = TextStyle(
            fontFamily = displayFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = (30f * s).sp,
            lineHeight = (38f * s).sp
        ),
        headlineMedium = TextStyle(
            fontFamily = displayFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = (24f * s).sp,
            lineHeight = (32f * s).sp
        ),
        headlineSmall = TextStyle(
            fontFamily = uiFamily,
            fontWeight = FontWeight.Bold,
            fontSize = (20f * s).sp,
            lineHeight = (28f * s).sp
        ),
        titleLarge = TextStyle(
            fontFamily = uiFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = (18f * s).sp,
            lineHeight = (26f * s).sp
        ),
        titleMedium = TextStyle(
            fontFamily = uiFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = (16f * s).sp,
            lineHeight = (22f * s).sp
        ),
        titleSmall = TextStyle(
            fontFamily = uiFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = (14f * s).sp,
            lineHeight = (20f * s).sp
        ),
        bodyLarge = TextStyle(
            fontFamily = uiFamily,
            fontWeight = FontWeight.Normal,
            fontSize = (16f * s).sp,
            lineHeight = (24f * s).sp
        ),
        bodyMedium = TextStyle(
            fontFamily = uiFamily,
            fontWeight = FontWeight.Normal,
            fontSize = (14f * s).sp,
            lineHeight = (20f * s).sp
        ),
        bodySmall = TextStyle(
            fontFamily = uiFamily,
            fontWeight = FontWeight.Normal,
            fontSize = (12f * s).sp,
            lineHeight = (16f * s).sp
        ),
        labelLarge = TextStyle(
            fontFamily = uiFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = (14f * s).sp,
            lineHeight = (20f * s).sp
        ),
        labelMedium = TextStyle(
            fontFamily = uiFamily,
            fontWeight = FontWeight.Medium,
            fontSize = (12f * s).sp,
            lineHeight = (16f * s).sp
        ),
        labelSmall = TextStyle(
            fontFamily = monoOrUi,
            fontWeight = FontWeight.Medium,
            fontSize = (11f * s).sp,
            lineHeight = (14f * s).sp
        )
    )
}

val AppTypography: Typography by lazy { buildAppTypography() }
