package io.github.kursatkaankara.localllm.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.kursatkaankara.localllm.R

/** Renders an assistant answer: optional reasoning block + lightweight Markdown. */
@Composable
fun MessageContent(text: String, streaming: Boolean) {
    val parts = remember(text) { splitThinking(text) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (parts.thinking != null) {
            ThinkingBlock(parts.thinking, inProgress = streaming && parts.thinkingOpen)
        }
        if (parts.answer.isNotBlank()) {
            MarkdownText(parts.answer)
        }
    }
}

private data class ThinkingParts(val thinking: String?, val answer: String, val thinkingOpen: Boolean)

private fun splitThinking(text: String): ThinkingParts {
    val start = text.indexOf("<think>")
    if (start < 0) return ThinkingParts(null, text, false)
    val end = text.indexOf("</think>", start)
    if (end < 0) {
        return ThinkingParts(text.substring(start + 7).trim(), text.substring(0, start), true)
    }
    val answer = text.substring(0, start) + text.substring(end + 8)
    return ThinkingParts(text.substring(start + 7, end).trim(), answer.trim(), false)
}

@Composable
private fun ThinkingBlock(text: String, inProgress: Boolean) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val show = expanded || inProgress
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column(Modifier.clickable { expanded = !expanded }.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Psychology, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    stringResource(if (inProgress) R.string.reasoning_in_progress else R.string.reasoning),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 6.dp).weight(1f),
                )
                Icon(if (show) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null)
            }
            if (show && text.isNotEmpty()) {
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

private sealed interface Block {
    data class Paragraph(val text: String) : Block
    data class Heading(val text: String, val level: Int) : Block
    data class Bullet(val text: String, val marker: String, val indent: Int) : Block
    data class Code(val code: String, val language: String) : Block
}

private val ORDERED = Regex("^(\\d{1,3})[.)]\\s+(.*)$")

private fun parseBlocks(text: String): List<Block> {
    val blocks = mutableListOf<Block>()
    val paragraph = StringBuilder()
    fun flush() {
        if (paragraph.isNotBlank()) blocks += Block.Paragraph(paragraph.toString().trim())
        paragraph.clear()
    }

    val lines = text.lines()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trimStart()
        when {
            trimmed.startsWith("```") -> {
                flush()
                val lang = trimmed.removePrefix("```").trim()
                val code = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                    if (code.isNotEmpty()) code.append('\n')
                    code.append(lines[i])
                    i++
                }
                blocks += Block.Code(code.toString(), lang)
            }
            trimmed.startsWith("#") && trimmed.takeWhile { it == '#' }.length <= 6 &&
                trimmed.getOrNull(trimmed.takeWhile { it == '#' }.length) == ' ' -> {
                flush()
                val level = trimmed.takeWhile { it == '#' }.length
                blocks += Block.Heading(trimmed.substring(level).trim(), level)
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ") -> {
                flush()
                val indent = (line.length - trimmed.length) / 2
                blocks += Block.Bullet(trimmed.substring(2).trim(), "•", indent)
            }
            ORDERED.matches(trimmed) -> {
                flush()
                val m = ORDERED.find(trimmed)!!
                val indent = (line.length - trimmed.length) / 2
                blocks += Block.Bullet(m.groupValues[2], m.groupValues[1] + ".", indent)
            }
            trimmed.isEmpty() -> flush()
            else -> {
                if (paragraph.isNotEmpty()) paragraph.append('\n')
                paragraph.append(line)
            }
        }
        i++
    }
    flush()
    return blocks
}

@Composable
private fun MarkdownText(text: String) {
    val blocks = remember(text) { parseBlocks(text) }
    val codeBackground = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEach { block ->
            when (block) {
                is Block.Paragraph -> Text(
                    inlineMarkdown(block.text, codeBackground),
                    style = MaterialTheme.typography.bodyLarge,
                )
                is Block.Heading -> Text(
                    inlineMarkdown(block.text, codeBackground),
                    style = when (block.level) {
                        1 -> MaterialTheme.typography.titleLarge
                        2 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleSmall
                    },
                    fontWeight = FontWeight.SemiBold,
                )
                is Block.Bullet -> Row(Modifier.padding(start = (block.indent * 16).dp)) {
                    Text(block.marker + " ", style = MaterialTheme.typography.bodyLarge)
                    Text(inlineMarkdown(block.text, codeBackground), style = MaterialTheme.typography.bodyLarge)
                }
                is Block.Code -> Surface(
                    color = codeBackground,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(10.dp)) {
                        if (block.language.isNotEmpty()) {
                            Text(
                                block.language,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(
                            block.code,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                            softWrap = false,
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                        )
                    }
                }
            }
        }
    }
}

/** **bold**, *italic*, `code` */
private fun inlineMarkdown(text: String, codeBackground: Color): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text.substring(i + 2, end)) }
                    i = end + 2
                } else {
                    append("**")
                    i += 2
                }
            }
            c == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground)) {
                        append(text.substring(i + 1, end))
                    }
                    i = end + 1
                } else {
                    append(c)
                    i++
                }
            }
            c == '*' && i + 1 < text.length && !text[i + 1].isWhitespace() -> {
                val end = text.indexOf('*', i + 1)
                if (end > i + 1 && !text[end - 1].isWhitespace() && text.substring(i + 1, end).none { it == '\n' }) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(text.substring(i + 1, end)) }
                    i = end + 1
                } else {
                    append(c)
                    i++
                }
            }
            else -> {
                append(c)
                i++
            }
        }
    }
}
