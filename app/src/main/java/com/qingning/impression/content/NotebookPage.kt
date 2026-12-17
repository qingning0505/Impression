package com.qingning.impression.content

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.icons.PicoIcons
import com.pico.spatial.ui.design.icons.outlined.Article2
import com.pico.spatial.ui.design.icons.outlined.Ellipsis
import com.pico.spatial.ui.design.windows.AlertDialog
import com.pico.spatial.ui.design.windows.CoachmarkBox
import com.pico.spatial.ui.design.windows.CoachmarkDefaults
import com.pico.spatial.ui.design.windows.CoachmarkDirection
import com.pico.spatial.ui.design.windows.Sheet
import com.pico.spatial.ui.design.windows.SimpleCoachmark
import com.pico.spatial.ui.design.windows.TabBar
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.ViewPoint
import com.pico.spatial.ui.platform.ability.UpperLimbRenderMode
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.OpenStageResult
import com.pico.spatial.ui.platform.containers.StageStyle
import com.qingning.impression.AppGraph
import com.qingning.impression.R
import com.qingning.impression.platform.hasStagePermissions
import com.qingning.impression.platform.requestStagePermissions
import com.qingning.impression.stage.MEMORY_STAGE_ID
import com.qingning.impression.stage.MainPanelState
import com.qingning.impression.stage.MarkFocus
import com.qingning.impression.stage.StagePresence
import com.qingning.impression.stage.WorldAnchorTracker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class MarksSubPage { ROOT, LOCATE_SOUND }

/**
 * Keeps the active Notebook tab and Settings sub-section in process memory so recalling the
 * window (close + reopen near the user's new head pose) restores the exact screen seamlessly.
 */
internal object NotebookSessionState {
    var destination by mutableIntStateOf(0)
    var settingsSection by mutableStateOf(SettingsSection.MARKS)
    var marksSubPage by mutableStateOf(MarksSubPage.ROOT)

    internal fun resetForTest() {
        destination = 0
        settingsSection = SettingsSection.MARKS
        marksSubPage = MarksSubPage.ROOT
    }
}

internal val COACHMARK_TIPS = listOf(
    R.string.coachmark_tip_1_title to R.string.coachmark_tip_1_body,
    R.string.coachmark_tip_2_title to R.string.coachmark_tip_2_body,
    R.string.coachmark_tip_3_title to R.string.coachmark_tip_3_body,
)

/** The shared-space window host of the one main panel (wrapped in ImpressionTheme by Main.kt). */
@Composable
fun NotebookPage() {
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val destination = NotebookSessionState.destination
    var showPermissionNotice by remember { mutableStateOf(false) }
    var showPermissionDenied by remember { mutableStateOf(false) }
    var pendingMarkId by remember { mutableStateOf<String?>(null) }
    var showPrivacySheet by remember { mutableStateOf(false) }
    var openingStage by remember { mutableStateOf(false) }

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
                val openResult = runCatching {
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
                }.getOrNull()
                if (openResult != null && openResult !is OpenStageResult.Allowed) {
                    markId?.let(MarkFocus::clear)
                    MainPanelState.consumeAutoHideOnStageEnter()
                    val reason = when (openResult) {
                        is OpenStageResult.Error -> "code=${openResult.code} ${openResult.reason}"
                        OpenStageResult.NotAllowed -> "not-allowed"
                        OpenStageResult.Allowed -> "allowed"
                    }
                    AppGraph.diagnostics.record("Stage", "openStage rejected=$reason")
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
                                val requested = context.requestStagePermissions { granted ->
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

    var confirmClear by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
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
                                scope.launch {
                                    if (PinnedWindowsState.pinnedMarkIds.isNotEmpty()) {
                                        runCatching { navigator.restoreWindowContainer(PINNED_MARK_WINDOW_ID) }
                                    }
                                    runCatching { navigator.closeStage() }
                                }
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
