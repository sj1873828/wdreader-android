package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Paleta principal inspirada en iOS Books y el icono de wdreader
val IndigoPrimary = Color(0xFF363FC4)
val IndigoOnPrimary = Color(0xFFFFFFFF)
val IndigoContainer = Color(0xFFE3E6FF)
val IndigoOnContainer = Color(0xFF0A146E)

val LightBackground = Color(0xFFF6F6F8)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFEEEEF2)
val LightOnBackground = Color(0xFF141416)
val LightOnSurface = Color(0xFF1C1C1E)
val LightOnSurfaceVariant = Color(0xFF6E6E73)
val LightOutline = Color(0xFFDADAE0)

val DarkBackground = Color(0xFF111114)
val DarkSurface = Color(0xFF1C1C20)
val DarkSurfaceVariant = Color(0xFF28282E)
val DarkOnBackground = Color(0xFFF2F2F7)
val DarkOnSurface = Color(0xFFE5E5EA)
val DarkOnSurfaceVariant = Color(0xFF98989F)
val DarkOutline = Color(0xFF38383E)

val DarkPrimary = Color(0xFF7B84FF)
val DarkOnPrimary = Color(0xFF080F5C)
val DarkPrimaryContainer = Color(0xFF222A94)
val DarkOnPrimaryContainer = Color(0xFFE0E3FF)

// Paletas especificas del lector (Captura 3 + SPA)
enum class ReaderPaperTheme(
    val id: String,
    val label: String,
    val background: Color,
    val text: Color,
    val secondaryText: Color,
    val accent: Color,
) {
    PAPER_LIGHT(
        id = "light",
        label = "Claro",
        background = Color(0xFFFFFFFF),
        text = Color(0xFF1C1C1E),
        secondaryText = Color(0xFF6E6E73),
        accent = Color(0xFF007AFF),
    ),
    SEPIA(
        id = "sepia",
        label = "Sepia",
        background = Color(0xFFF4ECD8),
        text = Color(0xFF5B4636),
        secondaryText = Color(0xFF786456),
        accent = Color(0xFFA67C52),
    ),
    SOFT_GRAY(
        id = "gray",
        label = "Gris",
        background = Color(0xFFE9EBF0),
        text = Color(0xFF23262F),
        secondaryText = Color(0xFF5D6270),
        accent = Color(0xFF363FC4),
    ),
    NIGHT(
        id = "dark",
        label = "Oscuro",
        background = Color(0xFF16161A),
        text = Color(0xFFE2E2E8),
        secondaryText = Color(0xFF9898A2),
        accent = Color(0xFF0A84FF),
    ),
}
