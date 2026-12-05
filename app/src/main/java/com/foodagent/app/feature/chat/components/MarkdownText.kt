package com.foodagent.app.feature.chat.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foodagent.app.ui.theme.CeladonCanvas
import com.foodagent.app.ui.theme.CeladonPrimary
import com.foodagent.app.ui.theme.CeladonSoft
import com.foodagent.app.ui.theme.GlassBorder
import com.foodagent.app.ui.theme.GlassBorderSubtle
import com.foodagent.app.ui.theme.GlassMuted
import com.foodagent.app.ui.theme.InkMuted
import com.foodagent.app.ui.theme.InkPrimary
import com.foodagent.app.ui.theme.InkSecondary
import com.foodagent.app.ui.theme.PureWhite

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Bullet(val text: String) : MdBlock
    data class Numbered(val prefix: String, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock
}

/**
 * Native Compose Markdown renderer for Agent reports with Celadon Liquid Glass styling:
 * supports headings, bold, inline code, bullet/numbered lists, and horizontally scrollable tables.
 */
@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val (fontSize, lineH, topPad) = when (block.level) {
                        1 -> Triple(19.sp, 27.sp, 8.dp)
                        2 -> Triple(17.5.sp, 25.sp, 6.dp)
                        else -> Triple(16.sp, 23.sp, 5.dp)
                    }
                    Text(
                        text = parseInlineMarkdown(block.text),
                        fontSize = fontSize,
                        fontWeight = FontWeight.Bold,
                        color = InkPrimary,
                        lineHeight = lineH,
                        modifier = Modifier.padding(top = topPad)
                    )
                }

                is MdBlock.Bullet -> {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "•",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = CeladonPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = parseInlineMarkdown(block.text),
                            fontSize = 15.sp,
                            color = InkPrimary,
                            lineHeight = 23.5.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MdBlock.Numbered -> {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = block.prefix,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = CeladonPrimary
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = parseInlineMarkdown(block.text),
                            fontSize = 15.sp,
                            color = InkPrimary,
                            lineHeight = 23.5.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MdBlock.Paragraph -> {
                    Text(
                        text = parseInlineMarkdown(block.text),
                        fontSize = 15.sp,
                        color = InkPrimary,
                        lineHeight = 23.5.sp
                    )
                }

                is MdBlock.Table -> {
                    MarkdownGlassTable(headers = block.headers, rows = block.rows)
                }
            }
        }
    }
}

@Composable
private fun MarkdownGlassTable(
    headers: List<String>,
    rows: List<List<String>>
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(PureWhite.copy(alpha = 0.72f))
            .border(1.dp, GlassBorder, RoundedCornerShape(16.dp))
            .horizontalScroll(rememberScrollState())
    ) {
        Column {
            // Table Header Row
            Row(
                modifier = Modifier
                    .background(CeladonSoft.copy(alpha = 0.65f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                headers.forEachIndexed { idx, col ->
                    Text(
                        text = parseInlineMarkdown(col),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkPrimary,
                        modifier = Modifier.widthIn(min = if (idx == 0) 104.dp else 78.dp, max = 196.dp)
                    )
                }
            }
            HorizontalDivider(color = GlassBorder)
            rows.forEachIndexed { rIdx, row ->
                Row(
                    modifier = Modifier
                        .background(if (rIdx % 2 == 1) CeladonCanvas.copy(alpha = 0.55f) else PureWhite)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    headers.indices.forEach { cIdx ->
                        val cellText = row.getOrNull(cIdx).orEmpty()
                        Text(
                            text = parseInlineMarkdown(cellText),
                            fontSize = 13.5.sp,
                            color = if (cIdx == 0) InkPrimary else InkSecondary,
                            fontWeight = if (cIdx == 0) FontWeight.SemiBold else FontWeight.Normal,
                            lineHeight = 20.sp,
                            modifier = Modifier.widthIn(min = if (cIdx == 0) 104.dp else 78.dp, max = 196.dp)
                        )
                    }
                }
                if (rIdx < rows.lastIndex) {
                    HorizontalDivider(color = GlassBorderSubtle)
                }
            }
        }
    }
}

private fun parseMarkdownBlocks(markdown: String): List<MdBlock> {
    val lines = markdown.replace("\r\n", "\n").split("\n")
    val out = mutableListOf<MdBlock>()
    var i = 0
    while (i < lines.size) {
        val trimmed = lines[i].trim()
        if (trimmed.isEmpty() || trimmed == "---" || trimmed == "***") {
            i++
            continue
        }
        // Detect GFM Markdown table
        if (trimmed.startsWith("|") && i + 1 < lines.size && isTableDivider(lines[i + 1].trim())) {
            val headers = splitTableRow(trimmed)
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].trim().startsWith("|")) {
                val r = splitTableRow(lines[i].trim())
                if (r.isNotEmpty()) rows.add(r)
                i++
            }
            if (headers.isNotEmpty()) {
                out.add(MdBlock.Table(headers, rows))
            }
            continue
        }

        when {
            trimmed.startsWith("### ") -> out.add(MdBlock.Heading(3, trimmed.removePrefix("### ").trim()))
            trimmed.startsWith("## ") -> out.add(MdBlock.Heading(2, trimmed.removePrefix("## ").trim()))
            trimmed.startsWith("# ") -> out.add(MdBlock.Heading(1, trimmed.removePrefix("# ").trim()))
            trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ") ->
                out.add(MdBlock.Bullet(trimmed.drop(2).trim()))
            Regex("^\\d+\\.\\s+.*").matches(trimmed) -> {
                val dotIdx = trimmed.indexOf('.')
                out.add(MdBlock.Numbered(trimmed.substring(0, dotIdx + 1), trimmed.substring(dotIdx + 1).trim()))
            }
            else -> out.add(MdBlock.Paragraph(trimmed))
        }
        i++
    }
    return out
}

private fun isTableDivider(line: String): Boolean {
    if (!line.startsWith("|")) return false
    val stripped = line.replace("|", "").replace(":", "").replace("-", "").replace(" ", "")
    return stripped.isEmpty() && line.contains("-")
}

private fun splitTableRow(line: String): List<String> {
    return line.trim()
        .removePrefix("|")
        .removeSuffix("|")
        .split("|")
        .map { it.trim() }
}

private fun parseInlineMarkdown(text: String): AnnotatedString {
    return buildAnnotatedString {
        var i = 0
        val n = text.length
        while (i < n) {
            when {
                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end > i + 2) {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = InkPrimary)) {
                            append(text.substring(i + 2, end))
                        }
                        i = end + 2
                    } else {
                        append(text[i])
                        i++
                    }
                }

                text[i] == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end > i + 1) {
                        withStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                background = GlassMuted,
                                fontSize = 13.5.sp,
                                color = InkPrimary
                            )
                        ) {
                            append(" ${text.substring(i + 1, end)} ")
                        }
                        i = end + 1
                    } else {
                        append(text[i])
                        i++
                    }
                }

                else -> {
                    append(text[i])
                    i++
                }
            }
        }
    }
}
