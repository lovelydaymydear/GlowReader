package com.example.ui.theme

import androidx.compose.ui.graphics.Color

enum class ReaderThemeMode(
    val displayName: String,
    val description: String,
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val onBackground: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val outline: Color,
    val segmentHighlight: Color,
    val wordHighlightBg: Color,
    val wordHighlightText: Color,
    val glowPrimary: Color,
    val glowSecondary: Color
) {
    AURORA_GLOW(
        displayName = "Aurora Neon",
        description = "Noite profunda com brilho ciano e violeta",
        isDark = true,
        background = Color(0xFF070B16),
        surface = Color(0xFF10172B),
        surfaceVariant = Color(0xFF1A2340),
        onBackground = Color(0xFFEDF2FF),
        onSurface = Color(0xFFEDF2FF),
        onSurfaceVariant = Color(0xFFA2B3D9),
        primary = Color(0xFF22D3EE),
        onPrimary = Color(0xFF031A22),
        primaryContainer = Color(0xFF0D3849),
        onPrimaryContainer = Color(0xFFA5F3FC),
        secondary = Color(0xFFC084FC),
        outline = Color(0xFF2E3C64),
        segmentHighlight = Color(0xFF16294A),
        wordHighlightBg = Color(0xFF22D3EE),
        wordHighlightText = Color(0xFF04131A),
        glowPrimary = Color(0xFF22D3EE),
        glowSecondary = Color(0xFFC084FC)
    ),
    NATURE_FOREST(
        displayName = "Natureza Floresta",
        description = "Esmeralda viva com luz solar suave",
        isDark = true,
        background = Color(0xFF061612),
        surface = Color(0xFF0C241D),
        surfaceVariant = Color(0xFF14352B),
        onBackground = Color(0xFFE8F7F0),
        onSurface = Color(0xFFE8F7F0),
        onSurfaceVariant = Color(0xFF9BC6B3),
        primary = Color(0xFF34D399),
        onPrimary = Color(0xFF032217),
        primaryContainer = Color(0xFF0F4432),
        onPrimaryContainer = Color(0xFFA7F3D0),
        secondary = Color(0xFFFBBF24),
        outline = Color(0xFF245242),
        segmentHighlight = Color(0xFF133A2E),
        wordHighlightBg = Color(0xFF34D399),
        wordHighlightText = Color(0xFF031F15),
        glowPrimary = Color(0xFF10B981),
        glowSecondary = Color(0xFFFBBF24)
    ),
    NATURE_SUNSET(
        displayName = "Natureza Pôr do Sol",
        description = "Brisa dourada com coral vibrante",
        isDark = false,
        background = Color(0xFFFFF8F2),
        surface = Color(0xFFFFEFE2),
        surfaceVariant = Color(0xFFFCE0CA),
        onBackground = Color(0xFF241610),
        onSurface = Color(0xFF241610),
        onSurfaceVariant = Color(0xFF754E3E),
        primary = Color(0xFFF43F5E),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFD6DD),
        onPrimaryContainer = Color(0xFF4C0519),
        secondary = Color(0xFFF59E0B),
        outline = Color(0xFFE6C2A8),
        segmentHighlight = Color(0xFFFFE4C4),
        wordHighlightBg = Color(0xFFF43F5E),
        wordHighlightText = Color(0xFFFFFFFF),
        glowPrimary = Color(0xFFFF5A5F),
        glowSecondary = Color(0xFFFFB703)
    ),
    GOTHIC_VELVET(
        displayName = "Gótico Carmesim",
        description = "Veludo negro, rosa carmesim e ametista",
        isDark = true,
        background = Color(0xFF0B060F),
        surface = Color(0xFF160D1E),
        surfaceVariant = Color(0xFF241530),
        onBackground = Color(0xFFF6ECF2),
        onSurface = Color(0xFFF6ECF2),
        onSurfaceVariant = Color(0xFFC2A3BA),
        primary = Color(0xFFFB7185),
        onPrimary = Color(0xFF2E0410),
        primaryContainer = Color(0xFF541227),
        onPrimaryContainer = Color(0xFFFFD6DF),
        secondary = Color(0xFFA855F7),
        outline = Color(0xFF442654),
        segmentHighlight = Color(0xFF311634),
        wordHighlightBg = Color(0xFFE11D48),
        wordHighlightText = Color(0xFFFFFFFF),
        glowPrimary = Color(0xFFE11D48),
        glowSecondary = Color(0xFFA855F7)
    ),
    GOTHIC_CATHEDRAL(
        displayName = "Gótico Catedral",
        description = "Ardósia sombria, violeta místico e ouro",
        isDark = true,
        background = Color(0xFF0E0E15),
        surface = Color(0xFF171723),
        surfaceVariant = Color(0xFF232336),
        onBackground = Color(0xFFECEAF5),
        onSurface = Color(0xFFECEAF5),
        onSurfaceVariant = Color(0xFFA8A4C4),
        primary = Color(0xFFC084FC),
        onPrimary = Color(0xFF230A3D),
        primaryContainer = Color(0xFF3D1E63),
        onPrimaryContainer = Color(0xFFF0D9FF),
        secondary = Color(0xFFEAB308),
        outline = Color(0xFF393754),
        segmentHighlight = Color(0xFF282346),
        wordHighlightBg = Color(0xFFC084FC),
        wordHighlightText = Color(0xFF140524),
        glowPrimary = Color(0xFFA855F7),
        glowSecondary = Color(0xFFEAB308)
    ),
    SAGE(
        displayName = "Bosque Sereno",
        description = "Verde botânico claro e relaxante",
        isDark = false,
        background = Color(0xFFECF7F1),
        surface = Color(0xFFDFEFE6),
        surfaceVariant = Color(0xFFCDE4D8),
        onBackground = Color(0xFF10281D),
        onSurface = Color(0xFF10281D),
        onSurfaceVariant = Color(0xFF3E6352),
        primary = Color(0xFF059669),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFBAF2D8),
        onPrimaryContainer = Color(0xFF022C1E),
        secondary = Color(0xFF0EA5E9),
        outline = Color(0xFFA5CCB8),
        segmentHighlight = Color(0xFFC7EBD8),
        wordHighlightBg = Color(0xFF059669),
        wordHighlightText = Color(0xFFFFFFFF),
        glowPrimary = Color(0xFF10B981),
        glowSecondary = Color(0xFF38BDF8)
    ),
    NIGHT(
        displayName = "Noite Estrelada",
        description = "Azul cósmico com âmbar luminoso",
        isDark = true,
        background = Color(0xFF0E1528),
        surface = Color(0xFF17213C),
        surfaceVariant = Color(0xFF222F52),
        onBackground = Color(0xFFE9EFFA),
        onSurface = Color(0xFFE9EFFA),
        onSurfaceVariant = Color(0xFFA2B2D4),
        primary = Color(0xFFFFB703),
        onPrimary = Color(0xFF231600),
        primaryContainer = Color(0xFF4F3806),
        onPrimaryContainer = Color(0xFFFFE099),
        secondary = Color(0xFF60A5FA),
        outline = Color(0xFF33426B),
        segmentHighlight = Color(0xFF203059),
        wordHighlightBg = Color(0xFFFFB703),
        wordHighlightText = Color(0xFF121828),
        glowPrimary = Color(0xFFFFB703),
        glowSecondary = Color(0xFF3B82F6)
    ),
    OLED(
        displayName = "OLED Abismo",
        description = "Preto puro com brilho turquesa",
        isDark = true,
        background = Color(0xFF000000),
        surface = Color(0xFF0C1018),
        surfaceVariant = Color(0xFF161C2B),
        onBackground = Color(0xFFE2E8F4),
        onSurface = Color(0xFFE2E8F4),
        onSurfaceVariant = Color(0xFF94A0B8),
        primary = Color(0xFF2DD4BF),
        onPrimary = Color(0xFF021D1A),
        primaryContainer = Color(0xFF0C3B36),
        onPrimaryContainer = Color(0xFF99F6E4),
        secondary = Color(0xFFF59E0B),
        outline = Color(0xFF263044),
        segmentHighlight = Color(0xFF11232E),
        wordHighlightBg = Color(0xFF2DD4BF),
        wordHighlightText = Color(0xFF000000),
        glowPrimary = Color(0xFF2DD4BF),
        glowSecondary = Color(0xFFF59E0B)
    ),
    IVORY(
        displayName = "Papel Marfim",
        description = "Branco quente com destaque vibrante",
        isDark = false,
        background = Color(0xFFFAF6EE),
        surface = Color(0xFFF2EADF),
        surfaceVariant = Color(0xFFE6DAC9),
        onBackground = Color(0xFF1E1B18),
        onSurface = Color(0xFF1E1B18),
        onSurfaceVariant = Color(0xFF5D5348),
        primary = Color(0xFFEA580C),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFDCC7),
        onPrimaryContainer = Color(0xFF391500),
        secondary = Color(0xFF0284C7),
        outline = Color(0xFFD0C4B0),
        segmentHighlight = Color(0xFFFFEED1),
        wordHighlightBg = Color(0xFFEA580C),
        wordHighlightText = Color(0xFFFFFFFF),
        glowPrimary = Color(0xFFF97316),
        glowSecondary = Color(0xFF0EA5E9)
    ),
    SEPIA(
        displayName = "Sépia Dourado",
        description = "Pergaminho suave para leitura clássica",
        isDark = false,
        background = Color(0xFFF3E6CE),
        surface = Color(0xFFEAD9BA),
        surfaceVariant = Color(0xFFDFCAA6),
        onBackground = Color(0xFF3A281A),
        onSurface = Color(0xFF3A281A),
        onSurfaceVariant = Color(0xFF6B523E),
        primary = Color(0xFFB45309),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFBD5BA),
        onPrimaryContainer = Color(0xFF321300),
        secondary = Color(0xFF0D9488),
        outline = Color(0xFFC5B08E),
        segmentHighlight = Color(0xFFE7CE9F),
        wordHighlightBg = Color(0xFFD97706),
        wordHighlightText = Color(0xFFFFFFFF),
        glowPrimary = Color(0xFFD97706),
        glowSecondary = Color(0xFF14B8A6)
    ),
    BOOK_COVER_DARK(
        displayName = "Capa do Livro (Escuro)",
        description = "Adapta as cores e o brilho à capa do livro atual",
        isDark = true,
        background = Color(0xFF0D111C),
        surface = Color(0xFF151C2E),
        surfaceVariant = Color(0xFF202A42),
        onBackground = Color(0xFFF1F5FF),
        onSurface = Color(0xFFF1F5FF),
        onSurfaceVariant = Color(0xFFAEC0E0),
        primary = Color(0xFF38BDF8),
        onPrimary = Color(0xFF031926),
        primaryContainer = Color(0xFF113854),
        onPrimaryContainer = Color(0xFFD6F0FF),
        secondary = Color(0xFFF472B6),
        outline = Color(0xFF334366),
        segmentHighlight = Color(0xFF1A2B4A),
        wordHighlightBg = Color(0xFF38BDF8),
        wordHighlightText = Color(0xFF031521),
        glowPrimary = Color(0xFF38BDF8),
        glowSecondary = Color(0xFFF472B6)
    ),
    BOOK_COVER_LIGHT(
        displayName = "Capa do Livro (Claro)",
        description = "Papel suave tingido pela tonalidade da capa",
        isDark = false,
        background = Color(0xFFF7F8FC),
        surface = Color(0xFFEEF1F9),
        surfaceVariant = Color(0xFFE0E5F2),
        onBackground = Color(0xFF161A26),
        onSurface = Color(0xFF161A26),
        onSurfaceVariant = Color(0xFF4F5973),
        primary = Color(0xFF2563EB),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFDBE7FF),
        onPrimaryContainer = Color(0xFF0A245C),
        secondary = Color(0xFFDB2777),
        outline = Color(0xFFC3CCE0),
        segmentHighlight = Color(0xFFDFEAFF),
        wordHighlightBg = Color(0xFF2563EB),
        wordHighlightText = Color(0xFFFFFFFF),
        glowPrimary = Color(0xFF3B82F6),
        glowSecondary = Color(0xFFEC4899)
    ),
    BOOK_COVER_EDITORIAL_SLATE(
        displayName = "Capa Editorial Fosco",
        description = "Fundo escuro orgânico e suave tingido pela capa",
        isDark = true,
        background = Color(0xFF121614),
        surface = Color(0xFF1B211E),
        surfaceVariant = Color(0xFF252D29),
        onBackground = Color(0xFFF4F1EA),
        onSurface = Color(0xFFF4F1EA),
        onSurfaceVariant = Color(0xFFB5BEB8),
        primary = Color(0xFF14B8A6),
        onPrimary = Color(0xFF04211E),
        primaryContainer = Color(0xFF113834),
        onPrimaryContainer = Color(0xFFCFFAF4),
        secondary = Color(0xFF60A5FA),
        outline = Color(0xFF313B36),
        segmentHighlight = Color(0xFF1D2C28),
        wordHighlightBg = Color(0xFF14B8A6),
        wordHighlightText = Color(0xFF041D1A),
        glowPrimary = Color(0xFF14B8A6),
        glowSecondary = Color(0xFF38BDF8)
    ),
    BOOK_COVER_AMOLED(
        displayName = "Capa do Livro (AMOLED)",
        description = "Preto OLED puro com brilho e cartões da capa",
        isDark = true,
        background = Color(0xFF000000),
        surface = Color(0xFF0E1117),
        surfaceVariant = Color(0xFF181D27),
        onBackground = Color(0xFFF8FAFF),
        onSurface = Color(0xFFF8FAFF),
        onSurfaceVariant = Color(0xFFA6B4CC),
        primary = Color(0xFF38BDF8),
        onPrimary = Color(0xFF021621),
        primaryContainer = Color(0xFF0F2D42),
        onPrimaryContainer = Color(0xFFD6F2FF),
        secondary = Color(0xFFF472B6),
        outline = Color(0xFF293449),
        segmentHighlight = Color(0xFF14243A),
        wordHighlightBg = Color(0xFF38BDF8),
        wordHighlightText = Color(0xFF00141F),
        glowPrimary = Color(0xFF38BDF8),
        glowSecondary = Color(0xFFF472B6)
    ),
    BOOK_COVER_CHROMATIC_DUSK(
        displayName = "Capa Cromática (Duo)",
        description = "Névoa intensa unindo a cor da capa e tom complementar",
        isDark = true,
        background = Color(0xFF090D16),
        surface = Color(0xFF121928),
        surfaceVariant = Color(0xFF1C273D),
        onBackground = Color(0xFFF3F6FF),
        onSurface = Color(0xFFF3F6FF),
        onSurfaceVariant = Color(0xFFAAB8D9),
        primary = Color(0xFF22D3EE),
        onPrimary = Color(0xFF031F26),
        primaryContainer = Color(0xFF11394F),
        onPrimaryContainer = Color(0xFFD4F9FF),
        secondary = Color(0xFFF59E0B),
        outline = Color(0xFF2D3E5E),
        segmentHighlight = Color(0xFF192B45),
        wordHighlightBg = Color(0xFF22D3EE),
        wordHighlightText = Color(0xFF041820),
        glowPrimary = Color(0xFF22D3EE),
        glowSecondary = Color(0xFFF59E0B)
    ),
    MIDNIGHT_SYNTH(
        displayName = "Synthwave Roxo",
        description = "Névoa roxa retrô com magenta neon e ciano",
        isDark = true,
        background = Color(0xFF100821),
        surface = Color(0xFF1A0E33),
        surfaceVariant = Color(0xFF28174A),
        onBackground = Color(0xFFF7EEFF),
        onSurface = Color(0xFFF7EEFF),
        onSurfaceVariant = Color(0xFFC9B4EB),
        primary = Color(0xFFFF4FD8),
        onPrimary = Color(0xFF2D0026),
        primaryContainer = Color(0xFF54144D),
        onPrimaryContainer = Color(0xFFFFD6F6),
        secondary = Color(0xFF22D3EE),
        outline = Color(0xFF4B2B78),
        segmentHighlight = Color(0xFF311959),
        wordHighlightBg = Color(0xFFFF4FD8),
        wordHighlightText = Color(0xFF190421),
        glowPrimary = Color(0xFFFF4FD8),
        glowSecondary = Color(0xFF22D3EE)
    ),
    NORDIC_FROST(
        displayName = "Gelo Nórdico",
        description = "Branco glacial escandinavo com azul ártico limpo",
        isDark = false,
        background = Color(0xFFF3F8FC),
        surface = Color(0xFFE7F0F7),
        surfaceVariant = Color(0xFFD6E4F0),
        onBackground = Color(0xFF0F1F2E),
        onSurface = Color(0xFF0F1F2E),
        onSurfaceVariant = Color(0xFF476075),
        primary = Color(0xFF0284C7),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFCDE9FA),
        onPrimaryContainer = Color(0xFF062E47),
        secondary = Color(0xFF6366F1),
        outline = Color(0xFFB7CDE0),
        segmentHighlight = Color(0xFFD8ECFA),
        wordHighlightBg = Color(0xFF0284C7),
        wordHighlightText = Color(0xFFFFFFFF),
        glowPrimary = Color(0xFF38BDF8),
        glowSecondary = Color(0xFF818CF8)
    ),
    MATCHA_CREAM(
        displayName = "Matchá & Creme",
        description = "Chá verde sereno sobre creme leve de leitura",
        isDark = false,
        background = Color(0xFFF6F9F1),
        surface = Color(0xFFECF2E3),
        surfaceVariant = Color(0xFFDDE7CF),
        onBackground = Color(0xFF1B2716),
        onSurface = Color(0xFF1B2716),
        onSurfaceVariant = Color(0xFF4F6344),
        primary = Color(0xFF4D7C0F),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD9F0B8),
        onPrimaryContainer = Color(0xFF1B3302),
        secondary = Color(0xFFD97706),
        outline = Color(0xFFBED0AB),
        segmentHighlight = Color(0xFFE3F2CE),
        wordHighlightBg = Color(0xFF4D7C0F),
        wordHighlightText = Color(0xFFFFFFFF),
        glowPrimary = Color(0xFF65A30D),
        glowSecondary = Color(0xFFF59E0B)
    ),
    TOKYO_CYBER(
        displayName = "Tóquio Neon",
        description = "Asfalto noturno com amarelo ácido e rosa elétrico",
        isDark = true,
        background = Color(0xFF090B10),
        surface = Color(0xFF121620),
        surfaceVariant = Color(0xFF1C2233),
        onBackground = Color(0xFFF5F7FA),
        onSurface = Color(0xFFF5F7FA),
        onSurfaceVariant = Color(0xFF9EA8BF),
        primary = Color(0xFFFACC15),
        onPrimary = Color(0xFF1C1700),
        primaryContainer = Color(0xFF473A04),
        onPrimaryContainer = Color(0xFFFEF08A),
        secondary = Color(0xFFF43F5E),
        outline = Color(0xFF2D364D),
        segmentHighlight = Color(0xFF232B3E),
        wordHighlightBg = Color(0xFFFACC15),
        wordHighlightText = Color(0xFF0F1117),
        glowPrimary = Color(0xFFFACC15),
        glowSecondary = Color(0xFFF43F5E)
    ),
    ESPRESSO_GOLD(
        displayName = "Espresso & Ouro",
        description = "Café torrado acolhedor com reflexos dourados",
        isDark = true,
        background = Color(0xFF120C09),
        surface = Color(0xFF1E140F),
        surfaceVariant = Color(0xFF2D1F17),
        onBackground = Color(0xFFF7EFE8),
        onSurface = Color(0xFFF7EFE8),
        onSurfaceVariant = Color(0xFFC4AD9B),
        primary = Color(0xFFF59E0B),
        onPrimary = Color(0xFF261400),
        primaryContainer = Color(0xFF4D3107),
        onPrimaryContainer = Color(0xFFFDE68A),
        secondary = Color(0xFFFB7185),
        outline = Color(0xFF473327),
        segmentHighlight = Color(0xFF332216),
        wordHighlightBg = Color(0xFFF59E0B),
        wordHighlightText = Color(0xFF1B1008),
        glowPrimary = Color(0xFFF59E0B),
        glowSecondary = Color(0xFFD97706)
    ),
    LAVENDER_MIST(
        displayName = "Névoa Lavanda",
        description = "Lavanda luminosa e suave para descanso visual",
        isDark = false,
        background = Color(0xFFF8F5FF),
        surface = Color(0xFFEEE8FC),
        surfaceVariant = Color(0xFFE0D6F7),
        onBackground = Color(0xFF201836),
        onSurface = Color(0xFF201836),
        onSurfaceVariant = Color(0xFF5D507D),
        primary = Color(0xFF7C3AED),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE4D6FF),
        onPrimaryContainer = Color(0xFF2C0966),
        secondary = Color(0xFFEC4899),
        outline = Color(0xFFC7B8E8),
        segmentHighlight = Color(0xFFE8DDFF),
        wordHighlightBg = Color(0xFF7C3AED),
        wordHighlightText = Color(0xFFFFFFFF),
        glowPrimary = Color(0xFF8B5CF6),
        glowSecondary = Color(0xFFF472B6)
    ),
    OCEAN_ABYSS(
        displayName = "Abismo Oceânico",
        description = "Azul abissal com brilho água-marinha bioluminescente",
        isDark = true,
        background = Color(0xFF04111D),
        surface = Color(0xFF091E30),
        surfaceVariant = Color(0xFF102C44),
        onBackground = Color(0xFFE6F6FF),
        onSurface = Color(0xFFE6F6FF),
        onSurfaceVariant = Color(0xFF8FB8D6),
        primary = Color(0xFF00E5FF),
        onPrimary = Color(0xFF002029),
        primaryContainer = Color(0xFF074254),
        onPrimaryContainer = Color(0xFFB3F7FF),
        secondary = Color(0xFF34D399),
        outline = Color(0xFF1C4666),
        segmentHighlight = Color(0xFF0E344D),
        wordHighlightBg = Color(0xFF00E5FF),
        wordHighlightText = Color(0xFF021622),
        glowPrimary = Color(0xFF00E5FF),
        glowSecondary = Color(0xFF34D399)
    ),
    ROSE_QUARTZ(
        displayName = "Quartzo Rosé",
        description = "Papel rosé sofisticado com acento framboesa",
        isDark = false,
        background = Color(0xFFFFF5F7),
        surface = Color(0xFFFCE9EE),
        surfaceVariant = Color(0xFFF6D5DF),
        onBackground = Color(0xFF2E141D),
        onSurface = Color(0xFF2E141D),
        onSurfaceVariant = Color(0xFF784B59),
        primary = Color(0xFFDB2777),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFD1E4),
        onPrimaryContainer = Color(0xFF520829),
        secondary = Color(0xFF9333EA),
        outline = Color(0xFFE3B8C5),
        segmentHighlight = Color(0xFFFFDCE8),
        wordHighlightBg = Color(0xFFDB2777),
        wordHighlightText = Color(0xFFFFFFFF),
        glowPrimary = Color(0xFFEC4899),
        glowSecondary = Color(0xFFA855F7)
    ),
    SOLARIZED_DUSK(
        displayName = "Solarized Crepúsculo",
        description = "Paleta ergonômica clássica de contraste equilibrado",
        isDark = true,
        background = Color(0xFF002B36),
        surface = Color(0xFF073642),
        surfaceVariant = Color(0xFF0E4452),
        onBackground = Color(0xFFEEE8D5),
        onSurface = Color(0xFFEEE8D5),
        onSurfaceVariant = Color(0xFF93A1A1),
        primary = Color(0xFF2AA198),
        onPrimary = Color(0xFF001F1D),
        primaryContainer = Color(0xFF0E524E),
        onPrimaryContainer = Color(0xFFA8F5EE),
        secondary = Color(0xFFB58900),
        outline = Color(0xFF285B68),
        segmentHighlight = Color(0xFF0C4856),
        wordHighlightBg = Color(0xFF2AA198),
        wordHighlightText = Color(0xFF001C24),
        glowPrimary = Color(0xFF2AA198),
        glowSecondary = Color(0xFF268BD2)
    ),
    AMOLED_CRIMSON(
        displayName = "AMOLED Rubi",
        description = "Preto OLED puro com acento rubi e economia máxima",
        isDark = true,
        background = Color(0xFF000000),
        surface = Color(0xFF10080B),
        surfaceVariant = Color(0xFF1F1016),
        onBackground = Color(0xFFFBF2F4),
        onSurface = Color(0xFFFBF2F4),
        onSurfaceVariant = Color(0xFFB899A1),
        primary = Color(0xFFFF3B5C),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF520C1A),
        onPrimaryContainer = Color(0xFFFFD6DD),
        secondary = Color(0xFFFF9F1C),
        outline = Color(0xFF3B1E28),
        segmentHighlight = Color(0xFF2B0E17),
        wordHighlightBg = Color(0xFFFF3B5C),
        wordHighlightText = Color(0xFFFFFFFF),
        glowPrimary = Color(0xFFFF3B5C),
        glowSecondary = Color(0xFFFF9F1C)
    ),
    PEACH_SORBET(
        displayName = "Pêssego Solar",
        description = "Papel pêssego vibrante com tangerina luminosa",
        isDark = false,
        background = Color(0xFFFFF7F0),
        surface = Color(0xFFFFEBDC),
        surfaceVariant = Color(0xFFFCD9BF),
        onBackground = Color(0xFF2B180D),
        onSurface = Color(0xFF2B180D),
        onSurfaceVariant = Color(0xFF7A533B),
        primary = Color(0xFFE05319),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFD8C4),
        onPrimaryContainer = Color(0xFF471600),
        secondary = Color(0xFF0D9488),
        outline = Color(0xFFE6BE9E),
        segmentHighlight = Color(0xFFFFE1CC),
        wordHighlightBg = Color(0xFFE05319),
        wordHighlightText = Color(0xFFFFFFFF),
        glowPrimary = Color(0xFFF97316),
        glowSecondary = Color(0xFF14B8A6)
    ),
    TERRACOTTA_CLAY(
        displayName = "Terracota Editorial",
        description = "Areia mediterrânea com cerâmica terracota acolhedora",
        isDark = false,
        background = Color(0xFFF9F3EC),
        surface = Color(0xFFF1E5D8),
        surfaceVariant = Color(0xFFE6D4C1),
        onBackground = Color(0xFF2B1D16),
        onSurface = Color(0xFF2B1D16),
        onSurfaceVariant = Color(0xFF6E5346),
        primary = Color(0xFFC2410C),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFDD7C4),
        onPrimaryContainer = Color(0xFF401100),
        secondary = Color(0xFF15803D),
        outline = Color(0xFFCBB4A0),
        segmentHighlight = Color(0xFFF2D8C7),
        wordHighlightBg = Color(0xFFC2410C),
        wordHighlightText = Color(0xFFFFFFFF),
        glowPrimary = Color(0xFFEA580C),
        glowSecondary = Color(0xFF16A34A)
    ),
    ROYAL_EMERALD(
        displayName = "Esmeralda Real",
        description = "Verde imperial profundo com menta e prata",
        isDark = true,
        background = Color(0xFF041410),
        surface = Color(0xFF0A241D),
        surfaceVariant = Color(0xFF13382E),
        onBackground = Color(0xFFEBFBF5),
        onSurface = Color(0xFFEBFBF5),
        onSurfaceVariant = Color(0xFF9AC9B8),
        primary = Color(0xFF10B981),
        onPrimary = Color(0xFF022116),
        primaryContainer = Color(0xFF0E4734),
        onPrimaryContainer = Color(0xFFA7F3D0),
        secondary = Color(0xFFE2E8F0),
        outline = Color(0xFF215445),
        segmentHighlight = Color(0xFF103B2F),
        wordHighlightBg = Color(0xFF10B981),
        wordHighlightText = Color(0xFF021C13),
        glowPrimary = Color(0xFF34D399),
        glowSecondary = Color(0xFF60A5FA)
    ),
    MOCHA_PAPER(
        displayName = "Papel Mocha",
        description = "Tom amêndoa aconchegante com cacau para maratonas",
        isDark = false,
        background = Color(0xFFF5EFEA),
        surface = Color(0xFFEBE0D6),
        surfaceVariant = Color(0xFFDECFC2),
        onBackground = Color(0xFF2C2019),
        onSurface = Color(0xFF2C2019),
        onSurfaceVariant = Color(0xFF685245),
        primary = Color(0xFF8C4A27),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFF2D5C4),
        onPrimaryContainer = Color(0xFF331504),
        secondary = Color(0xFF4F46E5),
        outline = Color(0xFFC7B2A2),
        segmentHighlight = Color(0xFFEAD7C7),
        wordHighlightBg = Color(0xFF8C4A27),
        wordHighlightText = Color(0xFFFFFFFF),
        glowPrimary = Color(0xFFA16207),
        glowSecondary = Color(0xFF6366F1)
    ),
    STARLIGHT_INDIGO(
        displayName = "Índigo Sideral",
        description = "Cosmos azul-índigo com lavanda elétrica e prata",
        isDark = true,
        background = Color(0xFF090B1C),
        surface = Color(0xFF121633),
        surfaceVariant = Color(0xFF1D234D),
        onBackground = Color(0xFFEEF1FF),
        onSurface = Color(0xFFEEF1FF),
        onSurfaceVariant = Color(0xFFA6B0E0),
        primary = Color(0xFF818CF8),
        onPrimary = Color(0xFF0E1340),
        primaryContainer = Color(0xFF282F70),
        onPrimaryContainer = Color(0xFFE0E7FF),
        secondary = Color(0xFF38BDF8),
        outline = Color(0xFF323C73),
        segmentHighlight = Color(0xFF1D2554),
        wordHighlightBg = Color(0xFF818CF8),
        wordHighlightText = Color(0xFF0A0D2B),
        glowPrimary = Color(0xFF818CF8),
        glowSecondary = Color(0xFF38BDF8)
    );

    val isBookCoverDynamic: Boolean
        get() = this == BOOK_COVER_DARK ||
            this == BOOK_COVER_LIGHT ||
            this == BOOK_COVER_EDITORIAL_SLATE ||
            this == BOOK_COVER_AMOLED ||
            this == BOOK_COVER_CHROMATIC_DUSK
}

enum class AccentColorOption(
    val displayName: String,
    val primaryOverride: Color?,
    val secondaryOverride: Color?
) {
    THEME_DEFAULT("Do Tema", null, null),
    BOOK_COVER("Da Capa do Livro", null, null),
    NEON_CYAN("Ciano Neon", Color(0xFF06B6D4), Color(0xFF3B82F6)),
    CRIMSON_GLOW("Carmesim Vivo", Color(0xFFF43F5E), Color(0xFFA855F7)),
    EMERALD_GLOW("Esmeralda Viva", Color(0xFF10B981), Color(0xFF2DD4BF)),
    SOLAR_AMBER("Âmbar Solar", Color(0xFFF59E0B), Color(0xFFFB7185)),
    ELECTRIC_VIOLET("Violeta Elétrico", Color(0xFFA855F7), Color(0xFFEC4899)),
    ROYAL_SAPPHIRE("Safira Brilhante", Color(0xFF3B82F6), Color(0xFF22D3EE))
}

enum class HighlightMarkStyle(
    val key: String,
    val labelPt: String,
    val shortLabelPt: String
) {
    FILL("FILL", "Pintar", "Pintar"),
    NEON_GLOW("NEON_GLOW", "Brilho Neon", "Glow"),
    GRADIENT_WASH("GRADIENT_WASH", "Degradê Suave", "Degradê"),
    SOFT_PILL("SOFT_PILL", "Cápsula Soft", "Cápsula"),
    CALLIGRAPHY_TAPE("CALLIGRAPHY_TAPE", "Fita Marca-Texto", "Fita"),
    UNDERLINE("UNDERLINE", "Sublinhar", "Sublinhar"),
    DOUBLE_UNDERLINE("DOUBLE_UNDERLINE", "Sublinhado Duplo", "Duplo"),
    DASHED_UNDERLINE("DASHED_UNDERLINE", "Sublinhado Tracejado", "Tracejado"),
    DOTTED_UNDERLINE("DOTTED_UNDERLINE", "Sublinhado Pontilhado", "Pontilhado"),
    WAVY("WAVY", "Ondulado", "Ondulado"),
    OUTLINE("OUTLINE", "Contorno Neon", "Contorno"),
    BRACKET_SIDE("BRACKET_SIDE", "Colchetes Laterais", "Colchetes"),
    STRIKETHROUGH("STRIKETHROUGH", "Rasurar", "Rasurar");

    companion object {
        fun fromKey(key: String?): HighlightMarkStyle =
            entries.firstOrNull { it.key == key } ?: FILL
    }
}

data class CustomHighlightColor(
    val id: String,
    val name: String,
    val hex: String // Normalized as #RRGGBB
) {
    val colorKey: String
        get() = "HEX_${hex.removePrefix("#").uppercase().take(6).padStart(6, '0')}"

    val swatch: Color
        get() = parseHighlightHexColor(hex) ?: Color(0xFF00E5FF)
}

data class ResolvedHighlightInk(
    val key: String,
    val labelPt: String,
    val swatch: Color,
    val lightBg: Color,
    val darkBg: Color
) {
    fun colorFor(isDark: Boolean): Color = if (isDark) darkBg else lightBg
}

enum class HighlightInkColor(
    val key: String,
    val labelPt: String,
    val lightBg: Color,
    val darkBg: Color,
    val swatch: Color
) {
    AMBER("AMBER", "Ouro Solar", Color(0xFFFFEC8A), Color(0xFF6B500B), Color(0xFFFFD60A)),
    MINT("MINT", "Menta Neon", Color(0xFFA7FFE0), Color(0xFF0D5940), Color(0xFF00F5A0)),
    SKY("SKY", "Ciano Elétrico", Color(0xFFA5F3FF), Color(0xFF0B4A66), Color(0xFF00E5FF)),
    CORAL("CORAL", "Rosa Neon", Color(0xFFFFC2D9), Color(0xFF6A1638), Color(0xFFFF3D7F)),
    LAVENDER("LAVENDER", "Violeta Glow", Color(0xFFE7CCFF), Color(0xFF471E6E), Color(0xFFB967FF)),
    NEON_LIME("NEON_LIME", "Lima Vivo", Color(0xFFE1FF94), Color(0xFF3E590C), Color(0xFFB8FF2C)),
    TANGERINE("TANGERINE", "Laranja Fogo", Color(0xFFFFCFA3), Color(0xFF693308), Color(0xFFFF7A00)),
    MAGENTA_LASER("MAGENTA_LASER", "Magenta Laser", Color(0xFFFFBFFF), Color(0xFF5D1363), Color(0xFFFF2CF7)),
    COBALT_GLOW("COBALT_GLOW", "Azul Cobalto", Color(0xFFC2DCFF), Color(0xFF15376E), Color(0xFF3B82FF)),
    RUBY_FIRE("RUBY_FIRE", "Rubi Intenso", Color(0xFFFFB8C0), Color(0xFF691220), Color(0xFFFF334B)),
    PASTEL_PEACH("PASTEL_PEACH", "Pêssego Pastel", Color(0xFFFFDFC8), Color(0xFF6B3A24), Color(0xFFFFB088)),
    PASTEL_LILAC("PASTEL_LILAC", "Lilás Sonho", Color(0xFFEBD9FF), Color(0xFF4B286E), Color(0xFFD0A3FF)),
    PASTEL_MATCHA("PASTEL_MATCHA", "Matchá Suave", Color(0xFFD7F7C8), Color(0xFF285422), Color(0xFF8BE070)),
    PASTEL_ICE("PASTEL_ICE", "Gelo Celeste", Color(0xFFD6F4FF), Color(0xFF194B61), Color(0xFF8BE2FF)),
    ROSE_GOLD("ROSE_GOLD", "Ouro Rosé", Color(0xFFFFD6DF), Color(0xFF66293A), Color(0xFFF497AD)),
    AURORA_TEAL("AURORA_TEAL", "Aurora Turquesa", Color(0xFFB5FFF2), Color(0xFF0A574D), Color(0xFF14E8C7)),
    MIDNIGHT_INDIGO("MIDNIGHT_INDIGO", "Índigo Místico", Color(0xFFD4DAFF), Color(0xFF222B6B), Color(0xFF7B8BFF)),
    PEARL_CREAM("PEARL_CREAM", "Pérola Dourada", Color(0xFFFFF3C9), Color(0xFF5C4E22), Color(0xFFFDE68A));

    fun colorFor(isDark: Boolean): Color = if (isDark) darkBg else lightBg

    companion object {
        fun fromKey(key: String?): HighlightInkColor =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: AMBER
    }
}

fun parseHighlightHexColor(rawHex: String?): Color? {
    val cleaned = rawHex?.trim()?.removePrefix("#")?.removePrefix("HEX_") ?: return null
    if (cleaned.length != 6 && cleaned.length != 8) return null
    val parsed = cleaned.toLongOrNull(16) ?: return null
    return if (cleaned.length == 6) {
        Color((0xFF000000L or parsed).toInt())
    } else {
        Color(parsed.toInt())
    }
}

fun colorToHexRgb(color: Color): String {
    val r = (color.red * 255f).toInt().coerceIn(0, 255)
    val g = (color.green * 255f).toInt().coerceIn(0, 255)
    val b = (color.blue * 255f).toInt().coerceIn(0, 255)
    return String.format("#%02X%02X%02X", r, g, b)
}

fun mixHighlightColors(
    colorA: Color,
    colorB: Color,
    fraction: Float,
    vibrancy: Float = 1.0f
): Color {
    val t = fraction.coerceIn(0f, 1f)
    val r = colorA.red * (1f - t) + colorB.red * t
    val g = colorA.green * (1f - t) + colorB.green * t
    val b = colorA.blue * (1f - t) + colorB.blue * t
    val mixedInt = android.graphics.Color.rgb(
        (r * 255f).toInt().coerceIn(0, 255),
        (g * 255f).toInt().coerceIn(0, 255),
        (b * 255f).toInt().coerceIn(0, 255)
    )
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(mixedInt, hsv)
    val v = vibrancy.coerceIn(0.55f, 1.45f)
    if (v >= 1f) {
        val boost = (v - 1f) / 0.45f
        hsv[1] = (hsv[1] + (1f - hsv[1]) * boost * 0.7f).coerceIn(0f, 1f)
        hsv[2] = (hsv[2] + (1f - hsv[2]) * boost * 0.85f).coerceIn(0f, 1f)
    } else {
        val soften = v / 1f
        hsv[1] = (hsv[1] * (0.45f + 0.55f * soften)).coerceIn(0f, 1f)
        hsv[2] = (hsv[2] * (0.65f + 0.35f * soften)).coerceIn(0.25f, 1f)
    }
    return Color(android.graphics.Color.HSVToColor(hsv))
}

fun resolveHighlightInk(
    colorKey: String?,
    customColors: List<CustomHighlightColor> = emptyList()
): ResolvedHighlightInk {
    val preset = HighlightInkColor.entries.firstOrNull { it.key.equals(colorKey, ignoreCase = true) }
    if (preset != null) {
        return ResolvedHighlightInk(
            key = preset.key,
            labelPt = preset.labelPt,
            swatch = preset.swatch,
            lightBg = preset.lightBg,
            darkBg = preset.darkBg
        )
    }
    val matchedCustom = customColors.firstOrNull {
        it.colorKey.equals(colorKey, ignoreCase = true) || it.hex.equals(colorKey, ignoreCase = true)
    }
    val parsedColor = matchedCustom?.swatch ?: parseHighlightHexColor(colorKey)
    if (parsedColor != null) {
        return ResolvedHighlightInk(
            key = matchedCustom?.colorKey ?: "HEX_${colorToHexRgb(parsedColor).removePrefix("#")}",
            labelPt = matchedCustom?.name ?: "Cor Mista",
            swatch = parsedColor,
            lightBg = Color(
                red = (parsedColor.red * 0.42f + 0.58f).coerceIn(0f, 1f),
                green = (parsedColor.green * 0.42f + 0.58f).coerceIn(0f, 1f),
                blue = (parsedColor.blue * 0.42f + 0.58f).coerceIn(0f, 1f)
            ),
            darkBg = Color(
                red = (parsedColor.red * 0.42f + 0.05f).coerceIn(0f, 1f),
                green = (parsedColor.green * 0.42f + 0.05f).coerceIn(0f, 1f),
                blue = (parsedColor.blue * 0.42f + 0.05f).coerceIn(0f, 1f)
            )
        )
    }
    val fallback = HighlightInkColor.AMBER
    return ResolvedHighlightInk(
        key = fallback.key,
        labelPt = fallback.labelPt,
        swatch = fallback.swatch,
        lightBg = fallback.lightBg,
        darkBg = fallback.darkBg
    )
}

data class DynamicBookCoverPalette(
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val onBackground: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val outline: Color,
    val segmentHighlight: Color,
    val wordHighlightBg: Color,
    val wordHighlightText: Color,
    val glowPrimary: Color,
    val glowSecondary: Color
)

private fun hsvColor(hue: Float, sat: Float, value: Float): Color {
    val wrappedHue = ((hue % 360f) + 360f) % 360f
    return Color(
        android.graphics.Color.HSVToColor(
            floatArrayOf(wrappedHue, sat.coerceIn(0f, 1f), value.coerceIn(0f, 1f))
        )
    )
}

fun extractCoverHueAndSaturation(coverHex: String?): Pair<Float, Float> {
    val parsed = parseHighlightHexColor(coverHex) ?: return 214f to 0.72f
    val argb = android.graphics.Color.rgb(
        (parsed.red * 255f).toInt().coerceIn(0, 255),
        (parsed.green * 255f).toInt().coerceIn(0, 255),
        (parsed.blue * 255f).toInt().coerceIn(0, 255)
    )
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(argb, hsv)
    val hue = if (hsv[1] < 0.08f) 216f else hsv[0]
    val sat = hsv[1].coerceIn(0.28f, 0.92f)
    return hue to sat
}

fun deriveBookCoverAccents(coverHex: String?, isDark: Boolean): Pair<Color, Color> {
    val (hue, sat) = extractCoverHueAndSaturation(coverHex)
    val secondaryHue = (hue + 42f) % 360f
    return if (isDark) {
        hsvColor(hue, (sat + 0.18f).coerceIn(0.60f, 0.96f), 0.96f) to
            hsvColor(secondaryHue, (sat + 0.12f).coerceIn(0.55f, 0.92f), 0.92f)
    } else {
        hsvColor(hue, (sat + 0.20f).coerceIn(0.62f, 0.95f), 0.76f) to
            hsvColor(secondaryHue, (sat + 0.14f).coerceIn(0.55f, 0.90f), 0.78f)
    }
}

fun deriveBookCoverPalette(coverHex: String?, isDark: Boolean): DynamicBookCoverPalette {
    return deriveBookCoverPalette(
        themeMode = if (isDark) ReaderThemeMode.BOOK_COVER_DARK else ReaderThemeMode.BOOK_COVER_LIGHT,
        coverHex = coverHex
    )
}

fun deriveBookCoverPalette(themeMode: ReaderThemeMode, coverHex: String?): DynamicBookCoverPalette {
    val (hue, sat) = extractCoverHueAndSaturation(coverHex)
    val (primary, secondary) = deriveBookCoverAccents(coverHex, themeMode.isDark)
    return when (themeMode) {
        ReaderThemeMode.BOOK_COVER_EDITORIAL_SLATE -> {
            // Soft organic dark slate subtly washed with cover pigment, inspired by clean studio readers
            val mutedSat = (sat * 0.28f).coerceIn(0.10f, 0.26f)
            val crispPrimary = hsvColor(hue, (sat + 0.14f).coerceIn(0.58f, 0.88f), 0.86f)
            val calmSecondary = hsvColor((hue + 34f) % 360f, 0.45f, 0.84f)
            DynamicBookCoverPalette(
                background = hsvColor(hue, mutedSat, 0.085f),
                surface = hsvColor(hue, (mutedSat * 0.92f).coerceIn(0.09f, 0.24f), 0.145f),
                surfaceVariant = hsvColor(hue, (mutedSat * 0.85f).coerceIn(0.08f, 0.22f), 0.205f),
                onBackground = Color(0xFFF5F2EB),
                onSurface = Color(0xFFF5F2EB),
                onSurfaceVariant = hsvColor(hue, 0.12f, 0.76f),
                primary = crispPrimary,
                onPrimary = hsvColor(hue, 0.65f, 0.10f),
                primaryContainer = hsvColor(hue, (mutedSat + 0.22f).coerceIn(0.28f, 0.48f), 0.26f),
                onPrimaryContainer = Color(0xFFF4FAF8),
                secondary = calmSecondary,
                outline = hsvColor(hue, (mutedSat + 0.10f).coerceIn(0.14f, 0.30f), 0.30f),
                segmentHighlight = hsvColor(hue, (mutedSat + 0.18f).coerceIn(0.22f, 0.40f), 0.22f),
                wordHighlightBg = crispPrimary,
                wordHighlightText = Color(0xFF071412),
                glowPrimary = crispPrimary,
                glowSecondary = calmSecondary
            )
        }
        ReaderThemeMode.BOOK_COVER_AMOLED -> {
            val luminousPrimary = hsvColor(hue, (sat + 0.20f).coerceIn(0.65f, 0.98f), 0.98f)
            val luminousSecondary = hsvColor((hue + 48f) % 360f, (sat + 0.16f).coerceIn(0.58f, 0.94f), 0.94f)
            DynamicBookCoverPalette(
                background = Color(0xFF000000),
                surface = hsvColor(hue, (sat * 0.34f).coerceIn(0.14f, 0.34f), 0.08f),
                surfaceVariant = hsvColor(hue, (sat * 0.38f).coerceIn(0.16f, 0.38f), 0.135f),
                onBackground = Color(0xFFF9FBFF),
                onSurface = Color(0xFFF9FBFF),
                onSurfaceVariant = hsvColor(hue, 0.18f, 0.78f),
                primary = luminousPrimary,
                onPrimary = Color(0xFF050A10),
                primaryContainer = hsvColor(hue, (sat * 0.76f).coerceIn(0.38f, 0.76f), 0.24f),
                onPrimaryContainer = Color(0xFFF2F8FF),
                secondary = luminousSecondary,
                outline = hsvColor(hue, (sat * 0.42f).coerceIn(0.18f, 0.46f), 0.28f),
                segmentHighlight = hsvColor(hue, (sat * 0.62f).coerceIn(0.26f, 0.62f), 0.20f),
                wordHighlightBg = luminousPrimary,
                wordHighlightText = Color(0xFF04080E),
                glowPrimary = luminousPrimary,
                glowSecondary = luminousSecondary
            )
        }
        ReaderThemeMode.BOOK_COVER_CHROMATIC_DUSK -> {
            val compHue = (hue + 145f) % 360f
            val vividPrimary = hsvColor(hue, (sat + 0.22f).coerceIn(0.68f, 0.98f), 0.97f)
            val compSecondary = hsvColor(compHue, 0.78f, 0.93f)
            DynamicBookCoverPalette(
                background = hsvColor(hue, (sat * 0.64f).coerceIn(0.28f, 0.62f), 0.075f),
                surface = hsvColor(hue, (sat * 0.56f).coerceIn(0.25f, 0.56f), 0.135f),
                surfaceVariant = hsvColor(compHue, 0.26f, 0.20f),
                onBackground = Color(0xFFF4F7FF),
                onSurface = Color(0xFFF4F7FF),
                onSurfaceVariant = hsvColor(hue, 0.24f, 0.82f),
                primary = vividPrimary,
                onPrimary = hsvColor(hue, 0.80f, 0.10f),
                primaryContainer = hsvColor(hue, (sat * 0.74f).coerceIn(0.36f, 0.76f), 0.28f),
                onPrimaryContainer = Color(0xFFF6FAFF),
                secondary = compSecondary,
                outline = hsvColor(hue, (sat * 0.48f).coerceIn(0.22f, 0.52f), 0.35f),
                segmentHighlight = hsvColor(hue, (sat * 0.66f).coerceIn(0.30f, 0.68f), 0.24f),
                wordHighlightBg = vividPrimary,
                wordHighlightText = hsvColor(hue, 0.85f, 0.09f),
                glowPrimary = vividPrimary,
                glowSecondary = compSecondary
            )
        }
        ReaderThemeMode.BOOK_COVER_LIGHT -> {
            val bg = hsvColor(hue, (sat * 0.14f).coerceIn(0.04f, 0.13f), 0.98f)
            val surface = hsvColor(hue, (sat * 0.18f).coerceIn(0.06f, 0.18f), 0.94f)
            val surfaceVar = hsvColor(hue, (sat * 0.24f).coerceIn(0.09f, 0.24f), 0.89f)
            DynamicBookCoverPalette(
                background = bg,
                surface = surface,
                surfaceVariant = surfaceVar,
                onBackground = hsvColor(hue, 0.42f, 0.14f),
                onSurface = hsvColor(hue, 0.42f, 0.14f),
                onSurfaceVariant = hsvColor(hue, 0.34f, 0.38f),
                primary = primary,
                onPrimary = Color.White,
                primaryContainer = hsvColor(hue, (sat * 0.32f).coerceIn(0.16f, 0.34f), 0.94f),
                onPrimaryContainer = hsvColor(hue, 0.78f, 0.24f),
                secondary = secondary,
                outline = hsvColor(hue, (sat * 0.26f).coerceIn(0.14f, 0.28f), 0.80f),
                segmentHighlight = hsvColor(hue, (sat * 0.28f).coerceIn(0.14f, 0.28f), 0.92f),
                wordHighlightBg = primary,
                wordHighlightText = Color.White,
                glowPrimary = primary,
                glowSecondary = secondary
            )
        }
        else -> {
            val bg = hsvColor(hue, (sat * 0.56f).coerceIn(0.24f, 0.58f), 0.09f)
            val surface = hsvColor(hue, (sat * 0.52f).coerceIn(0.22f, 0.54f), 0.15f)
            val surfaceVar = hsvColor(hue, (sat * 0.48f).coerceIn(0.20f, 0.50f), 0.22f)
            DynamicBookCoverPalette(
                background = bg,
                surface = surface,
                surfaceVariant = surfaceVar,
                onBackground = hsvColor(hue, 0.08f, 0.97f),
                onSurface = hsvColor(hue, 0.08f, 0.97f),
                onSurfaceVariant = hsvColor(hue, 0.22f, 0.80f),
                primary = primary,
                onPrimary = hsvColor(hue, 0.75f, 0.12f),
                primaryContainer = hsvColor(hue, (sat * 0.72f).coerceIn(0.35f, 0.75f), 0.30f),
                onPrimaryContainer = hsvColor(hue, 0.18f, 0.98f),
                secondary = secondary,
                outline = hsvColor(hue, (sat * 0.45f).coerceIn(0.20f, 0.50f), 0.34f),
                segmentHighlight = hsvColor(hue, (sat * 0.65f).coerceIn(0.28f, 0.66f), 0.25f),
                wordHighlightBg = primary,
                wordHighlightText = hsvColor(hue, 0.82f, 0.10f),
                glowPrimary = primary,
                glowSecondary = secondary
            )
        }
    }
}


