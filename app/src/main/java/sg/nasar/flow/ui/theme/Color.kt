package sg.nasar.flow.ui.theme

import androidx.compose.ui.graphics.Color

// Nasar Flow brand palette (see nasarflow-hub brand/BRAND.md). Gold is an ACCENT: fills behind
// white/ink content and, as text, only the contrast-checked variants below. #B8932A as text on a
// light surface is 2.9:1 and must never be used.
val Ink = Color(0xFF17150F)
val InkSoft = Color(0xFF6B6656)
val WarmCard = Color(0xFFF6EFDD)
val Terracotta = Color(0xFFA23B2E)

// Light: solid gold fill (white content on it is 4.8:1) and darker gold text on white.
val GoldSolid = Color(0xFF8E6E1A)
val GoldText = Color(0xFF7A5C10)
val GoldHighlight = Color(0xFFE4C878)
val GoldMid = Color(0xFFB8932A) // gradients and decoration only, never text

// Dark: brighter gold so it reads on warm black.
val GoldOnDark = Color(0xFFE4C878)
val GoldContainerDark = Color(0xFF3A2F12)
val WarmBlack = Color(0xFF14120D)
val WarmSurfaceDark = Color(0xFF1F1C15)
val WarmSurfaceDarkHigh = Color(0xFF2A261C)
val SoftOnDark = Color(0xFFB9B29E)
val TerracottaOnDark = Color(0xFFE08A7C)
