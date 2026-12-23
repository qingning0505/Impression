package com.qingning.impression.content

import android.content.Context
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.SystemClock
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween as composeTween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.HorizontalDivider
import com.pico.spatial.ui.design.Icon
import com.pico.spatial.ui.design.Link
import com.pico.spatial.ui.design.LinkDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.hover.SpatialHoverEffectGroup
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.foundation.hover.spatialHoverEffectGroup
import com.pico.spatial.ui.foundation.hover.tween
import com.qingning.impression.R
import com.qingning.impression.data.LocateSound
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal val USAGE_STEPS = listOf(
    R.string.about_usage_step_1,
    R.string.about_usage_step_2,
    R.string.about_usage_step_3,
)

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

internal const val ABOUT_EASTER_EGG_TAP_TARGET = 5
internal const val ABOUT_EASTER_EGG_TAP_WINDOW_MILLIS = 1500L
internal const val ABOUT_EASTER_EGG_REVEAL_MILLIS = 4000L

private const val GITHUB_REPO_URL = "https://github.com/qingning0505/Impression"
private const val APACHE_LICENSE_URL = "https://www.apache.org/licenses/LICENSE-2.0"

internal enum class SettingsActionPillIcon(@DrawableRes val drawableRes: Int) {
    EXTERNAL_LINK(R.drawable.ic_arrow_up_right),
    PLAY(R.drawable.ic_play_outline),
}

/** Tracks consecutive taps within [maxIntervalMillis] and returns true when [targetTaps] is reached. */
internal class MultiTapDetector(
    private val targetTaps: Int = ABOUT_EASTER_EGG_TAP_TARGET,
    private val maxIntervalMillis: Long = ABOUT_EASTER_EGG_TAP_WINDOW_MILLIS,
) {
    private var count = 0
    private var lastTapMillis = Long.MIN_VALUE

    fun recordTap(nowMillis: Long): Boolean {
        count = if (lastTapMillis != Long.MIN_VALUE && nowMillis - lastTapMillis in 0L..maxIntervalMillis) {
            count + 1
        } else {
            1
        }
        lastTapMillis = nowMillis
        if (count >= targetTaps) {
            count = 0
            lastTapMillis = Long.MIN_VALUE
            return true
        }
        return false
    }
}

/** Lifecycle-safe one-shot MediaPlayer for bundled audio chimes (locate preview & About easter egg). */
internal class ChimePreviewPlayer(private val context: Context) {
    private var activePlayer: MediaPlayer? = null

    fun play(sound: LocateSound, volume: Float = 1.0f) {
        stop()
        val assetFileName = sound.assetFileName ?: return
        var player: MediaPlayer? = null
        runCatching {
            context.assets.openFd("audio/$assetFileName").use { afd ->
                val created = MediaPlayer()
                player = created
                val clampedVolume = volume.coerceIn(0f, 1f)
                created.apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    setVolume(clampedVolume, clampedVolume)
                    setOnCompletionListener { mp ->
                        runCatching { mp.release() }
                        if (activePlayer === mp) activePlayer = null
                    }
                    setOnErrorListener { mp, _, _ ->
                        runCatching { mp.release() }
                        if (activePlayer === mp) activePlayer = null
                        true
                    }
                    prepare()
                    start()
                }
                activePlayer = created
            }
        }.onFailure {
            runCatching { player?.release() }
            if (activePlayer === player) activePlayer = null
        }
    }

    fun stop() {
        val current = activePlayer ?: return
        activePlayer = null
        runCatching { current.stop() }
        runCatching { current.release() }
    }
}

@Composable
internal fun rememberChimePreviewPlayer(): ChimePreviewPlayer {
    val appContext = LocalContext.current.applicationContext
    val player = remember(appContext) { ChimePreviewPlayer(appContext) }
    DisposableEffect(player) {
        onDispose { player.stop() }
    }
    return player
}

@Composable
internal fun HyperlinkButton(label: String, onClick: () -> Unit) {
    Link(
        onClick = onClick,
        colors = LinkDefaults.linkColors(
            contentColor = ImpressionPalette.LinkBlue,
        ),
    ) {
        Text(label)
    }
}

/**
 * Compact pill button for external links and inline settings actions.
 *
 * Uses two stacked faces cross-faded by [spatialHoverEffectGroup] on PICO OS so eye-gaze and
 * ray hover transition smoothly to [ImpressionPalette.ActionPillHoverBg] + [ImpressionPalette.DeepAquaAccent]
 * in the compositor while preserving [PicoTheme.colorScheme.fillTertiary]'s Vibrant encoding at rest.
 */
@Composable
internal fun SettingsActionPill(
    label: String,
    modifier: Modifier = Modifier,
    icon: SettingsActionPillIcon = SettingsActionPillIcon.EXTERNAL_LINK,
    height: Dp = 34.dp,
    onClick: () -> Unit,
) {
    val hoverGroup = remember { SpatialHoverEffectGroup.obtain() }
    Box(
        modifier = modifier
            .height(height)
            .clip(CircleShape)
            .spatialHoverEffectGroup(hoverGroup)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        SettingsActionPillFace(
            label = label,
            iconRes = icon.drawableRes,
            containerColor = PicoTheme.colorScheme.fillTertiary,
            contentColor = PicoTheme.colorScheme.labelPrimary,
            iconColor = PicoTheme.colorScheme.labelSecondary,
            modifier = Modifier
                .fillMaxHeight()
                .spatialHoverEffect { ctx ->
                    animation(tween(durationMillis = 150)) {
                        alpha(if (ctx.isActive) 0f else 1f)
                    }
                },
        )
        SettingsActionPillFace(
            label = label,
            iconRes = icon.drawableRes,
            containerColor = ImpressionPalette.ActionPillHoverBg,
            contentColor = ImpressionPalette.DeepAquaAccent,
            iconColor = ImpressionPalette.DeepAquaAccent,
            modifier = Modifier
                .matchParentSize()
                .clearAndSetSemantics {}
                .spatialHoverEffect { ctx ->
                    animation(tween(durationMillis = 150)) {
                        alpha(if (ctx.isActive) 1f else 0f)
                    }
                },
        )
    }
}

@Composable
private fun SettingsActionPillFace(
    label: String,
    @DrawableRes iconRes: Int,
    containerColor: Color,
    contentColor: Color,
    iconColor: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .background(containerColor)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = PicoTheme.typography.labelMedium,
            color = contentColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = iconColor,
            modifier = Modifier.size(13.dp),
        )
    }
}

@Composable
internal fun AboutPage(
    locateSound: LocateSound,
    onPrivacy: () -> Unit,
    onReplayCoachmark: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val version = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull().orEmpty()
    }
    val appIcon = remember(resources) {
        runCatching {
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            BitmapFactory.decodeResource(resources, R.mipmap.ic_spatial_launcher, opts)?.asImageBitmap()
        }.getOrNull()
    }
    val chimePlayer = rememberChimePreviewPlayer()
    val tapDetector = remember { MultiTapDetector() }
    var easterEggTrigger by remember { mutableIntStateOf(0) }
    var showEasterEgg by remember { mutableStateOf(false) }
    val rippleProgress = remember { Animatable(0f) }

    LaunchedEffect(easterEggTrigger) {
        if (easterEggTrigger == 0) return@LaunchedEffect
        showEasterEgg = true
        launch {
            rippleProgress.snapTo(0f)
            rippleProgress.animateTo(
                targetValue = 1f,
                animationSpec = composeTween(durationMillis = 1200, easing = FastOutSlowInEasing),
            )
        }
        delay(ABOUT_EASTER_EGG_REVEAL_MILLIS)
        showEasterEgg = false
    }

    DocumentPage {
        // Block 1: Circular 64dp App Icon + Name / Version + Slogan (with quiet 5-tap aqua ripple easter egg)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val iconInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .drawBehind {
                        val p = rippleProgress.value
                        if (p > 0.001f && p < 0.999f) {
                            val baseRadius = size.minDimension / 2f
                            // Cap radial expansion to 8dp so the top 8dp scroll inset never clips the ring.
                            val ringRadius = baseRadius + 8.dp.toPx() * p
                            val envelope = if (p < 0.16f) {
                                p / 0.16f
                            } else {
                                val fade = (1f - (p - 0.16f) / 0.84f).coerceIn(0f, 1f)
                                fade * fade
                            }
                            drawCircle(
                                color = ImpressionPalette.AquaSplash.copy(alpha = 0.28f * envelope),
                                radius = ringRadius,
                                style = Stroke(width = (6.dp - 3.5.dp * p).toPx()),
                            )
                            drawCircle(
                                color = ImpressionPalette.AquaSplash.copy(alpha = 0.78f * envelope),
                                radius = ringRadius,
                                style = Stroke(width = (2.2.dp - 1.2.dp * p).toPx()),
                            )
                        }
                    }
                    .clickable(
                        interactionSource = iconInteraction,
                        indication = null,
                        onClick = {
                            if (tapDetector.recordTap(SystemClock.uptimeMillis())) {
                                chimePlayer.play(locateSound, volume = 0.55f)
                                easterEggTrigger += 1
                            }
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                val iconScale = rippleProgress.value.let { p ->
                    if (p in 0.001f..0.32f) 1f + sin((p / 0.32f) * PI.toFloat()) * 0.03f else 1f
                }
                if (appIcon != null) {
                    Image(
                        bitmap = appIcon,
                        contentDescription = stringResource(R.string.app_name),
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.High,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            }
                            .clip(CircleShape),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(ImpressionPalette.ActionPillHoverBg),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = PicoTheme.typography.headlineSmall,
                        color = PicoTheme.colorScheme.labelPrimary,
                        modifier = Modifier.alignByBaseline(),
                    )
                    if (version.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.about_version, version),
                            style = PicoTheme.typography.bodySmall,
                            color = PicoTheme.colorScheme.labelTertiary,
                            modifier = Modifier.alignByBaseline(),
                        )
                    }
                }
                AnimatedContent(
                    targetState = showEasterEgg,
                    transitionSpec = {
                        fadeIn(animationSpec = composeTween(320)) togetherWith
                            fadeOut(animationSpec = composeTween(240))
                    },
                    label = "aboutSlogan",
                ) { revealed ->
                    Text(
                        text = stringResource(
                            if (revealed) R.string.about_easter_egg_message else R.string.about_tagline,
                        ),
                        style = PicoTheme.typography.bodyMediumMultiline,
                        color = if (revealed) {
                            ImpressionPalette.DeepAquaAccent
                        } else {
                            PicoTheme.colorScheme.labelSecondary
                        },
                    )
                }
            }
        }

        HorizontalDivider()

        // Block 2: Quick Start
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AboutSectionHeader(
                title = stringResource(R.string.about_quick_start),
                actionLabel = stringResource(R.string.about_replay_guide),
                actionIcon = SettingsActionPillIcon.PLAY,
                onAction = onReplayCoachmark,
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                USAGE_STEPS.forEachIndexed { index, stepRes ->
                    UsageStep(index + 1, stringResource(stepRes))
                }
            }
        }

        HorizontalDivider()

        // Block 3: Privacy & On-Device Processing
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AboutSectionHeader(
                title = stringResource(R.string.about_privacy_section),
                actionLabel = stringResource(R.string.about_view_full_privacy),
                actionIcon = SettingsActionPillIcon.EXTERNAL_LINK,
                onAction = onPrivacy,
            )
            DocumentBody(stringResource(R.string.about_privacy_summary))
        }
    }
}

@Composable
private fun AboutSectionHeader(
    title: String,
    actionLabel: String,
    actionIcon: SettingsActionPillIcon,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = PicoTheme.typography.titleMedium,
            color = PicoTheme.colorScheme.labelPrimary,
            modifier = Modifier.weight(1f),
        )
        SettingsActionPill(
            label = actionLabel,
            icon = actionIcon,
            height = 32.dp,
            onClick = onAction,
        )
    }
}

/** Shared scaffold for the About page: one margin, one rhythm, one type scale. */
@Composable
private fun DocumentPage(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 32.dp, end = 32.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        content = content,
    )
}

@Composable
private fun DocumentSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = PicoTheme.typography.titleMedium, color = PicoTheme.colorScheme.labelPrimary)
        content()
    }
}

@Composable
internal fun DocumentBody(text: String) {
    Text(
        text = text,
        style = PicoTheme.typography.bodyMediumMultiline,
        color = PicoTheme.colorScheme.labelSecondary,
    )
}

@Composable
private fun UsageStep(index: Int, text: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // High-contrast circular badge stays crisp even under Thin glass material.
        Box(
            modifier = Modifier
                .padding(top = 1.dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(ImpressionPalette.AquaSplash),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "$index",
                style = PicoTheme.typography.labelMedium,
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
internal fun PrivacyContent() {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LicensesPage() {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val noticesAsset = stringResource(R.string.open_source_notices_asset)
    val viewFullTextLabel = stringResource(R.string.licenses_view_full_text)
    val notices = remember(noticesAsset, viewFullTextLabel) {
        runCatching {
            context.assets.open(noticesAsset).bufferedReader().use { it.readText() }
        }.map { parseNotices(it, standaloneLinkLabel = viewFullTextLabel) }.getOrNull()
    }
    Column(
        modifier = Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 32.dp, end = 32.dp, top = 0.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        // Section 1: This Application
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.app_name),
                style = PicoTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = PicoTheme.colorScheme.labelPrimary,
            )
            DocumentBody(stringResource(R.string.licenses_app_section_body))
            FlowRow(
                modifier = Modifier.padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SettingsActionPill(label = stringResource(R.string.licenses_github_repo)) {
                    runCatching { uriHandler.openUri(GITHUB_REPO_URL) }
                }
                SettingsActionPill(label = stringResource(R.string.licenses_apache_full_text)) {
                    runCatching { uriHandler.openUri(APACHE_LICENSE_URL) }
                }
            }
        }

        HorizontalDivider()

        // Section 2: Third-Party Components
        if (notices == null) {
            DocumentBody(stringResource(R.string.licenses_load_failed))
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                notices.sections.forEach { section ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = section.title,
                            style = PicoTheme.typography.titleMedium,
                            color = PicoTheme.colorScheme.labelPrimary,
                        )
                        section.lines.forEach { DocumentBody(it) }
                        if (section.links.isNotEmpty()) {
                            FlowRow(
                                modifier = Modifier.padding(top = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                section.links.forEach { (label, url) ->
                                    SettingsActionPill(label = label) {
                                        runCatching { uriHandler.openUri(url) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (!notices.intro.isNullOrBlank()) {
                val footerText = remember(notices.intro, uriHandler) {
                    val linkStyles = TextLinkStyles(
                        style = SpanStyle(
                            color = ImpressionPalette.DeepAquaAccent,
                            textDecoration = TextDecoration.Underline,
                        ),
                        hoveredStyle = SpanStyle(
                            color = ImpressionPalette.LinkBlue,
                            textDecoration = TextDecoration.Underline,
                        ),
                    )
                    buildAnnotatedString {
                        parseInlineLinks(notices.intro).forEach { segment ->
                            when (segment) {
                                is InlineTextSegment.Plain -> append(segment.text)
                                is InlineTextSegment.Link -> withLink(
                                    LinkAnnotation.Url(
                                        url = segment.url,
                                        styles = linkStyles,
                                        linkInteractionListener = {
                                            runCatching { uriHandler.openUri(segment.url) }
                                        },
                                    ),
                                ) {
                                    append(segment.label)
                                }
                            }
                        }
                    }
                }
                Text(
                    text = footerText,
                    style = PicoTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    fontWeight = FontWeight.Normal,
                    color = PicoTheme.colorScheme.labelTertiary,
                )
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

internal sealed interface InlineTextSegment {
    data class Plain(val text: String) : InlineTextSegment
    data class Link(val label: String, val url: String) : InlineTextSegment
}

private val INLINE_LINK_PATTERN = Regex("""\[([^\]\n]+)]\((https?://[^)\s]+)\)""")

/** Splits inline Markdown-style `[label](https://…)` links while preserving surrounding plain text. */
internal fun parseInlineLinks(text: String): List<InlineTextSegment> {
    if (text.isEmpty()) return emptyList()
    val segments = mutableListOf<InlineTextSegment>()
    var cursor = 0
    for (match in INLINE_LINK_PATTERN.findAll(text)) {
        if (match.range.first > cursor) {
            segments += InlineTextSegment.Plain(text.substring(cursor, match.range.first))
        }
        segments += InlineTextSegment.Link(
            label = match.groupValues[1],
            url = match.groupValues[2],
        )
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        segments += InlineTextSegment.Plain(text.substring(cursor))
    }
    return segments
}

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
