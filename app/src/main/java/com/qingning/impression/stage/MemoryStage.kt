package com.qingning.impression.stage

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import com.pico.spatial.core.ecs.AttachmentPanelComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.attachmentPanelComponent
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialPointerEvent
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.qingning.impression.AppGraph
import com.qingning.impression.data.Mark
import com.qingning.impression.data.MarkKind
import com.qingning.impression.platform.hasSpatialDataPermission
import com.qingning.impression.platform.requestSpatialDataPermission
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

const val MEMORY_STAGE_ID = "MemoryStage"

private const val REQUEST_SPATIAL_PERMISSION = 1002

private val Paper = Color(0xF7FDFBF7)
private val Ink = Color(0xFF1D1A17)
private val InkSecondary = Color(0x991D1A17)
private val Amber = Color(0xFFB45309)
private val AmberSoft = Color(0xFFFFF3DE)
private val HairLine = Color(0x1F1D1A17)
private val Dim = Color(0xFF8C8880)

/**
 * The spatial memory layer: everything lives in the room, not on a screen.
 * Gaze points at a real surface; the reticle shows the exact spot; a tap writes a note there,
 * a long press speaks one. Nothing is stored off-surface.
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
        // Plane detection silently returns nothing without spatial data access, which reads as
        // "nothing can be tapped". Ask on entry and pick the grant up without a restart.
        LaunchedEffect(Unit) {
            if (context.hasSpatialDataPermission()) return@LaunchedEffect
            context.requestSpatialDataPermission(REQUEST_SPATIAL_PERMISSION)
            repeat(120) {
                if (context.hasSpatialDataPermission()) {
                    controller.onPermissionGranted()
                    return@LaunchedEffect
                }
                delay(500)
            }
        }
        DisposableEffect(Unit) {
            onDispose { controller.dispose() }
        }

        SpatialView(
            modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                detectSpatialPointerEvent(
                    context = context,
                    targetedToEntity = TargetEntity.any(),
                ) { events ->
                    val info = events.firstOrNull() ?: return@detectSpatialPointerEvent false
                    // Panels own their own gestures; only room targets belong to the stage.
                    if (!controller.ownsPointerTarget(info.targetedEntity)) {
                        return@detectSpatialPointerEvent false
                    }
                    if (info.isDownEvent()) controller.onPressDown(info.targetedEntity)
                    if (info.isUpEvent()) controller.onPressUp()
                    true
                }
            },
            initial = { content, _ -> controller.onContentReady(content) },
        )

        StageHud(controller = controller, ui = ui, onExit = {
            scope.launch { navigator.closeStage() }
        })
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
private fun StageHud(controller: StageController, ui: StageUiState, onExit: () -> Unit) {
    if (ui.mode == StageMode.IDLE) {
        HudPanel(controller, HudSlot.HINT, panelSize(0.44f, 0.10f)) {
            HintCard(ui = ui, onExit = onExit)
        }
    }
    if (ui.mode == StageMode.TEXT_INPUT) {
        HudPanel(controller, HudSlot.INPUT, panelSize(0.62f, 0.34f)) {
            InputCard(ui = ui, controller = controller)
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

@Composable
private fun HintCard(ui: StageUiState, onExit: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxSize()
            .background(Paper, RoundedCornerShape(18.dp))
            .border(1.dp, HairLine, RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(9.dp).clip(CircleShape)
                .background(if (ui.hasSurface) Amber else Dim),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = ui.hint,
            color = Ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "回到印记册",
            color = Amber,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clickable(onClick = onExit)
                .padding(horizontal = 8.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun InputCard(ui: StageUiState, controller: StageController) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(120)
        runCatching { focusRequester.requestFocus() }
        keyboard?.show()
    }

    Column(
        modifier = Modifier.fillMaxSize()
            .background(Paper, RoundedCornerShape(20.dp))
            .border(1.dp, HairLine, RoundedCornerShape(20.dp))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(Amber))
            Spacer(Modifier.width(8.dp))
            Text(
                text = "就留在这个位置",
                color = Ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text("${ui.draft.length}/80", color = InkSecondary, fontSize = 12.sp)
        }
        Spacer(Modifier.height(10.dp))
        TextField(
            value = ui.draft,
            onValueChange = { if (it.length <= 80) ui.draft = it },
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            placeholder = {
                Text("下一步要做什么？", color = InkSecondary, fontSize = 15.sp)
            },
            textStyle = TextStyle(color = Ink, fontSize = 16.sp),
            singleLine = false,
            maxLines = 3,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(
                onDone = { keyboard?.hide(); controller.confirmText() },
            ),
            clearable = false,
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "取消",
                color = InkSecondary,
                fontSize = 14.sp,
                modifier = Modifier
                    .clickable {
                        keyboard?.hide()
                        controller.closeInput()
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (ui.draft.isBlank()) Color(0x1FB45309) else Amber)
                    .clickable(enabled = ui.draft.isNotBlank()) {
                        keyboard?.hide()
                        controller.confirmText()
                    }
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            ) {
                Text(
                    text = "留下",
                    color = if (ui.draft.isBlank()) Amber else Color.White,
                    fontSize = 14.sp,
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
            .background(Color(0xE61D1A17), RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(Amber))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = if (ui.mode == StageMode.THINKING) "正在整理听到的话" else "正在听，松手结束",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = ui.partial.ifEmpty { "说一句下一步…" },
                color = Color(0xB3FFFFFF),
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
            .background(Color(0xD91D1A17), RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = ui.toast.orEmpty(),
            color = Color.White,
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
            .border(1.dp, Amber.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .clickable(enabled = collapsed, onClick = onExpand)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(Amber))
            Spacer(Modifier.width(7.dp))
            Text(
                text = if (mark.kind == MarkKind.VOICE) "语音" else "文字",
                color = Amber,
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
                    .background(AmberSoft, RoundedCornerShape(8.dp))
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
