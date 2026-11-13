package com.qingning.impression.content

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Switch
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.platform.ability.UpperLimbRenderMode
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.StageStyle
import com.qingning.impression.AppGraph
import com.qingning.impression.data.AimMode
import com.qingning.impression.data.Mark
import com.qingning.impression.data.MarkKind
import com.qingning.impression.stage.MEMORY_STAGE_ID
import com.qingning.impression.stage.NOTEBOOK_WINDOW_ID
import com.qingning.impression.stage.StagePresence
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

private val Accent = Color(0xFFB45309)
private val Ink = Color(0xE6000000)
private val InkSecondary = Color(0x99000000)
private val InkTertiary = Color(0x66000000)
private val CardFill = Color(0x0D000000)
private val CardStroke = Color(0x14000000)

/** The shared-space window host of the one main panel. */
@Composable
fun NotebookPage() {
    PicoTheme {
        val navigator = LocalSpatialNavigator.current
        val scope = rememberCoroutineScope()
        NotebookPanel(
            onEnterStage = {
                scope.launch {
                    navigator.openStage(
                        id = MEMORY_STAGE_ID,
                        style = StageStyle.Mixed,
                        upperLimbRenderMode = UpperLimbRenderMode.Visible,
                    )
                }
            },
        )
    }
}

/**
 * The main panel. The same composable backs the shared window and the panel that B opens inside
 * the full-space Stage, so there is one list of traces in both spaces.
 */
@Composable
fun NotebookPanel(
    onEnterStage: (() -> Unit)? = null,
) {
    val marks by AppGraph.marks.marks.collectAsState()
    val settings = AppGraph.settings
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    val stageActive = StagePresence.active

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "最近",
                style = PicoTheme.typography.displaySmall,
                fontSize = 28.sp,
                color = Ink,
            )
            when {
                stageActive -> Text(
                    text = "回到印记册",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Accent,
                    modifier = Modifier
                        .clickable {
                            runCatching { navigator.closeWindowContainer(NOTEBOOK_WINDOW_ID) }
                            scope.launch { navigator.closeStage() }
                        }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                )

                onEnterStage != null -> Button(
                    onClick = onEnterStage,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Accent,
                        contentColor = Color.White,
                    ),
                ) {
                    Text(text = "进入空间层", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            TabLabel("印记  ${marks.size}", selected = tab == 0) { tab = 0 }
            TabLabel("设置", selected = tab == 1) { tab = 1 }
        }

        Spacer(Modifier.height(10.dp))

        if (tab == 0) {
            MarkList(
                marks = marks,
                onToggleDone = { mark -> AppGraph.marks.update(mark.copy(done = !mark.done)) },
                onDelete = { mark -> AppGraph.marks.remove(mark.id) },
                onCreate = onEnterStage,
            )
        } else {
            SettingsPanel(
                longPressVoice = settings.longPressVoice,
                onLongPressVoiceChange = settings::updateLongPressVoice,
                voiceAsBubble = settings.voiceAsBubble,
                onVoiceAsBubbleChange = settings::updateVoiceAsBubble,
                aimMode = settings.aimMode,
                onAimModeChange = settings::updateAimMode,
            )
        }
    }
}

@Composable
private fun TabLabel(label: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Ink else InkTertiary,
        )
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .width(18.dp)
                .height(2.dp)
                .background(if (selected) Accent else Color.Transparent, RoundedCornerShape(1.dp)),
        )
    }
}

@Composable
private fun MarkList(
    marks: List<Mark>,
    onToggleDone: (Mark) -> Unit,
    onDelete: (Mark) -> Unit,
    onCreate: (() -> Unit)?,
) {
    if (marks.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CardFill, RoundedCornerShape(16.dp))
                .border(1.dp, CardStroke, RoundedCornerShape(16.dp))
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "还没有印记",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Ink,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "进入空间层后，看向哪里就点哪里。\n轻点留字，长按说话。",
                    fontSize = 13.sp,
                    color = InkSecondary,
                    lineHeight = 20.sp,
                )
                if (onCreate != null) {
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onCreate,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Accent,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text(text = "留下第一个印记", fontSize = 13.sp)
                    }
                }
            }
        }
        return
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(marks, key = { it.id }) { mark ->
            MarkRow(mark = mark, onToggleDone = onToggleDone, onDelete = onDelete)
        }
    }
}

@Composable
private fun MarkRow(mark: Mark, onToggleDone: (Mark) -> Unit, onDelete: (Mark) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardFill, RoundedCornerShape(12.dp))
            .border(1.dp, CardStroke, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(if (mark.done) Color(0xFF9CA3AF) else Accent, CircleShape),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = mark.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (mark.done) InkTertiary else Ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 20.sp,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = "${kindLabel(mark.kind)} · ${formatTime(mark.createdAt)} · ${if (mark.surfaceUuid != null) "已贴面" else "空中"}",
                fontSize = 10.sp,
                color = InkTertiary,
            )
        }
        Spacer(Modifier.width(10.dp))
        ActionChip(text = if (mark.done) "恢复" else "完成") { onToggleDone(mark) }
        Spacer(Modifier.width(6.dp))
        ActionChip(text = "删除", danger = true) { onDelete(mark) }
    }
}

@Composable
private fun ActionChip(text: String, danger: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(if (danger) Color(0x0DFF3B30) else Color(0x0D000000), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            color = if (danger) Color(0xFFC62828) else InkSecondary,
        )
    }
}

@Composable
private fun SettingsPanel(
    longPressVoice: Boolean,
    onLongPressVoiceChange: (Boolean) -> Unit,
    voiceAsBubble: Boolean,
    onVoiceAsBubbleChange: (Boolean) -> Unit,
    aimMode: AimMode,
    onAimModeChange: (AimMode) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingCard(
            title = "瞄准方式",
            description =
                if (aimMode == AimMode.HAND) {
                    "手部射线将在后续版本提供，当前仍按注视落点。"
                } else {
                    "视线指向，捏合或扳机提交。"
                },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ModeChip("注视", aimMode == AimMode.GAZE) { onAimModeChange(AimMode.GAZE) }
                ModeChip("手部射线", aimMode == AimMode.HAND) { onAimModeChange(AimMode.HAND) }
            }
        }
        SettingCard(
            title = "长按使用语音",
            description = "开启后，长按落点进入语音转文字；关闭后，长按与轻点都会打开键盘。",
        ) {
            Switch(checked = longPressVoice, onCheckedChange = onLongPressVoiceChange)
        }
        SettingCard(
            title = "语音记号显示为气泡",
            description = "开启后，语音记号以气泡呈现，点开才显示文字。",
        ) {
            Switch(checked = voiceAsBubble, onCheckedChange = onVoiceAsBubbleChange)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(CardFill, RoundedCornerShape(12.dp))
                .border(1.dp, CardStroke, RoundedCornerShape(12.dp))
                .padding(14.dp),
        ) {
            Column {
                Text(text = "关于", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "印记把「下一步」留在它发生的位置。所有印记只保存在本机。",
                    fontSize = 11.sp,
                    color = InkSecondary,
                    lineHeight = 17.sp,
                )
            }
        }
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(
                if (selected) Accent.copy(alpha = 0.14f) else Color(0x0D000000),
                RoundedCornerShape(8.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Accent else InkSecondary,
        )
    }
}

@Composable
private fun SettingCard(title: String, description: String, trailing: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardFill, RoundedCornerShape(12.dp))
            .border(1.dp, CardStroke, RoundedCornerShape(12.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Spacer(Modifier.height(3.dp))
            Text(text = description, fontSize = 11.sp, color = InkSecondary, lineHeight = 16.sp)
        }
        trailing()
    }
}

private fun kindLabel(kind: MarkKind): String = when (kind) {
    MarkKind.TEXT -> "文字"
    MarkKind.VOICE -> "语音"
}

private fun formatTime(timestamp: Long): String =
    SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(timestamp))
