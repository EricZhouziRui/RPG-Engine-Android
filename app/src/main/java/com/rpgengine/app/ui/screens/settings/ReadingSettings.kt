package com.rpgengine.app.ui.screens.settings

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rpgengine.app.di.AppContainer
import kotlinx.coroutines.*

@Composable
internal fun ReadingSettings(container:AppContainer) {
    val ctx=LocalContext.current
    val prefs=remember {ctx.getSharedPreferences("reading",Context.MODE_PRIVATE)}
    var scale by remember { mutableFloatStateOf(prefs.getFloat("scale",1f)) }
    var review by remember { mutableStateOf(prefs.getBoolean("confirmVoice",false)) }
    var prices by remember { mutableStateOf(false) }
    var backup by remember { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    fun transfer(action:suspend ()->String) {
        busy=true
        scope.launch {
            try {
                val msg=withContext(Dispatchers.IO) {action()}
                Toast.makeText(ctx,msg,Toast.LENGTH_LONG).show()
            } catch(e:Exception) {
                Toast.makeText(ctx,"操作未完成，请检查文件、存储空间和生成状态。",Toast.LENGTH_LONG).show()
            } finally {busy=false}
        }
    }
    val write=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if(uri!=null) transfer {
            requireNotNull(ctx.contentResolver.openOutputStream(uri,"wt")).use { container.exportService.exportAll(it) }
            "全部对话已备份"
        }
    }
    val read=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) transfer {
            val count=requireNotNull(ctx.contentResolver.openInputStream(uri)).use {
                container.exportService.restoreAll(it,ctx.cacheDir)
            }
            "恢复了 $count 个独立副本，原对话保留"
        }
    }
    Column {
        Text("聊天字号 · ${(scale*100).toInt()}%",style=MaterialTheme.typography.titleMedium)
        Slider(scale,{scale=it},valueRange=.85f..1.45f,steps=11,
            onValueChangeFinished={prefs.edit().putFloat("scale",scale).apply()})
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("语音转写后先确认",Modifier.weight(1f))
            Switch(review,{ review=it; prefs.edit().putBoolean("confirmVoice",it).apply() })
        }
        Row {
            TextButton(onClick={backup=true},enabled=!busy) { Text("全部备份与恢复") }
            TextButton(onClick={prices=true}) { Text("费用估算") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    if(backup) AlertDialog(onDismissRequest={backup=false},title={Text("全部对话")},
        text={Column {
            Text("ZIP 包含全部对话、存档、记忆和附件，不含服务密钥。备份是明文，请妥善保管，只恢复可信的幻境备份。恢复会创建副本。")
            TextButton(onClick={backup=false;write.launch("幻境-${System.currentTimeMillis()}.zip")}){Text("导出全部 ZIP")}
            TextButton(onClick={backup=false;read.launch(arrayOf("*/*"))}){Text("从 ZIP 恢复全部")}
        }},confirmButton={TextButton(onClick={backup=false}){Text("关闭")}})
    if(prices) {
        var input by remember { mutableStateOf(prefs.getString("inputPrice","").orEmpty()) }
        var output by remember { mutableStateOf(prefs.getString("outputPrice","").orEmpty()) }
        val keyboard=KeyboardOptions(keyboardType=KeyboardType.Decimal)
        AlertDialog(onDismissRequest={prices=false},title={Text("估算聊天费用")},text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text("手动填写统一参考价，在对话透视的记录页查看。只统计有用量回传的主回复，不含整理、语音和辅助请求。混用模型或缓存时与账单可能不同。")
                OutlinedTextField(input,{input=it.take(12)},label={Text("输入 · 元 / 百万 tokens")},keyboardOptions=keyboard)
                OutlinedTextField(output,{output=it.take(12)},label={Text("输出 · 元 / 百万 tokens")},keyboardOptions=keyboard)
            }
        },confirmButton={TextButton(enabled=listOf(input,output).all { it.isBlank() || it.toDoubleOrNull()?.let { n -> n.isFinite() && n>=0 }==true },onClick={
            prefs.edit().putString("inputPrice",input).putString("outputPrice",output).apply()
            prices=false
        }){Text("保存")}},dismissButton={TextButton(onClick={prices=false}){Text("取消")}})
    }
}
