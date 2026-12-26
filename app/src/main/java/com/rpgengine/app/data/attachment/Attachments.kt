package com.rpgengine.app.data.attachment

import android.util.Base64
import java.io.File
import java.util.UUID
import kotlinx.serialization.json.*

data class InputAttachment(val name: String, val text: String = "", val pages: List<ByteArray> = emptyList()) {
    val id = UUID.randomUUID().toString()
    val description get() = when {
        text.isNotEmpty() -> "${text.length} 字符"
        name.endsWith(".pdf", true) -> "${pages.size} 页"
        else -> "照片"
    }
}

object Attachments {
    const val MAX_CHARS = 32000
    const val MAX_ITEMS = 6
    fun validate(items: List<InputAttachment>) {
        require(items.size <= MAX_ITEMS && items.sumOf { it.pages.size } <= MAX_ITEMS) { "一次最多 6 个附件，照片和 PDF 合计最多 6 页" }
        require(items.sumOf { it.text.length } <= MAX_CHARS) { "文件文字合计最多 32000 字符，请拆分发送" }
        require(items.sumOf { item -> item.pages.sumOf { it.size } } <= 4_000_000) { "图片合计过大，请分次发送" }
    }

    fun compose(caption: String, items: List<InputAttachment>): String = buildString {
        append(caption.ifBlank { "请阅读附件并概括主要内容。" })
        items.forEach {
            append("\n\n【附件·").append(it.name).append("】\n")
            if (it.text.isNotEmpty()) append(it.text)
            else append("（图片输入，").append(it.pages.size).append(" 张）")
        }
    }

    fun meta(json: String) = runCatching { Json.parseToJsonElement(json) as? JsonObject }.getOrNull()
    fun keys(meta: JsonObject?): List<String> = (meta?.get("images") as? JsonArray).orEmpty()
        .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    fun imageUrl(bytes: ByteArray) = "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
}

// The database stores labels and opaque IDs only. Never keep gallery URI grants or full-size originals.
class AttachmentStore(private val root: File) {
    private fun folder(id: String) = File(root, UUID.fromString(id).toString())
    fun image(session: String, key: String) = File(folder(session), UUID.fromString(key).toString() + ".jpg")

    fun save(session: String, caption: String, items: List<InputAttachment>): String {
        Attachments.validate(items)
        val files = mutableListOf<File>()
        try {
            val pages = items.flatMap { it.pages }
            if (pages.isNotEmpty()) folder(session).mkdirs()
            return buildJsonObject {
                put("caption", caption)
                putJsonArray("files") { items.forEach { add(JsonPrimitive(it.name)) } }
                putJsonArray("images") {
                    pages.forEach {
                        val key = UUID.randomUUID().toString()
                        val file = image(session, key)
                        files.add(file)
                        file.writeBytes(it)
                        add(JsonPrimitive(key))
                    }
                }
            }.toString()
        } catch (e: Exception) {
            files.forEach { it.delete() }
            throw e
        }
    }

    fun read(session: String, json: String) = Attachments.keys(Attachments.meta(json)).map { key ->
        val file = image(session, key)
        check(file.isFile) { "原图片不可用，请重新添加照片或 PDF" }
        Attachments.imageUrl(file.readBytes())
    }

    fun discard(session: String, json: String) {
        Attachments.keys(Attachments.meta(json)).forEach { image(session, it).delete() }
    }

    fun deleteSession(session: String) {
        val dir = runCatching { folder(session) }.getOrNull() ?: return
        dir.listFiles()?.forEach { it.delete() }
        dir.delete()
    }
}
