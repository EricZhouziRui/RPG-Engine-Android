package com.rpgengine.app.domain.memory

import com.rpgengine.app.data.local.entity.MessageEntity
import com.rpgengine.app.domain.chat.RegenerationPlanner
import org.junit.Assert.*
import org.junit.Test

class PersonArchiveTest {
    @Test fun adjacentPronounIsACueNotAConfirmedFact() {
        val rows = listOf(line(1,"邻居叫苏晴。"),line(2,"她对核桃过敏。"),line(3,"苏晴有什么忌口？"))
        val recalled = PersonArchive.recall(rows,emptyList()).text
        assertTrue(recalled, "指代待确认「她对核桃过敏」" in recalled)
        assertFalse("第2轮" in recalled)
        val pair = listOf(line(1,"我的同学苏晴和我的同事林舟，今天来做客。"),line(2,"她喜欢绿茶。"))
        assertFalse(PersonArchive.cards(pair,emptyList()).any { c -> c.notes.any { "绿茶" in it.text } })
    }
    @Test fun aliasOnNextLineAndPersistentLocalIndex() {
        val rows = listOf(line(1,"【你的人设】\\姓名：陆川\\小名：阿川\\年龄：29岁\\职业：木匠"),
            line(1,"收到","assistant"), line(2,"阿川几岁？"))
        val index = PersonArchive.indexEntries(rows,emptyList())
        assertEquals(listOf("陆川"),index.map { it.summary })
        val card = PersonArchive.cards(rows,index).single()
        assertEquals(listOf("阿川"),card.aliases)
        assertTrue("29岁" in PersonArchive.recall(rows,index).text)
    }

    @Test fun overlappingNamesAndIdenticalNicknamesDoNotMergeProfiles() {
        val rows = listOf(line(1,"林安是我的同学，外号小安。林安安是我的同事，外号小安。"),
            line(2,"小安是谁？"))
        val cards = PersonArchive.cards(rows, emptyList())
        assertEquals(2,cards.size)
        val shorter = cards.single { it.name == "林安" }
        assertFalse(shorter.notes.any { "同事" in it.text })
        assertEquals(2,PersonArchive.recall(rows,emptyList()).names.size)
    }
    private fun line(n: Int, text: String, role: String = "user") =
        MessageEntity("$role$n", "test", role, text, createdAt = 2L*n + if (role == "user") 0 else 1, turnId = "t$n")

    @Test fun retrievesByAliasAfterHundredsOfTurns() {
        val rows = listOf(line(1,"我们来演一场戏"), line(2,"我的同事叫林舟，外号小北，是个修表师。她对芒果过敏。")) +
            (3..300).map { line(it,"去街上逛一逛吧。") } + line(301, "小北不能吃什么？")
        val recall = PersonArchive.recall(rows, emptyList())
        assertTrue(recall.text, "林舟" in recall.names)
        assertTrue("芒果" in recall.text && "修表师" in recall.text)
        assertTrue(recall.text.length < 2500)
    }

    @Test fun separatesPeopleAndPreservesCorrection() {
        val rows = listOf(line(1,"林舟是我的同事，喜欢蓝色。沈禾是我的室友，喜欢橙色。"),
            line(2,"更正设定，林舟不是同事，是我的表弟。"), line(3,"林舟是律师吗？"))
        val cards = PersonArchive.cards(rows, emptyList())
        assertEquals(setOf("林舟","沈禾"),cards.map { it.name }.toSet())
        val notes = cards.single { it.name == "林舟" }.notes
        assertEquals("修正", notes.first().kind)
        assertFalse(notes.any { "橙色" in it.text || "律师" in it.text })
    }

    @Test fun noReconstructionFromAbandonedDraftsOrGuesses() {
        val rows = listOf(line(1,"我有个朋友叫阿竹。"),line(2,"阿竹住在云城。","assistant"),
            line(3,"阿竹喜欢茶").copy(isSuperseded=true), line(4,"阿竹住哪里？"))
        val recall = PersonArchive.recall(rows,emptyList())
        assertTrue(recall.text, "阿竹" in recall.names)
        assertFalse("云城" in recall.text || "喜欢茶" in recall.text)
    }

    @Test fun modelNamesMustMatchTheOriginalPlayerPassage() {
        val rows = listOf(line(1,"门口等着钟岚，手里提着画箱。"),line(1,"门外的张明。","assistant"))
        val hints = MemoryExtractionParser.parse("""{"people":[{"name":"钟岚","evidence":"门口等着钟岚"},{"name":"张明","evidence":"门外的张明"},{"name":"蓝雨","evidence":"门口等着钟岚"}]}""").people
        val verified = PersonArchive.verifiedHints(hints, rows, rows.last())
        assertEquals("钟岚", verified.single().summary)
        assertEquals("钟岚", PersonArchive.cards(rows, verified).single().name)
        assertTrue(PersonArchive.cards(rows.map { it.copy(sessionId = "other") }, verified).isEmpty())
    }

    @Test fun olderRevisionCannotAccessFutureFacts() {
        val rows = listOf(line(1,"我叫林榆，喜欢摄影。"), line(1,"收到","assistant"),
            line(2,"林榆喜欢什么？"),line(2,"摄影","assistant"),line(3,"更正设定，林榆喜欢跳舞。"))
        val prefix = RegenerationPlanner.plan(rows, "assistant2").contextMessages
        val response = PersonArchive.recall(prefix, emptyList())
        assertTrue(response.text, "摄影" in response.text && "跳舞" !in response.text)
    }

    @Test fun legacyLookupSurvivesWithoutAnyNameHints() {
        val rows = listOf(line(1, "拎着花篮的闻溪负责保管备用钥匙。"), line(2, "闻溪负责什么？"))
        assertTrue("备用钥匙" in PersonArchive.recall(rows, emptyList()).text)
    }

    @Test fun twoPeopleWithSharedKeywordsDoNotOverwriteEachOther() {
        val old = StoredMemorySnapshot("x","fact","阿竹喜欢雨天",listOf("雨天","喜好"),1)
        val other = MemoryCandidate("fact","小于喜欢雨天",listOf("雨天","喜好"),4)
        assertTrue(MemoryConsolidator.plan(listOf(old),other) is MemoryConsolidation.Insert)
    }
}
