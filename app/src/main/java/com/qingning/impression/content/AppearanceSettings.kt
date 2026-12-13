package com.qingning.impression.content

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.SegmentSlider
import com.pico.spatial.ui.design.SliderDefaults
import com.pico.spatial.ui.design.Text
import com.qingning.impression.R
import com.qingning.impression.data.MARK_CHARS_PER_LINE_OPTIONS
import com.qingning.impression.data.PanelMaterialStyle
import com.qingning.impression.data.SettingsStore
import com.qingning.impression.stage.MARK_MIN_WIDTH_DP
import com.qingning.impression.stage.markPanelMaxWidthDp
import kotlin.math.abs
import kotlin.math.roundToInt

private val MATERIAL_SLIDER_ORDER = listOf(
    PanelMaterialStyle.THIN,
    PanelMaterialStyle.REGULAR,
    PanelMaterialStyle.THICK,
    PanelMaterialStyle.THICKEST,
)

private val FONT_SIZE_STEPS = listOf(16, 20, 24, 28, 32)

internal fun materialSliderStep(style: PanelMaterialStyle): Int =
    MATERIAL_SLIDER_ORDER.indexOf(style).let { if (it >= 0) it else 1 }

/**
 * Unified Appearance page sharing ONE flicker-free live mark preview across panel material,
 * font size, and characters-per-line. Uses simulated frosted translucency inside the preview
 * canvas instead of nesting a second system backgroundMaterial (which flickers on PICO OS).
 */
@Composable
internal fun AppearanceSettingsPage(settings: SettingsStore) {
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
    val previewMinWidth = (MARK_MIN_WIDTH_DP * previewScale).dp
    val previewMaxWidth = (markPanelMaxWidthDp(settings.markFontSize, settings.markCharsPerLine).value * previewScale).dp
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
                    .widthIn(min = previewMinWidth, max = previewMaxWidth)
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

@StringRes
private fun charsPerLineLabelRes(chars: Int): Int = when (chars) {
    10 -> R.string.appearance_width_step_small
    12 -> R.string.appearance_width_step_medium
    else -> R.string.appearance_width_step_large
}

@StringRes
private fun PanelMaterialStyle.labelRes(): Int = when (this) {
    PanelMaterialStyle.REGULAR -> R.string.appearance_material_regular
    PanelMaterialStyle.THIN -> R.string.appearance_material_thin
    PanelMaterialStyle.THICK -> R.string.appearance_material_thick
    PanelMaterialStyle.THICKEST -> R.string.appearance_material_thickest
}
