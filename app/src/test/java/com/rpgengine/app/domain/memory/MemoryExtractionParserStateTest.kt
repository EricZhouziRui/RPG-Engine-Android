package com.rpgengine.app.domain.memory

import org.junit.Assert.assertEquals
import org.junit.Test

class MemoryExtractionParserStateTest {
    @Test
    fun parsesLatestCharacterAndSceneState() {
        val raw = """
            {
              "memories": [],
              "summary": "Elara trusts the visitor.",
              "scene": {"location":"lower ring","time":"night","atmosphere":"quiet","presentCharacters":["Elara"],"unresolvedConflicts":["power loss"]},
              "character": {"characterName":"Elara","goals":"restore power","emotion":"guarded","relationshipTension":"growing trust","addressTerms":"visitor","taboos":"do not mention the old crew"},
              "plotThreads": [{"title":"Power loss","description":"The lower ring is dark","status":"open"}]
            }
        """.trimIndent()

        val parsed = MemoryExtractionParser.parse(raw)

        assertEquals("lower ring", parsed.scene?.location)
        assertEquals("Elara", parsed.character?.characterName)
        assertEquals("Power loss", parsed.plotThreads.first().title)
    }
}
