package com.qingning.impression.content

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.HorizontalDivider
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.qingning.impression.R

private const val GITHUB_REPO_URL = "https://github.com/qingning0505/Impression"
private const val APACHE_LICENSE_URL = "https://www.apache.org/licenses/LICENSE-2.0"

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LicensesPage() {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val noticesAsset = stringResource(R.string.open_source_notices_asset)
    val notices = remember(noticesAsset) {
        runCatching {
            context.assets.open(noticesAsset).bufferedReader().use { it.readText() }
        }.map(::parseNotices).getOrNull()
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
internal fun parseNotices(raw: String): Notices {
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
        section(block.first(), block.drop(1))
    }
    return Notices(intro, sections)
}
