package com.qingning.impression.content

import android.os.Bundle
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.qingning.impression.AppGraph
import com.qingning.impression.R
import com.qingning.impression.data.Mark
import com.qingning.impression.data.SurfaceKind
import com.qingning.impression.stage.MARK_MIN_WIDTH_DP
import com.qingning.impression.stage.MarkCard
import com.qingning.impression.stage.MarkFocus
import com.qingning.impression.stage.WorldAnchorTracker
import com.qingning.impression.stage.markPanelMaxWidthDp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Secondary Planar WindowContainer ID for floating calm note windows in Shared Space. */
const val PINNED_MARK_WINDOW_ID = "PinnedMarkWindow"

/** Bundle extra carrying the pinned [Mark.id] into [PinnedMarkWindow]. */
const val EXTRA_PINNED_MARK_ID = "pinned_mark_id"

/**
 * Tracks which marks currently have an open Shared-Space floating window so the Notebook list
 * reflects live multi-window state (including when a window is closed via system chrome).
 */
internal object PinnedWindowsState {
    var pinnedMarkIds by mutableStateOf<Set<String>>(emptySet())
        private set

    fun isPinned(markId: String): Boolean = markId in pinnedMarkIds

    fun markOpened(markId: String) {
        if (markId !in pinnedMarkIds) {
            pinnedMarkIds = pinnedMarkIds + markId
            AppGraph.diagnostics.record("PinnedWindow", "open mark=${markId.take(8)} count=${pinnedMarkIds.size}")
        }
    }

    fun markClosed(markId: String) {
        if (markId in pinnedMarkIds) {
            pinnedMarkIds = pinnedMarkIds - markId
            AppGraph.diagnostics.record("PinnedWindow", "close mark=${markId.take(8)} count=${pinnedMarkIds.size}")
        }
    }

    internal fun resetForTest() {
        pinnedMarkIds = emptySet()
    }
}

@StringRes
internal fun SurfaceKind.labelRes(): Int? = when (this) {
    SurfaceKind.WINDOW -> R.string.mark_surface_window
    SurfaceKind.WALL -> R.string.mark_surface_wall
    SurfaceKind.TABLE -> R.string.mark_surface_table
    SurfaceKind.FLOOR -> R.string.mark_surface_floor
    SurfaceKind.CEILING -> R.string.mark_surface_ceiling
    SurfaceKind.AIR -> R.string.mark_surface_air
    SurfaceKind.UNKNOWN -> null
}

/**
 * Shared-Space floating window hosting the exact same [MarkCard] layout and sizing as Full Space.
 * Collapsing folds into the matching 64dp frosted circle right above the system drag handle;
 * closing is handled natively by PICO OS window chrome.
 */
@Composable
fun PinnedMarkWindow(
    bundle: Bundle?,
    modifier: Modifier = Modifier,
) {
    val markId = remember(bundle) { bundle?.getString(EXTRA_PINNED_MARK_ID) }
    val marks by AppGraph.marks.marks.collectAsState()
    val settings = AppGraph.settings
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current

    val mark = remember(marks, markId) {
        markId?.let { id -> marks.firstOrNull { it.id == id && !it.done } }
    }

    DisposableEffect(markId) {
        if (markId != null) PinnedWindowsState.markOpened(markId)
        onDispose {
            if (markId != null) PinnedWindowsState.markClosed(markId)
        }
    }

    var collapsed by remember(markId) { mutableStateOf(false) }
    var editing by remember(markId) { mutableStateOf(false) }
    var editText by remember(markId) { mutableStateOf("") }
    var savingEdit by remember(markId) { mutableStateOf(false) }
    var editSaveFailed by remember(markId) { mutableStateOf(false) }

    // If the mark is completed or removed from the Notebook or Full Space, close this window cleanly.
    LaunchedEffect(markId, mark) {
        if (markId == null) {
            navigator.closeWindowContainer()
        } else if (mark == null) {
            delay(120)
            navigator.closeWindowContainer()
        }
    }

    val maxWidth = markPanelMaxWidthDp(settings.markFontSize, settings.markCharsPerLine)

    Box(
        modifier = modifier,
        contentAlignment = Alignment.BottomCenter,
    ) {
        when {
            mark == null -> {
                Box(
                    modifier = Modifier
                        .widthIn(min = MARK_MIN_WIDTH_DP.dp, max = maxWidth)
                        .clip(RoundedCornerShape(32.dp))
                        .backgroundMaterial(
                            enable = true,
                            style = settings.panelMaterial.toSpatialMaterial(),
                        )
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.pinned_window_missing),
                        style = PicoTheme.typography.bodyMedium,
                        color = PicoTheme.colorScheme.labelSecondary,
                    )
                }
            }
            editing -> {
                fun saveEdit() {
                    val trimmed = editText.trim()
                    if (trimmed.isEmpty() || savingEdit) return
                    keyboard?.hide()
                    savingEdit = true
                    editSaveFailed = false
                    scope.launch {
                        val saved = AppGraph.marks.updateById(mark.id) { latest ->
                            latest.withEdited(text = trimmed)
                        }
                        savingEdit = false
                        if (saved) {
                            editing = false
                        } else {
                            editSaveFailed = true
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .widthIn(min = MARK_MIN_WIDTH_DP.dp, max = maxWidth)
                        .clip(RoundedCornerShape(32.dp))
                        .backgroundMaterial(
                            enable = true,
                            style = settings.panelMaterial.toSpatialMaterial(),
                        )
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.draft_edit_title),
                            style = PicoTheme.typography.titleSmall,
                            color = PicoTheme.colorScheme.labelPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${editText.length}/80",
                            style = PicoTheme.typography.labelMedium,
                            color = PicoTheme.colorScheme.labelTertiary,
                        )
                    }
                    TextField(
                        value = editText,
                        onValueChange = {
                            if (!savingEdit && it.length <= 80) {
                                editText = it
                                editSaveFailed = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
                        textStyle = PicoTheme.typography.bodyLarge.copy(
                            color = PicoTheme.colorScheme.labelPrimary,
                        ),
                        singleLine = false,
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { saveEdit() }),
                        clearable = false,
                    )
                    if (editSaveFailed) {
                        Text(
                            text = stringResource(R.string.save_failed_body),
                            style = PicoTheme.typography.labelSmall,
                            color = PicoTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = {
                                keyboard?.hide()
                                editSaveFailed = false
                                editing = false
                            },
                            enabled = !savingEdit,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PicoTheme.colorScheme.fillTertiary,
                                contentColor = PicoTheme.colorScheme.labelPrimary,
                            ),
                        ) {
                            Text(stringResource(R.string.action_cancel))
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { saveEdit() },
                            enabled = editText.isNotBlank() && !savingEdit,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ImpressionPalette.AquaSplash,
                                contentColor = ImpressionPalette.GalaxyBlue,
                            ),
                        ) {
                            Text(stringResource(R.string.action_update_mark))
                        }
                    }
                }
            }
            else -> {
                MarkCard(
                    mark = mark,
                    collapsed = collapsed,
                    onExpand = { collapsed = false },
                    onCollapse = { collapsed = true },
                    onEdit = {
                        editText = mark.text
                        editSaveFailed = false
                        editing = true
                    },
                    allowHighlight = false,
                    onDone = {
                        var anchorToRelease: String? = null
                        val saved = AppGraph.marks.updateById(mark.id) { latest ->
                            if (latest.done) return@updateById null
                            anchorToRelease = latest.worldAnchorUuid
                            latest.withDone(true)
                        }
                        if (saved) {
                            MarkFocus.clear(mark.id)
                            anchorToRelease?.let { WorldAnchorTracker.removePersistedAnchor(it) }
                            navigator.closeWindowContainer()
                        }
                        saved
                    },
                )
            }
        }
    }
}
