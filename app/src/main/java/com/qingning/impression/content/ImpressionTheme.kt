package com.qingning.impression.content

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.pico.spatial.ui.design.PicoTheme

/**
 * Impression's spatial frosted-aqua color palette: cool luminous aqua paired with deep navy ink
 * and atmospheric slate-blue accents for crisp legibility on passthrough glass surfaces.
 *
 * [ImpressionTheme] applies [Troposphere] onto [PicoTheme.colorScheme.interaction] while preserving
 * neutral dividers and Vibrant passthrough adaptation. Hyperlinks retain classic [LinkBlue], and
 * the primary "Enter Space" action spotlights [AquaSplash] for fresh visual energy.
 */
object ImpressionPalette {
    /** Luminous aqua-blue accent for primary CTA and spatial locate beacons. */
    val AquaSplash = Color(0xFF85CED1)

    /** Deep navy ink for crisp high-contrast text on bright aqua buttons and badges. */
    val GalaxyBlue = Color(0xFF1D2A44)

    /** Muted slate-indigo accent for general interactive controls and toggles. */
    val Troposphere = Color(0xFF6B78A1)

    /** Soft periwinkle highlight used for ambient preview depth and particle accents. */
    val CosmicSky = Color(0xFF9A9EC9)

    /** Deep aqua-teal accent used on bright glass surfaces where Aqua Splash alone is too pale. */
    val DeepAquaAccent = Color(0xFF2B7A84)

    /** Serene warm amber glow when a silent time patina has softly elapsed (zero sound). */
    val WarmAmber = Color(0xFFE7B36A)

    /** Soft amber glass fill for elapsed silent-timer badges and borders. */
    val WarmAmberSoftBg = Color(0x36E7B36A)

    /** High-contrast warm espresso ink paired with [WarmAmber] pills. */
    val WarmAmberInk = Color(0xFF4A3110)

    /** Classic hyperlink blue kept consistent for privacy policy, license, and external links. */
    val LinkBlue = Color(0xFF0A84FF)

    /** Soft Aqua Splash surface tint for restored/completed interactive controls. */
    val CompletedActionBg = Color(0x3885CED1)

    /** Subtle error container tint for delete button on completed rows. */
    val CompletedDeleteBg = Color(0x22E5484D)

    /** Preview card simulated glass fills so settings never nest a second system backgroundMaterial. */
    val PreviewGlassThin = Color(0x52FFFFFF)
    val PreviewGlassRegular = Color(0x88FFFFFF)
    val PreviewGlassThick = Color(0xBDFFFFFF)
    val PreviewGlassThickest = Color(0xE8FFFFFF)
}

@Composable
fun ImpressionTheme(content: @Composable () -> Unit) {
    PicoTheme(
        colorScheme = PicoTheme.colorScheme.copy(
            interaction = ImpressionPalette.Troposphere,
        ),
        content = content,
    )
}
