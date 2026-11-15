package com.qingning.impression.content

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.IconButton
import com.pico.spatial.ui.design.ListItem
import com.pico.spatial.ui.design.ListItemDefaults
import com.pico.spatial.ui.design.Option
import com.pico.spatial.ui.design.PicoTheme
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
import com.pico.spatial.ui.platform.ViewPoint
import com.pico.spatial.ui.platform.ability.UpperLimbRenderMode
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.StageStyle
import com.pico.spatial.ui.design.windows.TabBar
import com.qingning.impression.AppGraph
import com.qingning.impression.data.Mark
import com.qingning.impression.data.MarkKind
import com.qingning.impression.data.PanelMaterialStyle
import com.qingning.impression.stage.MEMORY_STAGE_ID
import com.qingning.impression.stage.MarkFocus
import com.qingning.impression.stage.NOTEBOOK_WINDOW_ID
import com.qingning.impression.stage.StagePresence
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/** The shared-space window host of the one main panel. */
@Composable
fun NotebookPage() {
    PicoTheme {
        val navigator = LocalSpatialNavigator.current
        val scope = rememberCoroutineScope()
        var destination by remember { mutableIntStateOf(0) }

        fun openStage(markId: String? = null) {
            markId?.let(MarkFocus::request)
            if (StagePresence.active) return
            scope.launch {
                navigator.openStage(
                    id = MEMORY_STAGE_ID,
                    style = StageStyle.Mixed,
                    upperLimbRenderMode = UpperLimbRenderMode.Visible,
                )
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

    Column(modifier = Modifier.fillMaxSize()) {
        TitleBar(
            modifier = Modifier.fillMaxWidth(),
            titleAlignment = TitleAlignment.Center,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (destination == 0) "最近" else "设置",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (destination == 0) {
                                "${marks.size} 条印记，仅保存在本机"
                            } else {
                                "语音与显示即刻生效"
                            },
                            style = PicoTheme.typography.bodyMedium,
                            color = PicoTheme.colorScheme.labelSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (destination == 0) {
                        Button(
                            onClick = {
                                if (stageActive) {
                                    runCatching { navigator.closeWindowContainer(NOTEBOOK_WINDOW_ID) }
                                    scope.launch { navigator.closeStage() }
                                } else {
                                    onEnterStage()
                                }
                            },
                        ) {
                            Text(if (stageActive) "退出空间层" else "进入空间层")
                        }
                    }
                }
            },
        )
        if (destination == 0) {
            RecentPage(
                marks = marks,
                onOpenMark = onOpenMark,
                onEnterStage = onEnterStage,
            )
        } else {
            SettingsPage(settings = settings)
        }
    }
}

@Composable
private fun RecentPage(
    marks: List<Mark>,
    onOpenMark: (String) -> Unit,
    onEnterStage: () -> Unit,
) {
    if (marks.isEmpty()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "把下一步留在它发生的位置",
                style = PicoTheme.typography.titleLarge,
                color = PicoTheme.colorScheme.labelPrimary,
            )
            Text(
                text = "进入空间层后，看向真实表面并轻点留字，长按说话。",
                style = PicoTheme.typography.bodyLargeMultiline,
                color = PicoTheme.colorScheme.labelSecondary,
            )
            Button(onClick = onEnterStage) { Text("留下第一个印记") }
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(marks, key = { it.id }) { mark ->
            MarkRow(
                mark = mark,
                selected = MarkFocus.expandedMarkId == mark.id,
                onOpen = { onOpenMark(mark.id) },
                onToggleDone = { AppGraph.marks.update(mark.copy(done = !mark.done)) },
                onDelete = { AppGraph.marks.remove(mark.id) },
            )
        }
    }
}

@Composable
private fun MarkRow(
    mark: Mark,
    selected: Boolean,
    onOpen: () -> Unit,
    onToggleDone: () -> Unit,
    onDelete: () -> Unit,
) {
    ListItem(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        padding = PaddingValues(16.dp),
        colors = if (selected) {
            ListItemDefaults.listItemColors(
                backgroundColor = PicoTheme.colorScheme.fillSecondary,
            )
        } else {
            ListItemDefaults.listItemColors()
        },
        leadingContent = {
            Icon(
                imageVector = if (mark.kind == MarkKind.VOICE) {
                    PicoIcons.Filled.Microphone
                } else {
                    PicoIcons.Outlined.Article2
                },
                contentDescription = null,
            )
        },
        headlineContent = {
            Text(
                text = mark.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(
                text = buildString {
                    append(kindLabel(mark.kind))
                    append(" · ")
                    append(formatTime(mark.createdAt))
                    append(" · ")
                    append(if (mark.surfaceUuid != null) "已贴面" else "空中")
                    if (mark.done) append(" · 已完成")
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onToggleDone) {
                    Icon(
                        imageVector = PicoIcons.Outlined.Check,
                        contentDescription = if (mark.done) "恢复印记" else "完成印记",
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = PicoIcons.Outlined.Delete,
                        contentDescription = "删除印记",
                    )
                }
            }
        },
    )
}

@Composable
private fun SettingsPage(settings: com.qingning.impression.data.SettingsStore) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            SettingRow(
                title = "长按使用语音",
                description = if (settings.longPressVoice) {
                    "开启后，长按落点进入语音转文字"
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
        item {
            SettingRow(
                title = "语音记号显示为气泡",
                description = if (settings.voiceAsBubble) {
                    "开启后，先显示气泡，点开再读正文"
                } else {
                    "关闭后，语音记号直接显示正文"
                },
                leading = {
                    Icon(
                        painter = rememberAsyncImagePainter(
                            "file:///android_asset/icons/ic_bubbles_double.svg",
                        ),
                        contentDescription = null,
                    )
                },
                trailing = {
                    Switch(
                        checked = settings.voiceAsBubble,
                        onCheckedChange = settings::updateVoiceAsBubble,
                    )
                },
            )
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

private fun kindLabel(kind: MarkKind): String = when (kind) {
    MarkKind.TEXT -> "文字"
    MarkKind.VOICE -> "语音"
}

private fun formatTime(timestamp: Long): String =
    SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(timestamp))
