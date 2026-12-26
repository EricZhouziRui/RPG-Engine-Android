package com.rpgengine.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class PasteDeviceTest {
    @Test fun pasteViaMenu() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("testPaste") == "true")
        val inst = InstrumentationRegistry.getInstrumentation()
        val activity = inst.startActivitySync(Intent(inst.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val manager = activity.getSystemService(ClipboardManager::class.java)
        val sample = "月光下\nWhisper 628"
        var created = false
        fun find(node: AccessibilityNodeInfo?, match: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
            if (node == null || match(node)) return node
            for (i in 0 until node.childCount) find(node.getChild(i),match)?.let { return it }
            return null
        }
        fun waitNode(match: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
            repeat(30) {
                Thread.sleep(120)
                find(inst.uiAutomation.rootInActiveWindow,match)?.let { return it }
            }
            error("UI node not found")
        }
        fun tap(node: AccessibilityNodeInfo) {
            var target = node
            while (!target.isClickable) target = requireNotNull(target.parent)
            assertTrue(target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        }
        try {
            waitNode { it.isEditable && it.text.isNullOrEmpty() }
            if (!manager.hasPrimaryClip()) {
                manager.setPrimaryClip(ClipData.newPlainText("test", sample))
                created = true
            }
            // Compare only on device. Never log the clipboard, replace an existing clip or press Send.
            val clip = requireNotNull(manager.primaryClip)
            val expected = (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).text }.joinToString("\n")
            assumeTrue(expected.isNotEmpty() && expected.length < 32000)
            tap(waitNode { it.contentDescription?.contains("粘贴、照片和文件") == true })
            tap(waitNode { it.text?.toString()?.trim() == "粘贴" })
            waitNode { it.isEditable && it.text?.toString() == expected }
        } finally {
            if (created && manager.primaryClip?.getItemAt(0)?.text?.toString() == sample) manager.clearPrimaryClip()
            inst.runOnMainSync { activity.finish() }
        }
    }
}
