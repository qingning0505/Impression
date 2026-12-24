package com.qingning.impression.content

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.qingning.impression.AppGraph
import com.qingning.impression.R
import com.qingning.impression.data.MAX_MARK_LENGTH
import com.qingning.impression.data.MarkStore
import com.qingning.impression.data.shouldAcceptMarkEdit
import com.qingning.impression.stage.MarkFocus
import com.qingning.impression.stage.WorldAnchorTracker
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal enum class MarkDoneOutcome { UPDATED, ALREADY_IN_STATE, FAILED }

/**
 * Updates a mark's completion state inside [NonCancellable] so composition teardown (closing a
 * floating window, switching tabs, or removing a 3D card) never aborts [MarkFocus] or OS
 * [WorldAnchor] cleanup after [MarkStore] publishes the updated list.
 */
internal suspend fun setMarkDone(
    markId: String,
    done: Boolean,
    store: MarkStore = AppGraph.marks,
    releaseAnchor: suspend (String) -> Unit = { WorldAnchorTracker.removePersistedAnchor(it) },
    onCompleted: () -> Unit = {},
): MarkDoneOutcome = withContext(NonCancellable) {
    var anchorToRelease: String? = null
    val saved = store.updateById(markId) { latest ->
        if (latest.done == done) return@updateById null
        anchorToRelease = if (done) latest.worldAnchorUuid else null
        latest.withDone(done)
    }
    if (saved) {
        if (done) {
            MarkFocus.clear(markId)
            anchorToRelease?.let { releaseAnchor(it) }
            onCompleted()
        }
        MarkDoneOutcome.UPDATED
    } else {
        val current = store.find(markId)
        if (current != null && current.done != done) {
            MarkDoneOutcome.FAILED
        } else {
            MarkDoneOutcome.ALREADY_IN_STATE
        }
    }
}

@Composable
internal fun MarkEditorTitleRow(
    title: String,
    textLength: Int,
    titleStyle: TextStyle? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (titleStyle != null) {
            Text(
                text = title,
                style = titleStyle,
                color = PicoTheme.colorScheme.labelPrimary,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
        } else {
            Text(
                text = title,
                color = PicoTheme.colorScheme.labelPrimary,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = "$textLength/$MAX_MARK_LENGTH",
            style = PicoTheme.typography.labelMedium,
            color = PicoTheme.colorScheme.labelTertiary,
        )
    }
}

@Composable
internal fun MarkEditorTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    saving: Boolean,
    focusRequester: FocusRequester,
    maxLines: Int,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    @StringRes placeholderRes: Int? = null,
) {
    TextField(
        value = value,
        onValueChange = { next ->
            if (!saving && shouldAcceptMarkEdit(value.text, next.text)) {
                onValueChange(next)
            }
        },
        modifier = modifier.fillMaxWidth().focusRequester(focusRequester),
        placeholder = placeholderRes?.let { resId ->
            {
                Text(
                    text = stringResource(resId),
                    style = PicoTheme.typography.bodyLarge,
                    color = PicoTheme.colorScheme.labelTertiary,
                )
            }
        },
        textStyle = PicoTheme.typography.bodyLarge.copy(
            color = PicoTheme.colorScheme.labelPrimary,
        ),
        singleLine = false,
        maxLines = maxLines,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (!saving) onDone() }),
        clearable = false,
    )
}

@Composable
internal fun MarkEditorActionRow(
    onCancel: () -> Unit,
    primaryLabel: String,
    onPrimary: () -> Unit,
    primaryEnabled: Boolean,
    saving: Boolean,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = onCancel,
            enabled = !saving,
            colors = ButtonDefaults.buttonColors(
                containerColor = PicoTheme.colorScheme.fillTertiary,
                contentColor = PicoTheme.colorScheme.labelPrimary,
            ),
        ) {
            Text(stringResource(R.string.action_cancel))
        }
        if (secondaryLabel != null && onSecondary != null) {
            Button(
                onClick = onSecondary,
                enabled = primaryEnabled && !saving,
                colors = ButtonDefaults.buttonColors(
                    containerColor = PicoTheme.colorScheme.fillTertiary,
                    contentColor = PicoTheme.colorScheme.labelPrimary,
                ),
            ) {
                Text(secondaryLabel)
            }
        }
        Button(
            onClick = onPrimary,
            enabled = primaryEnabled && !saving,
            colors = ButtonDefaults.buttonColors(
                containerColor = ImpressionPalette.AquaSplash,
                contentColor = ImpressionPalette.GalaxyBlue,
            ),
        ) {
            Text(primaryLabel)
        }
    }
}
