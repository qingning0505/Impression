package com.qingning.impression.stage

import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.core.ecs.AttachmentPanelComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.IconButton
import com.pico.spatial.ui.design.IconButtonDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.pico.spatial.ui.design.icons.PicoIcons
import com.pico.spatial.ui.design.icons.filled.Microphone
import com.pico.spatial.ui.design.icons.outlined.Check
import com.pico.spatial.ui.design.icons.outlined.Clock
import com.pico.spatial.ui.design.icons.outlined.Edit
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.attachmentPanelComponent
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import com.pico.spatial.ui.foundation.gesture.detectSpatialPointerEvent
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.foundation.vibrant.Vibrant
import com.pico.spatial.ui.foundation.vibrant.withVibrant
import com.pico.spatial.ui.graphics.Vibrant
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.qingning.impression.AppGraph
import com.qingning.impression.R
import com.qingning.impression.content.ImpressionPalette
import com.qingning.impression.content.ImpressionTheme
import com.qingning.impression.content.PINNED_MARK_WINDOW_ID
import com.qingning.impression.content.PinnedWindowsState
import com.qingning.impression.content.SilentPatinaBar
import com.qingning.impression.content.SilentTimerSelectorRow
import com.qingning.impression.content.formatSilentTimerLabel
import com.qingning.impression.content.rememberFormattedMarkTime
import com.qingning.impression.content.rememberSilentTimerStatus
import com.qingning.impression.content.toSpatialMaterial
import com.qingning.impression.data.Mark
import com.qingning.impression.data.SilentTimerPhase
import com.qingning.impression.platform.LaunchActivity
import com.qingning.impression.platform.findActivity
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

const val MEMORY_STAGE_ID = "MemoryStage"

/** The one main panel: the same WindowContainer in shared space and full space. */
const val NOTEBOOK_WINDOW_ID = "YourPlanarWindowContainer"

internal fun shouldStartRoomPress(
    kind: InteractionKind,
    isSurfaceTarget: Boolean,
    triggerPressed: Boolean,
    controllerNonTriggerPressed: Boolean = false,
    secondaryButtonPressed: Boolean = false,
): Boolean = isSurfaceTarget && !secondaryButtonPressed && when (kind) {
    InteractionKind.GazePinch,
    InteractionKind.RayBasedPinch,
        -> true
    // Accept mouse left-click (any pose) and controller trigger; reject VR controller A/X/grip.
    InteractionKind.Pointer -> triggerPressed || !controllerNonTriggerPressed
    else -> false
}

/**
 * The spatial memory layer: official eye tracking supplies the gaze ray. Gaze-Pinch, controller
 * ray trigger, or mouse left-click on a measured surface starts a short text press or a long voice
 * press. Right-click, hand fist-open, or controller B toggles the single Notebook window.
 */
@Composable
fun MemoryStageScreen() {
    ImpressionTheme {
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        val controller = remember { StageController(context, scope, StageUiState()) }
        val ui = controller.ui
        val marks by AppGraph.marks.marks.collectAsState()
        val latestMarks by rememberUpdatedState(marks)
        val navigator = LocalSpatialNavigator.current
        val lifecycleOwner = LocalLifecycleOwner.current
        val secondaryButtonDown = remember { AtomicBoolean(false) }

        fun hideMainWindow() {
            if (!MainPanelState.visible) return
            controller.recordNotebookShownAtCurrentHead()
            val minimized = runCatching {
                navigator.minimizeWindowContainer(NOTEBOOK_WINDOW_ID)
            }.getOrDefault(false)
            if (minimized) {
                MainPanelState.reportAllMinimized()
            } else if (StagePresence.active) {
                runCatching { navigator.closeWindowContainer(NOTEBOOK_WINDOW_ID) }
            }
            AppGraph.diagnostics.record("Window", "hide minimized=$minimized")
        }

        fun restorePinnedWindows() {
            if (PinnedWindowsState.pinnedMarkIds.isEmpty()) return
            val restored = runCatching {
                navigator.restoreWindowContainer(PINNED_MARK_WINDOW_ID)
            }.getOrDefault(false)
            AppGraph.diagnostics.record("PinnedWindow", "restore on stage exit restored=$restored")
        }

        fun minimizePinnedWindows() {
            if (PinnedWindowsState.pinnedMarkIds.isEmpty()) return
            val minimized = runCatching {
                navigator.minimizeWindowContainer(PINNED_MARK_WINDOW_ID)
            }.getOrDefault(false)
            AppGraph.diagnostics.record("PinnedWindow", "minimize on stage enter minimized=$minimized")
        }

        fun restoreMainWindowIfLive() {
            val action = resolveMainWindowShowAction(
                isVisible = MainPanelState.visible,
                hasLiveWindow = MainPanelState.hasLiveWindow,
                allowCreate = false,
                shouldRecall = false,
            )
            if (action != MainWindowShowAction.RESTORE_ONLY) return
            val restored = runCatching {
                navigator.restoreWindowContainer(NOTEBOOK_WINDOW_ID)
            }.getOrDefault(false)
            AppGraph.diagnostics.record("Window", "restore restored=$restored")
        }

        suspend fun showMainWindowForSummon() {
            val shouldRecall = controller.shouldRecallNotebook()
            val action = resolveMainWindowShowAction(
                isVisible = MainPanelState.visible,
                hasLiveWindow = MainPanelState.hasLiveWindow,
                allowCreate = true,
                shouldRecall = shouldRecall,
            )
            when (action) {
                MainWindowShowAction.NO_OP -> Unit
                MainWindowShowAction.RESTORE_ONLY -> {
                    val delta = controller.describeNotebookRecallDelta()
                    val restored = runCatching {
                        navigator.restoreWindowContainer(NOTEBOOK_WINDOW_ID)
                    }.getOrDefault(false)
                    if (!restored) {
                        runCatching { navigator.openWindowContainer(NOTEBOOK_WINDOW_ID) }
                        controller.recordNotebookShownAtCurrentHead()
                    }
                    AppGraph.diagnostics.record("Window", "restore in-place restored=$restored ($delta)")
                }
                MainWindowShowAction.RECALL_NEAR_USER -> {
                    val delta = controller.describeNotebookRecallDelta()
                    runCatching { navigator.closeWindowContainer(NOTEBOOK_WINDOW_ID) }
                    delay(60)
                    if (MainPanelState.hasLiveWindow) {
                        LaunchActivity.finishAllForRecall()
                        delay(60)
                    }
                    runCatching { navigator.openWindowContainer(NOTEBOOK_WINDOW_ID) }
                    controller.recordNotebookShownAtCurrentHead()
                    AppGraph.diagnostics.record("Window", "recall close+open ($delta)")
                }
                MainWindowShowAction.OPEN_NEW -> {
                    runCatching { navigator.openWindowContainer(NOTEBOOK_WINDOW_ID) }
                    controller.recordNotebookShownAtCurrentHead()
                    AppGraph.diagnostics.record("Window", "open new")
                }
            }
        }

        DisposableEffect(context, lifecycleOwner) {
            val activity = context.findActivity() as? ComponentActivity
            val callback = object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (ui.mode == StageMode.TEXT_INPUT) {
                        if (!ui.savingText) controller.closeInput()
                    } else {
                        scope.launch(Dispatchers.Main.immediate) {
                            // Restore minimized Notebook & Pinned windows BEFORE closing Stage so restoreWindowContainer succeeds.
                            restoreMainWindowIfLive()
                            restorePinnedWindows()
                            runCatching { navigator.closeStage() }
                        }
                    }
                }
            }
            activity?.onBackPressedDispatcher?.addCallback(lifecycleOwner, callback)
            onDispose { callback.remove() }
        }

        LaunchedEffect(Unit) {
            while (isActive) {
                withFrameMillis { controller.onFrame(latestMarks) }
            }
        }
        // Apply auto-hide preference (or mark-locate request) once Stage is attached so
        // minimizeWindowContainer succeeds on the exact same launch window.
        LaunchedEffect(Unit) {
            val locateHide = MainPanelState.consumeAutoHideOnStageEnter()
            delay(100)
            // Keep Shared-Space floating note windows out of Full Space where marks already live in 3D.
            minimizePinnedWindows()
            if (AppGraph.settings.autoHideNotebookOnEnterStage || locateHide) {
                hideMainWindow()
            }
        }
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> {
                        StagePresence.active = true
                        StagePresence.backgrounded = false
                        secondaryButtonDown.set(false)
                        controller.onStageLifecycle(started = true, resumed = false)
                    }
                    Lifecycle.Event.ON_RESUME -> {
                        StagePresence.active = true
                        StagePresence.backgrounded = false
                        secondaryButtonDown.set(false)
                        controller.onPermissionGranted()
                        controller.onStageLifecycle(started = true, resumed = true)
                    }
                    Lifecycle.Event.ON_PAUSE -> {
                        controller.onStageLifecycle(started = true, resumed = false)
                    }
                    // Per SDK 6.2.8+ Stage lifecycle: pressing system Home or dismissing Stage sends
                    // ON_PAUSE -> ON_STOP. Attempt best-effort restore of a minimized Notebook without
                    // ever spawning a duplicate window.
                    Lifecycle.Event.ON_STOP -> {
                        StagePresence.active = false
                        StagePresence.backgrounded = true
                        secondaryButtonDown.set(false)
                        controller.onStageLifecycle(started = false, resumed = false)
                        restoreMainWindowIfLive()
                        restorePinnedWindows()
                    }
                    Lifecycle.Event.ON_DESTROY -> {
                        StagePresence.active = false
                        StagePresence.backgrounded = false
                        controller.onStageLifecycle(started = false, resumed = false)
                    }
                    else -> Unit
                }
            }
            val initialState = lifecycleOwner.lifecycle.currentState
            controller.onStageLifecycle(
                started = initialState.isAtLeast(Lifecycle.State.STARTED),
                resumed = initialState.isAtLeast(Lifecycle.State.RESUMED),
            )
            lifecycleOwner.lifecycle.addObserver(observer)
            StagePresence.active = true
            StagePresence.backgrounded = false
            AppGraph.diagnostics.record("Stage", "entered")
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                StagePresence.active = false
                StagePresence.backgrounded = false
                controller.onStageLifecycle(started = false, resumed = false)
                restoreMainWindowIfLive()
                restorePinnedWindows()
                AppGraph.diagnostics.record("Stage", "disposed")
                controller.dispose()
            }
        }
        // Snapshot the current sequence when Stage enters composition so stale commands from a
        // previous Stage session are never replayed on re-entry.
        var lastHandledCommandSeq by remember { mutableIntStateOf(MainPanelState.commandSeq) }
        LaunchedEffect(MainPanelState.commandSeq) {
            if (MainPanelState.commandSeq == lastHandledCommandSeq) return@LaunchedEffect
            lastHandledCommandSeq = MainPanelState.commandSeq
            if (MainPanelState.commandOpen) {
                showMainWindowForSummon()
            } else {
                hideMainWindow()
            }
        }

        SpatialView(
            modifier = Modifier
                .fillMaxSize()
                // Stateless Press-event check for mouse right-click so focus switches/minimizes
                // before Release can never wedge a sticky wasSecondary latch.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val isSecondary = event.buttons.isSecondaryPressed
                            if (event.type == PointerEventType.Press && isSecondary) {
                                secondaryButtonDown.set(true)
                                AppGraph.diagnostics.record("Mouse", "right-click -> toggle Notebook")
                                if (StagePresence.active) MainPanelState.toggle()
                            } else if (event.type == PointerEventType.Release || !isSecondary) {
                                secondaryButtonDown.set(false)
                            }
                        }
                    }
                }
                .pointerInput(Unit) {
                    var activePointerId: PointerId? = null
                    detectSpatialPointerEvent(
                        context = context,
                        targetedToEntity = TargetEntity.any {
                            activePointerId != null || controller.ownsPointerTarget(it)
                        },
                    ) { events ->
                        if (activePointerId != null && !controller.hasActivePress) {
                            activePointerId = null
                        }
                        if (activePointerId != null) {
                            val tracked = events.firstOrNull { it.pointerId == activePointerId }
                            if (tracked != null) {
                                if (tracked.isUpEvent() || !tracked.pressed) {
                                    activePointerId = null
                                    if (!controller.hasActivePress) return@detectSpatialPointerEvent false
                                    controller.onPressUp()
                                    return@detectSpatialPointerEvent true
                                }
                                return@detectSpatialPointerEvent false
                            }
                            if (events.none { it.isDownEvent() }) return@detectSpatialPointerEvent false
                            activePointerId = null
                            controller.cancelActivePress()
                        }
                        val info = events.firstOrNull {
                            it.isDownEvent() && controller.ownsPointerTarget(it.targetedEntity)
                        } ?: return@detectSpatialPointerEvent false
                        val isSecondary = secondaryButtonDown.get()
                        val isSurface = controller.ownsPointerTarget(info.targetedEntity)
                        val shouldStart = shouldStartRoomPress(
                            kind = info.kind,
                            isSurfaceTarget = isSurface,
                            triggerPressed = controller.triggerPressed,
                            controllerNonTriggerPressed = controller.controllerNonTriggerPressed,
                            secondaryButtonPressed = isSecondary,
                        )
                        if (info.kind == InteractionKind.Pointer) {
                            AppGraph.diagnostics.record(
                                "Pointer",
                                "down surf=$isSurface trig=${controller.triggerPressed} nonTrig=${controller.controllerNonTriggerPressed} sec=$isSecondary start=$shouldStart",
                            )
                        }
                        if (!shouldStart) return@detectSpatialPointerEvent false
                        val started = controller.onPressDown(
                            info.targetedEntity,
                            info.kind,
                            Vector3(info.position3D.x, info.position3D.y, info.position3D.z),
                        )
                        if (started) activePointerId = info.pointerId
                        started
                    }
                },
            initial = { content, _ -> controller.onContentReady(content) },
        )

        StageHud(controller = controller, ui = ui)
        MarkPanels(controller = controller, marks = marks)
    }
}

// ------------------------------------------------------------------ HUD panels

@Composable
private fun HudPanel(
    controller: StageController,
    slot: HudSlot,
    size: IntSize,
    content: @Composable () -> Unit,
) {
    val panel = attachmentPanelComponent(size = size) { content() }
    val entity = remember(panel) {
        Entity().apply { components[AttachmentPanelComponent::class.java] = panel }
    }
    DisposableEffect(entity) {
        controller.attachHud(slot, entity)
        onDispose { controller.detach(entity) }
    }
}

@Composable
private fun StageHud(controller: StageController, ui: StageUiState) {
    if (ui.mode == StageMode.TEXT_INPUT) {
        HudPanel(controller, HudSlot.DRAFT, panelSize(404.dp, 316.dp)) {
            DraftCard(ui = ui, controller = controller)
        }
    }
    if (ui.mode == StageMode.LISTENING || ui.mode == StageMode.THINKING) {
        HudPanel(controller, HudSlot.VOICE, panelSize(Float.NaN, Float.NaN)) {
            VoiceCard(ui = ui)
        }
    }
    if (ui.toast != null) {
        HudPanel(controller, HudSlot.TOAST, panelSize(Float.NaN, Float.NaN)) {
            ToastCard(ui = ui, onDismiss = controller::dismissToast)
        }
    }
}

@Composable
private fun DraftCard(ui: StageUiState, controller: StageController) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val isEditing = ui.editingMarkId != null

    LaunchedEffect(ui.editingMarkId) {
        delay(120)
        runCatching { focusRequester.requestFocus() }
        keyboard?.show()
    }

    Column(
        modifier = Modifier.fillMaxSize()
            .clip(RoundedCornerShape(32.dp))
            .backgroundMaterial(
                enable = true,
                style = AppGraph.settings.panelMaterial.toSpatialMaterial(),
            )
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(if (isEditing) R.string.draft_edit_title else R.string.draft_title),
                style = PicoTheme.typography.titleMedium,
                color = PicoTheme.colorScheme.labelPrimary,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${ui.draft.length}/80",
                style = PicoTheme.typography.labelMedium,
                color = PicoTheme.colorScheme.labelTertiary,
            )
        }
        TextField(
            value = ui.draft,
            onValueChange = { if (!ui.savingText && it.length <= 80) ui.draft = it },
            modifier = Modifier.fillMaxWidth().weight(1f).focusRequester(focusRequester),
            placeholder = {
                Text(
                    text = stringResource(R.string.draft_placeholder),
                    style = PicoTheme.typography.bodyLarge,
                    color = PicoTheme.colorScheme.labelTertiary,
                )
            },
            textStyle = PicoTheme.typography.bodyLarge.copy(
                color = PicoTheme.colorScheme.labelPrimary,
            ),
            singleLine = false,
            maxLines = 2,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(
                onDone = {
                    if (!ui.savingText) {
                        keyboard?.hide()
                        controller.confirmText()
                    }
                },
            ),
            clearable = false,
        )
        SilentTimerSelectorRow(
            selectedDurationMillis = ui.draftTimerMillis,
            onSelect = { if (!ui.savingText) ui.draftTimerMillis = it },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = {
                    keyboard?.hide()
                    controller.closeInput()
                },
                enabled = !ui.savingText,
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
                    keyboard?.hide()
                    controller.confirmText()
                },
                enabled = ui.draft.isNotBlank() && !ui.savingText,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ImpressionPalette.AquaSplash,
                    contentColor = ImpressionPalette.GalaxyBlue,
                ),
            ) {
                Text(stringResource(if (isEditing) R.string.action_update_mark else R.string.action_save_mark))
            }
        }
    }
}

/** Surface-anchored voice capsule centered at the landing point on the wall or table. */
@Composable
private fun VoiceCard(ui: StageUiState) {
    val settings = AppGraph.settings
    val maxWidth = markPanelMaxWidthDp(settings.markFontSize, settings.markCharsPerLine)
    Row(
        modifier = Modifier
            .widthIn(min = 200.dp, max = maxWidth)
            .clip(RoundedCornerShape(24.dp))
            .backgroundMaterial(
                enable = true,
                style = settings.panelMaterial.toSpatialMaterial(),
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = PicoIcons.Filled.Microphone,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = ImpressionPalette.AquaSplash,
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(
                    if (ui.mode == StageMode.THINKING) R.string.voice_thinking
                    else R.string.voice_listening_prompt,
                ),
                style = PicoTheme.typography.labelLarge,
                color = PicoTheme.colorScheme.labelPrimary,
                maxLines = 1,
            )
            if (ui.partial.isNotEmpty()) {
                Text(
                    text = ui.partial,
                    style = PicoTheme.typography.bodySmall,
                    color = PicoTheme.colorScheme.labelSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Subtle Snack-style status pill: compact, non-blocking, and tappable to dismiss immediately. */
@Composable
private fun ToastCard(ui: StageUiState, onDismiss: () -> Unit) {
    val enterAlpha = remember(ui.toast) { Animatable(0f) }
    LaunchedEffect(ui.toast) {
        enterAlpha.animateTo(1f, animationSpec = tween(160, easing = FastOutSlowInEasing))
    }
    Box(
        modifier = Modifier
            .graphicsLayer { alpha = enterAlpha.value }
            .widthIn(min = 160.dp, max = 380.dp)
            .clip(RoundedCornerShape(24.dp))
            .backgroundMaterial(
                enable = true,
                style = AppGraph.settings.panelMaterial.toSpatialMaterial(),
            )
            .clickable(onClick = onDismiss)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = ui.toast.orEmpty(),
            style = PicoTheme.typography.bodyMedium,
            color = PicoTheme.colorScheme.labelPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ------------------------------------------------------------- memory traces

internal const val MARK_MIN_WIDTH_DP = 24 * 10 + 56 // 296 dp (24 sp x 10 chars + card padding)

internal fun markPanelMaxWidthDp(fontSizeSp: Int, charsPerLine: Int): Dp =
    (charsPerLine * fontSizeSp + 56).coerceAtLeast(MARK_MIN_WIDTH_DP).dp

@Composable
private fun MarkPanels(controller: StageController, marks: List<Mark>) {
    val activeMarks = marks.filter { !it.done }
    activeMarks.forEach { mark ->
        // Key strictly on mark.id so adjusting font size or chars-per-line recomposes in-place
        // inside the content-sized AttachmentPanel with zero entity teardown/reload flicker.
        key(mark.id) {
            MarkPanel(
                controller = controller,
                mark = mark,
                expanded = controller.isMarkExpanded(mark.id),
                onExpandedChange = { controller.setMarkManualExpanded(mark.id, it) },
            )
        }
    }
}

@Composable
private fun MarkPanel(
    controller: StageController,
    mark: Mark,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
) {
    val navigator = LocalSpatialNavigator.current
    val collapsedBubble = !expanded
    // Content-sized panel (WRAP_CONTENT in both axes via Float.NaN): width stays between min 296dp
    // and maxWidthDp without forcing short notes wider, and height grows freely with no scrolling.
    val panel = attachmentPanelComponent(size = panelSize(Float.NaN, Float.NaN)) {
        MarkCard(
            mark = mark,
            collapsed = collapsedBubble,
            onExpand = { onExpandedChange(true) },
            onCollapse = {
                onExpandedChange(false)
                MarkFocus.clear(mark.id)
            },
            onEdit = { controller.openEditMark(mark) },
            onDone = {
                val done = controller.completeMark(mark.id)
                if (done && PinnedWindowsState.isPinned(mark.id)) {
                    runCatching {
                        navigator.closeWindowContainer(PINNED_MARK_WINDOW_ID, tag = mark.id)
                    }
                }
                done
            },
        )
    }
    val entity = remember(panel) {
        Entity().apply { components[AttachmentPanelComponent::class.java] = panel }
    }
    DisposableEffect(entity) {
        controller.attachMark(mark, entity)
        onDispose { controller.detachMark(mark.id, entity) }
    }
}

/** Smooth S-curve easing for cross-fading text and collapsed bubble during spring expand/collapse. */
private fun smoothstep(value: Float): Float {
    val t = value.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

@Composable
private fun MarkCard(
    mark: Mark,
    collapsed: Boolean,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
    onEdit: () -> Unit,
    onDone: suspend () -> Boolean,
) {
    val settings = AppGraph.settings
    val maxWidth = markPanelMaxWidthDp(settings.markFontSize, settings.markCharsPerLine)
    val timerStatus = rememberSilentTimerStatus(mark)
    val timerLabel = formatSilentTimerLabel(timerStatus)
    val isTimerReady = timerStatus.phase == SilentTimerPhase.READY

    // Mutually exclusive expand/collapse transition split at opened=0.5f so the card and the
    // collapsed bubble NEVER coexist with two overlapping backgroundMaterial layers (which causes
    // translucent glass render glitches on PICO OS).
    val expansion = remember(mark.id) { Animatable(if (collapsed) 0f else 1f) }
    LaunchedEffect(collapsed) {
        expansion.animateTo(
            targetValue = if (collapsed) 0f else 1f,
            animationSpec = if (collapsed) {
                spring(dampingRatio = 0.92f, stiffness = Spring.StiffnessMedium)
            } else {
                spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)
            },
        )
    }

    // High-visibility Aqua Splash beacon synced with user-initiated 3D ripple & optional 3D ObjectAudio.
    val highlightGlow = remember(mark.id) { Animatable(0f) }
    val isHighlighted = MarkFocus.highlightedMarkId == mark.id
    LaunchedEffect(isHighlighted, MarkFocus.highlightSeq) {
        if (!isHighlighted) {
            highlightGlow.snapTo(0f)
            return@LaunchedEffect
        }
        repeat(4) {
            highlightGlow.animateTo(1f, animationSpec = tween(320, easing = FastOutSlowInEasing))
            highlightGlow.animateTo(0.35f, animationSpec = tween(380, easing = FastOutSlowInEasing))
        }
        highlightGlow.animateTo(0f, animationSpec = tween(520, easing = FastOutSlowInEasing))
        MarkFocus.clearHighlight(mark.id)
    }

    // Serene warm-amber breathing aura when a silent time patina has softly elapsed (zero sound).
    val amberBreath = if (isTimerReady) {
        val transition = rememberInfiniteTransition(label = "mark_amber_breath")
        transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 0.92f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "mark_amber_alpha",
        ).value
    } else {
        0f
    }

    // Calm particle burst & dissolve animation when marking a note done (100% silent).
    var completing by remember(mark.id) { mutableStateOf(false) }
    val dissolve = remember(mark.id) { Animatable(0f) }
    val currentOnDone by rememberUpdatedState(onDone)
    LaunchedEffect(completing) {
        if (!completing) return@LaunchedEffect
        dissolve.animateTo(1f, animationSpec = tween(420, easing = FastOutSlowInEasing))
        if (!currentOnDone()) {
            dissolve.snapTo(0f)
            completing = false
        }
    }

    val opened = expansion.value
    val glowAlpha = highlightGlow.value
    val dissolveProgress = dissolve.value

    Box(contentAlignment = Alignment.Center) {
        if (opened >= 0.5f) {
            val phase = ((opened - 0.5f) * 2f).coerceIn(0f, 1f)
            val cardDissolveAlpha = (1f - dissolveProgress * 1.45f).coerceIn(0f, 1f)
            val cardDissolveScale = 1f - 0.16f * dissolveProgress
            val cardAlpha = smoothstep(phase) * cardDissolveAlpha
            val cardScale = (0.84f + 0.16f * phase) * (1f + 0.055f * glowAlpha) * cardDissolveScale
            val hasTopBadge = glowAlpha > 0.05f || isTimerReady
            Column(
                modifier = Modifier
                    .widthIn(min = MARK_MIN_WIDTH_DP.dp, max = maxWidth)
                    .width(IntrinsicSize.Max)
                    .graphicsLayer {
                        alpha = cardAlpha
                        scaleX = cardScale
                        scaleY = cardScale
                    }
                    .clip(RoundedCornerShape(32.dp))
                    .backgroundMaterial(
                        enable = true,
                        style = settings.panelMaterial.toSpatialMaterial(),
                    )
                    .then(
                        when {
                            glowAlpha > 0.01f -> Modifier
                                .background(ImpressionPalette.AquaSplash.copy(alpha = 0.34f * glowAlpha))
                                .border(
                                    width = 6.dp,
                                    color = ImpressionPalette.AquaSplash.copy(alpha = (0.55f + 0.45f * glowAlpha).coerceAtMost(1f)),
                                    shape = RoundedCornerShape(32.dp),
                                )
                            isTimerReady -> Modifier
                                .background(ImpressionPalette.WarmAmber.copy(alpha = 0.15f * amberBreath))
                                .border(
                                    width = 3.dp,
                                    color = ImpressionPalette.WarmAmber.copy(alpha = amberBreath),
                                    shape = RoundedCornerShape(32.dp),
                                )
                            else -> Modifier
                        },
                    ),
            ) {
                SilentPatinaBar(status = timerStatus)
                if (hasTopBadge) {
                    Row(
                        modifier = Modifier.padding(start = 24.dp, top = 14.dp, end = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (glowAlpha > 0.05f) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ImpressionPalette.AquaSplash.copy(alpha = 0.92f * glowAlpha))
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.mark_highlight_badge),
                                    style = PicoTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = ImpressionPalette.GalaxyBlue,
                                    maxLines = 1,
                                )
                            }
                        }
                        if (isTimerReady && timerLabel != null) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ImpressionPalette.WarmAmber.copy(alpha = 0.90f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = PicoIcons.Outlined.Clock,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp),
                                    tint = ImpressionPalette.WarmAmberInk,
                                )
                                Text(
                                    text = timerLabel,
                                    style = PicoTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = ImpressionPalette.WarmAmberInk,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
                Text(
                    text = mark.text,
                    style = PicoTheme.typography.headlineLarge.copy(
                        fontSize = settings.markFontSize.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = (settings.markFontSize * 1.5f).sp,
                    ),
                    color = PicoTheme.colorScheme.labelPrimary,
                    softWrap = true,
                    modifier = Modifier.padding(
                        start = 24.dp,
                        top = if (hasTopBadge) 10.dp else 22.dp,
                        end = 24.dp,
                        bottom = 8.dp,
                    ),
                )
                // Bottom-left pin+date sits concentrically at the 32dp corner center (start=23dp, bottom=23dp
                // -> 23 + 18/2 = 32dp in both X and Y), while bottom-right 40dp visual buttons stay at
                // their original 24dp right & bottom alignment (16dp padding + 8dp hotzone inset).
                val timeText = rememberFormattedMarkTime(mark.createdAt)
                val footerText = if (timerStatus.phase == SilentTimerPhase.COUNTING && timerLabel != null) {
                    "$timeText · $timerLabel"
                } else {
                    timeText
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 23.dp, bottom = 23.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_pin),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = if (isTimerReady) ImpressionPalette.WarmAmber else PicoTheme.colorScheme.labelSecondary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = footerText,
                            style = PicoTheme.typography.labelMedium,
                            color = PicoTheme.colorScheme.labelTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        modifier = Modifier.padding(end = 16.dp, bottom = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy((-4).dp),
                    ) {
                        MarkActionButton(
                            onClick = onEdit,
                            enabled = !collapsed && !completing,
                        ) {
                            Icon(
                                imageVector = PicoIcons.Outlined.Edit,
                                contentDescription = stringResource(R.string.mark_action_edit),
                                modifier = Modifier.size(17.dp),
                                tint = Color.Vibrant.withVibrant(Vibrant.Darkest),
                            )
                        }
                        MarkActionButton(
                            onClick = { if (!completing) completing = true },
                            enabled = !collapsed && !completing,
                        ) {
                            Icon(
                                imageVector = PicoIcons.Outlined.Check,
                                contentDescription = stringResource(R.string.mark_action_complete),
                                modifier = Modifier.size(18.dp),
                                tint = Color.Vibrant.withVibrant(Vibrant.Darkest),
                            )
                        }
                        MarkActionButton(
                            onClick = onCollapse,
                            enabled = !collapsed && !completing,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_zoom_out),
                                contentDescription = stringResource(R.string.mark_action_collapse),
                                modifier = Modifier.size(18.dp),
                                tint = Color.Vibrant.withVibrant(Vibrant.Darkest),
                            )
                        }
                    }
                }
            }
            if (dissolveProgress > 0.01f) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    val p = dissolveProgress
                    val fade = (1f - p).coerceIn(0f, 1f)
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val count = 28
                    for (i in 0 until count) {
                        // Deterministic pseudo-random distribution across card interior
                        val seed = i * 2.3999632f // golden angle radians
                        val ring = ((i + 0.5f) / count)
                        val startX = cx + kotlin.math.cos(seed) * size.width * 0.40f * ring
                        val startY = cy + kotlin.math.sin(seed) * size.height * 0.36f * ring
                        val burstSpeed = 28f + (i % 5) * 14f
                        val dx = kotlin.math.cos(seed) * burstSpeed * p
                        val dy = kotlin.math.sin(seed) * burstSpeed * p - 16f * p
                        val radius = (5.5f + (i % 4) * 2.2f) * (1f - 0.65f * p)
                        val color = when (i % 3) {
                            0 -> if (isTimerReady) ImpressionPalette.WarmAmber.copy(alpha = 0.88f * fade)
                            else ImpressionPalette.AquaSplash.copy(alpha = 0.88f * fade)
                            1 -> Color.White.copy(alpha = 0.82f * fade)
                            else -> ImpressionPalette.CosmicSky.copy(alpha = 0.72f * fade)
                        }
                        drawCircle(
                            color = color,
                            radius = radius,
                            center = Offset(startX + dx, startY + dy),
                        )
                    }
                }
            }
        } else {
            // Minimal translucent glass halo behind the rising 3D Crystal Dewdrop Anchor:
            // stays serene in the room, blooms silently on gaze dwell or tap.
            val bubblePhase = ((0.5f - opened) * 2f).coerceIn(0f, 1f)
            val bubbleAlpha = smoothstep(bubblePhase)
            val bubbleScale = 0.78f + 0.22f * bubblePhase
            val rimColor = if (isTimerReady) {
                ImpressionPalette.WarmAmber.copy(alpha = 0.82f)
            } else {
                ImpressionPalette.AquaSplash.copy(alpha = 0.58f)
            }
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        alpha = bubbleAlpha
                        scaleX = bubbleScale
                        scaleY = bubbleScale
                    }
                    .size(64.dp)
                    .clip(CircleShape)
                    .backgroundMaterial(
                        enable = true,
                        style = settings.panelMaterial.toSpatialMaterial(),
                    )
                    .border(width = 2.dp, color = rimColor, shape = CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                IconButton(
                    onClick = onExpand,
                    size = IconButtonDefaults.iconButtonSize(64.dp),
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = Color.Transparent,
                        contentColor = PicoTheme.colorScheme.labelPrimary,
                    ),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_zoom_in),
                        contentDescription = stringResource(R.string.mark_action_expand),
                        modifier = Modifier.size(18.dp),
                        tint = if (isTimerReady) ImpressionPalette.WarmAmberInk.copy(alpha = 0.55f)
                        else PicoTheme.colorScheme.labelTertiary.copy(alpha = 0.45f),
                    )
                }
            }
        }
    }
}

/**
 * Outer 56x56 dp container provides the official PICO interactive hotspot with no oversized
 * visual ring, while the inner 40x40 dp circle owns both spatialHoverEffect and pressed state so
 * visual feedback matches the 40dp button silhouette exactly.
 */
@Composable
private fun MarkActionButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Box(
        modifier = Modifier
            .size(56.dp)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(
                    if (pressed) PicoTheme.colorScheme.fillSecondary
                    else Color.Vibrant.withVibrant(Vibrant.Neutral),
                )
                .spatialHoverEffect(),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}
