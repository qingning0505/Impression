package com.qingning.impression

import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.Immersion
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
        // Progressive immersion range (0..100, default 0 passthrough) so the headset immersion
        // control stays unlocked instead of forcing locked passthrough.
        Stage(
            id = MEMORY_STAGE_ID,
            immersion = Immersion(default = 0, min = 0, max = 100),
        ) { MemoryStageScreen() }
    }
