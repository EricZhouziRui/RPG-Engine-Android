package com.rpgengine.app.ui.components

sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class UnorderedList(val items: List<String>) : MarkdownBlock
    data class OrderedList(val items: List<String>) : MarkdownBlock
    data class Quote(val text: String) : MarkdownBlock
    data class CodeBlock(val language: String?, val code: String) : MarkdownBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
    data object Divider : MarkdownBlock
    data object Blank : MarkdownBlock
}

object MarkdownBlockParser {
    private val orderedPattern = Regex("""^\s*\d+[.)]\s+(.*)$""")
    private val unorderedPattern = Regex("""^\s*[-*+]\s+(.*)$""")
    private val headingPattern = Regex("""^(#{1,6})\s+(.*)$""")
    private val separatorPattern = Regex("""^\s*\|?\s*:?-{3,}:?\s*(\|\s*:?-{3,}:?\s*)+\|?\s*$""")

    fun parse(markdown: String): List<MarkdownBlock> {
        val lines = markdown.replace("\r\n", "\n").split('\n')
        val blocks = mutableListOf<MarkdownBlock>()
        var index = 0

        while (index < lines.size) {
            val line = lines[index]
            if (line.isBlank()) { index++; continue }

            if (line.trimStart().startsWith("```")) {
                val language = line.trim().removePrefix("```").trim().ifBlank { null }
                val code = mutableListOf<String>()
                index++
                while (index < lines.size && !lines[index].trimStart().startsWith("```")) {
                    code += lines[index]
                    index++
                }
                if (index < lines.size) index++
                blocks += MarkdownBlock.CodeBlock(language, code.joinToString("\n"))
                continue
            }

            val heading = headingPattern.matchEntire(line.trim())
            if (heading != null) {
                blocks += MarkdownBlock.Heading(heading.groupValues[1].length, heading.groupValues[2])
                index++
                continue
            }

            if (line.trim().matches(Regex("""^(\*\s*){3,}$|^(_\s*){3,}$|^(-\s*){3,}$"""))) {
                blocks += MarkdownBlock.Divider
                index++
                continue
            }

            if (looksLikeTable(lines, index)) {
                val headers = parseRow(line)
                index += 2
                val rows = mutableListOf<List<String>>()
                while (index < lines.size && lines[index].contains('|') && lines[index].isNotBlank()) {
                    rows += parseRow(lines[index])
                    index++
                }
                blocks += MarkdownBlock.Table(headers, rows)
                continue
            }

            if (line.trimStart().startsWith(">")) {
                val quote = mutableListOf<String>()
                while (index < lines.size && lines[index].trimStart().startsWith(">")) {
                    quote += lines[index].trimStart().removePrefix(">").trimStart()
                    index++
                }
                blocks += MarkdownBlock.Quote(quote.joinToString("\n"))
                continue
            }

            if (unorderedPattern.matches(line)) {
                val items = mutableListOf<String>()
                while (index < lines.size && unorderedPattern.matches(lines[index])) {
                    items += unorderedPattern.matchEntire(lines[index])!!.groupValues[1]
                    index++
                }
                blocks += MarkdownBlock.UnorderedList(items)
                continue
            }

            if (orderedPattern.matches(line)) {
                val items = mutableListOf<String>()
                while (index < lines.size && orderedPattern.matches(lines[index])) {
                    items += orderedPattern.matchEntire(lines[index])!!.groupValues[1]
                    index++
                }
                blocks += MarkdownBlock.OrderedList(items)
                continue
            }

            val paragraphLines = mutableListOf<String>()
            while (index < lines.size && lines[index].isNotBlank() && !isBlockStart(lines, index)) {
                paragraphLines += lines[index].trim()
                index++
            }
            if (paragraphLines.isNotEmpty()) {
                blocks += MarkdownBlock.Paragraph(paragraphLines.joinToString(" "))
            } else {
                index++
            }
        }
        return blocks
    }

    private fun isBlockStart(lines: List<String>, index: Int): Boolean {
        val line = lines[index]
        return line.trimStart().startsWith("```") ||
            headingPattern.matches(line.trim()) ||
            line.trimStart().startsWith(">") ||
            unorderedPattern.matches(line) ||
            orderedPattern.matches(line) ||
            line.trim().matches(Regex("""^(\*\s*){3,}$|^(_\s*){3,}$|^(-\s*){3,}$""")) ||
            looksLikeTable(lines, index)
    }

    private fun looksLikeTable(lines: List<String>, index: Int): Boolean {
        if (index + 1 >= lines.size || !lines[index].contains('|')) return false
        return lines[index + 1].trim().matches(separatorPattern)
    }

    private fun parseRow(line: String): List<String> {
        return line.trim().removePrefix("|").removeSuffix("|")
            .split('|')
            .map { it.trim() }
    }
}
