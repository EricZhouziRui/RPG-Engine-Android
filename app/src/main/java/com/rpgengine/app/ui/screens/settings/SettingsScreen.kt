package com.rpgengine.app.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.outlined.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import com.rpgengine.app.data.local.preferences.ThemeMode
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rpgengine.app.di.AppContainer
import com.rpgengine.app.ui.common.AppViewModelFactories

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val vm: SettingsViewModel = viewModel(factory = AppViewModelFactories.settings(container))
    val state by vm.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text("设置", style = MaterialTheme.typography.titleLarge)
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回") } },
                actions = {
                    TextButton(onClick = vm::scanAll, enabled = !state.scanningAll) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (state.scanningAll) "扫描中" else "刷新模型")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item { ThemeSelector(state.themeMode, vm::saveThemeMode) }
            item { UpdateRow() }
            item { ReadingSettings(container) }
            item { SectionLabel("模型服务") }
            items(state.providers, key = { it.preset.id }) { provider ->
                ProviderCard(
                    provider = provider,
                    selected = state.selectedProviderId == provider.preset.id,
                    onSave = { vm.saveKey(provider.preset.id, it) },
                    onScan = { vm.scan(provider.preset.id) },
                    onSelectModel = { vm.selectModel(provider.preset.id, it) },
                    onSelectProvider = { vm.selectProvider(provider.preset.id) }
                )
            }
            item {
                state.message?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun ThemeSelector(mode: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionLabel("外观")
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium).padding(4.dp)) {
            listOf(ThemeMode.SYSTEM to "跟随系统", ThemeMode.LIGHT to "浅色", ThemeMode.DARK to "深色").forEach { (value, label) ->
                Surface(
                    onClick = { onSelect(value) }, modifier = Modifier.weight(1f),
                    shape = MaterialTheme.shapes.medium,
                    color = if (mode == value) MaterialTheme.colorScheme.surface else Color.Transparent
                ) {
                    Box(Modifier.heightIn(min = 42.dp), contentAlignment = Alignment.Center) {
                        Text(label, style = MaterialTheme.typography.bodyMedium,
                            color = if (mode == value) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProviderCard(
    provider: ProviderUiState, selected: Boolean, onSave: (String) -> Unit, onScan: () -> Unit,
    onSelectModel: (String) -> Unit, onSelectProvider: () -> Unit
) {
    var key by remember(provider.preset.id) { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    var modelExpanded by remember { mutableStateOf(false) }

    Column {
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(provider.preset.displayName, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(if (provider.hasKey) provider.selectedModel else "点击配置连接",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selected) Icon(Icons.Outlined.Check, "当前使用", tint = MaterialTheme.colorScheme.primary)
            Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, "管理连接")
        }
        if (expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ExposedDropdownMenuBox(expanded = modelExpanded, onExpandedChange = { modelExpanded = !modelExpanded }) {
                    OutlinedTextField(value = provider.selectedModel, onValueChange = {}, readOnly = true,
                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable), label = { Text("新对话模型") },
                        trailingIcon = { Icon(Icons.Outlined.ExpandMore, null) }, shape = MaterialTheme.shapes.medium)
                    ExposedDropdownMenu(expanded = modelExpanded, onDismissRequest = { modelExpanded = false }) {
                        provider.models.forEach { model ->
                            DropdownMenuItem(text = { Text(model) }, onClick = { onSelectModel(model); modelExpanded = false })
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onSelectProvider, enabled = provider.hasKey && !selected) { Text(if (selected) "当前使用" else "用于新对话") }
                    TextButton(onClick = onScan, enabled = provider.hasKey && !provider.scanning) { Text(if (provider.scanning) "扫描中" else "刷新模型") }
                }

                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(if (provider.hasKey) "替换 API Key" else "API Key") },
                    placeholder = { Text("粘贴后加密保存") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    shape = MaterialTheme.shapes.medium
                )
                Button(onClick = { onSave(key); key = ""; expanded = false }, enabled = key.isNotBlank()) { Text("保存并重新扫描") }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    }
}
