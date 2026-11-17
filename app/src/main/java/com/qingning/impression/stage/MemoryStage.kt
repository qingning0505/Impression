package com.qingning.impression.stage

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.rememberAsyncImagePainter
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
import com.pico.spatial.ui.design.icons.outlined.ArrowRight
import com.pico.spatial.ui.design.icons.outlined.Check
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.attachmentPanelComponent
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import com.pico.spatial.ui.foundation.gesture.detectSpatialPointerEvent
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.foundation.vibrant.Vibrant
import com.pico.spatial.ui.foundation.vibrant.withVibrant
import com.pico.spatial.ui.graphics.Vibrant
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.qingning.impression.AppGraph
import com.qingning.impression.content.toSpatialMaterial
import com.qingning.impression.data.Mark
import com.qingning.impression.data.MarkKind
import com.qingning.impression.platform.hasEyeTrackingPermission
import com.qingning.impression.platform.hasSpatialDataPermission
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
): Boolean = isSurfaceTarget && when (kind) {
    InteractionKind.GazePinch,
    InteractionKind.RayBasedPinch,
        -> true
    InteractionKind.Pointer -> triggerPressed
    else -> false
}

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
        LaunchedEffect(Unit) {
            if (context.hasSpatialDataPermission() && context.hasEyeTrackingPermission()) {
                return@LaunchedEffect
            }
            repeat(120) {
                if (context.hasSpatialDataPermission()) controller.onPermissionGranted()
                if (context.hasSpatialDataPermission() && context.hasEyeTrackingPermission()) {
                    return@LaunchedEffect
                }
                delay(500)
            }
        }
        DisposableEffect(Unit) {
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
                var activePointerId: PointerId? = null
                detectSpatialPointerEvent(
                    context = context,
                    targetedToEntity = TargetEntity.any { controller.ownsPointerTarget(it) },
                ) { events ->
                    val info = if (activePointerId == null) {
                        events.firstOrNull { it.isDownEvent() }
                    } else {
                        events.firstOrNull { it.pointerId == activePointerId && it.isUpEvent() }
                    }
                        ?: return@detectSpatialPointerEvent false
                    if (info.isUpEvent()) {
                        activePointerId = null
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
        HudPanel(controller, HudSlot.DRAFT, panelSize(0.30f, 0.19f)) {
            DraftCard(ui = ui, controller = controller)
        }
    }
    if (ui.mode == StageMode.LISTENING || ui.mode == StageMode.THINKING) {
        HudPanel(controller, HudSlot.VOICE, panelSize(0.42f, 0.12f)) {
            VoiceCard(ui = ui)
        }
    }
    if (ui.toast != null) {
        HudPanel(controller, HudSlot.TOAST, panelSize(0.40f, 0.08f)) {
            ToastCard(ui = ui)
        }
    }
}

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
        // design-style: attachment-material draft-attachment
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
                text = "记在这里",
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
            onValueChange = { if (it.length <= 80) ui.draft = it },
            modifier = Modifier.fillMaxWidth().weight(1f).focusRequester(focusRequester),
            placeholder = {
                Text(
                    text = "下一步要做什么？",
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
                onDone = { keyboard?.hide(); controller.confirmText() },
            ),
            clearable = false,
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
                colors = ButtonDefaults.buttonColors(
                    containerColor = PicoTheme.colorScheme.fillTertiary,
                    contentColor = PicoTheme.colorScheme.labelPrimary,
                ),
            ) {
                Text("取消")
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    keyboard?.hide()
                    controller.confirmText()
                },
                enabled = ui.draft.isNotBlank(),
            ) {
                Text("留下")
            }
        }
    }
}

@Composable
private fun VoiceCard(ui: StageUiState) {
    Row(
        // design-style: attachment-material voice-attachment
        modifier = Modifier.fillMaxSize()
            .clip(RoundedCornerShape(32.dp))
            .backgroundMaterial(
                enable = true,
                style = AppGraph.settings.panelMaterial.toSpatialMaterial(),
            )
            .padding(24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            imageVector = PicoIcons.Filled.Microphone,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = if (ui.mode == StageMode.THINKING) "正在整理听到的话" else "正在听，松手结束",
                style = PicoTheme.typography.titleMedium,
                color = PicoTheme.colorScheme.labelPrimary,
            )
            Text(
                text = ui.partial.ifEmpty { "说一句下一步…" },
                style = PicoTheme.typography.bodyMedium,
                color = PicoTheme.colorScheme.labelSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ToastCard(ui: StageUiState) {
    Box(
        // design-style: attachment-material toast-attachment
        modifier = Modifier.fillMaxSize()
            .clip(RoundedCornerShape(32.dp))
            .backgroundMaterial(
                enable = true,
                style = AppGraph.settings.panelMaterial.toSpatialMaterial(),
            )
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = ui.toast.orEmpty(),
            style = PicoTheme.typography.bodyLarge,
            color = PicoTheme.colorScheme.labelPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ------------------------------------------------------------- memory traces

@Composable
private fun MarkPanels(controller: StageController, marks: List<Mark>) {
    marks.filter { !it.done }.forEach { mark ->
        key(mark.id, mark.text) {
            MarkPanel(controller = controller, mark = mark)
        }
    }
}

@Composable
private fun MarkPanel(controller: StageController, mark: Mark) {
    var expanded by remember(mark.id) { mutableStateOf(true) }
    val distant = controller.isMarkDistant(mark.id)
    LaunchedEffect(MarkFocus.expandedMarkId, mark.id) {
        if (MarkFocus.expandedMarkId == mark.id) expanded = true
    }
    LaunchedEffect(distant) {
        if (distant) expanded = false
    }
    val collapsedBubble = !expanded
    val panel = attachmentPanelComponent(size = panelSize(0.24f, Float.NaN)) {
        MarkCard(
            mark = mark,
            collapsed = collapsedBubble,
            onExpand = {
                expanded = true
                MarkFocus.request(mark.id)
            },
            onCollapse = {
                expanded = false
                MarkFocus.clear(mark.id)
            },
            onDone = {
                MarkFocus.clear(mark.id)
                AppGraph.marks.update(mark.copy(done = true))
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

@Composable
private fun MarkCard(
    mark: Mark,
    collapsed: Boolean,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
    onDone: () -> Unit,
) {
    AnimatedContent(
        targetState = collapsed,
        transitionSpec = {
            (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                scaleIn(tween(220, easing = FastOutSlowInEasing), initialScale = 0.92f))
                .togetherWith(
                    fadeOut(tween(160)) +
                        scaleOut(tween(220, easing = FastOutSlowInEasing), targetScale = 0.92f),
                )
                .using(SizeTransform { _, _ -> tween(240, easing = FastOutSlowInEasing) })
        },
        label = "mark_state",
    ) { isCollapsed ->
        if (isCollapsed) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier.size(64.dp)
                        .clip(CircleShape)
                        .backgroundMaterial(
                            enable = true,
                            style = AppGraph.settings.panelMaterial.toSpatialMaterial(),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    IconButton(
                        onClick = onExpand,
                        size = IconButtonDefaults.iconButtonSize(48.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Transparent,
                            contentColor = PicoTheme.colorScheme.labelPrimary,
                        ),
                    ) {
                        Icon(
                            imageVector = PicoIcons.Outlined.ArrowRight,
                            contentDescription = "展开记号",
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(32.dp))
                    .backgroundMaterial(
                        enable = true,
                        style = AppGraph.settings.panelMaterial.toSpatialMaterial(),
                    )
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = mark.text,
                    style = PicoTheme.typography.headlineLarge.copy(
                        fontSize = AppGraph.settings.markFontSize.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = (AppGraph.settings.markFontSize * 1.5f).sp,
                    ),
                    color = PicoTheme.colorScheme.labelPrimary,
                    softWrap = true,
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(max = 216.dp)
                        .verticalScroll(rememberScrollState()),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = rememberAsyncImagePainter("file:///android_asset/icons/ic_pin.svg"),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = formatTime(mark.createdAt) + if (mark.kind == MarkKind.VOICE) " · 语音" else "",
                        style = PicoTheme.typography.labelMedium,
                        color = PicoTheme.colorScheme.labelTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = onDone,
                        size = IconButtonDefaults.iconButtonSize(40.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Vibrant.withVibrant(Vibrant.Neutral),
                            contentColor = Color.Vibrant.withVibrant(Vibrant.Darkest),
                        ),
                    ) {
                        Icon(imageVector = PicoIcons.Outlined.Check, contentDescription = "完成记号")
                    }
                    Spacer(Modifier.width(8.dp))
                    IconButton(
                        onClick = onCollapse,
                        size = IconButtonDefaults.iconButtonSize(40.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Vibrant.withVibrant(Vibrant.Neutral),
                            contentColor = Color.Vibrant.withVibrant(Vibrant.Darkest),
                        ),
                    ) {
                        Icon(
                            painter = rememberAsyncImagePainter("file:///android_asset/icons/ic_arrow_down.svg"),
                            contentDescription = "收起记号",
                        )
                    }
                }
            }
        }
    }
}

private fun formatTime(timestamp: Long): String =
    SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(timestamp))
