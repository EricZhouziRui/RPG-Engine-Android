package com.rpgengine.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier
) {
    val blocks = androidx.compose.runtime.remember(text) { MarkdownBlockParser.parse(text) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> Text(
                    text = block.text,
                    style = when (block.level) {
                        1 -> MaterialTheme.typography.headlineMedium
                        2 -> MaterialTheme.typography.titleLarge
                        else -> MaterialTheme.typography.titleMedium
                    },
                    color = MaterialTheme.colorScheme.onSurface
                )
                is MarkdownBlock.Paragraph -> Text(
                    text = inlineMarkdown(block.text, MaterialTheme.colorScheme.primary),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                is MarkdownBlock.UnorderedList -> Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    block.items.forEach { item ->
                        Row(verticalAlignment = Alignment.Top) {
                            Text("•", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 9.dp))
                            Text(inlineMarkdown(item, MaterialTheme.colorScheme.primary), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                is MarkdownBlock.OrderedList -> Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    block.items.forEachIndexed { index, item ->
                        Row(verticalAlignment = Alignment.Top) {
                            Text("${index + 1}.", color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(28.dp))
                            Text(inlineMarkdown(item, MaterialTheme.colorScheme.primary), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                is MarkdownBlock.Quote -> Row {
                    Box(
                        Modifier
                            .width(2.dp)
                            .fillMaxHeight()
                            .padding(top = 2.dp)
                            .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f), RoundedCornerShape(2.dp))
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        inlineMarkdown(block.text, MaterialTheme.colorScheme.secondary),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                    )
                }
                is MarkdownBlock.CodeBlock -> CodeBlock(block)
                is MarkdownBlock.Table -> MarkdownTable(block)
                MarkdownBlock.Divider -> HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 4.dp))
                MarkdownBlock.Blank -> Unit
            }
        }
    }
}

@Composable
private fun CodeBlock(block: MarkdownBlock.CodeBlock) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    ) {
        Column(Modifier.padding(14.dp)) {
            if (!block.language.isNullOrBlank()) {
                Text(block.language.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.height(6.dp))
            }
            Text(
                text = block.code,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.horizontalScroll(rememberScrollState())
            )
        }
    }
}

@Composable
private fun MarkdownTable(block: MarkdownBlock.Table) {
    val columns = maxOf(block.headers.size, block.rows.maxOfOrNull { it.size } ?: 0)
    val cellWidth = when {
        columns <= 2 -> 156.dp
        columns == 3 -> 138.dp
        else -> 120.dp
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = Modifier.horizontalScroll(rememberScrollState())
    ) {
        Column(Modifier.width(cellWidth * columns)) {
            TableRow(block.headers, cellWidth, header = true)
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            block.rows.forEachIndexed { index, row ->
                TableRow(row, cellWidth, header = false)
                if (index != block.rows.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))
            }
        }
    }
}

@Composable
private fun TableRow(cells: List<String>, cellWidth: androidx.compose.ui.unit.Dp, header: Boolean) {
    Row(Modifier.fillMaxWidth()) {
        cells.forEachIndexed { index, cell ->
            Box(
                modifier = Modifier.width(cellWidth).padding(horizontal = 11.dp, vertical = 10.dp)
            ) {
                Text(
                    text = inlineMarkdown(cell, MaterialTheme.colorScheme.primary),
                    style = if (header) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium,
                    fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal
                )
            }
            if (index != cells.lastIndex) {
                Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)))
            }
        }
    }
}

private val inlinePattern = Regex("""(\*\*[^*]+\*\*|__[^_]+__|~~[^~]+~~|`[^`]+`|\[[^\]]+\]\([^)]+\)|\*[^*]+\*|_[^_]+_)""")

private fun inlineMarkdown(text: String, accent: Color): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    inlinePattern.findAll(text).forEach { match ->
        append(text.substring(cursor, match.range.first))
        val token = match.value
        when {
            token.startsWith("**") || token.startsWith("__") -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                append(token.drop(2).dropLast(2))
            }
            token.startsWith("~~") -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                append(token.drop(2).dropLast(2))
            }
            token.startsWith("`") -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, color = accent)) {
                append(token.drop(1).dropLast(1))
            }
            token.startsWith("[") -> {
                val label = token.substringAfter('[').substringBefore("](")
                val url = token.substringAfter("](", "").dropLast(1)
                if (url.isNotBlank()) {
                    withLink(LinkAnnotation.Url(url)) {
                        withStyle(SpanStyle(color = accent, textDecoration = TextDecoration.Underline)) { append(label) }
                    }
                } else append(token)
            }
            else -> withStyle(SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)) {
                append(token.drop(1).dropLast(1))
            }
        }
        cursor = match.range.last + 1
    }
    append(text.substring(cursor))
}
