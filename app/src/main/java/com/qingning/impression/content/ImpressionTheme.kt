package com.qingning.impression.content

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.pico.spatial.ui.design.PicoTheme

/**
 * Brand palette grounded in Pantone's 2027 Color of the Year "A Place in Space"
 * (PANTONE 14-4812 Aqua Splash + Galaxy Blue + Troposphere + Cosmic Sky + Moonlite Mauve).
 *
 * [ImpressionTheme] applies Troposphere onto [PicoTheme.colorScheme.interaction] while preserving
 * neutral dividers and Vibrant passthrough adaptation. Hyperlinks retain classic [LinkBlue], and
 * the primary "Enter Space" action spotlights [AquaSplash] for fresh visual energy.
 */
object ImpressionPalette {
    /** PANTONE 14-4812 Aqua Splash — luminous signature hue for primary CTA & focus beacons. */
    val AquaSplash = Color(0xFF85CED1)

    /** PANTONE 19-4055 Galaxy Blue — deep space navy for crisp high-contrast ink on Aqua Splash. */
    val GalaxyBlue = Color(0xFF1D2A44)

    /** PANTONE 17-3926 Troposphere — atmospheric slate-indigo for general interactive controls. */
    val Troposphere = Color(0xFF6B78A1)

    /** PANTONE 15-3909 Cosmic Sky — celestial periwinkle highlight. */
    val CosmicSky = Color(0xFF9A9EC9)

    /** PANTONE 16-2614 Moonlite Mauve — ethereal lilac accent for ambient preview depth. */
    val MoonliteMauve = Color(0xFFC8A2C8)

    /** Deep aqua-teal accent used on bright glass surfaces where Aqua Splash alone is too pale. */
    val DeepAquaAccent = Color(0xFF2B7A84)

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
    val PreviewGlassRim = Color(0x99FFFFFF)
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
