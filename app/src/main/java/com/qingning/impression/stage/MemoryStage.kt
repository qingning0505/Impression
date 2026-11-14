package com.qingning.impression.stage

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.core.ecs.AttachmentPanelComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.attachmentPanelComponent
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import com.pico.spatial.ui.foundation.gesture.detectSpatialPointerEvent
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.qingning.impression.AppGraph
import com.qingning.impression.data.Mark
import com.qingning.impression.data.MarkKind
import com.qingning.impression.platform.hasEyeTrackingPermission
import com.qingning.impression.platform.hasSpatialDataPermission
import com.qingning.impression.platform.requestStagePermissions
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

const val MEMORY_STAGE_ID = "MemoryStage"

/** The one main panel: the same WindowContainer in shared space and full space. */
const val NOTEBOOK_WINDOW_ID = "YourPlanarWindowContainer"

private const val REQUEST_SPATIAL_PERMISSION = 1002

internal fun shouldStartRoomPress(
    kind: InteractionKind,
    isSurfaceTarget: Boolean,
    triggerPressed: Boolean,
): Boolean = isSurfaceTarget && when (kind) {
    InteractionKind.GazePinch,
    InteractionKind.RayBasedPinch,
    -> true
    InteractionKind.Pointer -> triggerPressed
    else -> false
}

private val Paper: Color
    @Composable get() = PicoTheme.colorScheme.fillSecondary
private val Ink: Color
    @Composable get() = PicoTheme.colorScheme.labelPrimary
private val InkSecondary: Color
    @Composable get() = PicoTheme.colorScheme.labelSecondary
private val Accent: Color
    @Composable get() = PicoTheme.colorScheme.interaction
private val AccentSoft: Color
    @Composable get() = PicoTheme.colorScheme.fillTertiary

/**
 * The spatial memory layer: official eye tracking supplies the gaze ray. Gaze-Pinch or a physical
 * trigger on a measured surface starts a short text press or a long voice press. Panel events stay
 * with Compose instead of being consumed by the room gesture.
 */
@Composable
fun MemoryStageScreen() {
    PicoTheme {
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        val controller = remember { StageController(context, scope, StageUiState()) }
        val ui = controller.ui
        val marks by AppGraph.marks.marks.collectAsState()
        val latestMarks by rememberUpdatedState(marks)
        val navigator = LocalSpatialNavigator.current

        LaunchedEffect(Unit) {
            while (isActive) {
                withFrameMillis { controller.onFrame(latestMarks) }
            }
        }
        // Plane detection and gaze each have a runtime permission. Request both together and pick
        // up either grant without restarting the Stage.
        LaunchedEffect(Unit) {
            if (context.hasSpatialDataPermission() && context.hasEyeTrackingPermission()) {
                return@LaunchedEffect
            }
            context.requestStagePermissions(REQUEST_SPATIAL_PERMISSION)
            repeat(120) {
                if (context.hasSpatialDataPermission()) controller.onPermissionGranted()
                if (context.hasSpatialDataPermission() && context.hasEyeTrackingPermission()) {
                    return@LaunchedEffect
                }
                delay(500)
            }
        }
        DisposableEffect(Unit) {
            // The notebook is one window in both spaces: hide it while the Stage is open.
            runCatching { navigator.closeWindowContainer(NOTEBOOK_WINDOW_ID) }
            MainPanelState.applyVisible(false)
            StagePresence.active = true
            onDispose {
                StagePresence.active = false
                if (!MainPanelState.isVisible) {
                    runCatching { navigator.openWindowContainer(NOTEBOOK_WINDOW_ID) }
                }
                controller.dispose()
            }
        }
        LaunchedEffect(ui.mainPanelVisible) {
            if (ui.mainPanelVisible) {
                runCatching { navigator.openWindowContainer(NOTEBOOK_WINDOW_ID) }
            } else {
                runCatching { navigator.closeWindowContainer(NOTEBOOK_WINDOW_ID) }
            }
        }

        SpatialView(
            modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                detectSpatialPointerEvent(
                    context = context,
                    targetedToEntity = TargetEntity.any(),
                ) { events ->
                    val info = events.firstOrNull { it.isDownEvent() || it.isUpEvent() }
                        ?: return@detectSpatialPointerEvent false
                    // Only finish a press that started in the room. Panel releases must remain
                    // visible to Compose clickable, especially for Gaze-Pinch.
                    if (info.isUpEvent()) {
                        if (!controller.hasActivePress) return@detectSpatialPointerEvent false
                        controller.onPressUp()
                        return@detectSpatialPointerEvent true
                    }
                    if (!info.isDownEvent()) return@detectSpatialPointerEvent false
                    val shouldStart = shouldStartRoomPress(
                        kind = info.kind,
                        isSurfaceTarget = controller.ownsPointerTarget(info.targetedEntity),
                        triggerPressed = controller.triggerPressed,
                    )
                    if (!shouldStart) return@detectSpatialPointerEvent false
                    controller.onPressDown(info.targetedEntity, info.kind)
                    true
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
        HudPanel(controller, HudSlot.DRAFT, panelSize(0.26f, 0.17f)) {
            DraftCard(ui = ui, controller = controller)
        }
    }
    if (ui.mode == StageMode.LISTENING || ui.mode == StageMode.THINKING) {
        HudPanel(controller, HudSlot.VOICE, panelSize(0.42f, 0.11f)) {
            VoiceCard(ui = ui)
        }
    }
    if (ui.toast != null) {
        HudPanel(controller, HudSlot.TOAST, panelSize(0.40f, 0.07f)) {
            ToastCard(ui = ui)
        }
    }
}

/** A note-sized editor pinned to the spot the user picked; the trace is written where you look. */
@Composable
private fun DraftCard(ui: StageUiState, controller: StageController) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(120)
        runCatching { focusRequester.requestFocus() }
        keyboard?.show()
    }

    Column(
        modifier = Modifier.fillMaxSize()
            .background(Paper, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(Accent))
            Spacer(Modifier.width(6.dp))
            Text(
                text = "记在这里",
                color = Ink,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text("${ui.draft.length}/80", color = InkSecondary, fontSize = 10.sp)
        }
        TextField(
            value = ui.draft,
            onValueChange = { if (it.length <= 80) ui.draft = it },
            modifier = Modifier.fillMaxWidth().weight(1f).focusRequester(focusRequester),
            placeholder = {
                Text("下一步要做什么？", color = InkSecondary, fontSize = 12.sp)
            },
            textStyle = TextStyle(color = Ink, fontSize = 13.sp),
            singleLine = false,
            maxLines = 2,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(
                onDone = { keyboard?.hide(); controller.confirmText() },
            ),
            clearable = false,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "取消",
                color = InkSecondary,
                fontSize = 11.sp,
                modifier = Modifier
                    .clickable {
                        keyboard?.hide()
                        controller.closeInput()
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (ui.draft.isBlank()) AccentSoft else Accent)
                    .clickable(enabled = ui.draft.isNotBlank()) {
                        keyboard?.hide()
                        controller.confirmText()
                    }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text(
                    text = "留下",
                    color = if (ui.draft.isBlank()) Accent else PicoTheme.colorScheme.labelPrimaryLight,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun VoiceCard(ui: StageUiState) {
    Row(
        modifier = Modifier.fillMaxSize()
            .background(PicoTheme.colorScheme.fillPrimary, RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(Accent))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = if (ui.mode == StageMode.THINKING) "正在整理听到的话" else "正在听，松手结束",
                color = PicoTheme.colorScheme.labelPrimaryLight,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = ui.partial.ifEmpty { "说一句下一步…" },
                color = PicoTheme.colorScheme.labelPrimaryLight.copy(alpha = 0.7f),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ToastCard(ui: StageUiState) {
    Box(
        modifier = Modifier.fillMaxSize()
            .background(PicoTheme.colorScheme.fillPrimary, RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = ui.toast.orEmpty(),
            color = PicoTheme.colorScheme.labelPrimaryLight,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ------------------------------------------------------------- memory traces

@Composable
private fun MarkPanels(controller: StageController, marks: List<Mark>) {
    val asBubble = AppGraph.settings.voiceAsBubble
    marks.filter { !it.done }.forEach { mark ->
        key(mark.id, mark.text, asBubble) {
            MarkPanel(controller = controller, mark = mark, asBubble = asBubble)
        }
    }
}

@Composable
private fun MarkPanel(controller: StageController, mark: Mark, asBubble: Boolean) {
    var expanded by remember { mutableStateOf(false) }
    val collapsedBubble = asBubble && mark.kind == MarkKind.VOICE && !expanded
    val panel = attachmentPanelComponent(size = panelSize(0.24f, Float.NaN)) {
        MarkCard(
            mark = mark,
            collapsed = collapsedBubble,
            onExpand = { expanded = true },
            onDone = { AppGraph.marks.update(mark.copy(done = true)) },
        )
    }
    val entity = remember(panel) {
        Entity().apply { components[AttachmentPanelComponent::class.java] = panel }
    }
    DisposableEffect(entity) {
        controller.attachMark(mark.id, entity)
        onDispose { controller.detachMark(mark.id, entity) }
    }
}

@Composable
private fun MarkCard(
    mark: Mark,
    collapsed: Boolean,
    onExpand: () -> Unit,
    onDone: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .background(Paper, RoundedCornerShape(14.dp))
            .clickable(enabled = collapsed, onClick = onExpand)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(Accent))
            Spacer(Modifier.width(7.dp))
            Text(
                text = if (mark.kind == MarkKind.VOICE) "语音" else "文字",
                color = Accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "完成",
                color = InkSecondary,
                fontSize = 11.sp,
                modifier = Modifier
                    .clickable(onClick = onDone)
                    .background(AccentSoft, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        if (collapsed) {
            Text(
                text = "轻点展开这条语音",
                color = InkSecondary,
                fontSize = 13.sp,
            )
        } else {
            Text(
                text = mark.text,
                color = Ink,
                fontSize = 14.sp,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
