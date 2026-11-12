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
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.ability.UpperLimbRenderMode
import com.pico.spatial.ui.platform.containers.StageStyle
import com.qingning.impression.AppGraph
import com.qingning.impression.data.Mark
import com.qingning.impression.data.MarkKind
import com.qingning.impression.stage.MEMORY_STAGE_ID
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Accent = Color(0xFFB45309)
private val Ink = Color(0xE6000000)
private val InkSecondary = Color(0x99000000)
private val InkTertiary = Color(0x66000000)
private val CardFill = Color(0x0D000000)
private val CardStroke = Color(0x14000000)

@Composable
fun NotebookPage() {
    val marks by AppGraph.marks.marks.collectAsState()
    val settings = AppGraph.settings
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 24.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "印记",
                    style = PicoTheme.typography.displaySmall,
                    fontSize = 30.sp,
                    color = Ink,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "空间记住你做到哪",
                    style = PicoTheme.typography.bodyLarge,
                    fontSize = 14.sp,
                    color = InkSecondary,
                )
            }
            Button(
                onClick = {
                    scope.launch {
                        navigator.openStage(
                            id = MEMORY_STAGE_ID,
                            style = StageStyle.Mixed,
                            upperLimbRenderMode = UpperLimbRenderMode.Visible,
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White),
            ) {
                Text(text = "进入空间层", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(Modifier.height(20.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            TabLabel("印记  ${marks.size}", selected = tab == 0) { tab = 0 }
            TabLabel("设置", selected = tab == 1) { tab = 1 }
        }

        Spacer(Modifier.height(12.dp))

        if (tab == 0) {
            MarkList(
                marks = marks,
                onToggleDone = { mark -> AppGraph.marks.update(mark.copy(done = !mark.done)) },
                onDelete = { mark -> AppGraph.marks.remove(mark.id) },
                onCreate = {
                    scope.launch {
                        navigator.openStage(
                            id = MEMORY_STAGE_ID,
                            style = StageStyle.Mixed,
                            upperLimbRenderMode = UpperLimbRenderMode.Visible,
                        )
                    }
                },
            )
        } else {
            SettingsPanel(
                longPressVoice = settings.longPressVoice,
                onLongPressVoiceChange = settings::updateLongPressVoice,
                voiceAsBubble = settings.voiceAsBubble,
                onVoiceAsBubbleChange = settings::updateVoiceAsBubble,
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
            fontSize = 14.sp,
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
    onCreate: () -> Unit,
) {
    if (marks.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CardFill, RoundedCornerShape(18.dp))
                .border(1.dp, CardStroke, RoundedCornerShape(18.dp))
                .padding(28.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "还没有印记",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Ink,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "进入空间层，看向一面墙或桌面。\n轻点留下文字，长按说出下一步。",
                    fontSize = 14.sp,
                    color = InkSecondary,
                    lineHeight = 22.sp,
                )
                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = onCreate,
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White),
                ) {
                    Text(text = "留下第一个印记", fontSize = 14.sp)
                }
            }
        }
        return
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
            .background(CardFill, RoundedCornerShape(14.dp))
            .border(1.dp, CardStroke, RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .background(if (mark.done) Color(0xFF9CA3AF) else Accent, CircleShape),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = mark.text,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = if (mark.done) InkTertiary else Ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 21.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${kindLabel(mark.kind)} · ${formatTime(mark.createdAt)} · ${if (mark.surfaceUuid != null) "已贴面" else "空间坐标"}",
                fontSize = 11.sp,
                color = InkTertiary,
            )
        }
        Spacer(Modifier.width(12.dp))
        ActionChip(text = if (mark.done) "恢复" else "完成") { onToggleDone(mark) }
        Spacer(Modifier.width(8.dp))
        ActionChip(text = "删除", danger = true) { onDelete(mark) }
    }
}

@Composable
private fun ActionChip(text: String, danger: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(if (danger) Color(0x0DFF3B30) else Color(0x0D000000), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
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
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SettingCard(
            title = "长按使用语音",
            description = "开启后，长按平面进入语音转文字；关闭后，长按与轻点都会打开键盘。",
        ) {
            Switch(checked = longPressVoice, onCheckedChange = onLongPressVoiceChange)
        }
        SettingCard(
            title = "语音记号显示为气泡",
            description = "开启后，语音记号以语音气泡呈现，点开才显示文字；关闭后直接显示文字。",
        ) {
            Switch(checked = voiceAsBubble, onCheckedChange = onVoiceAsBubbleChange)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(CardFill, RoundedCornerShape(14.dp))
                .border(1.dp, CardStroke, RoundedCornerShape(14.dp))
                .padding(16.dp),
        ) {
            Column {
                Text(text = "关于", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "印记把「下一步」留在它发生的位置。走近时它会重新浮现，完成后再也不会打扰你。所有印记只保存在本机。",
                    fontSize = 12.sp,
                    color = InkSecondary,
                    lineHeight = 19.sp,
                )
            }
        }
    }
}

@Composable
private fun SettingCard(title: String, description: String, trailing: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardFill, RoundedCornerShape(14.dp))
            .border(1.dp, CardStroke, RoundedCornerShape(14.dp))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
            Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Spacer(Modifier.height(4.dp))
            Text(text = description, fontSize = 12.sp, color = InkSecondary, lineHeight = 18.sp)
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
