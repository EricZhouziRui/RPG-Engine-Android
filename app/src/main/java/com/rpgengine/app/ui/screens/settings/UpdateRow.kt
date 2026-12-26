package com.rpgengine.app.ui.screens.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.rpgengine.app.BuildConfig
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

internal object AppReleases {
    const val repo = "EricZhouziRui/RPG-Engine-Android"
    const val releases = "https://github.com/$repo/releases"
    private val version = Regex("""v?(\d+)\.(\d+)\.(\d+)""")
    private fun parts(name: String) = requireNotNull(version.matchEntire(name)).groupValues.drop(1).map { it.toInt() }
    data class Update(val name: String, val url: String)

    fun parse(json: String, installed: String): Update? {
        val root = Json.parseToJsonElement(json).jsonObject
        val tag = root.getValue("tag_name").jsonPrimitive.content
        val current = parts(installed)
        val remote = parts(tag)
        val first = current.indices.firstOrNull { current[it] != remote[it] } ?: return null
        if (remote[first] < current[first]) return null
        val name = tag.removePrefix("v")
        val url = "$releases/download/$tag/RPG-Engine-$name-beta.apk"
        require(root.getValue("assets").jsonArray.any { it.jsonObject["browser_download_url"]?.jsonPrimitive?.content == url })
        return Update(name,url)
    }

    suspend fun check() = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("https://api.github.com/repos/$repo/releases/latest")
            .header("Accept","application/vnd.github+json").build()
        OkHttpClient.Builder().callTimeout(15,TimeUnit.SECONDS).build().newCall(request).execute().use {
            check(it.isSuccessful)
            parse(requireNotNull(it.body).string(), BuildConfig.VERSION_NAME)
        }
    }
}

@Composable
internal fun UpdateRow() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var update by remember { mutableStateOf<AppReleases.Update?>(null) }
    fun open(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { message = "无法打开链接，请检查浏览器设置。" }
    }
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("幻境  " + BuildConfig.VERSION_NAME, Modifier.weight(1f))
            TextButton(enabled = !busy, onClick = {
                busy = true
                message = ""
                scope.launch {
                    try {
                        update = AppReleases.check()
                        if (update == null) message = "已经是最新版本"
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { message = "检查失败，请稍后重试或打开发布页" }
                    finally { busy = false }
                }
            }) { Text(if (busy) "正在检查…" else "检查更新") }
        }
        if (message.isNotBlank()) TextButton(onClick = { open(AppReleases.releases) }) { Text(message + "  ·  GitHub") }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = .5f))
        Row(Modifier.fillMaxWidth().clickable {
            val template = "幻境版本 " + BuildConfig.VERSION_NAME +
                "\n\n问题或建议\n\n复现步骤（如有）\n\n期望结果\n\n<!-- 这里是公开页面，请勿提交 API Key、备份或私人聊天。 -->"
            open("https://github.com/${AppReleases.repo}/issues/new?body=" + Uri.encode(template))
        }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("反馈问题")
                Text("前往 GitHub 公开反馈，请勿粘贴密钥或隐私内容", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
            Icon(Icons.AutoMirrored.Outlined.OpenInNew,null,Modifier.size(19.dp),tint=MaterialTheme.colorScheme.primary)
        }
    }
    update?.let { latest ->
        AlertDialog(onDismissRequest = { update = null }, title = { Text("发现新版本 " + latest.name) },
            text = { Text("将从 GitHub 下载 APK。下载后打开并确认更新，保留本机对话、记忆和密钥。请勿卸载旧版。") },
            confirmButton = { TextButton(onClick = { update = null; open(latest.url) }) { Text("下载更新") } },
            dismissButton = { TextButton(onClick = { update = null }) { Text("稍后") } })
    }
}
