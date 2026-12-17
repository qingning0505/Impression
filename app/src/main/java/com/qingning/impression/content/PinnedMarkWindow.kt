package com.qingning.impression.content

import android.os.Bundle
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.IconButton
import com.pico.spatial.ui.design.IconButtonDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.pico.spatial.ui.design.icons.PicoIcons
import com.pico.spatial.ui.design.icons.outlined.Check
import com.pico.spatial.ui.design.icons.outlined.Collapse
import com.pico.spatial.ui.design.icons.outlined.Edit
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.foundation.vibrant.Vibrant
import com.pico.spatial.ui.foundation.vibrant.withVibrant
import com.pico.spatial.ui.graphics.Vibrant
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.qingning.impression.AppGraph
import com.qingning.impression.R
import com.qingning.impression.data.Mark
import com.qingning.impression.data.SurfaceKind
import com.qingning.impression.stage.MarkFocus
import com.qingning.impression.stage.WorldAnchorTracker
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
 * Shared-Space calm floating window hosting a single pinned mark alongside the user's other apps.
 * Stays completely silent, syncs live with the Notebook & Full Space Stage, and supports quick
 * inline editing and one-tap completion.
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

    var completing by remember(markId) { mutableStateOf(false) }
    val fadeOut = remember(markId) { Animatable(1f) }
    var collapsed by remember(markId) { mutableStateOf(false) }
    var editing by remember(markId) { mutableStateOf(false) }
    var editText by remember(markId) { mutableStateOf("") }
    var savingEdit by remember(markId) { mutableStateOf(false) }
    var editSaveFailed by remember(markId) { mutableStateOf(false) }

    fun completeMark(target: Mark) {
        if (completing) return
        completing = true
        scope.launch {
            fadeOut.animateTo(0f, tween(240, easing = FastOutSlowInEasing))
            var anchorToRelease: String? = null
            val saved = AppGraph.marks.updateById(target.id) { latest ->
                if (latest.done) return@updateById null
                anchorToRelease = latest.worldAnchorUuid
                latest.withDone(true)
            }
            if (saved) {
                MarkFocus.clear(target.id)
                anchorToRelease?.let { WorldAnchorTracker.removePersistedAnchor(it) }
                navigator.closeWindowContainer()
            } else {
                fadeOut.snapTo(1f)
                completing = false
            }
        }
    }

    // If the mark is completed or removed from the Notebook or Full Space, close this floating window cleanly.
    LaunchedEffect(markId, mark, completing) {
        if (markId == null) {
            navigator.closeWindowContainer()
        } else if (mark == null && !completing) {
            delay(120)
            navigator.closeWindowContainer()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = fadeOut.value
                val scale = 0.92f + 0.08f * fadeOut.value
                scaleX = scale
                scaleY = scale
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        if (mark != null && collapsed && !editing) {
            // Compact mini-pill anchored at the bottom edge right above the window drag bar;
            // the remaining container space stays fully transparent over the user's virtual display.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(32.dp))
                    .backgroundMaterial(
                        enable = true,
                        style = settings.panelMaterial.toSpatialMaterial(),
                    )
                    .clickable(enabled = !completing) { collapsed = false }
                    .padding(start = 20.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    painter = painterResource(if (mark.hasSpatialPose) R.drawable.ic_pin else R.drawable.ic_pin_window),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = ImpressionPalette.DeepAquaAccent,
                )
                Text(
                    text = mark.text,
                    style = PicoTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = PicoTheme.colorScheme.labelPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { collapsed = false },
                    enabled = !completing,
                    size = IconButtonDefaults.Small,
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = Color.Vibrant.withVibrant(Vibrant.Neutral),
                        contentColor = Color.Vibrant.withVibrant(Vibrant.Darkest),
                    ),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_zoom_in),
                        contentDescription = stringResource(R.string.mark_action_expand),
                        modifier = Modifier.size(16.dp),
                    )
                }
                IconButton(
                    onClick = { completeMark(mark) },
                    enabled = !completing,
                    size = IconButtonDefaults.Small,
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = ImpressionPalette.CompletedActionBg,
                        contentColor = ImpressionPalette.DeepAquaAccent,
                    ),
                ) {
                    Icon(
                        imageVector = PicoIcons.Outlined.Check,
                        contentDescription = stringResource(R.string.mark_action_complete),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            return@Box
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(32.dp))
                .backgroundMaterial(
                    enable = true,
                    style = settings.panelMaterial.toSpatialMaterial(),
                ),
        ) {
            if (mark == null) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.pinned_window_missing),
                        style = PicoTheme.typography.bodyMedium,
                        color = PicoTheme.colorScheme.labelSecondary,
                    )
                }
            } else if (editing) {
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
                    modifier = Modifier.fillMaxSize().padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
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
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        textStyle = PicoTheme.typography.bodyLarge.copy(
                            color = PicoTheme.colorScheme.labelPrimary,
                        ),
                        singleLine = false,
                        maxLines = 3,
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
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 22.dp, top = 18.dp, end = 22.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val fontSp = settings.markFontSize.coerceIn(18, 28)
                        Text(
                            text = mark.text,
                            style = PicoTheme.typography.headlineSmall.copy(
                                fontSize = fontSp.sp,
                                fontWeight = FontWeight.Medium,
                                lineHeight = (fontSp * 1.46f).sp,
                            ),
                            color = PicoTheme.colorScheme.labelPrimary,
                            softWrap = true,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 14.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val surfaceLabel = mark.surfaceKind.labelRes()?.let { stringResource(it) }
                        val timeLabel = rememberFormattedMarkTime(mark.createdAt)
                        val metaLabel = if (surfaceLabel != null) "$surfaceLabel · $timeLabel" else timeLabel
                        Row(
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (mark.hasSpatialPose) R.drawable.ic_pin else R.drawable.ic_pin_window,
                                ),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = PicoTheme.colorScheme.labelSecondary,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = metaLabel,
                                style = PicoTheme.typography.labelMedium,
                                color = PicoTheme.colorScheme.labelTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            IconButton(
                                onClick = {
                                    editText = mark.text
                                    editSaveFailed = false
                                    editing = true
                                },
                                enabled = !completing,
                                size = IconButtonDefaults.Small,
                                colors = IconButtonDefaults.iconButtonColors(
                                    containerColor = Color.Vibrant.withVibrant(Vibrant.Neutral),
                                    contentColor = Color.Vibrant.withVibrant(Vibrant.Darkest),
                                ),
                            ) {
                                Icon(
                                    imageVector = PicoIcons.Outlined.Edit,
                                    contentDescription = stringResource(R.string.mark_action_edit),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            IconButton(
                                onClick = { completeMark(mark) },
                                enabled = !completing,
                                size = IconButtonDefaults.Small,
                                colors = IconButtonDefaults.iconButtonColors(
                                    containerColor = ImpressionPalette.CompletedActionBg,
                                    contentColor = ImpressionPalette.DeepAquaAccent,
                                ),
                            ) {
                                Icon(
                                    imageVector = PicoIcons.Outlined.Check,
                                    contentDescription = stringResource(R.string.mark_action_complete),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            IconButton(
                                onClick = { collapsed = true },
                                enabled = !completing,
                                size = IconButtonDefaults.Small,
                                colors = IconButtonDefaults.iconButtonColors(
                                    containerColor = Color.Vibrant.withVibrant(Vibrant.Neutral),
                                    contentColor = Color.Vibrant.withVibrant(Vibrant.Darkest),
                                ),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_zoom_out),
                                    contentDescription = stringResource(R.string.mark_action_collapse),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            IconButton(
                                onClick = { navigator.closeWindowContainer() },
                                enabled = !completing,
                                size = IconButtonDefaults.Small,
                                colors = IconButtonDefaults.iconButtonColors(
                                    containerColor = Color.Vibrant.withVibrant(Vibrant.Neutral),
                                    contentColor = Color.Vibrant.withVibrant(Vibrant.Darkest),
                                ),
                            ) {
                                Icon(
                                    imageVector = PicoIcons.Outlined.Collapse,
                                    contentDescription = stringResource(R.string.pinned_window_close),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
