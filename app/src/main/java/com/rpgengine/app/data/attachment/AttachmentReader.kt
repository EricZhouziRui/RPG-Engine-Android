package com.rpgengine.app.data.attachment

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Xml
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.zip.ZipInputStream
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import org.xmlpull.v1.XmlPullParser

object AttachmentReader {
    private val textTypes = setOf("txt","text","md","markdown","csv","tsv","json","jsonl","xml","yaml","yml",
        "log","srt","html","htm","css","js","py","kt","java","ini","sql","toml")
    private val images = setOf("jpg","jpeg","png","webp","bmp","gif","heif","heic","avif")

    suspend fun read(context: Context, uri: Uri, remaining: Int): InputAttachment {
        require(uri.scheme == "content") { "请在系统文件选择器中重新选择" }
        val resolver = context.contentResolver
        val mime = resolver.getType(uri).orEmpty()
        val label = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull().orEmpty().replace(Regex("""[\r\n\t【】]"""), " ").takeLast(96)
        val ext = label.substringAfterLast('.', "").lowercase()
        fun stream() = resolver.openInputStream(uri) ?: error("无法读取文件")
        return when {
            ext == "pdf" || mime == "application/pdf" -> {
                val pages = stream().use { pdf(context, it, remaining) }
                InputAttachment(label.ifBlank { "文档.pdf" }, pages = pages)
            }
            ext in images || mime.startsWith("image/") -> {
                require(remaining > 0) { "照片和 PDF 合计最多 6 页" }
                val source = ImageDecoder.createSource(resolver, uri)
                val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    val scale = minOf(1.0, 1600.0 / maxOf(w,h))
                    decoder.setTargetSize(maxOf(1,(w*scale).toInt()), maxOf(1,(h*scale).toInt()))
                }
                InputAttachment(label.ifBlank { "照片" }, pages = listOf(jpeg(bitmap)))
            }
            ext == "docx" || mime.endsWith("wordprocessingml.document") ->
                InputAttachment(label.ifBlank { "文档.docx" }, docx(stream()))
            ext in textTypes || mime.startsWith("text/") || mime == "application/json" ->
                InputAttachment(label.ifBlank { "文本" }, plain(stream().use { bounded(it, 256_000) }))
            else -> error("支持照片、TXT、Markdown、DOCX、PDF、CSV、JSON 等文本文件")
        }
    }

    internal fun bounded(stream: InputStream, max: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = stream.read(buffer)
            if (n < 0) break
            require(output.size() + n <= max) { "文件过大，请拆分后发送" }
            output.write(buffer, 0, n)
        }
        return output.toByteArray()
    }

    internal fun plain(bytes: ByteArray): String {
        val utf16 = bytes.size >= 2 && ((bytes[0].toInt() == -1 && bytes[1].toInt() == -2) ||
            (bytes[0].toInt() == -2 && bytes[1].toInt() == -1))
        val text = if (utf16) bytes.toString(Charsets.UTF_16) else runCatching {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        }.getOrElse { charset("GB18030").newDecoder().decode(ByteBuffer.wrap(bytes)).toString() }
        return checked(text.removePrefix("\uFEFF"))
    }

    private fun checked(text: String): String {
        require(text.isNotBlank() && '\u0000' !in text) { "文件为空或无法提取文字" }
        require(text.length <= Attachments.MAX_CHARS) { "文件超过 32000 字符，请拆分后发送" }
        return text
    }

    fun docx(stream: InputStream): String {
        val output = StringBuilder()
        ZipInputStream(stream).use { zip ->
            var remaining = 8_000_000
            repeat(256) {
                val entry = zip.nextEntry ?: error("没有找到 Word 正文")
                if (entry.name == "word/document.xml") {
                    val xml = bounded(zip, minOf(remaining, 2_000_000)).toString(Charsets.UTF_8)
                    require("<!DOCTYPE" !in xml && "<!ENTITY" !in xml) { "文档包含不支持的 XML 声明" }
                    val reader = Xml.newPullParser()
                    reader.setInput(xml.reader())
                    while (reader.next() != XmlPullParser.END_DOCUMENT) {
                        if (reader.eventType == XmlPullParser.START_TAG) when (reader.name) {
                            "t" -> output.append(reader.nextText())
                            "tab" -> output.append('\t')
                            "br" -> output.append('\n')
                        } else if (reader.eventType == XmlPullParser.END_TAG && reader.name == "p") output.append('\n')
                    }
                    return checked(output.toString().trim())
                }
                val buffer = ByteArray(8192)
                while (true) {
                    val count = zip.read(buffer)
                    if (count < 0) break
                    remaining -= count
                    require(remaining >= 0) { "Word 文档过大，请拆分" }
                }
            }
        }
        error("无法读取 Word 正文，请另存为 TXT")
    }

    suspend fun pdf(context: Context, input: InputStream, remaining: Int): List<ByteArray> {
        val file = java.io.File.createTempFile("pages", ".pdf", context.cacheDir)
        try {
            file.outputStream().use { out ->
                val buffer = ByteArray(16384)
                var total = 0
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    require(total <= 20_000_000) { "PDF 超过 20 MB，请先拆分" }
                    out.write(buffer,0,n)
                }
            }
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { renderer ->
                    require(renderer.pageCount in 1..remaining) { "照片和 PDF 合计最多 6 页，请拆分后发送" }
                    return List(renderer.pageCount) { i ->
                        coroutineContext.ensureActive()
                        renderer.openPage(i).use { page ->
                            val scale = 1600.0 / maxOf(page.width, page.height)
                            val bitmap = Bitmap.createBitmap(maxOf(1,(page.width*scale).toInt()),
                                maxOf(1,(page.height*scale).toInt()), Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            jpeg(bitmap)
                        }
                    }
                }
            }
        } finally { file.delete() }
    }

    private fun jpeg(bitmap: Bitmap): ByteArray = try {
        val out = ByteArrayOutputStream()
        for (quality in listOf(88, 72, 52)) {
            out.reset()
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out))
            if (out.size() < 850_000) break
        }
        out.toByteArray()
    } finally { bitmap.recycle() }
}
