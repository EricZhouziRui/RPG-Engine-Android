package com.rpgengine.app.ui.screens.chat

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rpgengine.app.data.local.entity.EventChainEntity
import com.rpgengine.app.data.local.entity.MessageEntity
import com.rpgengine.app.di.AppContainer
import kotlinx.coroutines.launch

@Composable
internal fun StoryActions(c:AppContainer, reply:MessageEntity, source:MessageEntity?,
                          starred:Boolean, enabled:Boolean, title:String, open:(String,MessageEntity?)->Unit) {
    var menu by remember { mutableStateOf(false) }
    var versions by remember { mutableStateOf<List<MessageEntity>?>(null) }
    var point by remember { mutableStateOf<MessageEntity?>(null) }
    var mode by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val id = reply.sessionId
    fun start(kind:String, anchor:MessageEntity) {
        menu=false
        versions=null
        mode=kind
        name="$kind · " + title.removePrefix("分支 · ").take(30)
        point=anchor
    }
    Box {
        IconButton(onClick={menu=true},enabled=enabled && !busy) {
            Icon(if (starred) Icons.Outlined.Bookmark else Icons.Outlined.MoreHoriz,"剧情操作",
                Modifier.size(21.dp),tint=if (starred) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(menu,{menu=false}) {
            DropdownMenuItem(text={Text(if (starred) "取消收藏" else "收藏这段")},onClick={
                menu=false
                scope.launch {
                    val dao=c.database.rpgStateDao()
                    val key="star:"+reply.id
                    if (starred) dao.removeEvent(id,key)
                    else dao.saveEmotion(EventChainEntity(key,id,0,"收藏",turnRangeStart=reply.id,turnRangeEnd=reply.id))
                }
            })
            if (source != null) DropdownMenuItem(text={Text("编辑上一条提问")},onClick={start("改写",source)})
            DropdownMenuItem(text={Text("从这里分支")},onClick={start("分支",reply)})
            DropdownMenuItem(text={Text("保存进度")},onClick={start("存档",reply)})
            DropdownMenuItem(text={Text("回复版本")},onClick={
                menu=false
                scope.launch { versions=c.messageRepository.allMessages(id).filter {
                    it.role=="assistant" && it.turnId==reply.turnId && it.generationStatus=="complete"
                }.sortedByDescending { it.revision } }
            })
        }
    }
    versions?.let { rows ->
        AlertDialog(onDismissRequest={versions=null},title={Text("回复版本")},text={
            LazyColumn(Modifier.heightIn(max=440.dp)) {
                if (rows.size<2) item { Text("重新生成后，你可以在这里回看旧回复。") }
                items(rows,key={it.id}) { row ->
                    Column(Modifier.fillMaxWidth().padding(vertical=10.dp)) {
                        Text("版本 ${row.revision}"+if(row.id==reply.id)" · 当前" else "", color=MaterialTheme.colorScheme.primary)
                        Text(row.content,style=MaterialTheme.typography.bodyMedium)
                        if(row.id!=reply.id) TextButton(onClick={start("分支",row)}) {Text("使用此版本继续")}
                        HorizontalDivider()
                    }
                }
            }
        },confirmButton={TextButton(onClick={versions=null}){Text("关闭")}})
    }
    point?.let { anchor ->
        val save = mode=="存档"
        val edit = mode=="改写"
        AlertDialog(onDismissRequest={if(!busy)point=null},title={Text(if(save)"保存到历史列表" else if(edit)"在新分支编辑" else "从这里继续")},
            text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
                Text(if(save)"保存到这一轮为止的独立副本。当前对话不会改变。" else
                    if(edit)"原路线会保留。你的原话会放回新分支输入框，修改后再发送。" else "后续剧情留在原对话，新分支从所选回复继续。")
                OutlinedTextField(value=name,onValueChange={name=it.take(65)},singleLine=true,label={Text("名称")})
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }},confirmButton={TextButton(enabled=!busy && name.isNotBlank(),onClick={
                busy=true
                scope.launch {
                    try {
                        val newId=c.exportService.fork(id,anchor.id,name.trim(),ctx.cacheDir,edit)
                        point=null
                        if(save) Toast.makeText(ctx,"进度已保存，可在历史列表中打开",Toast.LENGTH_SHORT).show()
                        else open(newId,anchor.takeIf { edit })
                    } catch (e:Exception) {
                        Toast.makeText(ctx,"创建失败，请检查附件与剩余空间",Toast.LENGTH_LONG).show()
                    } finally { busy=false }
                }
            }){Text(if(save)"保存" else "继续")}},
            dismissButton={TextButton(enabled=!busy,onClick={point=null}){Text("取消")}})
    }
}

@Composable
internal fun StoryFinder(messages:List<MessageEntity>, starred:Set<String>, close:()->Unit, jump:(String,String)->Unit) {
    var term by remember { mutableStateOf("") }
    var onlyStars by remember { mutableStateOf(false) }
    val hits=remember(messages,term,onlyStars) {
        messages.asReversed().filter { (!onlyStars || it.id in starred) && it.content.contains(term.trim(),true) }
    }
    AlertDialog(onDismissRequest=close,title={Text("查找对话")},text={
        Column {
            OutlinedTextField(value=term,onValueChange={term=it.take(100)},singleLine=true,
                placeholder={Text("输入关键词")},modifier=Modifier.fillMaxWidth())
            Row(verticalAlignment=Alignment.CenterVertically) {
                FilterChip(selected=onlyStars,onClick={onlyStars=!onlyStars},label={Text("仅收藏")})
                Spacer(Modifier.weight(1f))
                Text("${hits.size} 条")
            }
            LazyColumn(Modifier.heightIn(max=330.dp)) {
                if (hits.isEmpty()) item { Text("没有匹配的消息",Modifier.padding(vertical=16.dp)) }
                items(hits,key={it.id}) { msg ->
                    Column(Modifier.fillMaxWidth().clickable { jump(msg.id,term.trim()); close() }.padding(vertical=10.dp)){
                        Text((if(msg.role=="user")"我" else "AI")+if(msg.id in starred)" · 已收藏" else "",
                            style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
                        val start=(msg.content.indexOf(term.trim(),ignoreCase=true)-12).coerceAtLeast(0)
                        Text(msg.content.drop(start).take(160),maxLines=3,overflow=TextOverflow.Ellipsis)
                    }
                }
            }
        }
    },confirmButton={TextButton(onClick=close){Text("关闭")}})
}
