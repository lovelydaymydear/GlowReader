package com.example.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChromeReaderMode
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.EventNote
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.OfflinePin
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChromeReaderMode
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.DisplaySettings
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HistoryEdu
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowDown
import androidx.compose.material.icons.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.LocalLibrary
import androidx.compose.material.icons.rounded.ManageSearch
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SpaceDashboard
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.outlined.SpaceDashboard
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.rounded.Interests
import androidx.compose.material.icons.outlined.Interests
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.rounded.SettingsSuggest
import androidx.compose.material.icons.outlined.SettingsSuggest
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.local.ReaderLayoutStyle

import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.outlined.Diamond
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.rounded.Hexagon
import androidx.compose.material.icons.outlined.Hexagon
import androidx.compose.material.icons.rounded.ImportContacts
import androidx.compose.material.icons.outlined.ImportContacts
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.rounded.SpatialAudioOff

enum class AppTabPosition(
    val labelPt: String,
    val descriptionPt: String
) {
    AUTO_BY_LAYOUT("Do Tema", "Escolhe automaticamente o estilo de menu do layout"),
    HEADER_DROPDOWN("Menu 3 Traços", "Lista compacta elegante que abre pelo ícone ≡ ao lado do importar"),
    SIDE_DRAWER("Gaveta Lateral", "Menu amplo deslizante com atalho para o livro atual"),
    COMMAND_HUB("Central em Grade", "Painel central em blocos visuais com foco imediato"),
    BOTTOM_SHEET_MENU("Painel Inferior", "Folha rápida que sobe da base ao tocar nos 3 traços");

    companion object {
        fun fromPersisted(raw: String?): AppTabPosition {
            val clean = raw?.trim().orEmpty()
            entries.firstOrNull { it.name == clean }?.let { return it }
            return when (clean) {
                "TOP_BAR" -> HEADER_DROPDOWN
                "SIDE_RAIL" -> SIDE_DRAWER
                "BOTTOM_FLOATING_PILL" -> BOTTOM_SHEET_MENU
                "BOTTOM_BAR" -> AUTO_BY_LAYOUT
                else -> AUTO_BY_LAYOUT
            }
        }
    }
}

enum class AppBrandIconStyle(
    val labelPt: String,
    val descriptionPt: String
) {
    AURA_DUO("Aura Clássica", "Livro e fones sobre degradê brilhante"),
    ORBIT_HALO("Órbita Glow", "Círculo luminoso com anel orbital"),
    EDITORIAL_MONOGRAM("Monograma GR", "Selo literário clássico com iniciais e fita"),
    NEON_PRISM("Prisma Cyber", "Contorno chanfrado com ondas neon"),
    GLASS_FROST("Cristal Vítreo", "Cartão translúcido com brilho interno"),
    MINIMAL_INK("Tinta Minimal", "Emblema monocromático limpo de alto contraste"),
    VINYL_STAGE("Estúdio Vinil", "Disco sonoro integrado ao livro aberto"),
    AURORA_CREST("Brasão Aurora", "Corte diagonal bipartido com estrela glow")
}

enum class AppIconPack(
    val labelPt: String,
    val descriptionPt: String
) {
    AUTO_BY_LAYOUT("Do Tema", "Usa os ícones próprios de cada tema de layout"),
    ROUNDED_GLOW("Neon Suave", "Ícones modernos com destaque brilhante"),
    OUTLINED_CLEAN("Contorno Fino", "Traço leve editorial com controles circulares"),
    BOLD_FILLED("Sólido Forte", "Ícones compactos e player com salto de 10s"),
    CLASSIC_AUDIO("Literário", "Ícones clássicos de estante, pena e toca-discos"),
    MATERIAL_EXPRESSIVE("Expressivo M3", "Formas vivas expressivas de nova geração"),
    MINIMAL_LINE("Traço Minimal", "Linhas super limpas e geométricas sem excessos"),
    TECH_CYBER("Tech Futurista", "Grade modular, equalizador e saltos rápidos"),
    EDITORIAL_SERIF("Editorial Sério", "Ícones clássicos de livro aberto, índice e marcador"),
    DUOTONE_LUXE("Duo Luxo", "Diamante, estante e controle de estúdio refinado"),
    MONO_GEOMETRIC("Geométrico Mono", "Grade nítida e controles geométricos limpos"),
    AUDIOBOOK_STUDIO("Estúdio Sonoro", "Foco total em áudio, podcasts e ondas sonoras")
}

enum class ReaderInnerTabVisualStyle {
    UNDERLINE,
    PILL_CHIPS,
    SEGMENTED_CARDS,
    MINIMAL_DOTS,
    BOOKMARK_TABS
}

enum class PlayerVisualStyle(
    val labelPt: String,
    val descriptionPt: String
) {
    AUTO_BY_LAYOUT("Do Tema", "Segue automaticamente o player do tema de layout"),
    SPOTIFY_PILL("Spotify Glow", "Cápsula flutuante com barra luminosa e botão circular"),
    WAVEFORM_PULSE("Onda Sonora", "Ondas sonoras interativas que pulsam com a narração"),
    APPLE_PODCASTS_GLASS("Apple Vidro", "Cartão vítreo translúcido com barra limpa e tempo"),
    DYNAMIC_ISLAND("Ilha Dinâmica", "Ilha compacta escura centralizada com borda brilhante"),
    AUDIBLE_DECK("Deck Audible", "Painel moderno em 2 níveis com controles completos"),
    VINYL_DISC("Disco Giratório", "Disco decorativo giratório animado junto aos controles"),
    ULTRA_MINIMAL_BAR("Linha Minimal", "Faixa discreta com barra fina luminosa no topo"),
    NEON_EQUALIZER("Neon Equalizer", "Estilo moderno com equalizador animado e brilho neon"),
    SPLIT_MORPH("Duas Ilhas", "Ilha de progresso separada da cápsula de Play flutuante"),
    EDITORIAL_PAPER("Papel Editorial", "Player literário limpo com barra segmentada e clássico");

    companion object {
        val concreteStyles: List<PlayerVisualStyle> by lazy {
            entries.filter { it != AUTO_BY_LAYOUT }
        }
    }
}

@Immutable
data class TabIconPair(
    val selected: ImageVector,
    val unselected: ImageVector
)

@Immutable
data class AppNavIconSet(
    val library: TabIconPair,
    val reader: TabIconPair,
    val notes: TabIconPair,
    val history: TabIconPair,
    val settings: TabIconPair
)

@Immutable
data class ReaderInnerIconSet(
    val read: ImageVector,
    val search: ImageVector,
    val gemini: ImageVector,
    val definitions: ImageVector
)

@Immutable
data class AudioPlayerIconSet(
    val play: ImageVector,
    val pause: ImageVector,
    val prev: ImageVector,
    val next: ImageVector,
    val autoScroll: ImageVector,
    val downloadIdle: ImageVector,
    val downloadReady: ImageVector,
    val audioBadge: ImageVector
)

@Immutable
data class ResolvedLayoutProfile(
    val style: ReaderLayoutStyle,
    val effectiveTabPosition: AppTabPosition,
    val effectiveIconPack: AppIconPack,
    val innerTabStyle: ReaderInnerTabVisualStyle,
    val playerStyle: PlayerVisualStyle,
    val cardCornerDp: Dp,
    val frameCornerDp: Dp,
    val glowIntensity: Float,
    val useSquircleIconContainers: Boolean,
    val useCirclePlayButton: Boolean,
    val appIcons: AppNavIconSet,
    val readerIcons: ReaderInnerIconSet,
    val playerIcons: AudioPlayerIconSet
)

@Immutable
data class OuterChromeInsetsState(
    val hasOuterTopBar: Boolean = false,
    val hasOuterBottomBar: Boolean = false,
    val hasOuterSideRail: Boolean = false
)

val LocalLayoutProfile = staticCompositionLocalOf {
    resolveLayoutProfile(
        style = ReaderLayoutStyle.GLOW_GLASS,
        tabOverride = AppTabPosition.AUTO_BY_LAYOUT,
        iconPackOverride = AppIconPack.AUTO_BY_LAYOUT
    )
}

val LocalOuterChromeInsets = staticCompositionLocalOf {
    OuterChromeInsetsState()
}

fun defaultTabPositionFor(style: ReaderLayoutStyle): AppTabPosition = when (style) {
    ReaderLayoutStyle.GLOW_GLASS -> AppTabPosition.HEADER_DROPDOWN
    ReaderLayoutStyle.EDITORIAL -> AppTabPosition.SIDE_DRAWER
    ReaderLayoutStyle.COMPACT_FOCUS -> AppTabPosition.HEADER_DROPDOWN
    ReaderLayoutStyle.FLOATING_CAPSULE -> AppTabPosition.BOTTOM_SHEET_MENU
    ReaderLayoutStyle.TOP_COMMAND -> AppTabPosition.COMMAND_HUB
    ReaderLayoutStyle.SIDE_DOCK -> AppTabPosition.SIDE_DRAWER
    ReaderLayoutStyle.ZEN_TOP_TABS -> AppTabPosition.HEADER_DROPDOWN
    ReaderLayoutStyle.RETRO_BOOKSHOP -> AppTabPosition.BOTTOM_SHEET_MENU
    ReaderLayoutStyle.BENTO_MODULAR -> AppTabPosition.COMMAND_HUB
    ReaderLayoutStyle.MAGAZINE_FOLIO -> AppTabPosition.SIDE_DRAWER
    ReaderLayoutStyle.NEON_DECK -> AppTabPosition.COMMAND_HUB
    ReaderLayoutStyle.STUDIO_MINIMAL -> AppTabPosition.BOTTOM_SHEET_MENU
}

fun defaultIconPackFor(style: ReaderLayoutStyle): AppIconPack = when (style) {
    ReaderLayoutStyle.GLOW_GLASS -> AppIconPack.ROUNDED_GLOW
    ReaderLayoutStyle.EDITORIAL -> AppIconPack.EDITORIAL_SERIF
    ReaderLayoutStyle.COMPACT_FOCUS -> AppIconPack.BOLD_FILLED
    ReaderLayoutStyle.FLOATING_CAPSULE -> AppIconPack.MATERIAL_EXPRESSIVE
    ReaderLayoutStyle.TOP_COMMAND -> AppIconPack.TECH_CYBER
    ReaderLayoutStyle.SIDE_DOCK -> AppIconPack.DUOTONE_LUXE
    ReaderLayoutStyle.ZEN_TOP_TABS -> AppIconPack.MINIMAL_LINE
    ReaderLayoutStyle.RETRO_BOOKSHOP -> AppIconPack.CLASSIC_AUDIO
    ReaderLayoutStyle.BENTO_MODULAR -> AppIconPack.MONO_GEOMETRIC
    ReaderLayoutStyle.MAGAZINE_FOLIO -> AppIconPack.OUTLINED_CLEAN
    ReaderLayoutStyle.NEON_DECK -> AppIconPack.AUDIOBOOK_STUDIO
    ReaderLayoutStyle.STUDIO_MINIMAL -> AppIconPack.MINIMAL_LINE
}

fun defaultPlayerStyleFor(style: ReaderLayoutStyle): PlayerVisualStyle = when (style) {
    ReaderLayoutStyle.GLOW_GLASS -> PlayerVisualStyle.APPLE_PODCASTS_GLASS
    ReaderLayoutStyle.EDITORIAL -> PlayerVisualStyle.EDITORIAL_PAPER
    ReaderLayoutStyle.COMPACT_FOCUS -> PlayerVisualStyle.ULTRA_MINIMAL_BAR
    ReaderLayoutStyle.FLOATING_CAPSULE -> PlayerVisualStyle.SPOTIFY_PILL
    ReaderLayoutStyle.TOP_COMMAND -> PlayerVisualStyle.NEON_EQUALIZER
    ReaderLayoutStyle.SIDE_DOCK -> PlayerVisualStyle.SPLIT_MORPH
    ReaderLayoutStyle.ZEN_TOP_TABS -> PlayerVisualStyle.DYNAMIC_ISLAND
    ReaderLayoutStyle.RETRO_BOOKSHOP -> PlayerVisualStyle.VINYL_DISC
    ReaderLayoutStyle.BENTO_MODULAR -> PlayerVisualStyle.AUDIBLE_DECK
    ReaderLayoutStyle.MAGAZINE_FOLIO -> PlayerVisualStyle.WAVEFORM_PULSE
    ReaderLayoutStyle.NEON_DECK -> PlayerVisualStyle.NEON_EQUALIZER
    ReaderLayoutStyle.STUDIO_MINIMAL -> PlayerVisualStyle.SPLIT_MORPH
}

private fun iconsForPack(pack: AppIconPack): Triple<AppNavIconSet, ReaderInnerIconSet, AudioPlayerIconSet> {
    return when (pack) {
        AppIconPack.OUTLINED_CLEAN -> Triple(
            AppNavIconSet(
                library = TabIconPair(Icons.Rounded.LibraryBooks, Icons.Outlined.LibraryBooks),
                reader = TabIconPair(Icons.Rounded.MenuBook, Icons.Outlined.MenuBook),
                notes = TabIconPair(Icons.Rounded.Bookmarks, Icons.Outlined.Bookmarks),
                history = TabIconPair(Icons.Rounded.CalendarMonth, Icons.Outlined.CalendarMonth),
                settings = TabIconPair(Icons.Rounded.Settings, Icons.Outlined.Settings)
            ),
            ReaderInnerIconSet(
                read = Icons.Outlined.MenuBook,
                search = Icons.Outlined.Search,
                gemini = Icons.Outlined.AutoAwesome,
                definitions = Icons.Outlined.Tune
            ),
            AudioPlayerIconSet(
                play = Icons.Outlined.PlayCircle,
                pause = Icons.Outlined.PauseCircle,
                prev = Icons.Rounded.SkipPrevious,
                next = Icons.Rounded.SkipNext,
                autoScroll = Icons.Rounded.ArrowDownward,
                downloadIdle = Icons.Outlined.CloudDownload,
                downloadReady = Icons.Outlined.OfflinePin,
                audioBadge = Icons.Outlined.Headphones
            )
        )
        AppIconPack.BOLD_FILLED -> Triple(
            AppNavIconSet(
                library = TabIconPair(Icons.Rounded.LocalLibrary, Icons.Outlined.ChromeReaderMode),
                reader = TabIconPair(Icons.Rounded.ChromeReaderMode, Icons.Outlined.ChromeReaderMode),
                notes = TabIconPair(Icons.Rounded.StickyNote2, Icons.Outlined.BookmarkBorder),
                history = TabIconPair(Icons.Rounded.EventNote, Icons.Outlined.CalendarMonth),
                settings = TabIconPair(Icons.Rounded.DisplaySettings, Icons.Outlined.Tune)
            ),
            ReaderInnerIconSet(
                read = Icons.Rounded.ChromeReaderMode,
                search = Icons.Rounded.FindInPage,
                gemini = Icons.Rounded.Flare,
                definitions = Icons.Rounded.DisplaySettings
            ),
            AudioPlayerIconSet(
                play = Icons.Rounded.PlayArrow,
                pause = Icons.Rounded.Pause,
                prev = Icons.Rounded.Replay10,
                next = Icons.Rounded.Forward10,
                autoScroll = Icons.Rounded.KeyboardDoubleArrowDown,
                downloadIdle = Icons.Rounded.Download,
                downloadReady = Icons.Rounded.CheckCircle,
                audioBadge = Icons.Rounded.GraphicEq
            )
        )
        AppIconPack.CLASSIC_AUDIO -> Triple(
            AppNavIconSet(
                library = TabIconPair(Icons.Rounded.LocalLibrary, Icons.Outlined.LibraryBooks),
                reader = TabIconPair(Icons.Rounded.AutoStories, Icons.Outlined.MenuBook),
                notes = TabIconPair(Icons.Rounded.HistoryEdu, Icons.Outlined.Bookmarks),
                history = TabIconPair(Icons.Rounded.CalendarMonth, Icons.Outlined.DateRange),
                settings = TabIconPair(Icons.Rounded.Tune, Icons.Outlined.Settings)
            ),
            ReaderInnerIconSet(
                read = Icons.AutoMirrored.Rounded.MenuBook,
                search = Icons.Rounded.ManageSearch,
                gemini = Icons.Rounded.AutoFixHigh,
                definitions = Icons.Rounded.Settings
            ),
            AudioPlayerIconSet(
                play = Icons.Rounded.PlayCircle,
                pause = Icons.Rounded.PauseCircle,
                prev = Icons.Rounded.SkipPrevious,
                next = Icons.Rounded.SkipNext,
                autoScroll = Icons.Rounded.KeyboardArrowDown,
                downloadIdle = Icons.Rounded.CloudDownload,
                downloadReady = Icons.Rounded.OfflinePin,
                audioBadge = Icons.Rounded.RecordVoiceOver
            )
        )
        AppIconPack.MATERIAL_EXPRESSIVE -> Triple(
            AppNavIconSet(
                library = TabIconPair(Icons.Rounded.Interests, Icons.Outlined.Interests),
                reader = TabIconPair(Icons.Rounded.AutoStories, Icons.Outlined.AutoStories),
                notes = TabIconPair(Icons.Rounded.RateReview, Icons.Outlined.RateReview),
                history = TabIconPair(Icons.Rounded.CalendarMonth, Icons.Outlined.CalendarMonth),
                settings = TabIconPair(Icons.Rounded.SettingsSuggest, Icons.Outlined.SettingsSuggest)
            ),
            ReaderInnerIconSet(
                read = Icons.Rounded.AutoStories,
                search = Icons.Rounded.ManageSearch,
                gemini = Icons.Rounded.AutoAwesome,
                definitions = Icons.Rounded.SettingsSuggest
            ),
            AudioPlayerIconSet(
                play = Icons.Rounded.PlayCircle,
                pause = Icons.Rounded.PauseCircle,
                prev = Icons.Rounded.Replay10,
                next = Icons.Rounded.Forward10,
                autoScroll = Icons.Rounded.KeyboardDoubleArrowDown,
                downloadIdle = Icons.Rounded.CloudDownload,
                downloadReady = Icons.Rounded.OfflinePin,
                audioBadge = Icons.Rounded.Headphones
            )
        )
        AppIconPack.MINIMAL_LINE -> Triple(
            AppNavIconSet(
                library = TabIconPair(Icons.Rounded.Book, Icons.Outlined.Book),
                reader = TabIconPair(Icons.Outlined.ChromeReaderMode, Icons.Outlined.ChromeReaderMode),
                notes = TabIconPair(Icons.Outlined.BookmarkBorder, Icons.Outlined.BookmarkBorder),
                history = TabIconPair(Icons.Outlined.CalendarMonth, Icons.Outlined.CalendarMonth),
                settings = TabIconPair(Icons.Outlined.Tune, Icons.Outlined.Tune)
            ),
            ReaderInnerIconSet(
                read = Icons.Outlined.ChromeReaderMode,
                search = Icons.Outlined.Search,
                gemini = Icons.Outlined.AutoAwesome,
                definitions = Icons.Outlined.Tune
            ),
            AudioPlayerIconSet(
                play = Icons.Outlined.PlayCircle,
                pause = Icons.Outlined.PauseCircle,
                prev = Icons.Rounded.SkipPrevious,
                next = Icons.Rounded.SkipNext,
                autoScroll = Icons.Rounded.ArrowDownward,
                downloadIdle = Icons.Outlined.CloudDownload,
                downloadReady = Icons.Outlined.OfflinePin,
                audioBadge = Icons.Outlined.Headphones
            )
        )
        AppIconPack.TECH_CYBER -> Triple(
            AppNavIconSet(
                library = TabIconPair(Icons.Rounded.SpaceDashboard, Icons.Outlined.SpaceDashboard),
                reader = TabIconPair(Icons.Rounded.ChromeReaderMode, Icons.Outlined.ChromeReaderMode),
                notes = TabIconPair(Icons.Rounded.StickyNote2, Icons.Outlined.EditNote),
                history = TabIconPair(Icons.Rounded.EventNote, Icons.Outlined.CalendarMonth),
                settings = TabIconPair(Icons.Rounded.DisplaySettings, Icons.Outlined.Settings)
            ),
            ReaderInnerIconSet(
                read = Icons.Rounded.ChromeReaderMode,
                search = Icons.Rounded.FindInPage,
                gemini = Icons.Rounded.Flare,
                definitions = Icons.Rounded.DisplaySettings
            ),
            AudioPlayerIconSet(
                play = Icons.Rounded.PlayArrow,
                pause = Icons.Rounded.Pause,
                prev = Icons.Rounded.FastRewind,
                next = Icons.Rounded.FastForward,
                autoScroll = Icons.Rounded.KeyboardDoubleArrowDown,
                downloadIdle = Icons.Rounded.Download,
                downloadReady = Icons.Rounded.CheckCircle,
                audioBadge = Icons.Rounded.GraphicEq
            )
        )
        AppIconPack.EDITORIAL_SERIF -> Triple(
            AppNavIconSet(
                library = TabIconPair(Icons.Rounded.ImportContacts, Icons.Outlined.ImportContacts),
                reader = TabIconPair(Icons.AutoMirrored.Rounded.MenuBook, Icons.Outlined.MenuBook),
                notes = TabIconPair(Icons.Rounded.Bookmark, Icons.Outlined.BookmarkBorder),
                history = TabIconPair(Icons.Rounded.CalendarMonth, Icons.Outlined.CalendarMonth),
                settings = TabIconPair(Icons.Rounded.Tune, Icons.Outlined.Tune)
            ),
            ReaderInnerIconSet(
                read = Icons.Rounded.ImportContacts,
                search = Icons.Outlined.Search,
                gemini = Icons.Rounded.AutoAwesome,
                definitions = Icons.Outlined.Tune
            ),
            AudioPlayerIconSet(
                play = Icons.Rounded.PlayCircle,
                pause = Icons.Rounded.PauseCircle,
                prev = Icons.Rounded.SkipPrevious,
                next = Icons.Rounded.SkipNext,
                autoScroll = Icons.Rounded.KeyboardArrowDown,
                downloadIdle = Icons.Outlined.CloudDownload,
                downloadReady = Icons.Outlined.OfflinePin,
                audioBadge = Icons.Outlined.Headphones
            )
        )
        AppIconPack.DUOTONE_LUXE -> Triple(
            AppNavIconSet(
                library = TabIconPair(Icons.Rounded.Diamond, Icons.Outlined.Diamond),
                reader = TabIconPair(Icons.Rounded.AutoStories, Icons.Outlined.AutoStories),
                notes = TabIconPair(Icons.Rounded.Bookmarks, Icons.Outlined.Bookmarks),
                history = TabIconPair(Icons.Rounded.EventNote, Icons.Outlined.DateRange),
                settings = TabIconPair(Icons.Rounded.SettingsSuggest, Icons.Outlined.SettingsSuggest)
            ),
            ReaderInnerIconSet(
                read = Icons.Rounded.AutoStories,
                search = Icons.Rounded.ManageSearch,
                gemini = Icons.Rounded.AutoFixHigh,
                definitions = Icons.Rounded.SettingsSuggest
            ),
            AudioPlayerIconSet(
                play = Icons.Rounded.PlayCircle,
                pause = Icons.Rounded.PauseCircle,
                prev = Icons.Rounded.Replay10,
                next = Icons.Rounded.Forward10,
                autoScroll = Icons.Rounded.KeyboardDoubleArrowDown,
                downloadIdle = Icons.Rounded.CloudDownload,
                downloadReady = Icons.Rounded.CheckCircle,
                audioBadge = Icons.Rounded.SpatialAudioOff
            )
        )
        AppIconPack.MONO_GEOMETRIC -> Triple(
            AppNavIconSet(
                library = TabIconPair(Icons.Rounded.GridView, Icons.Outlined.GridView),
                reader = TabIconPair(Icons.Rounded.Hexagon, Icons.Outlined.Hexagon),
                notes = TabIconPair(Icons.Rounded.StickyNote2, Icons.Outlined.EditNote),
                history = TabIconPair(Icons.Rounded.CalendarMonth, Icons.Outlined.CalendarMonth),
                settings = TabIconPair(Icons.Rounded.DisplaySettings, Icons.Outlined.Settings)
            ),
            ReaderInnerIconSet(
                read = Icons.Rounded.Hexagon,
                search = Icons.Rounded.FindInPage,
                gemini = Icons.Rounded.BlurOn,
                definitions = Icons.Rounded.DisplaySettings
            ),
            AudioPlayerIconSet(
                play = Icons.Rounded.PlayArrow,
                pause = Icons.Rounded.Pause,
                prev = Icons.Rounded.FastRewind,
                next = Icons.Rounded.FastForward,
                autoScroll = Icons.Rounded.ArrowDownward,
                downloadIdle = Icons.Rounded.Download,
                downloadReady = Icons.Rounded.OfflinePin,
                audioBadge = Icons.Rounded.Equalizer
            )
        )
        AppIconPack.AUDIOBOOK_STUDIO -> Triple(
            AppNavIconSet(
                library = TabIconPair(Icons.Rounded.Album, Icons.Outlined.Album),
                reader = TabIconPair(Icons.Rounded.RecordVoiceOver, Icons.Outlined.RecordVoiceOver),
                notes = TabIconPair(Icons.Rounded.AutoGraph, Icons.Outlined.Bookmarks),
                history = TabIconPair(Icons.Rounded.EventNote, Icons.Outlined.DateRange),
                settings = TabIconPair(Icons.Rounded.Tune, Icons.Outlined.Tune)
            ),
            ReaderInnerIconSet(
                read = Icons.Rounded.Podcasts,
                search = Icons.Rounded.Search,
                gemini = Icons.Rounded.AutoAwesome,
                definitions = Icons.Rounded.Tune
            ),
            AudioPlayerIconSet(
                play = Icons.Rounded.PlayCircle,
                pause = Icons.Rounded.PauseCircle,
                prev = Icons.Rounded.Replay10,
                next = Icons.Rounded.Forward10,
                autoScroll = Icons.Rounded.KeyboardDoubleArrowDown,
                downloadIdle = Icons.Rounded.CloudDownload,
                downloadReady = Icons.Rounded.CheckCircle,
                audioBadge = Icons.Rounded.Podcasts
            )
        )
        AppIconPack.ROUNDED_GLOW, AppIconPack.AUTO_BY_LAYOUT -> Triple(
            AppNavIconSet(
                library = TabIconPair(Icons.Rounded.CollectionsBookmark, Icons.Outlined.CollectionsBookmark),
                reader = TabIconPair(Icons.Rounded.AutoStories, Icons.Outlined.AutoStories),
                notes = TabIconPair(Icons.Rounded.EditNote, Icons.Outlined.EditNote),
                history = TabIconPair(Icons.Rounded.CalendarMonth, Icons.Outlined.CalendarMonth),
                settings = TabIconPair(Icons.Rounded.Tune, Icons.Outlined.Tune)
            ),
            ReaderInnerIconSet(
                read = Icons.AutoMirrored.Rounded.MenuBook,
                search = Icons.Rounded.Search,
                gemini = Icons.Rounded.AutoAwesome,
                definitions = Icons.Rounded.Tune
            ),
            AudioPlayerIconSet(
                play = Icons.Rounded.PlayArrow,
                pause = Icons.Rounded.Pause,
                prev = Icons.Rounded.FastRewind,
                next = Icons.Rounded.FastForward,
                autoScroll = Icons.Rounded.KeyboardDoubleArrowDown,
                downloadIdle = Icons.Rounded.Download,
                downloadReady = Icons.Rounded.CheckCircle,
                audioBadge = Icons.Rounded.Headphones
            )
        )
    }
}

fun resolveLayoutProfile(
    style: ReaderLayoutStyle,
    tabOverride: AppTabPosition = AppTabPosition.AUTO_BY_LAYOUT,
    iconPackOverride: AppIconPack = AppIconPack.AUTO_BY_LAYOUT,
    playerStyleOverride: PlayerVisualStyle = PlayerVisualStyle.AUTO_BY_LAYOUT
): ResolvedLayoutProfile {
    val effectivePos = if (tabOverride == AppTabPosition.AUTO_BY_LAYOUT) {
        defaultTabPositionFor(style)
    } else {
        tabOverride
    }
    val effectivePack = if (iconPackOverride == AppIconPack.AUTO_BY_LAYOUT) {
        defaultIconPackFor(style)
    } else {
        iconPackOverride
    }
    val effectivePlayerStyle = if (playerStyleOverride == PlayerVisualStyle.AUTO_BY_LAYOUT) {
        defaultPlayerStyleFor(style)
    } else {
        playerStyleOverride
    }

    val (appIcons, readerIcons, playerIcons) = iconsForPack(effectivePack)

    return when (style) {
        ReaderLayoutStyle.GLOW_GLASS -> ResolvedLayoutProfile(
            style = style,
            effectiveTabPosition = effectivePos,
            effectiveIconPack = effectivePack,
            innerTabStyle = ReaderInnerTabVisualStyle.UNDERLINE,
            playerStyle = effectivePlayerStyle,
            cardCornerDp = 22.dp,
            frameCornerDp = 26.dp,
            glowIntensity = 1.15f,
            useSquircleIconContainers = true,
            useCirclePlayButton = true,
            appIcons = appIcons,
            readerIcons = readerIcons,
            playerIcons = playerIcons
        )
        ReaderLayoutStyle.EDITORIAL -> ResolvedLayoutProfile(
            style = style,
            effectiveTabPosition = effectivePos,
            effectiveIconPack = effectivePack,
            innerTabStyle = ReaderInnerTabVisualStyle.UNDERLINE,
            playerStyle = effectivePlayerStyle,
            cardCornerDp = 12.dp,
            frameCornerDp = 8.dp,
            glowIntensity = 0.60f,
            useSquircleIconContainers = false,
            useCirclePlayButton = true,
            appIcons = appIcons,
            readerIcons = readerIcons,
            playerIcons = playerIcons
        )
        ReaderLayoutStyle.COMPACT_FOCUS -> ResolvedLayoutProfile(
            style = style,
            effectiveTabPosition = effectivePos,
            effectiveIconPack = effectivePack,
            innerTabStyle = ReaderInnerTabVisualStyle.MINIMAL_DOTS,
            playerStyle = effectivePlayerStyle,
            cardCornerDp = 16.dp,
            frameCornerDp = 12.dp,
            glowIntensity = 0.40f,
            useSquircleIconContainers = false,
            useCirclePlayButton = false,
            appIcons = appIcons,
            readerIcons = readerIcons,
            playerIcons = playerIcons
        )
        ReaderLayoutStyle.FLOATING_CAPSULE -> ResolvedLayoutProfile(
            style = style,
            effectiveTabPosition = effectivePos,
            effectiveIconPack = effectivePack,
            innerTabStyle = ReaderInnerTabVisualStyle.PILL_CHIPS,
            playerStyle = effectivePlayerStyle,
            cardCornerDp = 26.dp,
            frameCornerDp = 28.dp,
            glowIntensity = 1.30f,
            useSquircleIconContainers = true,
            useCirclePlayButton = true,
            appIcons = appIcons,
            readerIcons = readerIcons,
            playerIcons = playerIcons
        )
        ReaderLayoutStyle.TOP_COMMAND -> ResolvedLayoutProfile(
            style = style,
            effectiveTabPosition = effectivePos,
            effectiveIconPack = effectivePack,
            innerTabStyle = ReaderInnerTabVisualStyle.SEGMENTED_CARDS,
            playerStyle = effectivePlayerStyle,
            cardCornerDp = 14.dp,
            frameCornerDp = 16.dp,
            glowIntensity = 1.10f,
            useSquircleIconContainers = true,
            useCirclePlayButton = false,
            appIcons = appIcons,
            readerIcons = readerIcons,
            playerIcons = playerIcons
        )
        ReaderLayoutStyle.SIDE_DOCK -> ResolvedLayoutProfile(
            style = style,
            effectiveTabPosition = effectivePos,
            effectiveIconPack = effectivePack,
            innerTabStyle = ReaderInnerTabVisualStyle.PILL_CHIPS,
            playerStyle = effectivePlayerStyle,
            cardCornerDp = 20.dp,
            frameCornerDp = 22.dp,
            glowIntensity = 1.00f,
            useSquircleIconContainers = true,
            useCirclePlayButton = false,
            appIcons = appIcons,
            readerIcons = readerIcons,
            playerIcons = playerIcons
        )
        ReaderLayoutStyle.ZEN_TOP_TABS -> ResolvedLayoutProfile(
            style = style,
            effectiveTabPosition = effectivePos,
            effectiveIconPack = effectivePack,
            innerTabStyle = ReaderInnerTabVisualStyle.MINIMAL_DOTS,
            playerStyle = effectivePlayerStyle,
            cardCornerDp = 24.dp,
            frameCornerDp = 20.dp,
            glowIntensity = 0.55f,
            useSquircleIconContainers = false,
            useCirclePlayButton = true,
            appIcons = appIcons,
            readerIcons = readerIcons,
            playerIcons = playerIcons
        )
        ReaderLayoutStyle.RETRO_BOOKSHOP -> ResolvedLayoutProfile(
            style = style,
            effectiveTabPosition = effectivePos,
            effectiveIconPack = effectivePack,
            innerTabStyle = ReaderInnerTabVisualStyle.BOOKMARK_TABS,
            playerStyle = effectivePlayerStyle,
            cardCornerDp = 18.dp,
            frameCornerDp = 18.dp,
            glowIntensity = 0.90f,
            useSquircleIconContainers = true,
            useCirclePlayButton = true,
            appIcons = appIcons,
            readerIcons = readerIcons,
            playerIcons = playerIcons
        )
        ReaderLayoutStyle.BENTO_MODULAR -> ResolvedLayoutProfile(
            style = style,
            effectiveTabPosition = effectivePos,
            effectiveIconPack = effectivePack,
            innerTabStyle = ReaderInnerTabVisualStyle.SEGMENTED_CARDS,
            playerStyle = effectivePlayerStyle,
            cardCornerDp = 24.dp,
            frameCornerDp = 22.dp,
            glowIntensity = 0.95f,
            useSquircleIconContainers = true,
            useCirclePlayButton = true,
            appIcons = appIcons,
            readerIcons = readerIcons,
            playerIcons = playerIcons
        )
        ReaderLayoutStyle.MAGAZINE_FOLIO -> ResolvedLayoutProfile(
            style = style,
            effectiveTabPosition = effectivePos,
            effectiveIconPack = effectivePack,
            innerTabStyle = ReaderInnerTabVisualStyle.UNDERLINE,
            playerStyle = effectivePlayerStyle,
            cardCornerDp = 10.dp,
            frameCornerDp = 6.dp,
            glowIntensity = 0.50f,
            useSquircleIconContainers = false,
            useCirclePlayButton = true,
            appIcons = appIcons,
            readerIcons = readerIcons,
            playerIcons = playerIcons
        )
        ReaderLayoutStyle.NEON_DECK -> ResolvedLayoutProfile(
            style = style,
            effectiveTabPosition = effectivePos,
            effectiveIconPack = effectivePack,
            innerTabStyle = ReaderInnerTabVisualStyle.PILL_CHIPS,
            playerStyle = effectivePlayerStyle,
            cardCornerDp = 16.dp,
            frameCornerDp = 18.dp,
            glowIntensity = 1.35f,
            useSquircleIconContainers = true,
            useCirclePlayButton = false,
            appIcons = appIcons,
            readerIcons = readerIcons,
            playerIcons = playerIcons
        )
        ReaderLayoutStyle.STUDIO_MINIMAL -> ResolvedLayoutProfile(
            style = style,
            effectiveTabPosition = effectivePos,
            effectiveIconPack = effectivePack,
            innerTabStyle = ReaderInnerTabVisualStyle.MINIMAL_DOTS,
            playerStyle = effectivePlayerStyle,
            cardCornerDp = 20.dp,
            frameCornerDp = 16.dp,
            glowIntensity = 0.45f,
            useSquircleIconContainers = false,
            useCirclePlayButton = true,
            appIcons = appIcons,
            readerIcons = readerIcons,
            playerIcons = playerIcons
        )
    }
}
