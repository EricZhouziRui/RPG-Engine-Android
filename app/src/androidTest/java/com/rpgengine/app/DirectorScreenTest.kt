package com.rpgengine.app

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import com.rpgengine.app.domain.director.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.UUID

class DirectorScreenTest {
    @Test fun previewAndUndo()=runBlocking<Unit> {
        val inst=InstrumentationRegistry.getInstrumentation()
        assumeTrue(InstrumentationRegistry.getArguments().getString("directorScreen")=="yes")
        val app=inst.targetContext.applicationContext as RpgEngineApplication
        val c=app.appContainer
        val title="导演测试-"+UUID.randomUUID().toString().take(6)
        val id=c.sessionRepository.create("deepseek","deepseek-flash",title).id
        fun find(n: AccessibilityNodeInfo?, match: (AccessibilityNodeInfo)->Boolean):AccessibilityNodeInfo? {
            if (n==null || match(n)) return n
            for(i in 0 until n.childCount)find(n.getChild(i),match)?.let {return it}
            return null
        }
        fun get(label:String,times:Int=50,match:(AccessibilityNodeInfo)->Boolean):AccessibilityNodeInfo {
            repeat(times){
                Thread.sleep(100)
                find(inst.uiAutomation.rootInActiveWindow,match)?.let{return it}
            }
            error("UI missing: $label")
        }
        fun tap(n:AccessibilityNodeInfo) {
            var target=n
            while(!target.isClickable) target=requireNotNull(target.parent)
            assertTrue(target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        }
        fun label(s:String,times:Int=50)=get(s,times){it.text?.toString()==s || it.contentDescription?.toString()==s}
        fun touch(x:Float,y:Float){
            val start=SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)) {
                val e=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,x,y,0)
                e.source=InputDevice.SOURCE_TOUCHSCREEN
                inst.uiAutomation.injectInputEvent(e,true)
                e.recycle()
            }
        }
        try {
            c.messageRepository.insert(id,"user","我们来玩角色扮演。你扮演林舟，性格谨慎。","first",createdAt=1)
            c.messageRepository.insert(id,"assistant","他点头。","first",createdAt=2)
            val activity=inst.startActivitySync(Intent(app,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            tap(label("历史对话"))
            Thread.sleep(500)
            tap(label(title))
            Thread.sleep(500)
            tap(label("剧情主动性，均衡"))
            tap(label("轻推"))
            tap(label("关闭档位"))
            Thread.sleep(600)
            assertEquals("GENTLE",c.database.rpgStateDao().drive(id))
            val dm=activity.resources.displayMetrics
            val pos=android.graphics.Rect()
            label("历史对话").getBoundsInScreen(pos)
            repeat(3){touch(dm.widthPixels-pos.centerX().toFloat(),pos.centerY().toFloat());Thread.sleep(90)}
            label("AI 调整")
            val input=get("editor"){it.isEditable}
            assertTrue(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"只让林舟在下一轮说话更慢一点")
            }))
            tap(label("预览调整"))
            label("修改预览",500)
            assertTrue(c.database.rpgStateDao().controls(id).isEmpty())
            tap(label("从下一轮应用"))
            label("已保存，可在规则页或修改历史中撤销。")
            val change=Revision.read(c.database.rpgStateDao().controls(id).first())
            assertTrue(change.rules.isNotEmpty())
            assertEquals(DurationKind.ONCE,change.rules.first().duration)
            tap(label("撤销"))
            tap(label("恢复"))
            Thread.sleep(700)
            assertTrue(Revision.read(c.database.rpgStateDao().controls(id).first()).rules.isEmpty())
            assertEquals(2,c.messageRepository.allMessages(id).size)
            inst.runOnMainSync { activity.finish() }
        } finally { c.sessionRepository.delete(id) }
    }
}
