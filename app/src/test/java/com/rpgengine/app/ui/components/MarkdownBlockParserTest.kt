package com.rpgengine.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownBlockParserTest {
    @Test
    fun parsesHeadingsListsQuoteCodeAndTable() {
        val markdown = """
            # 标题

            一段普通文字。

            - 第一项
            - 第二项

            > 一段引用

            ```kotlin
            val answer = 42
            ```

            | 角色 | 关系 |
            | --- | --- |
            | 阿岚 | 同伴 |
            | 伊芙 | 对手 |

            ---
        """.trimIndent()

        val blocks = MarkdownBlockParser.parse(markdown)

        assertTrue(blocks.any { it is MarkdownBlock.Heading && it.text == "标题" && it.level == 1 })
        assertTrue(blocks.any { it is MarkdownBlock.Paragraph && it.text == "一段普通文字。" })
        assertTrue(blocks.any { it is MarkdownBlock.UnorderedList && it.items == listOf("第一项", "第二项") })
        assertTrue(blocks.any { it is MarkdownBlock.Quote && it.text == "一段引用" })
        assertTrue(blocks.any { it is MarkdownBlock.CodeBlock && it.language == "kotlin" && it.code.contains("answer") })
        assertTrue(blocks.any { it is MarkdownBlock.Table && it.headers == listOf("角色", "关系") && it.rows.size == 2 })
        assertTrue(blocks.any { it is MarkdownBlock.Divider })
    }

    @Test
    fun keepsBlankLinesInsideOrdinaryParagraphsButNotAsBlocks() {
        val blocks = MarkdownBlockParser.parse("第一行\n\n第二行")
        assertEquals(2, blocks.count { it is MarkdownBlock.Paragraph })
        assertTrue(blocks.none { it is MarkdownBlock.Blank })
    }
}
