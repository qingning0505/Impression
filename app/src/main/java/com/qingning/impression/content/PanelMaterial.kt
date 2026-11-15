package com.qingning.impression.content

import com.pico.spatial.ui.platform.Material
import com.qingning.impression.data.PanelMaterialStyle

internal fun PanelMaterialStyle.toSpatialMaterial(): Material = when (this) {
    PanelMaterialStyle.REGULAR -> Material.Regular
    PanelMaterialStyle.THIN -> Material.Thin
    PanelMaterialStyle.THICK -> Material.Thick
    PanelMaterialStyle.THICKEST -> Material.Thickest
}
