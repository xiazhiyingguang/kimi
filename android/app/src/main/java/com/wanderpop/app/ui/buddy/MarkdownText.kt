package com.wanderpop.app.ui.buddy

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Bullet(val indent: Int, val text: String) : MdBlock
    data class Numbered(val number: String, val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Code(val lang: String, val code: String) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock
    data object Divider : MdBlock
}

private val headingRegex = Regex("""^(#{1,4})\s+(.+)$""")
private val bulletRegex = Regex("""^(\s*)[-*+•]\s+(.+)$""")
private val numberedRegex = Regex("""^\s*(\d+[.、)])\s+(.+)$""")
private val dividerRegex = Regex("""^\s*([-*_])\1{2,}\s*$""")
private val tableSepRegex = Regex("""^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)+\|?\s*$""")

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val lines = raw.replace("\r\n", "\n").split("\n")
    val out = mutableListOf<MdBlock>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        if (trimmed.isEmpty()) {
            i++
            continue
        }
        // Fenced code block
        if (trimmed.startsWith("```")) {
            val lang = trimmed.removePrefix("```").trim()
            val codeBuf = StringBuilder()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                if (codeBuf.isNotEmpty()) codeBuf.append('\n')
                codeBuf.append(lines[i])
                i++
            }
            if (i < lines.size) i++ // consume closing fence
            out += MdBlock.Code(lang, codeBuf.toString())
            continue
        }
        // Horizontal rule
        if (dividerRegex.matches(trimmed)) {
            out += MdBlock.Divider
            i++
            continue
        }
        // Table block (header + separator + rows)
        if (trimmed.contains("|") && i + 1 < lines.size && tableSepRegex.matches(lines[i + 1].trim())) {
            fun splitRow(r: String): List<String> =
                r.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }
            val headers = splitRow(trimmed)
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].trim().contains("|") && lines[i].trim().isNotEmpty()) {
                rows += splitRow(lines[i])
                i++
            }
            out += MdBlock.Table(headers, rows)
            continue
        }
        // Heading
        val hm = headingRegex.matchEntire(trimmed)
        if (hm != null) {
            out += MdBlock.Heading(hm.groupValues[1].length, hm.groupValues[2].trim())
            i++
            continue
        }
        // Blockquote (group consecutive > lines)
        if (trimmed.startsWith(">")) {
            val qLines = mutableListOf<String>()
            while (i < lines.size && lines[i].trim().startsWith(">")) {
                qLines += lines[i].trim().removePrefix(">").trim()
                i++
            }
            out += MdBlock.Quote(qLines.joinToString("\n"))
            continue
        }
        // Bullet list
        val bm = bulletRegex.matchEntire(line)
        if (bm != null) {
            val indent = (bm.groupValues[1].length / 2).coerceIn(0, 2)
            out += MdBlock.Bullet(indent, bm.groupValues[2].trim())
            i++
            continue
        }
        // Ordered list
        val nm = numberedRegex.matchEntire(line)
        if (nm != null) {
            out += MdBlock.Numbered(nm.groupValues[1], nm.groupValues[2].trim())
            i++
            continue
        }
        // Regular paragraph (merge consecutive plain text lines)
        val pLines = mutableListOf(trimmed)
        i++
        while (i < lines.size) {
            val next = lines[i]
            val nt = next.trim()
            if (
                nt.isEmpty() ||
                nt.startsWith("```") ||
                nt.startsWith(">") ||
                dividerRegex.matches(nt) ||
                headingRegex.matches(nt) ||
                bulletRegex.matches(next) ||
                numberedRegex.matches(next) ||
                (nt.contains("|") && i + 1 < lines.size && tableSepRegex.matches(lines[i + 1].trim()))
            ) {
                break
            }
            pLines += nt
            i++
        }
        out += MdBlock.Paragraph(pLines.joinToString("\n"))
    }
    return out
}

private val inlineTokenRegex =
    Regex(
        """\[([^\]]+)\]\((https?://[^)\s]+)\)|`([^`]+)`|\*\*([^*]+)\*\*|__([^_]+)__|~~([^~]+)~~|\*([^*\n]+)\*|(https?://[^\s<>()]+)"""
    )

private fun buildMarkdownAnnotatedString(
    text: String,
    accentColor: Color,
    codeBgColor: Color,
    appendCursor: Boolean = false,
): AnnotatedString =
    buildAnnotatedString {
        var cursor = 0
        val matches = inlineTokenRegex.findAll(text)
        for (m in matches) {
            if (m.range.first > cursor) {
                append(text.substring(cursor, m.range.first))
            }
            val linkText = m.groups[1]?.value
            val linkUrl = m.groups[2]?.value
            val codeText = m.groups[3]?.value
            val bold1 = m.groups[4]?.value
            val bold2 = m.groups[5]?.value
            val strike = m.groups[6]?.value
            val italic = m.groups[7]?.value
            val bareUrl = m.groups[8]?.value

            when {
                linkText != null && linkUrl != null -> {
                    val start = length
                    append(linkText)
                    val end = length
                    addLink(
                        LinkAnnotation.Url(
                            url = linkUrl,
                            styles =
                                TextLinkStyles(
                                    style =
                                        SpanStyle(
                                            color = accentColor,
                                            fontWeight = FontWeight.Medium,
                                            textDecoration = TextDecoration.Underline,
                                        )
                                ),
                        ),
                        start,
                        end,
                    )
                }
                codeText != null -> {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            color = accentColor,
                            background = codeBgColor,
                        )
                    ) {
                        append(" $codeText ")
                    }
                }
                bold1 != null || bold2 != null -> {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(bold1 ?: bold2.orEmpty())
                    }
                }
                strike != null -> {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = Gray)) {
                        append(strike)
                    }
                }
                italic != null -> {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(italic)
                    }
                }
                bareUrl != null -> {
                    val start = length
                    append(bareUrl)
                    val end = length
                    addLink(
                        LinkAnnotation.Url(
                            url = bareUrl,
                            styles =
                                TextLinkStyles(
                                    style =
                                        SpanStyle(
                                            color = accentColor,
                                            textDecoration = TextDecoration.Underline,
                                        )
                                ),
                        ),
                        start,
                        end,
                    )
                }
            }
            cursor = m.range.last + 1
        }
        if (cursor < text.length) {
            // Strip dangling unclosed ** while streaming so user never sees ugly trailing asterisks
            val tail = text.substring(cursor).let {
                if (appendCursor && it.endsWith("**")) it.dropLast(2) else it
            }
            append(tail)
        }
        if (appendCursor) {
            withStyle(SpanStyle(color = accentColor, fontWeight = FontWeight.Bold)) {
                append(" ▍")
            }
        }
    }

@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    textColor: Color = Ink,
    accentColor: Color = Pine,
    codeBgColor: Color = Mint,
    fontSizeSp: Int = 15,
    isStreaming: Boolean = false,
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    if (blocks.isEmpty()) {
        Text(
            text = if (isStreaming) "▍" else markdown,
            modifier = modifier,
            color = textColor,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp + 7).sp,
        )
        return
    }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        blocks.forEachIndexed { idx, block ->
            val showCursor = isStreaming && idx == blocks.lastIndex
            when (block) {
                is MdBlock.Heading -> {
                    val hSize =
                        when (block.level) {
                            1 -> fontSizeSp + 3
                            2 -> fontSizeSp + 2
                            3 -> fontSizeSp + 1
                            else -> fontSizeSp
                        }
                    val annotated =
                        remember(block.text, showCursor, accentColor) {
                            buildMarkdownAnnotatedString(block.text, accentColor, codeBgColor, showCursor)
                        }
                    Text(
                        text = annotated,
                        color = textColor,
                        fontSize = hSize.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = (hSize + 6).sp,
                        modifier = Modifier.padding(top = if (idx == 0) 0.dp else 4.dp),
                    )
                }

                is MdBlock.Paragraph -> {
                    val annotated =
                        remember(block.text, showCursor, accentColor) {
                            buildMarkdownAnnotatedString(block.text, accentColor, codeBgColor, showCursor)
                        }
                    Text(
                        text = annotated,
                        color = textColor,
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp + 7).sp,
                    )
                }

                is MdBlock.Bullet -> {
                    val annotated =
                        remember(block.text, showCursor, accentColor) {
                            buildMarkdownAnnotatedString(block.text, accentColor, codeBgColor, showCursor)
                        }
                    Row(
                        modifier = Modifier.padding(start = (block.indent * 12).dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            Modifier
                                .padding(top = 8.dp)
                                .size(if (block.indent == 0) 6.dp else 5.dp)
                                .clip(CircleShape)
                                .background(accentColor.copy(alpha = if (block.indent == 0) 0.9f else 0.55f))
                        )
                        Text(
                            text = annotated,
                            color = textColor,
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp + 7).sp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is MdBlock.Numbered -> {
                    val annotated =
                        remember(block.text, showCursor, accentColor) {
                            buildMarkdownAnnotatedString(block.text, accentColor, codeBgColor, showCursor)
                        }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = block.number,
                            color = accentColor,
                            fontSize = fontSizeSp.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = (fontSizeSp + 7).sp,
                        )
                        Text(
                            text = annotated,
                            color = textColor,
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp + 7).sp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is MdBlock.Quote -> {
                    val annotated =
                        remember(block.text, showCursor, accentColor) {
                            buildMarkdownAnnotatedString(block.text, accentColor, codeBgColor, showCursor)
                        }
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Wash)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            Modifier
                                .width(3.dp)
                                .heightIn(min = 20.dp)
                                .clip(CircleShape)
                                .background(accentColor)
                        )
                        Text(
                            text = annotated,
                            color = textColor.copy(alpha = 0.88f),
                            fontSize = (fontSizeSp - 1).sp,
                            lineHeight = (fontSizeSp + 6).sp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is MdBlock.Code -> {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xff182230))
                                .padding(horizontal = 11.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (block.lang.isNotBlank()) {
                            Text(
                                text = block.lang,
                                color = Color(0xff8be0ff),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        Text(
                            text = if (showCursor) "${block.code} ▍" else block.code,
                            color = Color(0xfff1f9ff),
                            fontSize = 12.5.sp,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 18.sp,
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                        )
                    }
                }

                is MdBlock.Table -> {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .border(0.8.dp, Hairline, RoundedCornerShape(10.dp))
                                .background(Color.White),
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(Wash)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            block.headers.forEach { h ->
                                Text(
                                    text = buildMarkdownAnnotatedString(h, accentColor, codeBgColor),
                                    color = Ink,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        block.rows.forEachIndexed { rIdx, row ->
                            HorizontalDivider(color = Hairline, thickness = 0.6.dp)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                block.headers.indices.forEach { colIdx ->
                                    val cell = row.getOrElse(colIdx) { "" }
                                    val cellCursor = showCursor && rIdx == block.rows.lastIndex && colIdx == block.headers.lastIndex
                                    Text(
                                        text = buildMarkdownAnnotatedString(cell, accentColor, codeBgColor, cellCursor),
                                        color = textColor,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }

                MdBlock.Divider -> {
                    HorizontalDivider(
                        color = Hairline,
                        thickness = 0.8.dp,
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
            }
        }
    }
}
