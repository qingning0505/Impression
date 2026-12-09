package com.qingning.impression.content

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.rememberAsyncImagePainter
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.IconButton
import com.pico.spatial.ui.design.ListItem
import com.pico.spatial.ui.design.ListItemDefaults
import com.pico.spatial.ui.design.Link
import com.pico.spatial.ui.design.LinkDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.SegmentSlider
import com.pico.spatial.ui.design.SideNavigation
import com.pico.spatial.ui.design.SideNavigationItem
import com.pico.spatial.ui.design.SliderDefaults
import com.pico.spatial.ui.design.Switch
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TitleAlignment
import com.pico.spatial.ui.design.TitleBar
import com.pico.spatial.ui.design.icons.PicoIcons
import com.pico.spatial.ui.design.icons.outlined.Article2
import com.pico.spatial.ui.design.icons.outlined.Book
import com.pico.spatial.ui.design.icons.outlined.Check
import com.pico.spatial.ui.design.icons.outlined.Info
import com.pico.spatial.ui.design.icons.outlined.Delete
import com.pico.spatial.ui.design.icons.outlined.Edit
import com.pico.spatial.ui.design.icons.outlined.Ellipsis
import com.pico.spatial.ui.design.icons.outlined.Undo
import com.pico.spatial.ui.design.icons.filled.Microphone
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.foundation.vibrant.Vibrant
import com.pico.spatial.ui.foundation.vibrant.withVibrant
import com.pico.spatial.ui.graphics.Vibrant
import com.pico.spatial.ui.platform.ViewPoint
import com.pico.spatial.ui.platform.ability.UpperLimbRenderMode
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.StageStyle
import com.pico.spatial.ui.design.windows.TabBar
import com.pico.spatial.ui.design.windows.AlertDialog
import com.pico.spatial.ui.design.windows.CoachmarkBox
import com.pico.spatial.ui.design.windows.CoachmarkDefaults
import com.pico.spatial.ui.design.windows.CoachmarkDirection
import com.pico.spatial.ui.design.windows.Sheet
import com.pico.spatial.ui.design.windows.SimpleCoachmark
import com.qingning.impression.AppGraph
import com.qingning.impression.data.DEFAULT_MARK_CHARS_PER_LINE
import com.qingning.impression.data.DEFAULT_MARK_FONT_SIZE
import com.qingning.impression.data.Mark
import com.qingning.impression.data.MARK_CHARS_PER_LINE_OPTIONS
import com.qingning.impression.data.PanelMaterialStyle
import com.qingning.impression.stage.MEMORY_STAGE_ID
import com.qingning.impression.stage.MainPanelState
import com.qingning.impression.stage.MarkFocus
import com.qingning.impression.stage.StagePresence
import com.qingning.impression.platform.hasAudioPermission
import com.qingning.impression.platform.hasStagePermissions
import com.qingning.impression.platform.requestAudioPermission
import com.qingning.impression.platform.requestStagePermissions
import kotlin.math.abs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

/** The shared-space window host of the one main panel. */
@Composable
fun NotebookPage() {
    ImpressionTheme {
        val navigator = LocalSpatialNavigator.current
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current
        var destination by remember { mutableIntStateOf(0) }
        var showPermissionNotice by remember { androidx.compose.runtime.mutableStateOf(false) }
        var showPermissionDenied by remember { androidx.compose.runtime.mutableStateOf(false) }
        var pendingMarkId by remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
        var showPrivacySheet by remember { androidx.compose.runtime.mutableStateOf(false) }
        var openingStage by remember { androidx.compose.runtime.mutableStateOf(false) }

        // Keep MainPanelState synchronized with real window visibility (including system X close).
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME ->
                        MainPanelState.reportWindowOpen(true)
                    Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_DESTROY ->
                        MainPanelState.reportWindowOpen(false)
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            MainPanelState.reportWindowOpen(true)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                MainPanelState.reportWindowOpen(false)
            }
        }

        fun launchStage(markId: String?) {
            markId?.let(MarkFocus::highlight)
            if (StagePresence.active) {
                MainPanelState.applyVisible(false)
                return
            }
            if (openingStage) return
            openingStage = true
            scope.launch {
                try {
                    // If the user returned to Shared Space via the system Home button, the old Stage
                    // stays backgrounded in ON_STOP. Close it cleanly before reopening so re-entry never crashes.
                    if (StagePresence.backgrounded) {
                        runCatching { navigator.closeStage() }
                        StagePresence.backgrounded = false
                        delay(80)
                    }
                    runCatching {
                        // StageStyle.Mixed always renders virtual spatial entities over real-room VST
                        // (Progressive immersion=0 hides entities and immersion=100 renders pure black
                        // without a custom 3D skybox).
                        navigator.openStage(
                            id = MEMORY_STAGE_ID,
                            style = StageStyle.Mixed,
                            upperLimbRenderMode = UpperLimbRenderMode.Visible,
                        )
                    }.onFailure { err ->
                        AppGraph.diagnostics.record("Stage", "openStage error=${err.javaClass.simpleName}")
                    }
                    // If user tapped a specific mark to locate it, hide Notebook so the glowing mark is visible.
                    if (markId != null && !AppGraph.settings.autoHideNotebookOnEnterStage) {
                        MainPanelState.applyVisible(false)
                    }
                } finally {
                    openingStage = false
                }
            }
        }

        fun openStage(markId: String? = null) {
            if (!context.hasStagePermissions()) {
                pendingMarkId = markId
                showPermissionNotice = true
            } else {
                launchStage(markId)
            }
        }

        Box(
            modifier = Modifier.fillMaxSize()
                // Stateless Press-event check for mouse right-click so minimizing before Release
                // can never wedge a sticky latch.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.type == PointerEventType.Press &&
                                event.buttons.isSecondaryPressed &&
                                StagePresence.active
                            ) {
                                AppGraph.diagnostics.record("Mouse", "right-click in Notebook -> hide")
                                MainPanelState.toggle()
                            }
                        }
                    }
                }
                .clip(RoundedCornerShape(32.dp))
                .backgroundMaterial(
                    enable = true,
                    style = AppGraph.settings.panelMaterial.toSpatialMaterial(),
                ),
        ) {
            NotebookPanel(
                destination = destination,
                onSelectDestination = { destination = it },
                onEnterStage = { openStage() },
                onOpenMark = { openStage(it) },
            )
            NotebookTabs(selected = destination, onSelect = { destination = it })
            if (showPermissionNotice) {
                AlertDialog(
                    onDismissRequest = {
                        showPermissionNotice = false
                        pendingMarkId = null
                    },
                    title = {
                        Text("空间与视线权限说明", color = PicoTheme.colorScheme.labelPrimary)
                    },
                    content = {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                "进入空间需要空间数据与视线追踪权限，手部追踪为可选项（用于「握拳再放开」呼出主界面）。上述数据及原始图像均由 PICO 在设备端实时处理，印象无权访问原始图像，印象与 PICO 均不作收集与存储；记号仅保存于本机。",
                                style = PicoTheme.typography.bodyMediumMultiline,
                            )
                            HyperlinkButton(label = "查看印象的隐私声明") {
                                showPermissionNotice = false
                                showPrivacySheet = true
                            }
                        }
                    },
                    buttons = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        ) {
                            Button(
                                onClick = {
                                    showPermissionNotice = false
                                    pendingMarkId = null
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PicoTheme.colorScheme.fillTertiary,
                                    contentColor = PicoTheme.colorScheme.labelPrimary,
                                ),
                            ) { Text("暂不") }
                            Button(
                                onClick = {
                                    showPermissionNotice = false
                                    val markId = pendingMarkId
                                    pendingMarkId = null
                                    val requested = context.requestStagePermissions(1002) { granted ->
                                        if (granted) launchStage(markId) else showPermissionDenied = true
                                    }
                                    if (!requested) showPermissionDenied = true
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PicoTheme.colorScheme.interaction,
                                    contentColor = PicoTheme.colorScheme.labelPrimaryLight,
                                ),
                            ) { Text("继续授权") }
                        }
                    },
                )
            }
            if (showPermissionDenied) {
                AlertDialog(
                    onDismissRequest = { showPermissionDenied = false },
                    title = {
                        Text("未获得所需权限", color = PicoTheme.colorScheme.labelPrimary)
                    },
                    content = {
                        Text(
                            "进入空间需要空间数据与视线追踪权限（麦克风与手部追踪非必需）。你可以在系统设置中开启后重试。",
                            style = PicoTheme.typography.bodyMediumMultiline,
                        )
                    },
                    buttons = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Button(
                                onClick = { showPermissionDenied = false },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PicoTheme.colorScheme.interaction,
                                    contentColor = PicoTheme.colorScheme.labelPrimaryLight,
                                ),
                            ) { Text("知道了") }
                        }
                    },
                )
            }
            if (showPrivacySheet) {
                Sheet(
                    onDismissRequest = {
                        showPrivacySheet = false
                        // Return to the pending permission explanation so the user can continue.
                        showPermissionNotice = true
                    },
                    title = { Text("隐私声明") },
                ) {
                    PrivacyContent()
                }
            }
        }
    }
}

@Composable
private fun NotebookTabs(selected: Int, onSelect: (Int) -> Unit) {
    TabBar(followViewpoints = setOf(ViewPoint.Front, ViewPoint.Left)) {
        item(
            selected = selected == 0,
            onClick = { onSelect(0) },
            mainContent = {
                Icon(
                    imageVector = PicoIcons.Outlined.Article2,
                    contentDescription = "最近",
                )
            },
            supportContent = { Text("最近") },
        )
        item(
            selected = selected == 1,
            onClick = { onSelect(1) },
            mainContent = {
                Icon(
                    imageVector = PicoIcons.Outlined.Ellipsis,
                    contentDescription = "设置",
                )
            },
            supportContent = { Text("设置") },
        )
    }
}

@Composable
private fun NotebookPanel(
    destination: Int,
    onSelectDestination: (Int) -> Unit,
    onEnterStage: () -> Unit,
    onOpenMark: (String) -> Unit,
) {
    val marks by AppGraph.marks.marks.collectAsState()
    val settings = AppGraph.settings
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
    val stageActive = StagePresence.active

    var confirmClear by remember { androidx.compose.runtime.mutableStateOf(false) }
    var saveFailed by remember { androidx.compose.runtime.mutableStateOf(false) }
    var coachmarkStep by remember {
        mutableIntStateOf(if (!settings.onboardingCoachmarkDone && marks.isEmpty()) 0 else -1)
    }
    val summary = recentSummary(marks)

    fun dismissCoachmark() {
        coachmarkStep = -1
        settings.markOnboardingCoachmarkDone()
    }

    if (destination == 0) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 32.dp, bottom = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "最近",
                        style = PicoTheme.typography.displaySmall,
                        color = PicoTheme.colorScheme.labelPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = summary.headline(),
                        style = PicoTheme.typography.bodyMedium,
                        color = PicoTheme.colorScheme.labelSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (summary.done > 0) {
                    Button(
                        onClick = { confirmClear = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PicoTheme.colorScheme.fillTertiary,
                            contentColor = PicoTheme.colorScheme.labelPrimary,
                        ),
                    ) {
                        Text("清除已完成")
                    }
                }
                CoachmarkBox(
                    showCoachmark = coachmarkStep in COACHMARK_TIPS.indices,
                    direction = CoachmarkDirection.Below,
                    coachmark = {
                        val idx = coachmarkStep.coerceIn(0, COACHMARK_TIPS.lastIndex)
                        val isLast = idx == COACHMARK_TIPS.lastIndex
                        SimpleCoachmark(
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "${idx + 1}/${COACHMARK_TIPS.size}  ${COACHMARK_TIPS[idx].first}",
                                        style = PicoTheme.typography.titleSmall,
                                        color = PicoTheme.colorScheme.labelPrimary,
                                    )
                                    Text(
                                        text = COACHMARK_TIPS[idx].second,
                                        style = PicoTheme.typography.bodyMediumMultiline,
                                        color = PicoTheme.colorScheme.labelSecondary,
                                    )
                                }
                            },
                            button = {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!isLast) {
                                        CoachmarkDefaults.CoachmarkButton(onClick = { dismissCoachmark() }) {
                                            Text("跳过")
                                        }
                                    }
                                    CoachmarkDefaults.CoachmarkButton(
                                        onClick = {
                                            if (isLast) dismissCoachmark() else coachmarkStep = idx + 1
                                        },
                                    ) {
                                        Text(if (isLast) "开始使用" else "下一步")
                                    }
                                }
                            },
                        )
                    },
                ) {
                    Button(
                        onClick = {
                            if (coachmarkStep >= 0) dismissCoachmark()
                            if (stageActive) {
                                StagePresence.active = false
                                scope.launch { runCatching { navigator.closeStage() } }
                            } else {
                                onEnterStage()
                            }
                        },
                        colors = if (stageActive) {
                            ButtonDefaults.buttonColors(
                                containerColor = ImpressionPalette.Troposphere,
                                contentColor = PicoTheme.colorScheme.labelPrimaryLight,
                            )
                        } else {
                            // Pantone 2027 Aqua Splash primary CTA for vibrant, refreshing energy.
                            ButtonDefaults.buttonColors(
                                containerColor = ImpressionPalette.AquaSplash,
                                contentColor = ImpressionPalette.GalaxyBlue,
                            )
                        },
                    ) {
                        Text(if (stageActive) "退出空间" else "进入空间")
                    }
                }
            }
            RecentPage(
                marks = marks,
                onOpenMark = onOpenMark,
                onShowCoachmark = { coachmarkStep = 0 },
                onSaveFailure = { saveFailed = true },
            )
        }
        if (confirmClear) {
            AlertDialog(
                onDismissRequest = { confirmClear = false },
                title = {
                    Text("清除已完成的记号？", color = PicoTheme.colorScheme.labelPrimary)
                },
                content = {
                    Text(
                        "将删除 ${summary.done} 条已完成的记号，进行中的记号不受影响。此操作无法撤销。",
                        style = PicoTheme.typography.bodyMediumMultiline,
                    )
                },
                buttons = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        Button(
                            onClick = { confirmClear = false },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PicoTheme.colorScheme.fillTertiary,
                                contentColor = PicoTheme.colorScheme.labelPrimary,
                            ),
                        ) { Text("取消") }
                        Button(
                            onClick = {
                                confirmClear = false
                                if (AppGraph.marks.removeCompleted() == null) saveFailed = true
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PicoTheme.colorScheme.error,
                                contentColor = PicoTheme.colorScheme.labelPrimaryLight,
                            ),
                        ) { Text("清除") }
                    }
                },
            )
        }
        if (saveFailed) {
            AlertDialog(
                onDismissRequest = { saveFailed = false },
                title = {
                    Text("保存失败", color = PicoTheme.colorScheme.labelPrimary)
                },
                content = {
                    Text(
                        "本机存储写入失败，操作未保存。请检查可用存储空间后重试。",
                        style = PicoTheme.typography.bodyMediumMultiline,
                    )
                },
                buttons = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Button(
                            onClick = { saveFailed = false },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PicoTheme.colorScheme.interaction,
                                contentColor = PicoTheme.colorScheme.labelPrimaryLight,
                            ),
                        ) { Text("知道了") }
                    }
                },
            )
        }
    } else {
        SettingsPage(
            settings = settings,
            onReplayCoachmark = {
                onSelectDestination(0)
                coachmarkStep = 0
            },
        )
    }
}

@Composable
private fun RecentPage(
    marks: List<Mark>,
    onOpenMark: (String) -> Unit,
    onShowCoachmark: () -> Unit,
    onSaveFailure: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val leaving = remember { mutableStateMapOf<String, Mark>() }
    if (marks.isEmpty() && leaving.isEmpty()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "还没有记号",
                    style = PicoTheme.typography.headlineSmall,
                    color = PicoTheme.colorScheme.labelPrimary,
                )
                Text(
                    text = "点右上角「进入空间」，看向任意墙面或桌面，捏合、扣扳机或点击鼠标左键即可留下第一条记号。",
                    style = PicoTheme.typography.bodyMediumMultiline,
                    color = PicoTheme.colorScheme.labelSecondary,
                )
                Button(
                    onClick = onShowCoachmark,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PicoTheme.colorScheme.fillTertiary,
                        contentColor = PicoTheme.colorScheme.labelPrimary,
                    ),
                ) {
                    Text("查看上手引导")
                }
            }
        }
        return
    }
    val visibleMarks = sortRecentMarks(marks + leaving.values.filter { pending -> marks.none { it.id == pending.id } })
    val openMarks = visibleMarks.filterNot { it.done }
    val doneMarks = visibleMarks.filter { it.done }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf("进行中" to openMarks, "已完成" to doneMarks).forEach { (label, group) ->
            if (group.isEmpty()) return@forEach
            item(key = "header-$label") {
                Text(
                    text = "$label · ${group.size}",
                    style = PicoTheme.typography.labelLarge,
                    color = PicoTheme.colorScheme.labelSecondary,
                    modifier = Modifier.animateItem()
                        .padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                )
            }
            groupItems(group, leaving, scope, onOpenMark, onSaveFailure)
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.groupItems(
    group: List<Mark>,
    leaving: MutableMap<String, Mark>,
    scope: kotlinx.coroutines.CoroutineScope,
    onOpenMark: (String) -> Unit,
    onSaveFailure: () -> Unit,
) {
    items(group, key = { it.id }) { mark ->
        AnimatedVisibility(
            visible = mark.id !in leaving,
            modifier = Modifier.animateItem(placementSpec = tween(220)),
            exit = slideOutHorizontally(tween(220)) { -it } + fadeOut(tween(180)),
        ) {
            MarkRow(
                mark = mark,
                onOpen = { onOpenMark(mark.id) },
                onToggleDone = {
                    if (!AppGraph.marks.update(mark.withDone(!mark.done))) onSaveFailure()
                },
                onDelete = {
                    leaving[mark.id] = mark
                    if (AppGraph.marks.remove(mark.id)) {
                        scope.launch {
                            delay(220)
                            leaving.remove(mark.id)
                        }
                    } else {
                        leaving.remove(mark.id)
                        onSaveFailure()
                    }
                },
            )
        }
    }
}

internal fun sortRecentMarks(marks: List<Mark>): List<Mark> = marks.sortedWith(
    compareBy<Mark> { it.done }
        .thenByDescending { if (it.done) (it.completedAt ?: it.createdAt) else it.createdAt }
        .thenByDescending { it.createdAt },
)

@Composable
private fun MarkRow(
    mark: Mark,
    onOpen: () -> Unit,
    onToggleDone: () -> Unit,
    onDelete: () -> Unit,
) {
    ListItem(
        modifier = Modifier.fillMaxWidth().clickable(enabled = !mark.done, onClick = onOpen),
        padding = PaddingValues(16.dp),
        colors = ListItemDefaults.listItemColors(
            backgroundColor = Color.Transparent,
        ),
        leadingContent = {
            Icon(
                painter = rememberAsyncImagePainter("file:///android_asset/icons/ic_pin.svg"),
                contentDescription = null,
                tint = if (mark.done) PicoTheme.colorScheme.labelQuaternary else PicoTheme.colorScheme.labelSecondary,
            )
        },
        headlineContent = {
            Text(
                text = mark.text,
                style = PicoTheme.typography.bodyLarge.copy(
                    textDecoration = if (mark.done) TextDecoration.LineThrough else TextDecoration.None,
                ),
                color = if (mark.done) PicoTheme.colorScheme.labelTertiary else PicoTheme.colorScheme.labelPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(
                text = markMeta(mark),
                style = PicoTheme.typography.labelMedium,
                color = if (mark.done) PicoTheme.colorScheme.labelTertiary else PicoTheme.colorScheme.labelSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mark.done) {
                    IconButton(
                        onClick = onToggleDone,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ImpressionPalette.CompletedActionBg,
                            contentColor = ImpressionPalette.DeepAquaAccent,
                        ),
                    ) {
                        Icon(
                            imageVector = PicoIcons.Outlined.Undo,
                            contentDescription = "恢复为进行中",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ImpressionPalette.CompletedDeleteBg,
                            contentColor = PicoTheme.colorScheme.error,
                        ),
                    ) {
                        Icon(
                            imageVector = PicoIcons.Outlined.Delete,
                            contentDescription = "删除记号",
                        )
                    }
                } else {
                    IconButton(
                        onClick = onToggleDone,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Vibrant.withVibrant(Vibrant.Neutral),
                            contentColor = Color.Vibrant.withVibrant(Vibrant.Darkest),
                        ),
                    ) {
                        Icon(
                            imageVector = PicoIcons.Outlined.Check,
                            contentDescription = "完成记号",
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Vibrant.withVibrant(Vibrant.Neutral),
                            contentColor = Color.Vibrant.withVibrant(Vibrant.Darkest),
                        ),
                    ) {
                        Icon(
                            imageVector = PicoIcons.Outlined.Delete,
                            contentDescription = "删除记号",
                        )
                    }
                }
            }
        },
    )
}

private enum class SettingsSection(val label: String) {
    MARKS("记号"),
    APPEARANCE("外观"),
    ABOUT("关于"),
    LICENSES("开源许可"),
    FEEDBACK("反馈与日志"),
}

private val MATERIAL_SLIDER_ORDER = listOf(
    PanelMaterialStyle.THIN,
    PanelMaterialStyle.REGULAR,
    PanelMaterialStyle.THICK,
    PanelMaterialStyle.THICKEST,
)

private val FONT_SIZE_STEPS = listOf(16, 20, 24, 28, 32)

@Composable
private fun SettingsPage(
    settings: com.qingning.impression.data.SettingsStore,
    onReplayCoachmark: () -> Unit,
) {
    var section by remember { androidx.compose.runtime.mutableStateOf(SettingsSection.MARKS) }
    var showPrivacy by remember { androidx.compose.runtime.mutableStateOf(false) }
    Row(modifier = Modifier.fillMaxSize()) {
        SideNavigation(
            modifier = Modifier.width(248.dp).fillMaxHeight().clip(RectangleShape),
            header = {
                Box(modifier = Modifier.padding(start = 8.dp, top = 32.dp, bottom = 24.dp)) {
                    Text(
                        "设置",
                        style = PicoTheme.typography.displaySmall,
                        color = PicoTheme.colorScheme.labelPrimary,
                        maxLines = 1,
                    )
                }
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                listOf(
                    listOf(SettingsSection.MARKS, SettingsSection.APPEARANCE),
                    listOf(SettingsSection.ABOUT, SettingsSection.LICENSES, SettingsSection.FEEDBACK),
                ).forEach { group ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        group.forEach { item ->
                            SideNavigationItem(
                                selected = section == item,
                                leading = {
                                    when (item) {
                                        SettingsSection.MARKS -> Icon(
                                            painter = rememberAsyncImagePainter("file:///android_asset/icons/ic_pin.svg"),
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        SettingsSection.APPEARANCE -> Icon(
                                            painter = rememberAsyncImagePainter("file:///android_asset/icons/ic_palette.svg"),
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        SettingsSection.FEEDBACK -> Icon(
                                            imageVector = PicoIcons.Outlined.Edit,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        SettingsSection.ABOUT -> Icon(
                                            imageVector = PicoIcons.Outlined.Info,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        SettingsSection.LICENSES -> Icon(
                                            imageVector = PicoIcons.Outlined.Book,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                                    .spatialHoverEffect()
                                    .clickable { section = item },
                            ) {
                                Text(item.label, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
        Column(
            modifier = Modifier.weight(1f).fillMaxHeight()
                .background(Color.Vibrant.withVibrant(Vibrant.Light)),
        ) {
            TitleBar(
                modifier = Modifier.fillMaxWidth(),
                titleAlignment = TitleAlignment.CenterInBar,
                title = {
                    Text(
                        text = section.label,
                        style = PicoTheme.typography.titleLarge,
                        color = PicoTheme.colorScheme.labelPrimary,
                        maxLines = 1,
                    )
                },
            )
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (section) {
                    SettingsSection.MARKS -> MarksSettingsPage(settings)
                    SettingsSection.APPEARANCE -> AppearanceSettingsPage(settings)
                    SettingsSection.FEEDBACK -> FeedbackDiagnosticsPage()
                    SettingsSection.ABOUT -> AboutPage(
                        onPrivacy = { showPrivacy = true },
                        onReplayCoachmark = onReplayCoachmark,
                    )
                    SettingsSection.LICENSES -> LicensesPage()
                }
            }
        }
    }
    if (showPrivacy) {
        Sheet(
            onDismissRequest = { showPrivacy = false },
            title = { Text("隐私声明") },
        ) {
            PrivacyContent()
        }
    }
}

@Composable
private fun HyperlinkButton(label: String, onClick: () -> Unit) {
    Link(
        onClick = onClick,
        colors = LinkDefaults.linkColors(
            contentColor = ImpressionPalette.LinkBlue,
        ),
    ) {
        Text(label)
    }
}

@Composable
private fun MarksSettingsPage(settings: com.qingning.impression.data.SettingsStore) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var micDenied by remember { androidx.compose.runtime.mutableStateOf(false) }
    var hasMic by remember { androidx.compose.runtime.mutableStateOf(context.hasAudioPermission()) }

    // Refresh microphone permission state whenever the window resumes (e.g. after system dialog).
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = context.hasAudioPermission()
                hasMic = granted
                if (granted) {
                    micDenied = false
                    AppGraph.asr.reinitialize()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            SettingRow(
                title = "长按使用语音",
                description = when {
                    micDenied -> "未授予麦克风权限，可在系统设置中开启"
                    settings.longPressVoice && !hasMic -> "开启语音转文字需授予麦克风权限"
                    settings.longPressVoice -> "需要网络连接"
                    else -> null
                },
                leading = {
                    Icon(
                        imageVector = PicoIcons.Filled.Microphone,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                trailing = {
                    Switch(
                        checked = settings.longPressVoice && hasMic,
                        onCheckedChange = { enable ->
                            if (!enable) {
                                micDenied = false
                                settings.updateLongPressVoice(false)
                            } else if (context.hasAudioPermission()) {
                                hasMic = true
                                micDenied = false
                                AppGraph.asr.reinitialize()
                                settings.updateLongPressVoice(true)
                            } else {
                                context.requestAudioPermission(1003) { granted ->
                                    hasMic = granted
                                    micDenied = !granted
                                    if (granted) AppGraph.asr.reinitialize()
                                    settings.updateLongPressVoice(granted)
                                }
                            }
                        },
                    )
                },
            )
        }
        item {
            SettingRow(
                title = "进入空间时自动收起印记册",
                description = "随时可通过手柄 B 键、握拳再放开或鼠标右键呼出与收起",
                leading = {
                    Icon(
                        imageVector = PicoIcons.Outlined.Article2,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                trailing = {
                    Switch(
                        checked = settings.autoHideNotebookOnEnterStage,
                        onCheckedChange = { settings.updateAutoHideNotebookOnEnterStage(it) },
                    )
                },
            )
        }
    }
}

internal fun materialSliderStep(style: PanelMaterialStyle): Int =
    MATERIAL_SLIDER_ORDER.indexOf(style).let { if (it >= 0) it else 1 }

/**
 * Unified Appearance page sharing ONE flicker-free live mark preview across panel material,
 * font size, and characters-per-line. Uses simulated frosted translucency inside the preview
 * canvas instead of nesting a second system backgroundMaterial (which flickers on PICO OS).
 */
@Composable
private fun AppearanceSettingsPage(settings: com.qingning.impression.data.SettingsStore) {
    val materialStep = materialSliderStep(settings.panelMaterial)
    val fontStep = FONT_SIZE_STEPS.indices.minByOrNull { abs(FONT_SIZE_STEPS[it] - settings.markFontSize) } ?: 2
    val charsStep = MARK_CHARS_PER_LINE_OPTIONS.indexOf(settings.markCharsPerLine).coerceAtLeast(0)

    val previewGlassColor = when (settings.panelMaterial) {
        PanelMaterialStyle.THIN -> ImpressionPalette.PreviewGlassThin
        PanelMaterialStyle.REGULAR -> ImpressionPalette.PreviewGlassRegular
        PanelMaterialStyle.THICK -> ImpressionPalette.PreviewGlassThick
        PanelMaterialStyle.THICKEST -> ImpressionPalette.PreviewGlassThickest
    }
    val previewScale = 0.68f
    val previewMaxWidth = ((settings.markCharsPerLine * settings.markFontSize + 48) * previewScale)
        .coerceIn(200f, 480f).dp
    val previewFontSp = (settings.markFontSize * previewScale).sp

    val groupTopShape = RoundedCornerShape(
        topStart = 16.dp, topEnd = 16.dp, bottomStart = 0.dp, bottomEnd = 0.dp,
    )
    val groupMidShape = RoundedCornerShape(0.dp)
    val groupBottomShape = RoundedCornerShape(
        topStart = 0.dp, topEnd = 0.dp, bottomStart = 16.dp, bottomEnd = 16.dp,
    )

    // Original 32dp page margins; preview takes remaining top space via weight(1f) so the grouped
    // slider card sits anchored cleanly to the bottom 32dp margin. Three non-hovering row cards
    // separated by 1dp transparent seams let the frosted backdrop act as native PICO dividers.
    Column(
        modifier = Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, bottom = 32.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .heightIn(min = 92.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            ImpressionPalette.GalaxyBlue,
                            ImpressionPalette.Troposphere,
                            ImpressionPalette.AquaSplash,
                        ),
                    ),
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(92.dp)
                    .align(Alignment.TopEnd)
                    .offset(x = 16.dp, y = (-18).dp)
                    .clip(CircleShape)
                    .background(ImpressionPalette.CosmicSky.copy(alpha = 0.55f)),
            )
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .align(Alignment.BottomStart)
                    .offset(x = (-10).dp, y = 14.dp)
                    .clip(CircleShape)
                    .background(ImpressionPalette.AquaSplash.copy(alpha = 0.65f)),
            )
            Column(
                modifier = Modifier
                    .widthIn(min = 200.dp, max = previewMaxWidth)
                    .clip(RoundedCornerShape(20.dp))
                    .background(previewGlassColor)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "出门前记得关窗户，顺手把桌上的信带去楼下寄了",
                    style = PicoTheme.typography.headlineLarge.copy(
                        fontSize = previewFontSp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = (previewFontSp.value * 1.44f).sp,
                    ),
                    color = PicoTheme.colorScheme.labelPrimary,
                    softWrap = true,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        painter = rememberAsyncImagePainter("file:///android_asset/icons/ic_pin.svg"),
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                        tint = PicoTheme.colorScheme.labelSecondary,
                    )
                    Text(
                        text = "今天 09:30",
                        style = PicoTheme.typography.labelMedium,
                        color = PicoTheme.colorScheme.labelTertiary,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Column(modifier = Modifier.fillMaxWidth()) {
            SliderSettingSection(title = "面板材质", shape = groupTopShape) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            painter = rememberAsyncImagePainter("file:///android_asset/icons/ic_layers.svg"),
                            contentDescription = "更通透",
                            modifier = Modifier.size(18.dp),
                            tint = PicoTheme.colorScheme.labelSecondary,
                        )
                        SegmentSlider(
                            initialStep = materialStep,
                            segmentCount = MATERIAL_SLIDER_ORDER.lastIndex,
                            onStepChange = { step ->
                                settings.updatePanelMaterial(MATERIAL_SLIDER_ORDER[step])
                            },
                            sliderSpec = SliderDefaults.Small,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            painter = rememberAsyncImagePainter("file:///android_asset/icons/ic_layers_fill.svg"),
                            contentDescription = "更厚实",
                            modifier = Modifier.size(18.dp),
                            tint = PicoTheme.colorScheme.labelSecondary,
                        )
                    }
                    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp)) {
                        SegmentStepLabels(
                            labels = MATERIAL_SLIDER_ORDER.map { it.displayName() },
                        )
                    }
                }
            }
            Spacer(Modifier.height(1.dp))
            SliderSettingSection(title = "文字大小", shape = groupMidShape) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "小",
                            style = PicoTheme.typography.bodyMedium,
                            color = PicoTheme.colorScheme.labelSecondary,
                        )
                        SegmentSlider(
                            initialStep = fontStep,
                            segmentCount = FONT_SIZE_STEPS.lastIndex,
                            onStepChange = { step ->
                                settings.updateMarkFontSize(FONT_SIZE_STEPS[step])
                            },
                            sliderSpec = SliderDefaults.Small,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "大",
                            style = PicoTheme.typography.bodyMedium,
                            color = PicoTheme.colorScheme.labelSecondary,
                        )
                    }
                    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp)) {
                        SegmentStepLabels(
                            labels = FONT_SIZE_STEPS.map { sp ->
                                if (sp == DEFAULT_MARK_FONT_SIZE) "默认" else "$sp"
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(1.dp))
            SliderSettingSection(title = "每行字数", shape = groupBottomShape) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "少",
                            style = PicoTheme.typography.bodyMedium,
                            color = PicoTheme.colorScheme.labelSecondary,
                        )
                        SegmentSlider(
                            initialStep = charsStep,
                            segmentCount = MARK_CHARS_PER_LINE_OPTIONS.lastIndex,
                            onStepChange = { step ->
                                settings.updateMarkCharsPerLine(MARK_CHARS_PER_LINE_OPTIONS[step])
                            },
                            sliderSpec = SliderDefaults.Small,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "多",
                            style = PicoTheme.typography.bodyMedium,
                            color = PicoTheme.colorScheme.labelSecondary,
                        )
                    }
                    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp)) {
                        SegmentStepLabels(
                            labels = MARK_CHARS_PER_LINE_OPTIONS.map { chars ->
                                if (chars == DEFAULT_MARK_CHARS_PER_LINE) "$chars · 默认" else "$chars"
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SliderSettingSection(
    title: String,
    shape: RoundedCornerShape,
    content: @Composable () -> Unit,
) {
    // Plain non-interactive row container (no spatialHoverEffect/clickable) matching PICO Settings
    // slider rows: only the SegmentSlider itself hovers, while 1dp gaps form translucent dividers.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(PicoTheme.colorScheme.fillLight)
            .padding(start = 16.dp, top = 20.dp, end = 16.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = title,
            style = PicoTheme.typography.bodyLarge,
            color = PicoTheme.colorScheme.labelPrimary,
        )
        content()
    }
}

@Composable
private fun FeedbackDiagnosticsPage() {
    val context = LocalContext.current
    var logs by remember { androidx.compose.runtime.mutableStateOf(AppGraph.diagnostics.snapshot(80)) }
    var statusMessage by remember { androidx.compose.runtime.mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 32.dp, end = 32.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        DocumentBody("如遇墙面记号跳动、重置视野偏移或交互异常，可导出本次运行的空间诊断日志（不含记号正文，仅含平面/锚点位姿变化与窗口状态）。")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val file = AppGraph.diagnostics.exportToFile(context)
                    logs = AppGraph.diagnostics.snapshot(80)
                    statusMessage = if (file != null) {
                        "已导出到：${file.absolutePath}"
                    } else {
                        "导出失败，请检查可用存储空间"
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = PicoTheme.colorScheme.interaction,
                    contentColor = PicoTheme.colorScheme.labelPrimaryLight,
                ),
            ) { Text("导出诊断日志") }
            Button(
                onClick = {
                    val report = AppGraph.diagnostics.formatReport(context)
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("Impression Diagnostics", report))
                    statusMessage = "已复制诊断日志到剪贴板（共 ${logs.size} 条）"
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = PicoTheme.colorScheme.fillTertiary,
                    contentColor = PicoTheme.colorScheme.labelPrimary,
                ),
            ) { Text("复制日志") }
            Button(
                onClick = {
                    AppGraph.diagnostics.clear()
                    logs = emptyList()
                    statusMessage = "已清空当前会话日志"
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = PicoTheme.colorScheme.fillTertiary,
                    contentColor = PicoTheme.colorScheme.labelPrimary,
                ),
            ) { Text("清空") }
        }
        statusMessage?.let { msg ->
            Text(
                text = msg,
                style = PicoTheme.typography.labelMedium,
                color = PicoTheme.colorScheme.interaction,
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(PicoTheme.colorScheme.fillLight)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "最近记录（${logs.size} 条）",
                style = PicoTheme.typography.labelLarge,
                color = PicoTheme.colorScheme.labelSecondary,
            )
            if (logs.isEmpty()) {
                Text(
                    text = "暂无空间诊断事件，进入空间操作后会自动记录。",
                    style = PicoTheme.typography.bodyMedium,
                    color = PicoTheme.colorScheme.labelTertiary,
                )
            } else {
                logs.takeLast(20).asReversed().forEach { line ->
                    Text(
                        text = line,
                        style = PicoTheme.typography.labelMedium,
                        color = PicoTheme.colorScheme.labelSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun SegmentStepLabels(labels: List<String>) {
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            labels.forEach { label ->
                Text(
                    text = label,
                    style = PicoTheme.typography.labelMedium,
                    color = PicoTheme.colorScheme.labelTertiary,
                    maxLines = 1,
                )
            }
        },
    ) { measurables, constraints ->
        val items = measurables.map { it.measure(constraints.copy(minWidth = 0)) }
        val width = constraints.maxWidth
        val inset = 16.dp.toPx()
        val travel = (width - 2f * inset).coerceAtLeast(0f)
        val count = (labels.size - 1).coerceAtLeast(1)
        layout(width, items.maxOfOrNull { it.height } ?: 0) {
            items.forEachIndexed { index, placeable ->
                val center = inset + travel * index / count
                val x = (center - placeable.width / 2f)
                    .roundToInt()
                    .coerceIn(0, (width - placeable.width).coerceAtLeast(0))
                placeable.placeRelative(x, 0)
            }
        }
    }
}

@Composable
private fun AboutPage(
    onPrivacy: () -> Unit,
    onReplayCoachmark: () -> Unit,
) {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull().orEmpty()
    }
    DocumentPage {
        DocumentHeader(
            title = "印象",
            subtitle = if (version.isNotEmpty()) "版本 $version" else "",
        )
        DocumentBody("让记忆，留在它发生的空间。")
        DocumentSection("快速上手") {
            USAGE_STEPS.forEachIndexed { index, step -> UsageStep(index + 1, step) }
            HyperlinkButton(label = "重新播放交互引导", onClick = onReplayCoachmark)
        }
        DocumentSection("隐私与端侧处理") {
            DocumentBody("眼动追踪、手势追踪及空间感知数据（含原始相机图像与空间网格）均由 PICO 系统在设备端实时处理；印象无权访问或获取原始图像，印象与 PICO 均不进行收集与存储。记号内容仅保存在本机。")
            HyperlinkButton(label = "查看完整隐私声明", onClick = onPrivacy)
        }
    }
}

/** Shared scaffold for the About and Licenses pages: one margin, one rhythm, one type scale. */
@Composable
private fun DocumentPage(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 32.dp, end = 32.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        content = content,
    )
}

@Composable
private fun DocumentHeader(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = PicoTheme.typography.headlineSmall, color = PicoTheme.colorScheme.labelPrimary)
        Text(subtitle, style = PicoTheme.typography.labelMedium, color = PicoTheme.colorScheme.labelTertiary)
    }
}

@Composable
private fun DocumentSection(
    title: String,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = PicoTheme.typography.titleMedium, color = PicoTheme.colorScheme.labelPrimary)
        content()
    }
}

@Composable
private fun DocumentBody(text: String) {
    Text(
        text = text,
        style = PicoTheme.typography.bodyMediumMultiline,
        color = PicoTheme.colorScheme.labelSecondary,
    )
}

internal val COACHMARK_TIPS = listOf(
    "进入真实空间" to "点按这里步入全空间，看向任意墙面或桌面，\n用眼手捏合、手柄扣扳机或鼠标左键留下记号\n（短按写字，长按说话）。",
    "随时呼出主界面" to "在空间中用「握拳再放开」手势、\n鼠标右键或手柄 B 键，\n随时呼出或收起印记册。",
    "高亮定位与外观" to "在「最近」点按进行中记号，可发声并高亮定位；\n去「设置 → 外观」，可实时调毛玻璃与字号。",
)

internal val USAGE_STEPS = listOf(
    "点按「进入空间」，看向墙面或桌面，眼手捏合 / 手柄扣扳机 / 鼠标左键即可留下记号（短按写字，长按说话）。",
    "空间中用「握拳再放开」手势、鼠标右键或手柄 B 键，随时呼出或收起印记册。",
    "在「最近」点按进行中记号，可自动进入空间并伴随提示音与光晕高亮定位它。",
)

@Composable
private fun UsageStep(index: Int, text: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // High-contrast circular badge stays crisp even under Thin glass material.
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(ImpressionPalette.AquaSplash),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "$index",
                style = PicoTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = ImpressionPalette.GalaxyBlue,
            )
        }
        Text(
            text = text,
            style = PicoTheme.typography.bodyMediumMultiline,
            color = PicoTheme.colorScheme.labelSecondary,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun PrivacyContent() {
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        DocumentBody("印象没有账号，也没有自己的服务器。下面逐项说明应用会用到哪些数据、怎么用、存在哪里。")
        PRIVACY_SECTIONS.forEach { (title, body) ->
            DocumentSection(title) { DocumentBody(body) }
        }
    }
}

/** Kept in sync with docs/PRIVACY.zh-CN.md, the public copy of this statement. */
internal val PRIVACY_SECTIONS = listOf(
    "端侧实时处理与零图像访问" to "眼动追踪、手势追踪及空间感知数据（包括原始相机图像与空间网格）均由 PICO 系统在设备端实时处理。印象无权访问或获取任何原始图像；印象与 PICO 均不对其进行收集和存储。",
    "视线追踪与手势追踪" to "仅在全空间中实时读取注视方向与手部关节点位姿，用于确定记号落点以及识别「握拳再放开」呼出主界面手势。相关数据仅在当帧内存中计算，不保存、不上传，也不用于任何分析。",
    "空间数据与世界锚点" to "仅读取设备端解析后的平面（墙面、桌面、地面、天花板）几何信息与锚点位姿，用于把记号稳固贴在表面上。每条记号只在本机保存文字和空间位姿，不保存房间原始图像或三维重建模型，也不上传。",
    "麦克风与网络" to "语音转文字为可选项，仅在你开启语音并长按说话时申请麦克风并录音。音频经 PICO 在线语音服务实时转为文字；印象不保存录音，只在本机保存识别出的文字。",
    "本机存储" to "记号与设置保存在应用私有目录，不参与系统备份或设备迁移。卸载应用即全部删除。",
    "系统权限弹窗" to "首次授权时系统弹窗中的《视线追踪隐私声明》《空间数据隐私声明》《手部追踪隐私声明》由 PICO 系统提供，说明 PICO 平台对相关传感器权限的处理方式。",
    "撤回授权" to "你可以随时在系统设置中撤回视线追踪、空间数据、手部追踪或麦克风权限；撤回后相应功能不可用，已有记号不受影响。",
)

@Composable
private fun LicensesPage() {
    val context = LocalContext.current
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val notices = remember {
        runCatching {
            context.assets.open("open_source_notices.zh-CN.txt").bufferedReader().use { it.readText() }
        }.map(::parseNotices).getOrNull()
    }
    DocumentPage {
        DocumentHeader(
            title = "印象（Impression）开源许可",
            subtitle = "本应用基于 Apache License 2.0 协议开源",
        )
        DocumentSection("本软件许可协议") {
            DocumentBody("印象（Impression）源代码遵循 Apache License 2.0 开源协议发布，欢迎查阅、二次开发与贡献。你可以在遵守协议条款的前提下自由使用、修改与分发。")
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                HyperlinkButton(label = "GitHub 仓库") {
                    runCatching { uriHandler.openUri("https://github.com/qingning0505/Impression") }
                }
                HyperlinkButton(label = "Apache License 2.0 全文") {
                    runCatching { uriHandler.openUri("https://www.apache.org/licenses/LICENSE-2.0") }
                }
            }
        }
        DocumentSection("第三方开源组件与 PICO SDK 声明") {
            if (notices == null) {
                DocumentBody("无法读取第三方开源软件声明。")
            } else {
                notices.intro?.let { DocumentBody(it) }
                notices.sections.forEach { section ->
                    DocumentSection(section.title) {
                        section.lines.forEach { DocumentBody(it) }
                        section.links.forEach { (label, url) ->
                            HyperlinkButton(label = label) {
                                runCatching { uriHandler.openUri(url) }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal data class NoticeSection(
    val title: String,
    val lines: List<String>,
    val links: List<Pair<String, String>>,
)

internal data class Notices(val intro: String?, val sections: List<NoticeSection>)

/**
 * Blank-line separated blocks. The first block is an introduction; every other block starts with
 * its component name. A line shaped like `标签：https://…` becomes a tappable link.
 */
internal fun parseNotices(raw: String): Notices {
    val blocks = raw.replace("\r\n", "\n").split(Regex("\n\\s*\n"))
        .map { block -> block.lines().map(String::trim).filter(String::isNotEmpty) }
        .filter { it.isNotEmpty() }
    if (blocks.isEmpty()) return Notices(null, emptyList())
    // A raw string keeps single backslashes, so the source holds no doubled-backslash sequences.
    val linkPattern = Regex("""^(.*?)[：:]\s*(https?://\S+)$""")
    fun section(title: String, rest: List<String>): NoticeSection {
        val links = rest.mapNotNull { line ->
            linkPattern.find(line)?.let { it.groupValues[1].trim() to it.groupValues[2] }
        }
        return NoticeSection(title, rest.filter { linkPattern.find(it) == null }, links)
    }
    val intro = blocks.first().takeIf { it.size == 1 && linkPattern.find(it[0]) == null }?.single()
    val sections = (if (intro != null) blocks.drop(1) else blocks).map { block ->
        val single = block.singleOrNull()?.let { linkPattern.find(it) }
        if (single != null) {
            // A lone "label：url" block, e.g. the full licence text: the label is the heading.
            NoticeSection(single.groupValues[1].trim(), emptyList(), listOf("查看全文" to single.groupValues[2]))
        } else {
            section(block.first(), block.drop(1))
        }
    }
    return Notices(intro, sections)
}

@Composable
private fun SettingRow(
    title: String,
    description: String? = null,
    leading: (@Composable BoxScope.() -> Unit)? = null,
    trailing: (@Composable BoxScope.() -> Unit)? = null,
) {
    ListItem(
        modifier = Modifier.fillMaxWidth(),
        padding = PaddingValues(16.dp),
        leadingContent = leading,
        headlineContent = {
            Text(title, style = PicoTheme.typography.bodyLarge, color = PicoTheme.colorScheme.labelPrimary)
        },
        supportingContent = description?.let { text ->
            {
                Text(text, style = PicoTheme.typography.bodyMedium, color = PicoTheme.colorScheme.labelSecondary)
            }
        },
        trailingContent = trailing,
    )
}

private fun PanelMaterialStyle.displayName(): String = when (this) {
    PanelMaterialStyle.REGULAR -> "标准"
    PanelMaterialStyle.THIN -> "轻薄"
    PanelMaterialStyle.THICK -> "厚实"
    PanelMaterialStyle.THICKEST -> "最厚"
}

/** Counts shown under the Recent title. */
internal data class RecentSummary(val open: Int, val done: Int) {
    fun headline(): String = when {
        open == 0 && done == 0 -> "所有记号仅保存在本机"
        done == 0 -> "$open 条进行中 · 仅保存在本机"
        else -> "$open 条进行中 · $done 条已完成"
    }
}

internal fun recentSummary(marks: List<Mark>): RecentSummary = RecentSummary(
    open = marks.count { !it.done },
    done = marks.count { it.done },
)

/**
 * Secondary line of a list row. Notes are not classified by creation method, and placement is
 * already implied by the product, so the row only needs the time.
 */
internal fun markMeta(mark: Mark, time: String = formatTime(mark.createdAt)): String = time

private fun formatTime(timestamp: Long): String =
    SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(timestamp))
