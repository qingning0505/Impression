package com.qingning.impression.content

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Link
import com.pico.spatial.ui.design.LinkDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.qingning.impression.R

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

@Composable
internal fun AboutPage(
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
private fun DocumentHeader(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = PicoTheme.typography.headlineSmall, color = PicoTheme.colorScheme.labelPrimary)
        Text(subtitle, style = PicoTheme.typography.labelMedium, color = PicoTheme.colorScheme.labelTertiary)
    }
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
    // PICO SpatialUI typography & surface hierarchy:
    // TitleBar (titleLarge 20sp/700) -> L1 group label (labelLarge 14sp/600, labelSecondary, 16dp aligned)
    // -> L2 component card (fillLight 16dp, titleMedium 16sp/600, labelPrimary)
    // -> L3 body (bodyMediumMultiline 14sp/22sp/500, labelSecondary)
    // -> L4 subtitle & disclaimer footer (bodySmall 12sp/16sp/500, labelTertiary).
    Column(
        modifier = Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 32.dp, end = 32.dp, top = 0.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        LicenseModule(title = stringResource(R.string.licenses_app_section_title)) {
            LicenseCard(
                title = stringResource(R.string.licenses_header_title),
                subtitle = stringResource(R.string.licenses_header_subtitle),
            ) {
                DocumentBody(stringResource(R.string.licenses_app_section_body))
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    HyperlinkButton(label = stringResource(R.string.licenses_github_repo)) {
                        runCatching { uriHandler.openUri("https://github.com/qingning0505/Impression") }
                    }
                    HyperlinkButton(label = stringResource(R.string.licenses_apache_full_text)) {
                        runCatching { uriHandler.openUri("https://www.apache.org/licenses/LICENSE-2.0") }
                    }
                }
            }
        }
        LicenseModule(
            title = stringResource(R.string.licenses_third_party_section_title),
            footerNote = notices?.intro,
        ) {
            if (notices == null) {
                Text(
                    text = stringResource(R.string.licenses_load_failed),
                    style = PicoTheme.typography.bodyMediumMultiline,
                    color = PicoTheme.colorScheme.labelSecondary,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    notices.sections.forEach { section ->
                        LicenseCard(title = section.title) {
                            section.lines.forEach { DocumentBody(it) }
                            if (section.links.isNotEmpty()) {
                                Column(
                                    modifier = Modifier.padding(top = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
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
        }
    }
}

@Composable
private fun LicenseModule(
    title: String,
    footerNote: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Align visible text edge with the 16dp internal inset of each LicenseCard below.
        Text(
            text = title,
            style = PicoTheme.typography.labelLarge,
            color = PicoTheme.colorScheme.labelSecondary,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        content()
        if (!footerNote.isNullOrBlank()) {
            Text(
                text = footerNote,
                style = PicoTheme.typography.bodySmall,
                color = PicoTheme.colorScheme.labelTertiary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun LicenseCard(
    title: String,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(PicoTheme.colorScheme.fillLight)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = PicoTheme.typography.titleMedium,
                color = PicoTheme.colorScheme.labelPrimary,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = PicoTheme.typography.bodySmall,
                    color = PicoTheme.colorScheme.labelTertiary,
                )
            }
        }
        content()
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
