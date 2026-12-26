package com.rpgengine.app

import com.rpgengine.app.data.local.entity.MessageEntity
import com.rpgengine.app.domain.chat.*
import com.rpgengine.app.domain.memory.Milestones
import com.rpgengine.app.ui.screens.settings.AppReleases
import org.junit.Assert.*
import org.junit.Test

class RoundWindowTest {
    @Test fun pendingQuestionDoesNotDisplaceCompletedPairs() {
        val rows = (1..40).flatMap { n ->
            val u = MessageEntity("u$n","s","user","原文$n",createdAt=n.toLong(),turnId="t$n")
            listOf(u,u.copy(id="a$n",role="assistant",generationStatus=if (n%3==0) "failed" else "complete"))
        } + MessageEntity("now","s","user","继续",createdAt=100,turnId="now")
        val sent = rows.chatWindow()
        assertEquals(32,sent.size)
        assertEquals("now",sent.last().id)
        assertEquals(15,sent.count { it.role=="assistant" })
        assertEquals(20,rows.dropLast(1).recentRounds(10).size)
        assertTrue(sent.all { it.accepted() })
    }
    @Test fun removeFillerKeepCommitments() {
        assertEquals("双方约定周三再见",Milestones.clean("双方寒暄。双方约定周三再见。双方约定周三再见。"))
        assertTrue(Milestones.clean("嗯。好的。暂无重要变化。").isEmpty())
    }
    @Test fun onlyNewOfficialRelease() {
        val json = """{"tag_name":"v0.10.0","assets":[{"browser_download_url":"${AppReleases.releases}/download/v0.10.0/RPG-Engine-0.10.0-beta.apk"}]}"""
        assertNotNull(AppReleases.parse(json,"0.9.0"))
        assertNull(AppReleases.parse(json,"0.10.0"))
        assertNull(AppReleases.parse(json,"1.0.0"))
        assertTrue(runCatching { AppReleases.parse(json.replace("github.com","example.org"),"0.9.0") }.isFailure)
    }
}
