package com.rpgengine.app

import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class SearchDeviceTest {
    @Test fun searchAndJump() = runBlocking<Unit> {
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext.applicationContext as RpgEngineApplication
        val c = app.appContainer
        val token = "雨巷" + UUID.randomUUID().toString().take(8)
        val session = c.sessionRepository.create("deepseek","deepseek-flash","临时检索测试")
        fun find(n: AccessibilityNodeInfo?, match: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
            if (n == null || match(n)) return n
            for (i in 0 until n.childCount) find(n.getChild(i),match)?.let { return it }
            return null
        }
        fun get(label: String, match: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
            repeat(45) {
                Thread.sleep(100)
                find(inst.uiAutomation.rootInActiveWindow,match)?.let { return it }
            }
            error("Missing UI: $label")
        }
        fun click(node: AccessibilityNodeInfo) {
            var target = node
            while (!target.isClickable) target = requireNotNull(target.parent)
            assertTrue(target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        }
        try {
            for (i in 1..18) {
                c.messageRepository.insert(session.id,"user",if (i==2) "第一次看到$token" else "第$i 段", "turn$i",createdAt=i*2L)
                c.messageRepository.insert(session.id,"assistant",if (i==12) "经过$token" else "继续走了一段路。","turn$i",createdAt=i*2L+1)
            }
            val activity = inst.startActivitySync(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            click(get("drawer"){ it.contentDescription?.toString()=="历史对话" })
            Thread.sleep(500)
            val search = get("search"){ it.isEditable }
            assertTrue(search.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,token)
            }))
            click(get("two results"){ it.text?.contains("2 条匹配消息")==true })
            get("first result"){ it.text?.toString()=="1/2" }
            get("assistant in chat"){ it.text?.toString()=="经过$token" }
            click(get("older"){ it.contentDescription?.toString()=="更早一条" })
            get("next result"){ it.text?.toString()=="2/2" }
            get("user in chat"){ it.text?.toString()=="第一次看到$token" }
            click(get("close"){ it.contentDescription?.toString()=="退出搜索" })
            inst.runOnMainSync { activity.finish() }
        } finally {
            c.sessionRepository.delete(session.id)
        }
    }
}
