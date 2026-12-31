package com.rpgengine.app

import android.content.Context
import android.content.Intent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.test.platform.app.InstrumentationRegistry
import com.rpgengine.app.ui.components.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class BulletinDeviceTest {
    @Test fun initialDisplayAndReadOnlyReopen() {
        val inst=InstrumentationRegistry.getInstrumentation()
        val ctx=inst.targetContext
        val prefs=ctx.getSharedPreferences("announcement_device_test",Context.MODE_PRIVATE)
        val title=Bulletins.entries.first { it.id=="new-year-2027" }.title
        val activity=inst.startActivitySync(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        fun find(n:AccessibilityNodeInfo?,match:(AccessibilityNodeInfo)->Boolean):AccessibilityNodeInfo? {
            if(n==null || match(n))return n
            for (i in 0 until n.childCount) find(n.getChild(i),match)?.let { return it }
            return null
        }
        fun waitFor(match:(AccessibilityNodeInfo)->Boolean):AccessibilityNodeInfo {
            repeat(45) {
                Thread.sleep(100)
                find(inst.uiAutomation.rootInActiveWindow,match)?.let { return it }
            }
            error("缺少预期公告界面")
        }
        fun tap(label:String) {
            var node=waitFor { it.text?.toString()==label }
            while(!node.isClickable)node=requireNotNull(node.parent)
            assertTrue(node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        }
        fun render(day:LocalDate) {
            inst.runOnMainSync {
                activity.setContent {
                    MaterialTheme {
                        androidx.compose.runtime.key(day) {
                            BulletinHost(prefs,{day}) { list,open ->
                                if(list.isEmpty())androidx.compose.material3.Text("尚未发布")
                                list.forEach { BulletinRow(it,open) }
                            }
                        }
                    }
                }
            }
        }
        try {
            prefs.edit().clear().commit()
            render(LocalDate.of(2026,12,31))
            waitFor { it.text?.toString()=="尚未发布" }
            assertTrue(prefs.all.isEmpty())
            render(LocalDate.of(2027,1,1))
            waitFor { it.text?.toString()=="收下祝福" }
            assertTrue(prefs.getBoolean("new-year-2027",false))
            assertNull(find(inst.uiAutomation.rootInActiveWindow) { it.isEditable })
            if(InstrumentationRegistry.getArguments().getString("showGreeting")=="yes") Thread.sleep(12000)
            tap("收下祝福")
            waitFor { it.text?.contains("幻境公告")==true }
            render(LocalDate.of(2027,1,2))
            Thread.sleep(600)
            assertNull(find(inst.uiAutomation.rootInActiveWindow) { it.text?.toString()=="收下祝福" })
            tap(title)
            waitFor { it.text?.toString()=="收下祝福" }
            tap("收下祝福")
        } finally {
            inst.runOnMainSync { activity.finish() }
            prefs.edit().clear().commit()
        }
    }
}
