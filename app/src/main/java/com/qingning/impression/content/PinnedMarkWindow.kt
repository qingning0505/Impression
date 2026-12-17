package com.qingning.impression.content

import android.os.Bundle
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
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
import com.pico.spatial.ui.design.icons.outlined.Check
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.foundation.vibrant.Vibrant as VibrantLevel
import com.pico.spatial.ui.foundation.vibrant.withVibrant
import com.pico.spatial.ui.graphics.Vibrant
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.qingning.impression.AppGraph
import com.qingning.impression.R
import com.qingning.impression.data.MAX_MARK_LENGTH
import com.qingning.impression.data.Mark
import com.qingning.impression.data.shouldAcceptMarkEdit
import com.qingning.impression.stage.CompletionParticlesCanvas
import com.qingning.impression.stage.MarkCard
import com.qingning.impression.stage.MarkFocus
import com.qingning.impression.stage.WorldAnchorTracker
import com.qingning.impression.stage.markPanelMaxWidthDp
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Secondary Planar WindowContainer ID for floating calm note windows in Shared Space. */
const val PINNED_MARK_WINDOW_ID = "PinnedMarkWindow"

/** Bundle extra carrying the pinned [Mark.id] into [PinnedMarkWindow]. */
const val EXTRA_PINNED_MARK_ID = "pinned_mark_id"

/**
 * Tracks which marks currently have an open Shared-Space floating window so the Notebook list
 * reflects live multi-window state (including when a window is closed via system chrome).
 */
internal object PinnedWindowsState {
    var pinnedMarkIds by mutableStateOf<Set<String>>(emptySet())
        private set

    fun isPinned(markId: String): Boolean = markId in pinnedMarkIds

    fun markOpened(markId: String) {
        if (markId !in pinnedMarkIds) {
            pinnedMarkIds = pinnedMarkIds + markId
            AppGraph.diagnostics.record("PinnedWindow", "open mark=${markId.take(8)} count=${pinnedMarkIds.size}")
        }
    }

    fun markClosed(markId: String) {
        if (markId in pinnedMarkIds) {
            pinnedMarkIds = pinnedMarkIds - markId
            AppGraph.diagnostics.record("PinnedWindow", "close mark=${markId.take(8)} count=${pinnedMarkIds.size}")
        }
    }

    internal fun resetForTest() {
        pinnedMarkIds = emptySet()
    }
}

/**
 * Shared-Space floating window hosting the exact same expanded [MarkCard] layout as Full Space,
 * anchored flush to the bottom edge directly above the system caption bar. Collapsing folds it
 * into a single-line transparent mini pill matching the Appearance width setting; closing is
 * handled natively by PICO OS window chrome.
 */
@Composable
fun PinnedMarkWindow(
    bundle: Bundle?,
    modifier: Modifier = Modifier,
) {
    val markId = remember(bundle) { bundle?.getString(EXTRA_PINNED_MARK_ID) }
    val marks by AppGraph.marks.marks.collectAsState()
    val settings = AppGraph.settings
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current

    val mark = remember(marks, markId) {
        markId?.let { id -> marks.firstOrNull { it.id == id && !it.done } }
    }

    DisposableEffect(markId) {
        if (markId != null) PinnedWindowsState.markOpened(markId)
        onDispose {
            if (markId != null) PinnedWindowsState.markClosed(markId)
        }
    }

    var collapsed by remember(markId) { mutableStateOf(false) }
    val expansion = remember(markId) { Animatable(if (collapsed) 0f else 1f) }
    LaunchedEffect(collapsed) {
        expansion.animateTo(
            targetValue = if (collapsed) 0f else 1f,
            animationSpec = if (collapsed) {
                spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMedium)
            } else {
                spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)
            },
        )
    }
    var editing by remember(markId) { mutableStateOf(false) }
    var editValue by remember(markId) { mutableStateOf(TextFieldValue()) }
    var savingEdit by remember(markId) { mutableStateOf(false) }
    var editSaveFailed by remember(markId) { mutableStateOf(false) }
    val editFocusRequester = remember(markId) { FocusRequester() }
    var completingPill by remember(markId) { mutableStateOf(false) }
    val pillDissolve = remember(markId) { Animatable(0f) }

    LaunchedEffect(editing) {
        if (!editing) return@LaunchedEffect
        delay(100)
        runCatching { editFocusRequester.requestFocus() }
        keyboard?.show()
    }

    suspend fun completeAndClose(target: Mark): Boolean = withContext(NonCancellable) {
        var anchorToRelease: String? = null
        val saved = AppGraph.marks.updateById(target.id) { latest ->
            if (latest.done) return@updateById null
            anchorToRelease = latest.worldAnchorUuid
            latest.withDone(true)
        }
        if (saved) {
            MarkFocus.clear(target.id)
            anchorToRelease?.let { WorldAnchorTracker.removePersistedAnchor(it) }
            runCatching { navigator.closeWindowContainer() }
        }
        saved
    }

    // Close immediately without flashing any placeholder if the mark was completed or removed.
    LaunchedEffect(markId, mark) {
        if (markId == null || mark == null) {
            runCatching { navigator.closeWindowContainer() }
        }
    }

    val cardWidth = markPanelMaxWidthDp(settings.markFontSize, settings.markCharsPerLine)

    // fillMaxSize() ensures Alignment.BottomCenter pins both the expanded card and the collapsed
    // mini pill flush against the bottom edge directly above the system caption bar.
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        when {
            mark == null -> Unit
            editing -> {
                fun saveEdit() {
                    val trimmed = editValue.text.trim()
                    if (trimmed.isEmpty() || savingEdit) return
                    keyboard?.hide()
                    savingEdit = true
                    editSaveFailed = false
                    scope.launch {
                        val saved = AppGraph.marks.updateById(mark.id) { latest ->
                            latest.withEdited(text = trimmed)
                        }
                        savingEdit = false
                        if (saved) {
                            editing = false
                        } else {
                            editSaveFailed = true
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .width(cardWidth)
                        .clip(RoundedCornerShape(32.dp))
                        .backgroundMaterial(
                            enable = true,
                            style = settings.panelMaterial.toSpatialMaterial(),
                        )
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.draft_edit_title),
                            style = PicoTheme.typography.titleSmall,
                            color = PicoTheme.colorScheme.labelPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${editValue.text.length}/$MAX_MARK_LENGTH",
                            style = PicoTheme.typography.labelMedium,
                            color = PicoTheme.colorScheme.labelTertiary,
                        )
                    }
                    TextField(
                        value = editValue,
                        onValueChange = {
                            if (!savingEdit && shouldAcceptMarkEdit(editValue.text, it.text)) {
                                editValue = it
                                editSaveFailed = false
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 72.dp)
                            .focusRequester(editFocusRequester),
                        textStyle = PicoTheme.typography.bodyLarge.copy(
                            color = PicoTheme.colorScheme.labelPrimary,
                        ),
                        singleLine = false,
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { saveEdit() }),
                        clearable = false,
                    )
                    if (editSaveFailed) {
                        Text(
                            text = stringResource(R.string.save_failed_body),
                            style = PicoTheme.typography.labelSmall,
                            color = PicoTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = {
                                keyboard?.hide()
                                editSaveFailed = false
                                editing = false
                            },
                            enabled = !savingEdit,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PicoTheme.colorScheme.fillTertiary,
                                contentColor = PicoTheme.colorScheme.labelPrimary,
                            ),
                        ) {
                            Text(stringResource(R.string.action_cancel))
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { saveEdit() },
                            enabled = editValue.text.isNotBlank() && !savingEdit,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ImpressionPalette.AquaSplash,
                                contentColor = ImpressionPalette.GalaxyBlue,
                            ),
                        ) {
                            Text(stringResource(R.string.action_update_mark))
                        }
                    }
                }
            }
            else -> {
                // Mutually exclusive split at 0.5f prevents two overlapping backgroundMaterial
                // layers on PICO OS while bottom-center TransformOrigin folds the card smoothly
                // down into the mini pill right above the system caption bar.
                val opened = expansion.value
                if (opened < 0.5f) {
                    val pillPhase = ((0.5f - opened) * 2f).coerceIn(0f, 1f)
                    val easedPill = pillPhase * pillPhase * (3f - 2f * pillPhase)
                    val dissolveProgress = pillDissolve.value
                    val pillDissolveAlpha = (1f - dissolveProgress * 1.45f).coerceIn(0f, 1f)
                    val pillDissolveScale = 1f - 0.16f * dissolveProgress
                    Box(contentAlignment = Alignment.Center) {
                        Row(
                            modifier = Modifier
                                .width(cardWidth)
                                .height(64.dp)
                                .graphicsLayer {
                                    transformOrigin = TransformOrigin(0.5f, 1f)
                                    alpha = easedPill * pillDissolveAlpha
                                    scaleX = (0.94f + 0.06f * pillPhase) * pillDissolveScale
                                    scaleY = (0.76f + 0.24f * pillPhase) * pillDissolveScale
                                }
                                .clip(RoundedCornerShape(32.dp))
                                .backgroundMaterial(
                                    enable = true,
                                    style = settings.panelMaterial.toSpatialMaterial(),
                                )
                                .clickable(enabled = !completingPill && collapsed) { collapsed = false }
                                .padding(start = 20.dp, end = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_pin),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = PicoTheme.colorScheme.labelSecondary,
                            )
                            Text(
                                text = mark.text,
                                style = PicoTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                color = PicoTheme.colorScheme.labelPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = {
                                    if (completingPill || !collapsed) return@IconButton
                                    completingPill = true
                                    scope.launch {
                                        pillDissolve.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
                                        if (!completeAndClose(mark)) {
                                            pillDissolve.snapTo(0f)
                                            completingPill = false
                                        }
                                    }
                                },
                                enabled = !completingPill && collapsed,
                                size = IconButtonDefaults.Small,
                                colors = IconButtonDefaults.iconButtonColors(
                                    containerColor = Color.Vibrant.withVibrant(VibrantLevel.Neutral),
                                    contentColor = Color.Vibrant.withVibrant(VibrantLevel.Darkest),
                                ),
                            ) {
                                Icon(
                                    imageVector = PicoIcons.Outlined.Check,
                                    contentDescription = stringResource(R.string.mark_action_complete),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            IconButton(
                                onClick = { collapsed = false },
                                enabled = !completingPill && collapsed,
                                size = IconButtonDefaults.Small,
                                colors = IconButtonDefaults.iconButtonColors(
                                    containerColor = Color.Vibrant.withVibrant(VibrantLevel.Neutral),
                                    contentColor = Color.Vibrant.withVibrant(VibrantLevel.Darkest),
                                ),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_zoom_in),
                                    contentDescription = stringResource(R.string.mark_action_expand),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        if (dissolveProgress > 0.01f) {
                            CompletionParticlesCanvas(
                                progress = dissolveProgress,
                                modifier = Modifier.matchParentSize(),
                                upwardDriftPx = 28f,
                            )
                        }
                    }
                } else {
                    val cardPhase = ((opened - 0.5f) * 2f).coerceIn(0f, 1f)
                    val easedCard = cardPhase * cardPhase * (3f - 2f * cardPhase)
                    Box(
                        modifier = Modifier.graphicsLayer {
                            transformOrigin = TransformOrigin(0.5f, 1f)
                            alpha = easedCard
                            scaleX = 0.94f + 0.06f * cardPhase
                            scaleY = 0.64f + 0.36f * cardPhase
                            translationY = (1f - cardPhase) * 14f
                        },
                    ) {
                        MarkCard(
                            mark = mark,
                            collapsed = false,
                            onExpand = {},
                            onCollapse = { collapsed = true },
                            onEdit = {
                                editValue = TextFieldValue(
                                    text = mark.text,
                                    selection = TextRange(mark.text.length),
                                )
                                editSaveFailed = false
                                editing = true
                            },
                            allowHighlight = false,
                            onDone = { completeAndClose(mark) },
                        )
                    }
                }
            }
        }
    }
}
