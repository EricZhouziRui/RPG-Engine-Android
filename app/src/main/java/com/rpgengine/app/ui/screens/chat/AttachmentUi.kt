package com.rpgengine.app.ui.screens.chat

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.app.Activity
import android.widget.Toast
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.rpgengine.app.RpgEngineApplication
import com.rpgengine.app.data.attachment.Attachments
import com.rpgengine.app.data.attachment.InputAttachment
import com.rpgengine.app.data.local.entity.MessageEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

@Composable
internal fun AttachmentActions(vm: ChatViewModel, close: () -> Unit, notice: (String) -> Unit) {
    val context = LocalContext.current
    fun picked(uris: List<Uri>) {
        vm.addFiles(context, uris)
        close()
    }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(6)) { picked(it) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        val uris = if (result.resultCode != Activity.RESULT_OK || data == null) emptyList() else buildList {
            data.clipData?.let { list ->
                for (i in 0 until list.itemCount) list.getItemAt(i).uri?.let { add(it) }
            }
            data.data?.let { add(it) }
        }.distinct()
        picked(uris)
    }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { picked(it) }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        TextButton(onClick = {
            val clip = runCatching { context.getSystemService(ClipboardManager::class.java)?.primaryClip }.getOrNull()
            val items = (0 until (clip?.itemCount ?: 0)).map { clip!!.getItemAt(it) }
            val uris = items.mapNotNull { it.uri }.filter { it.scheme == "content" }
            val text = items.mapNotNull { it.text?.toString() }.joinToString("\n")
            when {
                text.isNotEmpty() -> vm.paste(text)
                uris.isNotEmpty() -> vm.addFiles(context, uris)
                else -> notice("未读到剪贴板，请重新复制，或用输入法的剪贴板粘贴。")
            }
            close()
        }) {
            Icon(Icons.Outlined.ContentPaste, null, Modifier.size(19.dp))
            Text(" 粘贴")
        }
        TextButton(onClick = {
            // ACTION_PICK is the native gallery contract on many OEM builds without a system photo picker.
            runCatching {
                gallery.launch(Intent(Intent.ACTION_PICK).apply {
                    type = "image/*"
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                })
            }.recoverCatching {
                photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
                .onFailure { notice("无法打开相册，请从文件中选择照片。") }
        }) {
            Icon(Icons.Outlined.PhotoLibrary, null, Modifier.size(20.dp))
            Text(" 相册")
        }
        TextButton(onClick = {
            Toast.makeText(context,"侧滑或按返回键取消，若退到上级目录可再次返回",Toast.LENGTH_LONG).show()
            runCatching { files.launch(arrayOf("*/*")) }
                .onFailure { notice("无法打开系统文件选择器。") }
        }) {
            Icon(Icons.Outlined.Description, null, Modifier.size(20.dp))
            Text(" 文件")
        }
    }
}

@Composable
private fun Thumbnail(id: String, load: () -> ByteArray) {
    var zoom by remember(id) { mutableStateOf(false) }
    var bitmap by remember(id) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(id, zoom) {
        val large = zoom
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = load()
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
                    inSampleSize = if (large) 1 else 4
                })
            }.getOrNull()
        }
    }
    val image = bitmap?.asImageBitmap()
    if (image == null) Icon(Icons.Outlined.Image, "图片", Modifier.size(44.dp))
    else {
        Image(image, "预览图片", Modifier.size(54.dp).clip(RoundedCornerShape(10.dp)).clickable { zoom = true },
            contentScale = ContentScale.Crop)
        if (zoom) Dialog(onDismissRequest = { zoom = false }) {
            Image(image, "关闭预览", Modifier.fillMaxWidth().clickable { zoom = false })
        }
    }
}

@Composable
internal fun DraftFiles(items: List<InputAttachment>, reading: Boolean, remove: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { item ->
            Row(Modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(start = 6.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                if (item.pages.isNotEmpty()) Thumbnail(item.id) { item.pages.first() }
                else Icon(Icons.Outlined.Description, null, Modifier.padding(7.dp), tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.padding(start = 7.dp).widthIn(max = 135.dp)) {
                    Text(item.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(item.description, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { remove(item.id) }, enabled = !reading) {
                    Icon(Icons.Outlined.Close, "移除附件", Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
internal fun UserContent(message: MessageEntity, matched: Boolean = false) {
    val meta = remember(message.attachmentsJson) { Attachments.meta(message.attachmentsJson) }
    val store = (LocalContext.current.applicationContext as RpgEngineApplication).appContainer.attachments
    var expanded by remember(message.id, matched) { mutableStateOf(matched) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (meta != null) {
            val photos = Attachments.keys(meta)
            if (photos.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                photos.forEach { key -> Thumbnail(key) { store.image(message.sessionId, key).readBytes() } }
            }
            val names = meta["files"]?.toString()?.inspectorList().orEmpty()
            Text(if (expanded) "收起附件" else "▸  $names", modifier = Modifier.clickable { expanded = !expanded },
                color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        }
        val shown = if (expanded || meta == null) message.content else (meta["caption"] as? JsonPrimitive)?.content.orEmpty()
        if (shown.isNotBlank()) SelectionContainer { Text(shown, style = MaterialTheme.typography.bodyLarge) }
    }
}
