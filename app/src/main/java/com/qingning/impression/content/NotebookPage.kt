package com.qingning.impression.content

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.annotation.StringRes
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.IconButton
import com.pico.spatial.ui.design.IconButtonDefaults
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
import com.pico.spatial.ui.design.icons.outlined.ArrowLeft
import com.pico.spatial.ui.design.icons.outlined.ArrowRight
import com.pico.spatial.ui.design.icons.outlined.Article2
import com.pico.spatial.ui.design.icons.outlined.Bell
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
import com.qingning.impression.R
import com.qingning.impression.data.DEFAULT_LOCATE_SOUND
import com.qingning.impression.data.LocateSound
import com.qingning.impression.data.Mark
import com.qingning.impression.data.MarkRemoveResult
import com.qingning.impression.data.MARK_CHARS_PER_LINE_OPTIONS
import com.qingning.impression.data.PanelMaterialStyle
import com.qingning.impression.stage.MEMORY_STAGE_ID
import com.qingning.impression.stage.MainPanelState
import com.qingning.impression.stage.MarkFocus
import com.qingning.impression.stage.StagePresence
import com.qingning.impression.stage.WorldAnchorTracker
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

internal enum class MarksSubPage { ROOT, LOCATE_SOUND }

/**
 * Keeps the active Notebook tab and Settings sub-section in process memory so recalling the
 * window (close + reopen near the user's new head pose) restores the exact screen seamlessly.
 */
internal object NotebookSessionState {
    var destination by mutableIntStateOf(0)
    var settingsSection by androidx.compose.runtime.mutableStateOf(SettingsSection.MARKS)
    var marksSubPage by androidx.compose.runtime.mutableStateOf(MarksSubPage.ROOT)

    internal fun resetForTest() {
        destination = 0
        settingsSection = SettingsSection.MARKS
        marksSubPage = MarksSubPage.ROOT
    }
}

/** The shared-space window host of the one main panel. */
@Composable
fun NotebookPage() {
    ImpressionTheme {
        val navigator = LocalSpatialNavigator.current
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        val destination = NotebookSessionState.destination
        var showPermissionNotice by remember { androidx.compose.runtime.mutableStateOf(false) }
        var showPermissionDenied by remember { androidx.compose.runtime.mutableStateOf(false) }
        var pendingMarkId by remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
        var showPrivacySheet by remember { androidx.compose.runtime.mutableStateOf(false) }
        var openingStage by remember { androidx.compose.runtime.mutableStateOf(false) }

        fun launchStage(markId: String?) {
            val coldEntry = !StagePresence.active
            markId?.let { MarkFocus.requestLocate(it, coldEntry = coldEntry) }
            if (!coldEntry) {
                MainPanelState.applyVisible(false)
                return
            }
            if (openingStage) return
            openingStage = true
            // If user tapped a specific mark to locate it, request one-shot hide before Stage mounts.
            if (markId != null) {
                MainPanelState.requestAutoHideOnStageEnter()
            }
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
                        markId?.let(MarkFocus::clear)
                        MainPanelState.consumeAutoHideOnStageEnter()
                        AppGraph.diagnostics.record("Stage", "openStage error=${err.javaClass.simpleName}")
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
                onSelectDestination = { NotebookSessionState.destination = it },
                onEnterStage = { openStage() },
                onOpenMark = { openStage(it) },
            )
            NotebookTabs(selected = destination, onSelect = { NotebookSessionState.destination = it })
            if (showPermissionNotice) {
                AlertDialog(
                    onDismissRequest = {
                        showPermissionNotice = false
                        pendingMarkId = null
                    },
                    title = {
                        Text(
                            stringResource(R.string.permission_notice_title),
                            color = PicoTheme.colorScheme.labelPrimary,
                        )
                    },
                    content = {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                stringResource(R.string.permission_notice_body),
                                style = PicoTheme.typography.bodyMediumMultiline,
                            )
                            HyperlinkButton(label = stringResource(R.string.permission_notice_privacy_link)) {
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
                            ) { Text(stringResource(R.string.action_not_now)) }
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
                            ) { Text(stringResource(R.string.permission_notice_continue)) }
                        }
                    },
                )
            }
            if (showPermissionDenied) {
                AlertDialog(
                    onDismissRequest = { showPermissionDenied = false },
                    title = {
                        Text(
                            stringResource(R.string.permission_denied_title),
                            color = PicoTheme.colorScheme.labelPrimary,
                        )
                    },
                    content = {
                        Text(
                            stringResource(R.string.permission_denied_body),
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
                            ) { Text(stringResource(R.string.action_got_it)) }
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
                    title = { Text(stringResource(R.string.privacy_sheet_title)) },
                ) {
                    PrivacyContent()
                }
            }
        }
    }
}

@Composable
private fun NotebookTabs(selected: Int, onSelect: (Int) -> Unit) {
    val recentLabel = stringResource(R.string.tab_recent)
    val settingsLabel = stringResource(R.string.tab_settings)
    TabBar(followViewpoints = setOf(ViewPoint.Front, ViewPoint.Left)) {
        item(
            selected = selected == 0,
            onClick = { onSelect(0) },
            mainContent = {
                Icon(
                    imageVector = PicoIcons.Outlined.Article2,
                    contentDescription = recentLabel,
                )
            },
            supportContent = { Text(recentLabel) },
        )
        item(
            selected = selected == 1,
            onClick = { onSelect(1) },
            mainContent = {
                Icon(
                    imageVector = PicoIcons.Outlined.Ellipsis,
                    contentDescription = settingsLabel,
                )
            },
            supportContent = { Text(settingsLabel) },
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
                        text = stringResource(R.string.tab_recent),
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
                        Text(stringResource(R.string.action_clear_completed))
                    }
                }
                CoachmarkBox(
                    showCoachmark = coachmarkStep in COACHMARK_TIPS.indices,
                    direction = CoachmarkDirection.Below,
                    coachmark = {
                        val idx = coachmarkStep.coerceIn(0, COACHMARK_TIPS.lastIndex)
                        val isLast = idx == COACHMARK_TIPS.lastIndex
                        val tipTitle = stringResource(COACHMARK_TIPS[idx].first)
                        val tipBody = stringResource(COACHMARK_TIPS[idx].second)
                        SimpleCoachmark(
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = stringResource(
                                            R.string.coachmark_step_header,
                                            idx + 1,
                                            COACHMARK_TIPS.size,
                                            tipTitle,
                                        ),
                                        style = PicoTheme.typography.titleSmall,
                                        color = PicoTheme.colorScheme.labelPrimary,
                                    )
                                    Text(
                                        text = tipBody,
                                        style = PicoTheme.typography.bodyMediumMultiline,
                                        color = PicoTheme.colorScheme.labelSecondary,
                                    )
                                }
                            },
                            button = {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!isLast) {
                                        CoachmarkDefaults.CoachmarkButton(onClick = { dismissCoachmark() }) {
                                            Text(stringResource(R.string.action_skip))
                                        }
                                    }
                                    CoachmarkDefaults.CoachmarkButton(
                                        onClick = {
                                            if (isLast) dismissCoachmark() else coachmarkStep = idx + 1
                                        },
                                    ) {
                                        Text(
                                            stringResource(
                                                if (isLast) R.string.action_get_started else R.string.action_next,
                                            ),
                                        )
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
                            // Luminous aqua-blue primary CTA for crisp contrast and fresh energy.
                            ButtonDefaults.buttonColors(
                                containerColor = ImpressionPalette.AquaSplash,
                                contentColor = ImpressionPalette.GalaxyBlue,
                            )
                        },
                    ) {
                        Text(
                            stringResource(
                                if (stageActive) R.string.action_exit_space else R.string.action_enter_space,
                            ),
                        )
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
                    Text(
                        stringResource(R.string.clear_completed_title),
                        color = PicoTheme.colorScheme.labelPrimary,
                    )
                },
                content = {
                    Text(
                        pluralStringResource(R.plurals.clear_completed_body, summary.done, summary.done),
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
                        ) { Text(stringResource(R.string.action_cancel)) }
                        Button(
                            onClick = {
                                confirmClear = false
                                scope.launch {
                                    val removed = AppGraph.marks.removeCompleted()
                                    if (removed == null) {
                                        saveFailed = true
                                    } else {
                                        removed.mapNotNull { it.worldAnchorUuid }
                                            .forEach { WorldAnchorTracker.removePersistedAnchor(it) }
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PicoTheme.colorScheme.error,
                                contentColor = PicoTheme.colorScheme.labelPrimaryLight,
                            ),
                        ) { Text(stringResource(R.string.action_clear)) }
                    }
                },
            )
        }
        if (saveFailed) {
            AlertDialog(
                onDismissRequest = { saveFailed = false },
                title = {
                    Text(
                        stringResource(R.string.save_failed_title),
                        color = PicoTheme.colorScheme.labelPrimary,
                    )
                },
                content = {
                    Text(
                        stringResource(R.string.save_failed_body),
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
                        ) { Text(stringResource(R.string.action_got_it)) }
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
                    text = stringResource(R.string.recent_empty_title),
                    style = PicoTheme.typography.headlineSmall,
                    color = PicoTheme.colorScheme.labelPrimary,
                )
                Text(
                    text = stringResource(R.string.recent_empty_body),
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
                    Text(stringResource(R.string.recent_empty_show_guide))
                }
            }
        }
        return
    }
    val visibleMarks = sortRecentMarks(marks + leaving.values.filter { pending -> marks.none { it.id == pending.id } })
    val openMarks = visibleMarks.filterNot { it.done }
    val doneMarks = visibleMarks.filter { it.done }
    val openLabel = stringResource(R.string.recent_group_open)
    val doneLabel = stringResource(R.string.recent_group_done)
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(
            Triple("open", openLabel, openMarks),
            Triple("done", doneLabel, doneMarks),
        ).forEach { (keyId, label, group) ->
            if (group.isEmpty()) return@forEach
            item(key = "header-$keyId") {
                Text(
                    text = stringResource(R.string.recent_group_header, label, group.size),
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
                    if (mark.id in leaving) return@MarkRow
                    scope.launch {
                        var anchorToRelease: String? = null
                        val saved = AppGraph.marks.updateById(mark.id) { latest ->
                            anchorToRelease = if (!latest.done) latest.worldAnchorUuid else null
                            latest.withDone(!latest.done)
                        }
                        if (saved) {
                            if (anchorToRelease != null) {
                                WorldAnchorTracker.removePersistedAnchor(anchorToRelease)
                            }
                        } else if (AppGraph.marks.find(mark.id) != null) {
                            onSaveFailure()
                        }
                    }
                },
                onDelete = {
                    if (mark.id in leaving) return@MarkRow
                    leaving[mark.id] = mark
                    scope.launch {
                        when (val result = AppGraph.marks.remove(mark.id)) {
                            is MarkRemoveResult.Success -> {
                                result.removed?.worldAnchorUuid?.let {
                                    WorldAnchorTracker.removePersistedAnchor(it)
                                }
                                delay(220)
                                leaving.remove(mark.id)
                            }
                            MarkRemoveResult.Failed -> {
                                leaving.remove(mark.id)
                                onSaveFailure()
                            }
                        }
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
                painter = painterResource(R.drawable.ic_pin),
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
                text = markMeta(mark, rememberFormattedMarkTime(mark.createdAt)),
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
                            contentDescription = stringResource(R.string.mark_action_restore),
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
                            contentDescription = stringResource(R.string.mark_action_delete),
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
                            contentDescription = stringResource(R.string.mark_action_complete),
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
                            contentDescription = stringResource(R.string.mark_action_delete),
                        )
                    }
                }
            }
        },
    )
}

internal enum class SettingsSection(@StringRes val labelRes: Int) {
    MARKS(R.string.settings_section_marks),
    APPEARANCE(R.string.settings_section_appearance),
    ABOUT(R.string.settings_section_about),
    LICENSES(R.string.settings_section_licenses),
    FEEDBACK(R.string.settings_section_feedback),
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
    val section = NotebookSessionState.settingsSection
    var showPrivacy by remember { androidx.compose.runtime.mutableStateOf(false) }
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
private fun MarksSettingsPage(
    settings: com.qingning.impression.data.SettingsStore,
    onOpenLocateSound: () -> Unit,
) {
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
private fun LocateSoundSubPage(settings: com.qingning.impression.data.SettingsStore) {
    val context = LocalContext.current
    val previewPlayer = remember { androidx.compose.runtime.mutableStateOf<MediaPlayer?>(null) }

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
                    text = stringResource(R.string.appearance_preview_text),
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
                        painter = painterResource(R.drawable.ic_pin),
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                        tint = PicoTheme.colorScheme.labelSecondary,
                    )
                    Text(
                        text = stringResource(R.string.appearance_preview_time),
                        style = PicoTheme.typography.labelMedium,
                        color = PicoTheme.colorScheme.labelTertiary,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        val materialLabels = MATERIAL_SLIDER_ORDER.map { stringResource(it.labelRes()) }
        val fontSizeLabels = FONT_SIZE_STEPS.map { "$it" }
        val charsPerLineLabels = MARK_CHARS_PER_LINE_OPTIONS.map { chars ->
            stringResource(charsPerLineLabelRes(chars))
        }
        Column(modifier = Modifier.fillMaxWidth()) {
            SliderSettingSection(
                title = stringResource(R.string.appearance_panel_material),
                shape = groupTopShape,
            ) {
                LabeledSegmentSlider(
                    leading = {
                        Icon(
                            painter = painterResource(R.drawable.ic_layers),
                            contentDescription = stringResource(R.string.appearance_material_more_translucent),
                            modifier = Modifier.size(18.dp),
                            tint = PicoTheme.colorScheme.labelSecondary,
                        )
                    },
                    trailing = {
                        Icon(
                            painter = painterResource(R.drawable.ic_layers_fill),
                            contentDescription = stringResource(R.string.appearance_material_more_solid),
                            modifier = Modifier.size(18.dp),
                            tint = PicoTheme.colorScheme.labelSecondary,
                        )
                    },
                    slider = {
                        SegmentSlider(
                            initialStep = materialStep,
                            segmentCount = MATERIAL_SLIDER_ORDER.lastIndex,
                            onStepChange = { step ->
                                settings.updatePanelMaterial(MATERIAL_SLIDER_ORDER[step])
                            },
                            sliderSpec = SliderDefaults.Small,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                    labels = materialLabels,
                )
            }
            Spacer(Modifier.height(1.dp))
            SliderSettingSection(
                title = stringResource(R.string.appearance_font_size),
                shape = groupMidShape,
            ) {
                LabeledSegmentSlider(
                    leading = {
                        Text(
                            text = stringResource(R.string.appearance_font_small),
                            style = PicoTheme.typography.bodyMedium,
                            color = PicoTheme.colorScheme.labelSecondary,
                        )
                    },
                    trailing = {
                        Text(
                            text = stringResource(R.string.appearance_font_large),
                            style = PicoTheme.typography.bodyMedium,
                            color = PicoTheme.colorScheme.labelSecondary,
                        )
                    },
                    slider = {
                        SegmentSlider(
                            initialStep = fontStep,
                            segmentCount = FONT_SIZE_STEPS.lastIndex,
                            onStepChange = { step ->
                                settings.updateMarkFontSize(FONT_SIZE_STEPS[step])
                            },
                            sliderSpec = SliderDefaults.Small,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                    labels = fontSizeLabels,
                )
            }
            Spacer(Modifier.height(1.dp))
            SliderSettingSection(
                title = stringResource(R.string.appearance_chars_per_line),
                shape = groupBottomShape,
            ) {
                LabeledSegmentSlider(
                    leading = {
                        Text(
                            text = stringResource(R.string.appearance_chars_fewer),
                            style = PicoTheme.typography.bodyMedium,
                            color = PicoTheme.colorScheme.labelSecondary,
                        )
                    },
                    trailing = {
                        Text(
                            text = stringResource(R.string.appearance_chars_more),
                            style = PicoTheme.typography.bodyMedium,
                            color = PicoTheme.colorScheme.labelSecondary,
                        )
                    },
                    slider = {
                        SegmentSlider(
                            initialStep = charsStep,
                            segmentCount = MARK_CHARS_PER_LINE_OPTIONS.lastIndex,
                            onStepChange = { step ->
                                settings.updateMarkCharsPerLine(MARK_CHARS_PER_LINE_OPTIONS[step])
                            },
                            sliderSpec = SliderDefaults.Small,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                    labels = charsPerLineLabels,
                )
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

private sealed interface FeedbackStatus {
    data class Exported(val path: String) : FeedbackStatus
    data object ExportFailed : FeedbackStatus
    data class Copied(val count: Int) : FeedbackStatus
    data object Cleared : FeedbackStatus
}

@Composable
private fun FeedbackDiagnosticsPage() {
    val context = LocalContext.current
    val clipboardLabel = stringResource(R.string.feedback_clipboard_label)
    var logs by remember { androidx.compose.runtime.mutableStateOf(AppGraph.diagnostics.snapshot(80)) }
    var status by remember { androidx.compose.runtime.mutableStateOf<FeedbackStatus?>(null) }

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
                    val file = AppGraph.diagnostics.exportToFile(context)
                    logs = AppGraph.diagnostics.snapshot(80)
                    status = if (file != null) {
                        FeedbackStatus.Exported(file.absolutePath)
                    } else {
                        FeedbackStatus.ExportFailed
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = PicoTheme.colorScheme.interaction,
                    contentColor = PicoTheme.colorScheme.labelPrimaryLight,
                ),
            ) { Text(stringResource(R.string.feedback_export_button)) }
            Button(
                onClick = {
                    val all = AppGraph.diagnostics.snapshot()
                    logs = all.takeLast(80)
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

/**
 * Aligns [SegmentStepLabels] strictly beneath [slider]'s exact track width regardless of
 * localized leading/trailing label widths (e.g., "小"/"大" vs "Small"/"Large").
 */
@Composable
private fun LabeledSegmentSlider(
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
    slider: @Composable () -> Unit,
    labels: List<String>,
) {
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            Box { leading() }
            Box { trailing() }
            Box { slider() }
            SegmentStepLabels(labels = labels)
        },
    ) { measurables, constraints ->
        val gap = 10.dp.roundToPx()
        val labelGap = 2.dp.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val leadingPlaceable = measurables[0].measure(loose)
        val trailingPlaceable = measurables[1].measure(loose)
        val sliderWidth = (constraints.maxWidth - leadingPlaceable.width - trailingPlaceable.width - gap * 2)
            .coerceAtLeast(0)
        val sliderConstraints = constraints.copy(minWidth = sliderWidth, maxWidth = sliderWidth, minHeight = 0)
        val sliderPlaceable = measurables[2].measure(sliderConstraints)
        val labelsPlaceable = measurables[3].measure(sliderConstraints)
        val topHeight = maxOf(leadingPlaceable.height, sliderPlaceable.height, trailingPlaceable.height)
        val totalHeight = topHeight + labelGap + labelsPlaceable.height
        val sliderX = leadingPlaceable.width + gap
        layout(constraints.maxWidth, totalHeight) {
            leadingPlaceable.placeRelative(0, (topHeight - leadingPlaceable.height) / 2)
            sliderPlaceable.placeRelative(sliderX, (topHeight - sliderPlaceable.height) / 2)
            trailingPlaceable.placeRelative(
                sliderX + sliderWidth + gap,
                (topHeight - trailingPlaceable.height) / 2,
            )
            labelsPlaceable.placeRelative(sliderX, topHeight + labelGap)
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
            title = stringResource(R.string.app_name),
            subtitle = if (version.isNotEmpty()) stringResource(R.string.about_version, version) else "",
        )
        DocumentBody(stringResource(R.string.about_tagline))
        DocumentSection(stringResource(R.string.about_quick_start)) {
            USAGE_STEPS.forEachIndexed { index, stepRes ->
                UsageStep(index + 1, stringResource(stepRes))
            }
            HyperlinkButton(
                label = stringResource(R.string.about_replay_guide),
                onClick = onReplayCoachmark,
            )
        }
        DocumentSection(stringResource(R.string.about_privacy_section)) {
            DocumentBody(stringResource(R.string.about_privacy_summary))
            HyperlinkButton(
                label = stringResource(R.string.about_view_full_privacy),
                onClick = onPrivacy,
            )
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
    R.string.coachmark_tip_1_title to R.string.coachmark_tip_1_body,
    R.string.coachmark_tip_2_title to R.string.coachmark_tip_2_body,
    R.string.coachmark_tip_3_title to R.string.coachmark_tip_3_body,
)

internal val USAGE_STEPS = listOf(
    R.string.about_usage_step_1,
    R.string.about_usage_step_2,
    R.string.about_usage_step_3,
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
        DocumentBody(stringResource(R.string.privacy_intro))
        PRIVACY_SECTIONS.forEach { (titleRes, bodyRes) ->
            DocumentSection(stringResource(titleRes)) { DocumentBody(stringResource(bodyRes)) }
        }
    }
}

/** Kept in sync with docs/PRIVACY.md and docs/PRIVACY.zh-CN.md, the public copies of this statement. */
internal val PRIVACY_SECTIONS = listOf(
    R.string.privacy_sec_1_title to R.string.privacy_sec_1_body,
    R.string.privacy_sec_2_title to R.string.privacy_sec_2_body,
    R.string.privacy_sec_3_title to R.string.privacy_sec_3_body,
    R.string.privacy_sec_4_title to R.string.privacy_sec_4_body,
    R.string.privacy_sec_5_title to R.string.privacy_sec_5_body,
    R.string.privacy_sec_6_title to R.string.privacy_sec_6_body,
    R.string.privacy_sec_7_title to R.string.privacy_sec_7_body,
)

@Composable
private fun LicensesPage() {
    val context = LocalContext.current
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val noticesAsset = stringResource(R.string.open_source_notices_asset)
    val viewFullTextLabel = stringResource(R.string.licenses_view_full_text)
    val notices = remember(noticesAsset, viewFullTextLabel) {
        runCatching {
            context.assets.open(noticesAsset).bufferedReader().use { it.readText() }
        }.map { parseNotices(it, standaloneLinkLabel = viewFullTextLabel) }.getOrNull()
    }
    DocumentPage {
        DocumentHeader(
            title = stringResource(R.string.licenses_header_title),
            subtitle = stringResource(R.string.licenses_header_subtitle),
        )
        DocumentSection(stringResource(R.string.licenses_app_section_title)) {
            DocumentBody(stringResource(R.string.licenses_app_section_body))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                HyperlinkButton(label = stringResource(R.string.licenses_github_repo)) {
                    runCatching { uriHandler.openUri("https://github.com/qingning0505/Impression") }
                }
                HyperlinkButton(label = stringResource(R.string.licenses_apache_full_text)) {
                    runCatching { uriHandler.openUri("https://www.apache.org/licenses/LICENSE-2.0") }
                }
            }
        }
        DocumentSection(stringResource(R.string.licenses_third_party_section_title)) {
            if (notices == null) {
                DocumentBody(stringResource(R.string.licenses_load_failed))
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
 * its component name. A line shaped like `Label: https://…` becomes a tappable link.
 */
internal fun parseNotices(
    raw: String,
    standaloneLinkLabel: String = "View full text",
): Notices {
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
            // A lone "label: url" block, e.g. the full license text: the label is the heading.
            NoticeSection(single.groupValues[1].trim(), emptyList(), listOf(standaloneLinkLabel to single.groupValues[2]))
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
private fun charsPerLineLabelRes(chars: Int): Int = when (chars) {
    10 -> R.string.appearance_width_step_small
    12 -> R.string.appearance_width_step_medium
    else -> R.string.appearance_width_step_large
}

@StringRes
private fun LocateSound.labelRes(): Int = when (this) {
    LocateSound.NONE -> R.string.locate_sound_none
    LocateSound.WARM -> R.string.locate_sound_warm
    LocateSound.ECHO -> R.string.locate_sound_echo
    LocateSound.BELL -> R.string.locate_sound_bell
    LocateSound.RISE -> R.string.locate_sound_rise
    LocateSound.CLASSIC -> R.string.locate_sound_classic
}

@StringRes
private fun PanelMaterialStyle.labelRes(): Int = when (this) {
    PanelMaterialStyle.REGULAR -> R.string.appearance_material_regular
    PanelMaterialStyle.THIN -> R.string.appearance_material_thin
    PanelMaterialStyle.THICK -> R.string.appearance_material_thick
    PanelMaterialStyle.THICKEST -> R.string.appearance_material_thickest
}

internal enum class RecentSummaryKind { EMPTY, OPEN_ONLY, OPEN_AND_DONE }

/** Counts shown under the Recent title. */
internal data class RecentSummary(val open: Int, val done: Int) {
    fun kind(): RecentSummaryKind = when {
        open == 0 && done == 0 -> RecentSummaryKind.EMPTY
        done == 0 -> RecentSummaryKind.OPEN_ONLY
        else -> RecentSummaryKind.OPEN_AND_DONE
    }
}

@Composable
private fun RecentSummary.headline(): String = when (kind()) {
    RecentSummaryKind.EMPTY -> stringResource(R.string.recent_summary_empty)
    RecentSummaryKind.OPEN_ONLY -> stringResource(R.string.recent_summary_open_only, open)
    RecentSummaryKind.OPEN_AND_DONE -> stringResource(R.string.recent_summary_open_and_done, open, done)
}

internal fun recentSummary(marks: List<Mark>): RecentSummary = RecentSummary(
    open = marks.count { !it.done },
    done = marks.count { it.done },
)

/**
 * Secondary line of a list row. Notes are not classified by creation method, and placement is
 * already implied by the product, so the row only needs the time.
 */
internal fun markMeta(mark: Mark, time: String): String = time

internal fun formatMarkTime(
    timestamp: Long,
    pattern: String,
    locale: Locale = Locale.getDefault(),
): String = SimpleDateFormat(pattern, locale).format(Date(timestamp))

@Composable
internal fun rememberFormattedMarkTime(timestamp: Long): String {
    val pattern = stringResource(R.string.mark_time_format)
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    return remember(timestamp, pattern, locale) {
        formatMarkTime(timestamp, pattern, locale)
    }
}
