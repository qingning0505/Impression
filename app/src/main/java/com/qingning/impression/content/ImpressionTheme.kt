package com.qingning.impression.content

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.platform.Material
import com.qingning.impression.data.PanelMaterialStyle

/**
 * Impression's spatial frosted-aqua color palette: cool luminous aqua paired with deep navy ink
 * and atmospheric slate-blue accents for crisp legibility on passthrough glass surfaces.
 *
 * [ImpressionTheme] applies [Troposphere] onto [PicoTheme.colorScheme.interaction] while preserving
 * neutral dividers and Vibrant passthrough adaptation. Hyperlinks retain classic [LinkBlue], and
 * the primary quick-add "+" action spotlights [AquaSplash] for fresh visual energy.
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

    /** Classic hyperlink blue kept consistent for privacy policy, license, and external links. */
    val LinkBlue = Color(0xFF0A84FF)

    /** Soft Aqua Splash surface tint for restored action buttons and SettingsActionPill hover fill. */
    val AquaTintFill = Color(0x3885CED1)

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

internal val SettingsGroupTopShape = RoundedCornerShape(
    topStart = 16.dp, topEnd = 16.dp, bottomStart = 0.dp, bottomEnd = 0.dp,
)
internal val SettingsGroupMidShape = RoundedCornerShape(0.dp)
internal val SettingsGroupBottomShape = RoundedCornerShape(
    topStart = 0.dp, topEnd = 0.dp, bottomStart = 16.dp, bottomEnd = 16.dp,
)

internal fun PanelMaterialStyle.toSpatialMaterial(): Material = when (this) {
    PanelMaterialStyle.REGULAR -> Material.Regular
    PanelMaterialStyle.THIN -> Material.Thin
    PanelMaterialStyle.THICK -> Material.Thick
    PanelMaterialStyle.THICKEST -> Material.Thickest
}
