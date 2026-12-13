package com.qingning.impression.content

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.IconButton
import com.pico.spatial.ui.design.ListItem
import com.pico.spatial.ui.design.ListItemDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.icons.PicoIcons
import com.pico.spatial.ui.design.icons.outlined.Check
import com.pico.spatial.ui.design.icons.outlined.Delete
import com.pico.spatial.ui.design.icons.outlined.Undo
import com.pico.spatial.ui.foundation.vibrant.Vibrant
import com.pico.spatial.ui.foundation.vibrant.withVibrant
import com.pico.spatial.ui.graphics.Vibrant
import com.qingning.impression.AppGraph
import com.qingning.impression.R
import com.qingning.impression.data.Mark
import com.qingning.impression.data.MarkRemoveResult
import com.qingning.impression.stage.WorldAnchorTracker
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun RecentPage(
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

private fun LazyListScope.groupItems(
    group: List<Mark>,
    leaving: MutableMap<String, Mark>,
    scope: CoroutineScope,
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
                    val targetDone = !mark.done
                    scope.launch {
                        var anchorToRelease: String? = null
                        val saved = AppGraph.marks.updateById(mark.id) { latest ->
                            if (latest.done == targetDone) return@updateById null
                            anchorToRelease = if (targetDone) latest.worldAnchorUuid else null
                            latest.withDone(targetDone)
                        }
                        if (saved) {
                            if (anchorToRelease != null) {
                                WorldAnchorTracker.removePersistedAnchor(anchorToRelease)
                            }
                        } else {
                            val current = AppGraph.marks.find(mark.id)
                            if (current != null && current.done != targetDone) {
                                onSaveFailure()
                            }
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
                text = rememberFormattedMarkTime(mark.createdAt),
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
internal fun RecentSummary.headline(): String = when (kind()) {
    RecentSummaryKind.EMPTY -> stringResource(R.string.recent_summary_empty)
    RecentSummaryKind.OPEN_ONLY -> stringResource(R.string.recent_summary_open_only, open)
    RecentSummaryKind.OPEN_AND_DONE -> stringResource(R.string.recent_summary_open_and_done, open, done)
}

internal fun recentSummary(marks: List<Mark>): RecentSummary = RecentSummary(
    open = marks.count { !it.done },
    done = marks.count { it.done },
)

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
