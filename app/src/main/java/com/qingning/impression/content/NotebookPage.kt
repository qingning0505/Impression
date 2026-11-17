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
                        Text(
                            "空间数据用于识别可放置记号的表面；视线追踪用于确定注视位置。记号和设置保存在本机，不提供账号或云同步。语音转文字需要麦克风和网络，并使用 PICO 在线语音服务。你可以拒绝或在系统设置中撤回权限。",
                            style = PicoTheme.typography.bodyMediumMultiline,
                        )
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

    if (destination == 0) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 32.dp, bottom = 32.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = "最近",
                    style = PicoTheme.typography.displaySmall,
                    color = Color.Vibrant.withVibrant(Vibrant.UltraDark),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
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
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "还没有记号",
                style = PicoTheme.typography.titleLarge,
                color = PicoTheme.colorScheme.labelPrimary,
            )
            Text(
                text = "进入空间，注视想记录的位置，轻点写字或长按说话。",
                style = PicoTheme.typography.bodyLargeMultiline,
                color = PicoTheme.colorScheme.labelSecondary,
            )
        }
        return
    }
    val visibleMarks = sortRecentMarks(marks + leaving.values.filter { pending -> marks.none { it.id == pending.id } })
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(visibleMarks, key = { it.id }) { mark ->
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
        headlineContent = {
            Text(
                text = mark.text,
                color = if (mark.done) PicoTheme.colorScheme.labelTertiary else PicoTheme.colorScheme.labelPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(
                text = formatTime(mark.createdAt),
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
                Box(modifier = Modifier.padding(start = 8.dp, top = 32.dp, bottom = 32.dp)) {
                    Text("设置", color = Color.Vibrant.withVibrant(Vibrant.UltraDark), maxLines = 1)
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
                        fontWeight = FontWeight.Bold,
                        color = Color.Vibrant.withVibrant(Vibrant.UltraDark),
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
                    Text("记号字号", style = PicoTheme.typography.titleMedium)
                    Text(
                        "${settings.markFontSize} sp",
                        style = PicoTheme.typography.bodyMedium,
                        color = PicoTheme.colorScheme.labelSecondary,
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
                        text = "选择主窗口与记号面板的毛玻璃强度；Regular 在多数环境下更清晰",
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
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("印象", style = PicoTheme.typography.titleLarge, color = PicoTheme.colorScheme.labelPrimary)
        Text(
            "把想记住的事留在真实空间中。",
            style = PicoTheme.typography.bodyLargeMultiline,
            color = PicoTheme.colorScheme.labelSecondary,
        )
        Link(onClick = onPrivacy) { Text("隐私声明") }
    }
}

@Composable
private fun PrivacyContent() {
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            "空间数据用于识别可放置记号的表面，视线追踪用于确定注视位置。记号和设置保存在本机，本应用不提供账号或云同步。语音转文字使用 PICO 在线语音服务，需要网络和麦克风权限；识别后的文字保存在本机。你可以在系统设置中撤回权限。",
            style = PicoTheme.typography.bodyLargeMultiline,
            color = PicoTheme.colorScheme.labelPrimary,
        )
    }
}

@Composable
private fun LicensesPage() {
    val context = LocalContext.current
    val notices = remember {
        runCatching {
            context.assets.open("open_source_notices.zh-CN.txt").bufferedReader().use { it.readText() }
        }.getOrDefault("无法读取开源软件声明。")
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("开源软件声明", style = PicoTheme.typography.titleLarge, color = PicoTheme.colorScheme.labelPrimary)
        Text(notices, style = PicoTheme.typography.bodyMediumMultiline, color = PicoTheme.colorScheme.labelSecondary)
    }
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
        headlineContent = { Text(title) },
        supportingContent = { Text(description) },
        trailingContent = trailing,
    )
}

private fun PanelMaterialStyle.displayName(): String = when (this) {
    PanelMaterialStyle.REGULAR -> "Regular"
    PanelMaterialStyle.THIN -> "Thin"
    PanelMaterialStyle.THICK -> "Thick"
    PanelMaterialStyle.THICKEST -> "Thickest"
}

private fun materialStatus(style: PanelMaterialStyle): String = when (style) {
    PanelMaterialStyle.REGULAR -> "当前：Regular · 默认，兼顾透视与阅读"
    PanelMaterialStyle.THIN -> "当前：Thin · 更轻，适合干扰较少的环境"
    PanelMaterialStyle.THICK -> "当前：Thick · 更强遮蔽，适合复杂背景"
    PanelMaterialStyle.THICKEST -> "当前：Thickest · 最高遮蔽，优先保证正文可读"
}

private fun formatTime(timestamp: Long): String =
    SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(timestamp))
