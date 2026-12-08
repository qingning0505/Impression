package com.qingning.impression

import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.Stage
import com.qingning.impression.content.ImpressionTheme
import com.qingning.impression.content.NotebookPage
import com.qingning.impression.stage.MEMORY_STAGE_ID
import com.qingning.impression.stage.MemoryStageScreen

fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        // The notebook stays a normal, resizable window so it can sit next to any other app.
        DefaultWindowContainer { ImpressionTheme { NotebookPage() } }
        // The memory layer is a boundless Stage: notes are pinned to real surfaces, not to a screen.
        Stage(id = MEMORY_STAGE_ID) { MemoryStageScreen() }
    }
