package com.qingning.impression.content

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.IconButton
import com.pico.spatial.ui.design.IconButtonDefaults
import com.pico.spatial.ui.design.ListItem
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.SideNavigation
import com.pico.spatial.ui.design.SideNavigationItem
import com.pico.spatial.ui.design.Switch
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TitleAlignment
import com.pico.spatial.ui.design.TitleBar
import com.pico.spatial.ui.design.icons.PicoIcons
import com.pico.spatial.ui.design.icons.filled.Microphone
import com.pico.spatial.ui.design.icons.outlined.ArrowLeft
import com.pico.spatial.ui.design.icons.outlined.ArrowRight
import com.pico.spatial.ui.design.icons.outlined.Article2
import com.pico.spatial.ui.design.icons.outlined.Bell
import com.pico.spatial.ui.design.icons.outlined.Book
import com.pico.spatial.ui.design.icons.outlined.Check
import com.pico.spatial.ui.design.icons.outlined.Edit
import com.pico.spatial.ui.design.icons.outlined.Eye
import com.pico.spatial.ui.design.icons.outlined.Info
import com.pico.spatial.ui.design.windows.Sheet
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.foundation.vibrant.Vibrant
import com.pico.spatial.ui.foundation.vibrant.withVibrant
import com.pico.spatial.ui.graphics.Vibrant
import com.qingning.impression.AppGraph
import com.qingning.impression.R
import com.qingning.impression.data.DEFAULT_LOCATE_SOUND
import com.qingning.impression.data.LocateSound
import com.qingning.impression.data.SettingsStore
import com.qingning.impression.platform.hasAudioPermission
import com.qingning.impression.platform.requestAudioPermission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class SettingsSection(@StringRes val labelRes: Int) {
    MARKS(R.string.settings_section_marks),
    APPEARANCE(R.string.settings_section_appearance),
    ABOUT(R.string.settings_section_about),
    LICENSES(R.string.settings_section_licenses),
    FEEDBACK(R.string.settings_section_feedback),
}

@Composable
internal fun SettingsPage(
    settings: SettingsStore,
    onReplayCoachmark: () -> Unit,
) {
    val section = NotebookSessionState.settingsSection
    var showPrivacy by remember { mutableStateOf(false) }
    Row(modifier = Modifier.fillMaxSize()) {
        SideNavigation(
            modifier = Modifier.width(248.dp).fillMaxHeight().clip(RectangleShape),
            header = {
                Box(modifier = Modifier.padding(start = 8.dp, top = 32.dp, bottom = 24.dp)) {
                    Text(
                        stringResource(R.string.tab_settings),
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
                                            painter = painterResource(R.drawable.ic_pin),
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        SettingsSection.APPEARANCE -> Icon(
                                            painter = painterResource(R.drawable.ic_palette),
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
                                    .clickable {
                                        NotebookSessionState.settingsSection = item
                                        NotebookSessionState.marksSubPage = MarksSubPage.ROOT
                                    },
                            ) {
                                Text(stringResource(item.labelRes), maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
        val inLocateSoundSubPage =
            section == SettingsSection.MARKS && NotebookSessionState.marksSubPage == MarksSubPage.LOCATE_SOUND
        Column(
            modifier = Modifier.weight(1f).fillMaxHeight()
                .background(Color.Vibrant.withVibrant(Vibrant.Light)),
        ) {
            TitleBar(
                modifier = Modifier.fillMaxWidth(),
                titleAlignment = TitleAlignment.CenterInBar,
                leadingActions = if (inLocateSoundSubPage) {
                    {
                        IconButton(
                            onClick = { NotebookSessionState.marksSubPage = MarksSubPage.ROOT },
                            size = IconButtonDefaults.Small,
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = Color.Transparent,
                                contentColor = PicoTheme.colorScheme.labelPrimary,
                            ),
                        ) {
                            Icon(
                                imageVector = PicoIcons.Outlined.ArrowLeft,
                                contentDescription = stringResource(R.string.action_back),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else {
                    null
                },
                title = {
                    Text(
                        text = stringResource(
                            if (inLocateSoundSubPage) R.string.settings_locate_sound_title
                            else section.labelRes,
                        ),
                        style = PicoTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = PicoTheme.colorScheme.labelPrimary,
                        maxLines = 1,
                    )
                },
            )
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (section) {
                    SettingsSection.MARKS -> if (inLocateSoundSubPage) {
                        LocateSoundSubPage(settings)
                    } else {
                        MarksSettingsPage(
                            settings = settings,
                            onOpenLocateSound = {
                                NotebookSessionState.marksSubPage = MarksSubPage.LOCATE_SOUND
                            },
                        )
                    }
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
            title = { Text(stringResource(R.string.privacy_sheet_title)) },
        ) {
            PrivacyContent()
        }
    }
}

@Composable
private fun MarksSettingsPage(
    settings: SettingsStore,
    onOpenLocateSound: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var micDenied by remember { mutableStateOf(false) }
    var hasMic by remember { mutableStateOf(context.hasAudioPermission()) }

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
                title = stringResource(R.string.settings_voice_title),
                description = when {
                    micDenied -> stringResource(R.string.settings_voice_desc_denied)
                    settings.longPressVoice && !hasMic -> stringResource(R.string.settings_voice_desc_need_mic)
                    settings.longPressVoice -> stringResource(R.string.settings_voice_desc_network)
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
                                context.requestAudioPermission { granted ->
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
                title = stringResource(R.string.settings_auto_hide_title),
                description = stringResource(R.string.settings_auto_hide_desc),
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
        item {
            SettingRow(
                title = stringResource(R.string.settings_gaze_bloom_title),
                description = stringResource(R.string.settings_gaze_bloom_desc),
                leading = {
                    Icon(
                        imageVector = PicoIcons.Outlined.Eye,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                trailing = {
                    Switch(
                        checked = settings.gazeBloomEnabled,
                        onCheckedChange = { settings.updateGazeBloomEnabled(it) },
                    )
                },
            )
        }
        item {
            SettingRow(
                title = stringResource(R.string.settings_locate_sound_title),
                description = stringResource(R.string.settings_locate_sound_desc),
                leading = {
                    Icon(
                        imageVector = PicoIcons.Outlined.Bell,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                trailing = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(settings.locateSound.labelRes()),
                            style = PicoTheme.typography.bodyMedium,
                            color = PicoTheme.colorScheme.labelSecondary,
                            maxLines = 1,
                        )
                        Icon(
                            imageVector = PicoIcons.Outlined.ArrowRight,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = PicoTheme.colorScheme.labelTertiary,
                        )
                    }
                },
                onClick = onOpenLocateSound,
            )
        }
    }
}

@Composable
private fun LocateSoundSubPage(settings: SettingsStore) {
    val context = LocalContext.current
    val previewPlayer = remember { mutableStateOf<MediaPlayer?>(null) }

    fun stopPreview() {
        previewPlayer.value?.let { player ->
            runCatching { player.stop() }
            runCatching { player.release() }
        }
        previewPlayer.value = null
    }

    fun playPreview(sound: LocateSound) {
        stopPreview()
        val assetFileName = sound.assetFileName ?: return
        var player: MediaPlayer? = null
        runCatching {
            context.assets.openFd("audio/$assetFileName").use { afd ->
                val created = MediaPlayer()
                player = created
                created.apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    setOnCompletionListener { mp ->
                        runCatching { mp.release() }
                        if (previewPlayer.value === mp) previewPlayer.value = null
                    }
                    setOnErrorListener { mp, _, _ ->
                        runCatching { mp.release() }
                        if (previewPlayer.value === mp) previewPlayer.value = null
                        true
                    }
                    prepare()
                    start()
                }
                previewPlayer.value = created
            }
        }.onFailure {
            runCatching { player?.release() }
            if (previewPlayer.value === player) previewPlayer.value = null
        }
    }

    DisposableEffect(Unit) {
        onDispose { stopPreview() }
    }

    val chimeSounds = remember { LocateSound.entries.filter { it != LocateSound.NONE } }
    val groupTopShape = RoundedCornerShape(
        topStart = 16.dp, topEnd = 16.dp, bottomStart = 0.dp, bottomEnd = 0.dp,
    )
    val groupMidShape = RoundedCornerShape(0.dp)
    val groupBottomShape = RoundedCornerShape(
        topStart = 0.dp, topEnd = 0.dp, bottomStart = 16.dp, bottomEnd = 16.dp,
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column(modifier = Modifier.fillMaxWidth()) {
                LocateSoundOptionRow(
                    label = stringResource(LocateSound.NONE.labelRes()),
                    selected = settings.locateSound == LocateSound.NONE,
                    shape = groupTopShape,
                    onClick = {
                        settings.updateLocateSound(LocateSound.NONE)
                        stopPreview()
                    },
                )
                Spacer(Modifier.height(2.dp))
                chimeSounds.forEachIndexed { index, sound ->
                    val baseLabel = stringResource(sound.labelRes())
                    val label = if (sound == DEFAULT_LOCATE_SOUND) {
                        stringResource(R.string.locate_sound_default_format, baseLabel)
                    } else {
                        baseLabel
                    }
                    LocateSoundOptionRow(
                        label = label,
                        selected = settings.locateSound == sound,
                        shape = if (index == chimeSounds.lastIndex) groupBottomShape else groupMidShape,
                        onClick = {
                            settings.updateLocateSound(sound)
                            playPreview(sound)
                        },
                    )
                    if (index < chimeSounds.lastIndex) {
                        Spacer(Modifier.height(1.dp))
                    }
                }
            }
        }
        item {
            Text(
                text = stringResource(R.string.settings_locate_sound_footer),
                style = PicoTheme.typography.bodySmall,
                color = PicoTheme.colorScheme.labelTertiary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun LocateSoundOptionRow(
    label: String,
    selected: Boolean,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .spatialHoverEffect()
            .background(PicoTheme.colorScheme.fillLight)
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.width(36.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (selected) {
                Icon(
                    imageVector = PicoIcons.Outlined.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = PicoTheme.colorScheme.interaction,
                )
            }
        }
        Text(
            text = label,
            style = PicoTheme.typography.bodyLarge,
            color = PicoTheme.colorScheme.labelPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private sealed interface FeedbackStatus {
    data class Exported(val path: String) : FeedbackStatus
    data object ExportFailed : FeedbackStatus
    data class Copied(val count: Int) : FeedbackStatus
    data object Cleared : FeedbackStatus
}

private const val DIAGNOSTICS_PREVIEW_LIMIT = 20

@Composable
private fun FeedbackDiagnosticsPage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboardLabel = stringResource(R.string.feedback_clipboard_label)
    var logs by remember { mutableStateOf(AppGraph.diagnostics.snapshot(DIAGNOSTICS_PREVIEW_LIMIT)) }
    var status by remember { mutableStateOf<FeedbackStatus?>(null) }
    var exporting by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 32.dp, end = 32.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        DocumentBody(stringResource(R.string.feedback_intro))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    if (exporting) return@Button
                    exporting = true
                    scope.launch {
                        val file = try {
                            withContext(Dispatchers.IO) {
                                AppGraph.diagnostics.exportToFile(context)
                            }
                        } finally {
                            exporting = false
                        }
                        logs = AppGraph.diagnostics.snapshot(DIAGNOSTICS_PREVIEW_LIMIT)
                        status = if (file != null) {
                            FeedbackStatus.Exported(file.absolutePath)
                        } else {
                            FeedbackStatus.ExportFailed
                        }
                    }
                },
                enabled = !exporting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = PicoTheme.colorScheme.interaction,
                    contentColor = PicoTheme.colorScheme.labelPrimaryLight,
                ),
            ) { Text(stringResource(R.string.feedback_export_button)) }
            Button(
                onClick = {
                    val all = AppGraph.diagnostics.snapshot()
                    logs = all.takeLast(DIAGNOSTICS_PREVIEW_LIMIT)
                    val report = AppGraph.diagnostics.formatReport(context, all)
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText(clipboardLabel, report))
                        status = FeedbackStatus.Copied(all.size)
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = PicoTheme.colorScheme.fillTertiary,
                    contentColor = PicoTheme.colorScheme.labelPrimary,
                ),
            ) { Text(stringResource(R.string.feedback_copy_button)) }
            Button(
                onClick = {
                    AppGraph.diagnostics.clear()
                    logs = emptyList()
                    status = FeedbackStatus.Cleared
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = PicoTheme.colorScheme.fillTertiary,
                    contentColor = PicoTheme.colorScheme.labelPrimary,
                ),
            ) { Text(stringResource(R.string.feedback_clear_button)) }
        }
        status?.let { currentStatus ->
            val msg = when (currentStatus) {
                is FeedbackStatus.Exported -> stringResource(R.string.feedback_exported_to, currentStatus.path)
                FeedbackStatus.ExportFailed -> stringResource(R.string.feedback_export_failed)
                is FeedbackStatus.Copied -> pluralStringResource(
                    R.plurals.feedback_copied,
                    currentStatus.count,
                    currentStatus.count,
                )
                FeedbackStatus.Cleared -> stringResource(R.string.feedback_cleared)
            }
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
                text = pluralStringResource(R.plurals.feedback_recent_events, logs.size, logs.size),
                style = PicoTheme.typography.labelLarge,
                color = PicoTheme.colorScheme.labelSecondary,
            )
            if (logs.isEmpty()) {
                Text(
                    text = stringResource(R.string.feedback_empty_events),
                    style = PicoTheme.typography.bodyMedium,
                    color = PicoTheme.colorScheme.labelTertiary,
                )
            } else {
                logs.asReversed().forEach { line ->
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
private fun SettingRow(
    title: String,
    description: String? = null,
    leading: (@Composable BoxScope.() -> Unit)? = null,
    trailing: (@Composable BoxScope.() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    ListItem(
        modifier = Modifier.fillMaxWidth().let { base ->
            if (onClick != null) base.clickable(onClick = onClick) else base
        },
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

@StringRes
private fun LocateSound.labelRes(): Int = when (this) {
    LocateSound.NONE -> R.string.locate_sound_none
    LocateSound.WARM -> R.string.locate_sound_warm
    LocateSound.ECHO -> R.string.locate_sound_echo
    LocateSound.BELL -> R.string.locate_sound_bell
    LocateSound.RISE -> R.string.locate_sound_rise
}
