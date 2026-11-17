package com.qingning.impression.content

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
import com.pico.spatial.ui.design.Option
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.SideNavigation
import com.pico.spatial.ui.design.SideNavigationItem
import com.pico.spatial.ui.design.Slider
import com.pico.spatial.ui.design.Switch
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TitleAlignment
import com.pico.spatial.ui.design.TitleBar
import com.pico.spatial.ui.design.icons.PicoIcons
import com.pico.spatial.ui.design.icons.outlined.Article2
import com.pico.spatial.ui.design.icons.outlined.Check
import com.pico.spatial.ui.design.icons.outlined.Delete
import com.pico.spatial.ui.design.icons.outlined.Ellipsis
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
import com.pico.spatial.ui.design.windows.Sheet
import com.qingning.impression.AppGraph
import com.qingning.impression.data.Mark
import com.qingning.impression.data.MarkKind
import com.qingning.impression.data.MIN_MARK_FONT_SIZE
import com.qingning.impression.data.MAX_MARK_FONT_SIZE
import com.qingning.impression.data.PanelMaterialStyle
import com.qingning.impression.stage.MEMORY_STAGE_ID
import com.qingning.impression.stage.MainPanelState
import com.qingning.impression.stage.MarkFocus
import com.qingning.impression.stage.StagePresence
import com.qingning.impression.platform.hasEyeTrackingPermission
import com.qingning.impression.platform.hasSpatialDataPermission
import com.qingning.impression.platform.requestStagePermissions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

/** The shared-space window host of the one main panel. */
@Composable
fun NotebookPage() {
    PicoTheme {
        val navigator = LocalSpatialNavigator.current
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        var destination by remember { mutableIntStateOf(0) }
        var showPermissionNotice by remember { androidx.compose.runtime.mutableStateOf(false) }
        var pendingMarkId by remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
        var showPrivacySheet by remember { androidx.compose.runtime.mutableStateOf(false) }

        fun launchStage(markId: String?) {
            markId?.let(MarkFocus::request)
            if (StagePresence.active) {
                MainPanelState.applyVisible(false)
                return
            }
            scope.launch {
                navigator.openStage(
                    id = MEMORY_STAGE_ID,
                    style = StageStyle.Mixed,
                    upperLimbRenderMode = UpperLimbRenderMode.Visible,
                )
            }
        }

        fun openStage(markId: String? = null) {
            if (!context.hasSpatialDataPermission() || !context.hasEyeTrackingPermission() ||
                context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
            ) {
                pendingMarkId = markId
                showPermissionNotice = true
            } else {
                launchStage(markId)
            }
        }

        Box(
            modifier = Modifier.fillMaxSize()
                .clip(RoundedCornerShape(32.dp))
                .backgroundMaterial(
                    enable = true,
                    style = AppGraph.settings.panelMaterial.toSpatialMaterial(),
                ),
        ) {
            NotebookPanel(
                destination = destination,
                onEnterStage = { openStage() },
                onOpenMark = { openStage(it) },
            )
            NotebookTabs(selected = destination, onSelect = { destination = it })
            if (showPermissionNotice) {
                AlertDialog(
                    onDismissRequest = { showPermissionNotice = false },
                    title = { Text("空间与视线权限说明") },
                    content = {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                "空间数据用于识别可放置记号的表面；视线追踪用于确定落点，不保存。记号和设置只保存在本机。语音转文字需要麦克风和网络，并使用 PICO 在线语音服务。接下来的系统弹窗由 PICO 提供；你可以拒绝，或之后在系统设置中撤回。",
                                style = PicoTheme.typography.bodyMediumMultiline,
                            )
                            Link(onClick = {
                                showPermissionNotice = false
                                showPrivacySheet = true
                            }) { Text("查看印象的隐私声明") }
                        }
                    },
                    buttons = {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { showPermissionNotice = false }) { Text("暂不") }
                            Button(onClick = {
                                showPermissionNotice = false
                                val markId = pendingMarkId
                                pendingMarkId = null
                                context.requestStagePermissions(1002) { launchStage(markId) }
                            }) { Text("继续授权") }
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
    onEnterStage: () -> Unit,
    onOpenMark: (String) -> Unit,
) {
    val marks by AppGraph.marks.marks.collectAsState()
    val settings = AppGraph.settings
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
    val stageActive = StagePresence.active

    var confirmClear by remember { androidx.compose.runtime.mutableStateOf(false) }
    val summary = recentSummary(marks)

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
                Button(
                    onClick = {
                        if (stageActive) {
                            scope.launch { navigator.closeStage() }
                        } else {
                            onEnterStage()
                        }
                    },
                ) {
                    Text(if (stageActive) "退出空间" else "进入空间")
                }
            }
            RecentPage(
                marks = marks,
                onOpenMark = onOpenMark,
            )
        }
        if (confirmClear) {
            AlertDialog(
                onDismissRequest = { confirmClear = false },
                title = { Text("清除已完成的记号？") },
                content = {
                    Text(
                        "将删除 ${summary.done} 条已完成的记号，进行中的记号不受影响。此操作无法撤销。",
                        style = PicoTheme.typography.bodyMediumMultiline,
                    )
                },
                buttons = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { confirmClear = false }) { Text("取消") }
                        Button(
                            onClick = {
                                confirmClear = false
                                AppGraph.marks.removeCompleted()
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
    } else {
        SettingsPage(settings = settings)
    }
}

@Composable
private fun RecentPage(
    marks: List<Mark>,
    onOpenMark: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val leaving = remember { mutableStateMapOf<String, Mark>() }
    if (marks.isEmpty() && leaving.isEmpty()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "还没有记号",
                style = PicoTheme.typography.titleLarge,
                color = PicoTheme.colorScheme.labelPrimary,
            )
            USAGE_STEPS.forEachIndexed { index, step -> UsageStep(index + 1, step) }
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
            groupItems(group, leaving, scope, onOpenMark)
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.groupItems(
    group: List<Mark>,
    leaving: MutableMap<String, Mark>,
    scope: kotlinx.coroutines.CoroutineScope,
    onOpenMark: (String) -> Unit,
) {
    run {
        items(group, key = { it.id }) { mark ->
            AnimatedVisibility(
                visible = mark.id !in leaving,
                modifier = Modifier.animateItem(placementSpec = tween(220)),
                exit = slideOutHorizontally(tween(220)) { -it } + fadeOut(tween(180)),
            ) {
                MarkRow(
                    mark = mark,
                    onOpen = { onOpenMark(mark.id) },
                    onToggleDone = { AppGraph.marks.update(mark.copy(done = !mark.done)) },
                    onDelete = {
                        leaving[mark.id] = mark
                        AppGraph.marks.remove(mark.id)
                        scope.launch {
                            delay(220)
                            leaving.remove(mark.id)
                        }
                    },
                )
            }
        }
    }
}

internal fun sortRecentMarks(marks: List<Mark>): List<Mark> =
    marks.sortedWith(compareBy<Mark> { it.done }.thenByDescending { it.createdAt })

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
            if (mark.kind == MarkKind.VOICE) {
                Icon(imageVector = PicoIcons.Filled.Microphone, contentDescription = "语音记号")
            } else {
                Icon(
                    painter = rememberAsyncImagePainter("file:///android_asset/icons/ic_message.svg"),
                    contentDescription = "文字记号",
                )
            }
        },
        headlineContent = {
            Text(
                text = mark.text,
                style = PicoTheme.typography.bodyLarge,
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
                IconButton(
                    onClick = onToggleDone,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Vibrant.withVibrant(Vibrant.Neutral),
                        contentColor = Color.Vibrant.withVibrant(Vibrant.Darkest),
                    ),
                ) {
                    Icon(
                        imageVector = PicoIcons.Outlined.Check,
                        contentDescription = if (mark.done) "恢复记号" else "完成记号",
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
        },
    )
}

private enum class SettingsSection(val label: String, val icon: String) {
    MARKS("记号", "ic_pin.svg"),
    DISPLAY("显示", "ic_display_resolution.svg"),
    ABOUT("关于", "ic_info_circle.svg"),
    LICENSES("开源许可", "ic_book.svg"),
}

@Composable
private fun SettingsPage(settings: com.qingning.impression.data.SettingsStore) {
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
                    listOf(SettingsSection.MARKS, SettingsSection.DISPLAY),
                    listOf(SettingsSection.ABOUT, SettingsSection.LICENSES),
                ).forEach { group ->
                    Column {
                        group.forEach { item ->
                            SideNavigationItem(
                                selected = section == item,
                                leading = {
                                    Icon(
                                        painter = rememberAsyncImagePainter("file:///android_asset/icons/${item.icon}"),
                                        contentDescription = null,
                                    )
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
                    SettingsSection.MARKS -> PreferencesPage(settings, showDisplay = false)
                    SettingsSection.DISPLAY -> PreferencesPage(settings, showDisplay = true)
                    SettingsSection.ABOUT -> AboutPage { showPrivacy = true }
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
private fun PreferencesPage(
    settings: com.qingning.impression.data.SettingsStore,
    showDisplay: Boolean,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!showDisplay) {
            item {
                SettingRow(
                    title = "长按使用语音",
                    description = if (settings.longPressVoice) {
                        "长按落点说话；语音转文字需要网络连接"
                    } else {
                        "关闭后，长按与轻点都会打开键盘"
                    },
                    leading = {
                        Icon(
                            imageVector = PicoIcons.Filled.Microphone,
                            contentDescription = null,
                        )
                    },
                    trailing = {
                        Switch(
                            checked = settings.longPressVoice,
                            onCheckedChange = settings::updateLongPressVoice,
                        )
                    },
                )
            }
        } else {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "记号字号",
                            style = PicoTheme.typography.titleMedium,
                            color = PicoTheme.colorScheme.labelPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "${settings.markFontSize} sp",
                            style = PicoTheme.typography.labelLarge,
                            color = PicoTheme.colorScheme.labelSecondary,
                        )
                    }
                    Text(
                        "影响空间中记号正文的大小；较远处阅读时可适当调大",
                        style = PicoTheme.typography.bodyMedium,
                        color = PicoTheme.colorScheme.labelTertiary,
                    )
                    Slider(
                        value = settings.markFontSize.toFloat(),
                        onValueChange = { settings.updateMarkFontSize(it.roundToInt()) },
                        valueRange = MIN_MARK_FONT_SIZE.toFloat()..MAX_MARK_FONT_SIZE.toFloat(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "记下想记住的事",
                        style = PicoTheme.typography.headlineLarge.copy(
                            fontSize = settings.markFontSize.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = (settings.markFontSize * 1.5f).sp,
                        ),
                        color = PicoTheme.colorScheme.labelPrimary,
                    )
                }
            }
            item {
                Column(modifier = Modifier.padding(top = 24.dp)) {
                    Text(
                        text = "面板材质",
                        style = PicoTheme.typography.titleMedium,
                        color = PicoTheme.colorScheme.labelPrimary,
                    )
                    Text(
                        text = "选择主窗口与记号面板的毛玻璃强度；“标准”在多数环境下最清晰",
                        style = PicoTheme.typography.bodyMedium,
                        color = PicoTheme.colorScheme.labelTertiary,
                        modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PanelMaterialStyle.entries.forEach { style ->
                            Option(
                                selected = settings.panelMaterial == style,
                                onSelectChange = { selected ->
                                    if (selected) settings.updatePanelMaterial(style)
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(style.displayName())
                            }
                        }
                    }
                    Text(
                        text = materialStatus(settings.panelMaterial),
                        style = PicoTheme.typography.labelMedium,
                        color = PicoTheme.colorScheme.labelTertiary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutPage(onPrivacy: () -> Unit) {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull().orEmpty()
    }
    DocumentPage {
        DocumentHeader(
            title = "印象",
            subtitle = if (version.isNotEmpty()) "版本 $version · 数据仅保存在本机" else "数据仅保存在本机",
        )
        DocumentBody("把下一步留在真实空间中它发生的位置。")
        DocumentSection("怎么用") {
            USAGE_STEPS.forEachIndexed { index, step -> UsageStep(index + 1, step) }
        }
        DocumentSection("隐私") {
            DocumentBody("视线数据只用于实时确定落点，不保存；每条记号只在本机保存文字和它在表面上的位置，不保存房间形状，也不上传。")
            Link(onClick = onPrivacy) { Text("查看隐私声明") }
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

internal val USAGE_STEPS = listOf(
    "点按「进入空间」，允许空间数据与视线追踪权限。",
    "看向墙面、桌面、地面或天花板，捏合（或扣扳机）：落点会亮起一个光点。松手写字，按住到光点变大后开始说话。",
    "平时不显示跟随视线的光标，以免打扰阅读；看到哪里，记号就落在哪里。",
    "记号会留在原处并朝向你；在「最近」中点按可回到它，也可以完成或删除。",
    "在空间中按手柄 B / Y 键可呼出或收起这个窗口。",
)

@Composable
private fun UsageStep(index: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "$index",
            style = PicoTheme.typography.labelLarge,
            color = PicoTheme.colorScheme.interaction,
            modifier = Modifier.width(16.dp),
        )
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
    "视线追踪" to "只在全空间中实时读取注视方向，用来计算记号落在哪里。注视数据不保存、不上传，也不用于任何分析。",
    "空间数据" to "读取系统检测到的墙面、桌面、地面和天花板的位置与大小，用来把记号贴在表面上。每条记号只保存它相对所在表面的位置，不保存房间形状，也不上传。",
    "麦克风与网络" to "只在你长按说话时录音。音频会发送到 PICO 在线语音服务转成文字；应用不保存录音，只在本机保存识别出的文字。",
    "本机存储" to "记号与设置保存在应用私有目录，不参与系统备份或设备迁移。卸载应用即全部删除。",
    "系统权限弹窗" to "首次授权时系统弹窗中的《视线追踪隐私声明》《空间数据隐私声明》由 PICO 系统提供，说明的是 PICO 平台对这些数据的处理方式。",
    "撤回授权" to "你可以随时在系统设置中撤回视线追踪、空间数据或麦克风权限；撤回后相应功能不可用，已有记号不受影响。",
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
        DocumentHeader(title = "开源软件声明", subtitle = "印象基于以下开源软件与 PICO SDK 构建")
        if (notices == null) {
            DocumentBody("无法读取开源软件声明。")
            return@DocumentPage
        }
        notices.intro?.let { DocumentBody(it) }
        notices.sections.forEach { section ->
            DocumentSection(section.title) {
                section.lines.forEach { DocumentBody(it) }
                section.links.forEach { (label, url) ->
                    Link(onClick = { runCatching { uriHandler.openUri(url) } }) { Text(label) }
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
    description: String,
    leading: @Composable BoxScope.() -> Unit,
    trailing: @Composable BoxScope.() -> Unit,
) {
    ListItem(
        modifier = Modifier.fillMaxWidth(),
        padding = PaddingValues(16.dp),
        leadingContent = leading,
        headlineContent = {
            Text(title, style = PicoTheme.typography.bodyLarge, color = PicoTheme.colorScheme.labelPrimary)
        },
        supportingContent = {
            Text(description, style = PicoTheme.typography.bodyMedium, color = PicoTheme.colorScheme.labelSecondary)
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

private fun materialStatus(style: PanelMaterialStyle): String = when (style) {
    PanelMaterialStyle.REGULAR -> "当前：标准（默认），兼顾透视与阅读"
    PanelMaterialStyle.THIN -> "当前：轻薄，更通透，适合干扰较少的环境"
    PanelMaterialStyle.THICK -> "当前：厚实，遮蔽更强，适合复杂背景"
    PanelMaterialStyle.THICKEST -> "当前：最厚，遮蔽最强，优先保证正文可读"
}

/** Counts shown under the Recent title. */
internal data class RecentSummary(val open: Int, val done: Int, val voice: Int) {
    fun headline(): String = when {
        open == 0 && done == 0 -> "所有记号仅保存在本机"
        done == 0 -> "$open 条进行中 · 仅保存在本机"
        else -> "$open 条进行中 · $done 条已完成"
    }
}

internal fun recentSummary(marks: List<Mark>): RecentSummary = RecentSummary(
    open = marks.count { !it.done },
    done = marks.count { it.done },
    voice = marks.count { it.kind == MarkKind.VOICE },
)

/** Secondary line of a list row: time · kind · placement. */
internal fun markMeta(mark: Mark, time: String = formatTime(mark.createdAt)): String = buildString {
    append(time)
    append(if (mark.kind == MarkKind.VOICE) " · 语音" else " · 文字")
    append(if (mark.surfaceUuid != null) " · 贴在表面" else " · 空中")
}

private fun formatTime(timestamp: Long): String =
    SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(timestamp))
