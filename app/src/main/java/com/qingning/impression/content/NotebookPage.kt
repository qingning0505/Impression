package com.qingning.impression.content

import android.os.Bundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.IconButton
import com.pico.spatial.ui.design.IconButtonDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.pico.spatial.ui.design.icons.PicoIcons
import com.pico.spatial.ui.design.icons.outlined.Article2
import com.pico.spatial.ui.design.icons.outlined.Ellipsis
import com.pico.spatial.ui.design.icons.outlined.Plus
import com.pico.spatial.ui.design.windows.AlertDialog
import com.pico.spatial.ui.design.windows.CoachmarkBox
import com.pico.spatial.ui.design.windows.CoachmarkDefaults
import com.pico.spatial.ui.design.windows.CoachmarkDirection
import com.pico.spatial.ui.design.windows.CoachmarkScope
import com.pico.spatial.ui.design.windows.RichCoachmark
import com.pico.spatial.ui.design.windows.Sheet
import com.pico.spatial.ui.design.windows.TabBar
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.ViewPoint
import com.pico.spatial.ui.platform.ability.UpperLimbRenderMode
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.OpenStageResult
import com.pico.spatial.ui.platform.containers.StageStyle
import com.qingning.impression.AppGraph
import com.qingning.impression.R
import com.qingning.impression.data.MAX_MARK_LENGTH
import com.qingning.impression.data.Mark
import com.qingning.impression.data.MarkKind
import com.qingning.impression.data.shouldAcceptMarkEdit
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
    var pendingPlaceMode by remember { mutableStateOf(false) }
    var showPrivacySheet by remember { mutableStateOf(false) }
    var openingStage by remember { mutableStateOf(false) }

    fun launchStage(markId: String?, placeMode: Boolean = false) {
        val coldEntry = !StagePresence.active
        if (coldEntry && openingStage) return
        if (markId != null) {
            if (placeMode) {
                MarkFocus.requestPlace(markId)
            } else {
                MarkFocus.requestLocate(markId, coldEntry = coldEntry)
            }
        } else if (coldEntry) {
            MarkFocus.clearAll()
        }
        if (!coldEntry) {
            MainPanelState.applyVisible(false)
            return
        }
        openingStage = true
        // If user tapped a specific mark to locate or place it, request one-shot hide before Stage mounts.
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

    fun openStage(markId: String? = null, placeMode: Boolean = false) {
        if (!context.hasStagePermissions()) {
            pendingMarkId = markId
            pendingPlaceMode = placeMode
            showPermissionNotice = true
        } else {
            launchStage(markId, placeMode = placeMode)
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
            onPlaceMark = { openStage(it, placeMode = true) },
        )
        NotebookTabs(selected = destination, onSelect = { NotebookSessionState.destination = it })
        if (showPermissionNotice) {
            AlertDialog(
                onDismissRequest = {
                    showPermissionNotice = false
                    pendingMarkId = null
                    pendingPlaceMode = false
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
                                pendingPlaceMode = false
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
                                val placeMode = pendingPlaceMode
                                pendingMarkId = null
                                pendingPlaceMode = false
                                val requested = context.requestStagePermissions { granted ->
                                    if (granted) launchStage(markId, placeMode = placeMode) else showPermissionDenied = true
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
    onPlaceMark: (String) -> Unit,
) {
    val marks by AppGraph.marks.marks.collectAsState()
    val settings = AppGraph.settings
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
    val stageActive = StagePresence.active

    var showCreateDialog by remember { mutableStateOf(false) }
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CoachmarkBox(
                        showCoachmark = coachmarkStep == 1 || coachmarkStep == 2 || (coachmarkStep == 0 && stageActive),
                        direction = CoachmarkDirection.Below,
                        coachmark = {
                            NotebookCoachmarkCard(
                                step = coachmarkStep,
                                onSkip = { dismissCoachmark() },
                                onNext = {
                                    if (coachmarkStep >= COACHMARK_TIPS.lastIndex) {
                                        dismissCoachmark()
                                    } else {
                                        coachmarkStep += 1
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
                                ButtonDefaults.buttonColors(
                                    containerColor = PicoTheme.colorScheme.fillTertiary,
                                    contentColor = PicoTheme.colorScheme.labelPrimary,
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
                    if (!stageActive) {
                        CoachmarkBox(
                            showCoachmark = coachmarkStep == 0,
                            direction = CoachmarkDirection.Below,
                            coachmark = {
                                NotebookCoachmarkCard(
                                    step = 0,
                                    onSkip = { dismissCoachmark() },
                                    onNext = { coachmarkStep = 1 },
                                )
                            },
                        ) {
                            IconButton(
                                onClick = {
                                    if (coachmarkStep >= 0) dismissCoachmark()
                                    showCreateDialog = true
                                },
                                colors = IconButtonDefaults.iconButtonColors(
                                    containerColor = ImpressionPalette.AquaSplash,
                                    contentColor = ImpressionPalette.GalaxyBlue,
                                ),
                            ) {
                                Icon(
                                    imageVector = PicoIcons.Outlined.Plus,
                                    contentDescription = stringResource(R.string.create_note_title),
                                )
                            }
                        }
                    }
                }
            }
            RecentPage(
                marks = marks,
                onOpenMark = onOpenMark,
                onPlaceMark = onPlaceMark,
                onShowCoachmark = { coachmarkStep = if (stageActive) 1 else 0 },
                onSaveFailure = { saveFailed = true },
            )
        }
        if (showCreateDialog) {
            CreateFloatingMarkDialog(
                onDismiss = { showCreateDialog = false },
                onSave = { text, pinNow ->
                    val mark = Mark.createFloating(text = text, kind = MarkKind.TEXT)
                    val saved = AppGraph.marks.add(mark)
                    if (saved) {
                        showCreateDialog = false
                        if (pinNow && !StagePresence.active) {
                            runCatching {
                                navigator.openWindowContainer(
                                    id = PINNED_MARK_WINDOW_ID,
                                    tag = mark.id,
                                    bundle = Bundle().apply { putString(EXTRA_PINNED_MARK_ID, mark.id) },
                                )
                            }
                        }
                        true
                    } else {
                        saveFailed = true
                        false
                    }
                },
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
                coachmarkStep = if (stageActive) 1 else 0
            },
        )
    }
}

@Composable
private fun CoachmarkScope.NotebookCoachmarkCard(
    step: Int,
    onSkip: () -> Unit,
    onNext: () -> Unit,
) {
    val idx = step.coerceIn(0, COACHMARK_TIPS.lastIndex)
    val isLast = idx == COACHMARK_TIPS.lastIndex
    val tipTitle = stringResource(COACHMARK_TIPS[idx].first)
    val tipBody = stringResource(COACHMARK_TIPS[idx].second)
    RichCoachmark(
        modifier = Modifier.width(340.dp),
        cornerSize = 16.dp,
        title = {
            Text(
                text = stringResource(
                    R.string.coachmark_step_header,
                    idx + 1,
                    COACHMARK_TIPS.size,
                    tipTitle,
                ),
                style = PicoTheme.typography.titleSmall,
                color = PicoTheme.colorScheme.labelPrimaryLight,
            )
        },
        content = {
            Text(
                text = tipBody,
                style = PicoTheme.typography.bodyMediumMultiline,
                color = PicoTheme.colorScheme.labelPrimaryLight.copy(alpha = 0.88f),
            )
        },
        buttons = {
            if (!isLast) {
                CoachmarkDefaults.CoachmarkButton(onClick = onSkip) {
                    Text(stringResource(R.string.action_skip))
                }
            }
            CoachmarkDefaults.CoachmarkButton(onClick = onNext) {
                Text(
                    stringResource(
                        if (isLast) R.string.action_get_started else R.string.action_next,
                    ),
                )
            }
        },
    )
}

/**
 * Shared-Space note composer: lets users jot down a text note and optionally open it as a calm
 * floating window beside their virtual monitor without leaving Shared Space.
 */
@Composable
private fun CreateFloatingMarkDialog(
    onDismiss: () -> Unit,
    onSave: suspend (text: String, pinNow: Boolean) -> Boolean,
) {
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }

    var draft by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(100)
        runCatching { focusRequester.requestFocus() }
    }

    fun submit(pinNow: Boolean) {
        val trimmed = draft.trim()
        if (trimmed.isEmpty() || saving) return
        keyboard?.hide()
        saving = true
        scope.launch {
            try {
                onSave(trimmed, pinNow)
            } finally {
                saving = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (!saving) {
                keyboard?.hide()
                onDismiss()
            }
        },
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.create_note_title),
                    color = PicoTheme.colorScheme.labelPrimary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${draft.length}/$MAX_MARK_LENGTH",
                    style = PicoTheme.typography.labelMedium,
                    color = PicoTheme.colorScheme.labelTertiary,
                )
            }
        },
        content = {
            TextField(
                value = draft,
                onValueChange = {
                    if (!saving && shouldAcceptMarkEdit(draft, it)) {
                        draft = it
                    }
                },
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                placeholder = {
                    Text(
                        text = stringResource(R.string.draft_placeholder),
                        style = PicoTheme.typography.bodyLarge,
                        color = PicoTheme.colorScheme.labelTertiary,
                    )
                },
                textStyle = PicoTheme.typography.bodyLarge.copy(
                    color = PicoTheme.colorScheme.labelPrimary,
                ),
                singleLine = false,
                maxLines = 3,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit(pinNow = true) }),
                clearable = false,
            )
        },
        buttons = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                Button(
                    onClick = {
                        keyboard?.hide()
                        onDismiss()
                    },
                    enabled = !saving,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PicoTheme.colorScheme.fillTertiary,
                        contentColor = PicoTheme.colorScheme.labelPrimary,
                    ),
                ) { Text(stringResource(R.string.action_cancel)) }
                Button(
                    onClick = { submit(pinNow = false) },
                    enabled = draft.isNotBlank() && !saving,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PicoTheme.colorScheme.fillTertiary,
                        contentColor = PicoTheme.colorScheme.labelPrimary,
                    ),
                ) { Text(stringResource(R.string.action_save_mark)) }
                Button(
                    onClick = { submit(pinNow = true) },
                    enabled = draft.isNotBlank() && !saving,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ImpressionPalette.AquaSplash,
                        contentColor = ImpressionPalette.GalaxyBlue,
                    ),
                ) { Text(stringResource(R.string.action_save_and_pin)) }
            }
        },
    )
}
