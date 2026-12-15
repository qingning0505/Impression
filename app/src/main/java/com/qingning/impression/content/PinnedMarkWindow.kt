package com.qingning.impression.content

import android.os.Bundle
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.mutableLongStateOf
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
import com.pico.spatial.ui.design.icons.outlined.Clock
import com.pico.spatial.ui.design.icons.outlined.Collapse
import com.pico.spatial.ui.design.icons.outlined.Edit
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.foundation.vibrant.Vibrant
import com.pico.spatial.ui.foundation.vibrant.withVibrant
import com.pico.spatial.ui.graphics.Vibrant
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.qingning.impression.AppGraph
import com.qingning.impression.R
import com.qingning.impression.data.Mark
import com.qingning.impression.data.SILENT_TIMER_PRESETS_MILLIS
import com.qingning.impression.data.SilentTimerPhase
import com.qingning.impression.data.SilentTimerStatus
import com.qingning.impression.data.SurfaceKind
import com.qingning.impression.stage.MarkFocus
import com.qingning.impression.stage.WorldAnchorTracker
import kotlin.math.ceil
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

/**
 * Periodically evaluates a mark's silent time patina only while an active countdown is running.
 * Never fires audio or notifications; stops ticking cleanly once elapsed or cleared.
 */
@Composable
internal fun rememberSilentTimerStatus(mark: Mark): SilentTimerStatus {
    val dueAt = mark.dueAtMillis
    var nowMillis by remember(mark.id, dueAt) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(mark.id, dueAt, mark.done) {
        if (dueAt == null || mark.done) return@LaunchedEffect
        while (true) {
            val current = System.currentTimeMillis()
            nowMillis = current
            if (current >= dueAt) break
            delay(1000L)
        }
    }
    return mark.silentTimerStatus(nowMillis)
}

@Composable
internal fun formatSilentTimerLabel(status: SilentTimerStatus): String? = when (status.phase) {
    SilentTimerPhase.NONE -> null
    SilentTimerPhase.READY -> stringResource(R.string.silent_timer_ready)
    SilentTimerPhase.COUNTING -> {
        val minutes = ceil(status.remainingMillis / 60_000.0).toInt()
        if (status.remainingMillis < 60_000L) {
            stringResource(R.string.silent_timer_under_min)
        } else {
            stringResource(R.string.silent_timer_remaining_min, minutes.coerceAtLeast(1))
        }
    }
}

@StringRes
internal fun SurfaceKind.labelRes(): Int? = when (this) {
    SurfaceKind.WALL -> R.string.mark_surface_wall
    SurfaceKind.TABLE -> R.string.mark_surface_table
    SurfaceKind.FLOOR -> R.string.mark_surface_floor
    SurfaceKind.CEILING -> R.string.mark_surface_ceiling
    SurfaceKind.AIR -> R.string.mark_surface_air
    SurfaceKind.UNKNOWN -> null
}

@StringRes
internal fun silentTimerPresetLabelRes(durationMillis: Long): Int = when (durationMillis) {
    3L * 60_000L -> R.string.silent_timer_3m
    15L * 60_000L -> R.string.silent_timer_15m
    60L * 60_000L -> R.string.silent_timer_1h
    else -> R.string.silent_timer_none
}

/**
 * Compact serene visual progress bar for silent time patina.
 * Shows a hairline aqua trace while counting down, gently shifting to warm amber once ready.
 */
@Composable
internal fun SilentPatinaBar(
    status: SilentTimerStatus,
    modifier: Modifier = Modifier,
) {
    if (status.phase == SilentTimerPhase.NONE) return
    val barColor = if (status.phase == SilentTimerPhase.READY) {
        ImpressionPalette.WarmAmber
    } else {
        ImpressionPalette.AquaSplash
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(3.dp)
            .background(barColor.copy(alpha = 0.22f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(status.progress.coerceIn(0.04f, 1f))
                .background(barColor.copy(alpha = 0.92f)),
        )
    }
}

/**
 * Quiet chip selector for picking an optional visual-only duration (0L = no timer).
 * Keeps zero-disturbance philosophy explicit: never schedules alarms or rings.
 */
@Composable
internal fun SilentTimerSelectorRow(
    selectedDurationMillis: Long,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = PicoIcons.Outlined.Clock,
            contentDescription = stringResource(R.string.silent_timer_label),
            modifier = Modifier.size(16.dp),
            tint = if (selectedDurationMillis > 0L) {
                ImpressionPalette.DeepAquaAccent
            } else {
                PicoTheme.colorScheme.labelTertiary
            },
        )
        SILENT_TIMER_PRESETS_MILLIS.forEach { presetMillis ->
            val selected = selectedDurationMillis == presetMillis
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (selected) ImpressionPalette.AquaSplash.copy(alpha = 0.85f)
                        else PicoTheme.colorScheme.fillTertiary,
                    )
                    .spatialHoverEffect()
                    .clickable { onSelect(presetMillis) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(silentTimerPresetLabelRes(presetMillis)),
                    style = PicoTheme.typography.labelMedium.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = if (selected) ImpressionPalette.GalaxyBlue else PicoTheme.colorScheme.labelSecondary,
                    maxLines = 1,
                )
            }
        }
    }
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
    var editing by remember(markId) { mutableStateOf(false) }
    var editText by remember(markId) { mutableStateOf("") }
    var editTimerMillis by remember(markId) { mutableLongStateOf(0L) }
    var savingEdit by remember(markId) { mutableStateOf(false) }

    // If the mark is completed or removed from the Notebook or Full Space, close this floating window cleanly.
    LaunchedEffect(markId, mark, completing) {
        if (markId == null) {
            navigator.closeWindowContainer()
        } else if (mark == null && !completing) {
            delay(120)
            navigator.closeWindowContainer()
        }
    }

    val timerStatus = if (mark != null) {
        rememberSilentTimerStatus(mark)
    } else {
        SilentTimerStatus(SilentTimerPhase.NONE, 0f, 0L)
    }

    val isTimerReady = timerStatus.phase == SilentTimerPhase.READY
    val readyPulse = if (isTimerReady) {
        val transition = rememberInfiniteTransition(label = "pinned_amber_breath")
        transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 0.90f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "pinned_amber_alpha",
        ).value
    } else {
        0f
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = fadeOut.value
                val scale = 0.92f + 0.08f * fadeOut.value
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(32.dp))
            .backgroundMaterial(
                enable = true,
                style = settings.panelMaterial.toSpatialMaterial(),
            )
            .then(
                if (isTimerReady) {
                    Modifier
                        .background(ImpressionPalette.WarmAmber.copy(alpha = 0.14f * readyPulse))
                        .border(
                            width = 3.dp,
                            color = ImpressionPalette.WarmAmber.copy(alpha = readyPulse),
                            shape = RoundedCornerShape(32.dp),
                        )
                } else {
                    Modifier
                },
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
                    onValueChange = { if (!savingEdit && it.length <= 80) editText = it },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    textStyle = PicoTheme.typography.bodyLarge.copy(
                        color = PicoTheme.colorScheme.labelPrimary,
                    ),
                    singleLine = false,
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            val trimmed = editText.trim()
                            if (trimmed.isNotEmpty() && !savingEdit) {
                                keyboard?.hide()
                                savingEdit = true
                                scope.launch {
                                    val now = System.currentTimeMillis()
                                    val nextDue = if (editTimerMillis > 0L) now + editTimerMillis else null
                                    AppGraph.marks.updateById(mark.id) { latest ->
                                        latest.withEdited(
                                            text = trimmed,
                                            dueAtMillis = nextDue,
                                            timerDurationMillis = if (nextDue != null) editTimerMillis else null,
                                        )
                                    }
                                    savingEdit = false
                                    editing = false
                                }
                            }
                        },
                    ),
                    clearable = false,
                )
                SilentTimerSelectorRow(
                    selectedDurationMillis = editTimerMillis,
                    onSelect = { editTimerMillis = it },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = {
                            keyboard?.hide()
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
                        onClick = {
                            val trimmed = editText.trim()
                            if (trimmed.isEmpty() || savingEdit) return@Button
                            keyboard?.hide()
                            savingEdit = true
                            scope.launch {
                                val now = System.currentTimeMillis()
                                val nextDue = if (editTimerMillis > 0L) now + editTimerMillis else null
                                AppGraph.marks.updateById(mark.id) { latest ->
                                    latest.withEdited(
                                        text = trimmed,
                                        dueAtMillis = nextDue,
                                        timerDurationMillis = if (nextDue != null) editTimerMillis else null,
                                    )
                                }
                                savingEdit = false
                                editing = false
                            }
                        },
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
                SilentPatinaBar(status = timerStatus)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 24.dp, top = 20.dp, end = 24.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val timerLabel = formatSilentTimerLabel(timerStatus)
                    if (timerLabel != null) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isTimerReady) ImpressionPalette.WarmAmber.copy(alpha = 0.88f)
                                    else ImpressionPalette.CompletedActionBg,
                                )
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = PicoIcons.Outlined.Clock,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp),
                                tint = if (isTimerReady) ImpressionPalette.WarmAmberInk else ImpressionPalette.DeepAquaAccent,
                            )
                            Text(
                                text = timerLabel,
                                style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = if (isTimerReady) ImpressionPalette.WarmAmberInk else ImpressionPalette.DeepAquaAccent,
                                maxLines = 1,
                            )
                        }
                    }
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
                        .padding(start = 22.dp, end = 16.dp, bottom = 16.dp),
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
                            painter = painterResource(R.drawable.ic_pin),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (isTimerReady) ImpressionPalette.WarmAmber else PicoTheme.colorScheme.labelSecondary,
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        IconButton(
                            onClick = {
                                editText = mark.text
                                editTimerMillis = mark.timerDurationMillis
                                    ?.takeIf { it in SILENT_TIMER_PRESETS_MILLIS }
                                    ?: 0L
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
                            onClick = {
                                if (completing) return@IconButton
                                completing = true
                                scope.launch {
                                    fadeOut.animateTo(0f, tween(240, easing = FastOutSlowInEasing))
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
                                    } else {
                                        fadeOut.snapTo(1f)
                                        completing = false
                                    }
                                }
                            },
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
