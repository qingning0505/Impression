package com.qingning.impression

import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.Form
import com.pico.spatial.ui.foundation.dsl.Placement
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.Stage
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.dsl.WindowContainerSize
import com.pico.spatial.ui.foundation.dsl.WorldScale
import com.pico.spatial.ui.platform.resize.CaptionBarType
import com.pico.spatial.ui.platform.resize.ContainerResizeRestriction
import com.pico.spatial.ui.platform.resize.ContainerResizeType
import com.qingning.impression.content.ImpressionTheme
import com.qingning.impression.content.NotebookPage
import com.qingning.impression.content.PINNED_MARK_WINDOW_ID
import com.qingning.impression.content.PinnedMarkWindow
import com.qingning.impression.stage.MEMORY_STAGE_ID
import com.qingning.impression.stage.MemoryStageScreen
import com.qingning.impression.stage.NOTEBOOK_WINDOW_ID
import com.qingning.impression.stage.markPanelMaxWidthDp

fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        // The notebook stays a normal, resizable window so it can sit next to any other app.
        DefaultWindowContainer { ImpressionTheme { NotebookPage() } }
        // Multi-window calm floating note container: users can pin one or more active marks into
        // Shared Space alongside browsers or docs without any sound or modal interruption.
        WindowContainer(
            id = PINNED_MARK_WINDOW_ID,
            form = Form.Planar,
            properties = {
                defaultSize = WindowContainerSize(width = 344.dp, height = 220.dp)
                resizeType = ContainerResizeType.ContentSize
                defaultResizeRestriction = ContainerResizeRestriction.NonUniformResizable
                worldScale = WorldScale.Dynamic
                defaultCaptionBarType = CaptionBarType.AutomaticHide
                enableMaterialBackground = false
                placement = {
                    val anchor = containers.firstOrNull { it.state.isFocused }
                        ?: containers.firstOrNull { it.id == NOTEBOOK_WINDOW_ID }
                    if (anchor != null) {
                        Placement.right(anchor)
                    } else {
                        Placement.none()
                    }
                }
            },
        ) {
            ImpressionTheme {
                val settings = AppGraph.settings
                val cardWidth = markPanelMaxWidthDp(settings.markFontSize, settings.markCharsPerLine)
                PinnedMarkWindow(
                    bundle = this.bundle,
                    modifier = Modifier.windowConstraints(
                        minWidth = cardWidth,
                        minHeight = 180.dp,
                        maxWidth = cardWidth,
                        maxHeight = 520.dp,
                    ),
                )
            }
        }
        // Mixed-reality Stage keeps real-room passthrough active while rendering spatial entities
        // (tilted/flush mark cards, 3D locate ripple, placement dot, and HUD panels).
        Stage(id = MEMORY_STAGE_ID) { MemoryStageScreen() }
    }
