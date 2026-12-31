package com.rpgengine.app.ui.screens.home

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rpgengine.app.data.local.entity.SessionEntity
import com.rpgengine.app.di.AppContainer
import com.rpgengine.app.ui.common.AppViewModelFactories
import kotlinx.coroutines.launch
import com.rpgengine.app.ui.components.SearchTarget
import com.rpgengine.app.ui.components.Bulletin
import com.rpgengine.app.ui.components.BulletinRow
import com.rpgengine.app.ui.components.highlightTerm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SessionListScreen(
    container: AppContainer,
    activeId: String,
    onOpenSession: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onNew: () -> Unit,
    onSearch: (SearchTarget) -> Unit,
    bulletins: List<Bulletin>,
    openBulletin: (Bulletin) -> Unit
) {
    val vm: SessionListViewModel = viewModel(factory = AppViewModelFactories.sessions(container))
    val state by vm.state.collectAsStateWithLifecycle()
    var renameTarget by remember { mutableStateOf<SessionEntity?>(null) }
    var exportTarget by remember { mutableStateOf<SessionEntity?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var transferring by remember { mutableStateOf(false) }
    var confirmImport by remember { mutableStateOf(false) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            transferring = true
            try {
                val restored = withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openInputStream(uri)).use { container.exportService.importSession(it) }
                }
                Toast.makeText(context, if (restored.legacy) "已导入旧版记录。人物按原文重建，旧文件未保存的记忆无法原样恢复。" else "已恢复为独立对话", Toast.LENGTH_LONG).show()
                onOpenSession(restored.id)
            } catch (e: Exception) {
                Toast.makeText(context,"导入失败，请选择本应用导出的完整 JSON 备份。",Toast.LENGTH_LONG).show()
            } finally { transferring = false }
        }
    }
    if (confirmImport) AlertDialog(
        onDismissRequest = { confirmImport = false },
        title = { Text("导入对话") },
        text = { Text("支持新旧版 JSON 备份，将添加为独立对话。请只导入可信文件。\n\n在文件页，从屏幕侧边向内滑或按返回键取消。若先回到上级目录，再返回一次。") },
        confirmButton = { TextButton(onClick = {
            confirmImport = false
            runCatching { importLauncher.launch(arrayOf("*/*")) }
                .onFailure { Toast.makeText(context,"找不到系统文件选择器",Toast.LENGTH_LONG).show() }
        }) { Text("选择 JSON 文件") } },
        dismissButton = { TextButton(onClick = { confirmImport = false }) { Text("取消") } }
    )
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val target = exportTarget
        if (uri != null && target != null) scope.launch {
            runCatching {
                transferring = true
                withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use {
                        container.exportService.exportSession(target.id, it)
                    }
                }
            }.also { transferring = false }.onSuccess { Toast.makeText(context, "会话已导出", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(context, it.message ?: "导出失败", Toast.LENGTH_SHORT).show() }
        }
        exportTarget = null
    }

    var menu by remember { mutableStateOf<SessionEntity?>(null) }
    var deleting by remember { mutableStateOf<SessionEntity?>(null) }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("历史对话", Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.titleLarge)
            TextButton(enabled = !transferring, onClick = { confirmImport = true }) { Text("导入") }
            IconButton(onClick = onNew) { Icon(Icons.Outlined.AddComment, "新对话") }
        }
        if (transferring) LinearProgressIndicator(Modifier.fillMaxWidth())
        TextField(value = state.query, onValueChange = vm::setQuery, singleLine = true,
            modifier = Modifier.fillMaxWidth(), placeholder = { Text("搜索标题或聊天内容") },
            trailingIcon = { if (state.query.isNotEmpty()) IconButton(onClick = { vm.setQuery("") }) { Icon(Icons.Outlined.Close, "清空搜索") } },
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            shape = RoundedCornerShape(20.dp),
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                focusedContainerColor = colors.surfaceVariant, unfocusedContainerColor = colors.surfaceVariant))
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        LaunchedEffect(state.query) { listState.scrollToItem(0) }
        LazyColumn(Modifier.weight(1f), state = listState, contentPadding = PaddingValues(vertical = 12.dp)) {
            if (state.searching) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            val announcements = bulletins.filter {
                ("幻境公告" + it.title + it.body).contains(state.query.trim(),ignoreCase=true)
            }
            items(announcements,key={ "bulletin:" + it.id }) { bulletin ->
                BulletinRow(bulletin,openBulletin)
            }
            if (announcements.isEmpty() && state.sessions.isEmpty() && !state.searching) item {
                Text(if (state.query.isBlank()) "还没有对话" else "没有找到相关对话",
                    modifier = Modifier.padding(12.dp), color = colors.onSurfaceVariant)
            }
            items(state.sessions, key = { it.id }) { session ->
                val matches = state.hits[session.id].orEmpty()
                val hit = matches.firstOrNull()
                val term = state.query.trim()
                Row(Modifier.fillMaxWidth()
                    .background(if (activeId == session.id) colors.primaryContainer else colors.background, RoundedCornerShape(14.dp))
                    .combinedClickable(onClick = {
                        if (hit == null) onOpenSession(session.id)
                        else onSearch(SearchTarget(session.id,term,hit.id))
                        vm.setQuery("")
                    }, onLongClick = { menu = session })
                    .padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (session.pinned) Icon(Icons.Outlined.PushPin, "置顶", Modifier.size(18.dp), tint = colors.primary)
                    Column(Modifier.weight(1f).padding(vertical = if (hit != null) 12.dp else 6.dp)) {
                        Text(highlightTerm(session.title,term), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium)
                        if (hit != null) {
                            Spacer(Modifier.height(4.dp))
                            Text(highlightTerm(hit.snippet.replace('\n',' '),term), maxLines = 2,
                                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                            Text((if (hit.role == "user") "我" else "AI") + " · ${matches.size} 条匹配消息",
                                Modifier.padding(top = 5.dp), style = MaterialTheme.typography.labelMedium, color = colors.primary)
                        }
                    }
                    Box {
                        IconButton(onClick = { menu = session }) {
                            Icon(Icons.Outlined.MoreHoriz, "更多操作", tint = colors.onSurfaceVariant)
                        }
                        DropdownMenu(expanded = menu?.id == session.id, onDismissRequest = { menu = null }) {
                            DropdownMenuItem(text = { Text(if (session.pinned) "取消置顶" else "置顶") },
                                onClick = { vm.togglePinned(session); menu = null })
                            DropdownMenuItem(text = { Text("重命名") }, onClick = { renameTarget = session; menu = null })
                            DropdownMenuItem(enabled = !transferring && !container.turns.busy(session.id), text = { Text("导出备份") }, onClick = {
                                exportTarget = session
                                menu = null
                                exportLauncher.launch("对话备份-" + session.updatedAt + ".json")
                            })
                            DropdownMenuItem(enabled = !container.turns.busy(session.id), text = { Text("删除", color = colors.error) },
                                onClick = { deleting = session; menu = null })
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().clickable(onClick = onOpenSettings).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Settings, null)
            Spacer(Modifier.width(12.dp))
            Text("设置")
        }
    }
    renameTarget?.let { session ->
        var title by remember(session.id) { mutableStateOf(session.title) }
        AlertDialog(
            onDismissRequest = { renameTarget = null }, title = { Text("重命名") },
            text = { OutlinedTextField(value = title, singleLine = true, onValueChange = { title = it }) },
            confirmButton = { TextButton(enabled = title.isNotBlank(), onClick = {
                vm.rename(session, title); renameTarget = null
            }) { Text("保存") } },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("取消") } }
        )
    }
    deleting?.let { session ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("删除对话？") },
            text = { Text("“" + session.title + "”及相关记录将被永久删除。") },
            confirmButton = { TextButton(onClick = {
                deleting = null
                scope.launch {
                    container.sessionRepository.delete(session.id)
                    if (session.id == activeId) onNew()
                }
            }) { Text("删除", color = colors.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } })
    }
}
