package com.rpgengine.app.ui.screens.chat

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.rpgengine.app.data.local.entity.MessageEntity
import com.rpgengine.app.di.AppContainer
import com.rpgengine.app.domain.director.*
import com.rpgengine.app.domain.memory.PersonCard
import com.rpgengine.app.domain.memory.Perspective
import kotlinx.coroutines.*

internal class Board {
    var input by mutableStateOf("")
    var busy by mutableStateOf(false)
    var note by mutableStateOf("")
    var preview by mutableStateOf<Proposal?>(null)
    var history by mutableStateOf(false)
    var restore by mutableStateOf<Revision?>(null)
    var editing by mutableStateOf<Rule?>(null)
    var proposalVersion = 0
    var lastId:String?=null
}

private val ink @Composable get()=MaterialTheme.colorScheme
private val styles @Composable get()=MaterialTheme.typography

@Composable
private fun Fact(label:String,value:String) {
    if (value.isBlank())return
    Row(Modifier.fillMaxWidth().padding(vertical=4.dp)){
        Text(label,Modifier.width(76.dp),color=ink.onSurfaceVariant,style=styles.bodyMedium)
        Text(value,Modifier.weight(1f),style=styles.bodyMedium)
    }
}

internal fun LazyListScope.personalityPage(base:List<Rule>, cards:List<PersonCard>, minds:List<Perspective>,
    revision:Revision, users:List<String>, board:Board, stats:Map<String,com.rpgengine.app.data.local.dao.RequestStats>) {
    val active=Personality.effective(revision.rules,users,users.size+1)
    val names=(active.map { it.actor }+base.map { it.actor }+minds.map { it.name }+cards.map { it.name }).distinct()
    item {
        Text("人格基线",style=styles.titleLarge)
        Text("优先保留玩家设定。短暂情绪与单次回复不改变人格，成长建议需要确认。",style=styles.bodyMedium,
            color=ink.onSurfaceVariant,modifier=Modifier.padding(top=6.dp))
        val checks=stats.values.count { it.budgetJson.contains("人格一致性：") || it.budgetJson.contains("违反称呼") }
        if(checks>0) Text("有 $checks 次人格或用词校对，详见记录。",color=ink.primary,style=styles.labelLarge)
        if(names.isEmpty()) Text("从聊天里介绍角色，或在下方输入设定。",Modifier.padding(top=16.dp))
    }
    items(names,key={ "persona:$it" }) { name ->
        val personal=active.filter { it.actor==name }
        val facts=base.filter { it.actor==name }
        val mind=minds.firstOrNull { it.name==name }
        val card=cards.firstOrNull { it.name==name }
        var expanded by remember(name){mutableStateOf(names.size<=3 || personal.isNotEmpty())}
        Surface(color=ink.surfaceVariant.copy(alpha=.75f),shape=RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(15.dp)) {
                Row(Modifier.fillMaxWidth().clickable {expanded=!expanded},verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f)){
                        Text(name,style=styles.titleMedium,fontWeight=FontWeight.SemiBold)
                        if(!card?.aliases.isNullOrEmpty())Text(card!!.aliases.joinToString(" · "),style=styles.labelLarge,color=ink.onSurfaceVariant)
                    }
                    if(personal.any {it.strict}) Icon(Icons.Outlined.Lock,"已锁定",Modifier.size(16.dp),tint=ink.primary)
                    Icon(if(expanded)Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,"展开或收起")
                }
                if(expanded) {
                    Spacer(Modifier.height(8.dp))
                    personal.forEach { r ->
                        Text(r.field+" · "+r.duration.label+if(r.strict)" · 严格" else "",style=styles.labelLarge,color=ink.primary)
                        Text((if(r.partner.isBlank())"" else "对${r.partner}：")+r.text,style=styles.bodyMedium,modifier=Modifier.padding(bottom=9.dp))
                    }
                    facts.take(10).forEach { Fact(it.field,it.text) }
                    if(facts.isEmpty())card?.notes?.lastOrNull()?.let { Fact("原话",it.text) }
                    if(mind!=null) {
                        Fact("长期目标",mind.goal)
                        Fact("当下打算",mind.intention)
                        Fact("已知",mind.knows)
                        Fact("误信",mind.mistaken)
                        Fact("尚不知",mind.unknown)
                    }
                    Row {
                        TextButton(onClick={board.input="请调整$name 的人格和表达方式，"}) { Text("调整此人") }
                        TextButton(onClick={board.input="请诊断$name 最近的人格偏移、行为与称呼，引用原文或轮次；若有重大事件或多个独立场景支持成长，列出成长提案，不直接改写。"}){Text("分析成长")}
                    }
                }
            }
        }
    }
}

internal fun LazyListScope.rulePage(revision:Revision,users:List<String>,board:Board) {
    item {
        Text("导演规则",style=styles.titleLarge)
        Text("仅当前会话 · 第 ${revision.version} 版。单轮与短期按玩家轮数计算。场景按明显转场词判断，条件按玩家写下的事件短语判断。",style=styles.bodyMedium,color=ink.onSurfaceVariant)
        Row {
            TextButton(onClick={board.history=true}){Text("修改历史")}
            if(revision.version>0)TextButton(onClick={board.restore=Revision.initial}){Text("恢复原始设定")}
        }
        if(revision.rules.isEmpty())Text("用下方 AI 调整添加限制或修改档案。",style=styles.bodyMedium)
    }
    items(revision.rules.asReversed()) { r ->
        Row(verticalAlignment=Alignment.CenterVertically){
            Text(r.subject+" · "+r.field,Modifier.weight(1f),style=styles.titleMedium)
            Text(r.status(users,users.size+1),style=styles.labelLarge,color=ink.primary)
        }
        Text(r.text,style=styles.bodyLarge)
        Text("第 ${r.start} 轮起 · ${r.duration.label} · "+if(r.strict)"严格" else "倾向",color=ink.onSurfaceVariant,style=styles.labelLarge)
        Fact("解除条件",r.until)
        Fact("禁用原词",r.forbidden)
        Fact("依据",r.evidence)
        TextButton(onClick={board.editing=r}){Text("编辑 · 暂停 · 删除")}
        HorizontalDivider(color=ink.outline)
    }
}

@Composable
internal fun DirectorDock(board:Board,c:AppContainer,id:String,drive:Drive,history:List<Revision>,users:List<String>,
    tail:MessageEntity?,sending:Boolean,onRetry:(String)->Unit) {
    val ctx=LocalContext.current
    val focus=LocalFocusManager.current
    val scope=rememberCoroutineScope()
    val latest=history.firstOrNull() ?: Revision.initial
    val locked=sending || board.busy
    val canRetry=tail?.role=="assistant" && tail.metaJson!=com.rpgengine.app.domain.prompt.CreatorIntro.META
    fun save(label:String,rules:List<Rule>,retry:Boolean=false) {
        if(locked)return
        board.busy=true
        scope.launch {
            try {
                c.director.commit(id,latest.version,tail?.id,label,rules,drive)
                board.note="已保存，可在规则页或修改历史中撤销。"
                if(board.preview!=null)board.input=""
                board.preview=null
                board.editing=null
                board.restore=null
                board.history=false
                if(retry && tail!=null) onRetry(tail.id)
            } catch(e:Exception) {
                Toast.makeText(ctx,e.message ?: "保存失败，未更改",Toast.LENGTH_LONG).show()
            } finally { board.busy=false }
        }
    }
    fun ask(diagnose:Boolean) {
        if(locked)return
        focus.clearFocus()
        val input=board.input.trim().ifEmpty { if(diagnose)"检查近期人物行为、感情和表达风格的偏移，并引用依据。" else return }
        board.busy=true
        board.note=if(diagnose)"正在检查人物与剧情…" else "正在生成修改预览…"
        board.proposalVersion=latest.version
        board.lastId=tail?.id
        scope.launch {
            try {
                val proposal=c.director.suggest(id,input,diagnose,latest)
                board.note=proposal.question
                if(proposal.question.isBlank())board.preview=proposal
            } catch(e:CancellationException){throw e}
            catch(e:Exception){board.note=e.message?.take(140) ?: "暂时无法生成方案，未修改任何内容。"}
            finally {board.busy=false}
        }
    }
    Column(Modifier.fillMaxWidth().background(ink.surface).padding(horizontal=16.dp,vertical=5.dp)) {
        HorizontalDivider(color=ink.outline.copy(alpha=.6f))
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("AI 调整",Modifier.weight(1f),style=styles.titleMedium)
            IconButton(enabled=!locked,onClick={
                val value=runCatching {
                    ctx.getSystemService(android.content.ClipboardManager::class.java)?.primaryClip?.getItemAt(0)?.text
                }.getOrNull()
                if(value.isNullOrBlank())board.note="没有可粘贴的文字。"
                else {board.input=(board.input+value).take(6000);board.note=""}
            }){Icon(Icons.Outlined.ContentPaste,"粘贴调整要求",Modifier.size(19.dp))}
            TextButton(enabled=!locked,onClick={ask(true)}){Text("诊断")}
            TextButton(enabled=!locked,onClick={board.history=true}){Text("历史")}
            TextButton(enabled=!locked && latest.version>0,onClick={board.restore=history.getOrNull(1) ?: Revision.initial}){Text("撤销")}
        }
        if(board.note.isNotBlank())Text(board.note,style=styles.labelLarge,color=ink.primary,modifier=Modifier.padding(bottom=6.dp))
        Row(verticalAlignment=Alignment.CenterVertically) {
            OutlinedTextField(board.input,{board.input=it.take(6000);board.note=""},modifier=Modifier.weight(1f),
                shape=RoundedCornerShape(18.dp),placeholder={Text("想改谁，怎么改？",style=styles.bodyMedium)},maxLines=4,
                textStyle=styles.bodyMedium,enabled=!locked,
                trailingIcon={DirectorVoice(board,c,!locked)})
            IconButton(enabled=!locked && board.input.isNotBlank(),onClick={ask(false)}) {
                if(board.busy) CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp)
                else Icon(Icons.Outlined.ArrowUpward,"预览调整",tint=if(board.input.isNotBlank())ink.primary else ink.onSurfaceVariant)
            }
        }
    }
    board.preview?.let { p ->
        var selected by remember(p){mutableStateOf(p.changes.toSet())}
        var custom by remember(p){mutableStateOf<Map<Rule,Rule>>(emptyMap())}
        var changing by remember(p){mutableStateOf<Rule?>(null)}
        fun apply(retry:Boolean) {
            if(board.proposalVersion!=latest.version || tail?.id!=board.lastId) {
                board.preview=null
                board.note="对话或规则已改变，请重新预览。"
                return
            }
            val start=if(retry)users.size.coerceAtLeast(1) else users.size+1
            runCatching { Personality.merge(latest.rules,p.changes.filter { it in selected }.map { custom[it] ?: it },start) }
                .onSuccess { save(p.report.ifBlank { "AI 调整" },it,retry) }
                .onFailure { Toast.makeText(ctx,it.message,Toast.LENGTH_SHORT).show() }
        }
        AlertDialog(onDismissRequest={if(!locked)board.preview=null},title={Text(if(p.changes.isEmpty())"诊断结果" else "修改预览")},
            text={LazyColumn(Modifier.heightIn(max=430.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                item {
                    Text(p.report,style=styles.bodyMedium)
                    if(p.changes.isNotEmpty())Text("勾选后才会应用。原始消息保留，长期同项以新版本为准。",color=ink.primary,style=styles.labelLarge)
                }
                items(p.changes) { original ->
                    val r=custom[original] ?: original
                    HorizontalDivider()
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Checkbox(original in selected,{selected=if(it)selected+original else selected-original})
                        Text(r.subject+" · "+r.field,style=styles.titleMedium)
                    }
                    latest.rules.lastOrNull { it.slot==r.slot }?.let { Fact("之前",it.text) }
                    Fact("停用旧述",r.replaces)
                    Fact("调整为",r.text)
                    Fact("范围",r.duration.label+if(r.strict)" · 严格" else " · 倾向")
                    Fact("解除条件",r.until)
                    Fact("禁用原词",r.forbidden)
                    Fact("依据",r.evidence)
                    TextButton(onClick={ changing=original }) { Text("调整内容与期限") }
                }
            }},
            confirmButton={
                if(p.changes.isNotEmpty())Column(horizontalAlignment=Alignment.End) {
                    if(canRetry)TextButton(enabled=!locked && selected.isNotEmpty(),onClick={apply(true)}){Text("应用并重新生成")}
                    Button(enabled=!locked && selected.isNotEmpty(),onClick={apply(false)}){Text("从下一轮应用")}
                }
            },
            dismissButton={TextButton(enabled=!locked,onClick={board.preview=null}){Text("返回")}})
        changing?.let { old ->
            RuleEditor(custom[old] ?: old,{changing=null},true) { replacement ->
                if(replacement!=null)custom=custom+(old to replacement)
                changing=null
            }
        }
    }
    if(board.history) AlertDialog(onDismissRequest={board.history=false},title={Text("修改历史")},text={
        LazyColumn(Modifier.heightIn(max=400.dp)) {
            items(history+Revision.initial) { revision ->
                Text("第 ${revision.version} 版 · ${revision.rules.size} 项",color=ink.primary,style=styles.labelLarge)
                Text(revision.title,style=styles.bodyMedium)
                if(latest.version!=revision.version)TextButton(onClick={board.restore=revision;board.history=false}){Text("预览并恢复")}
                HorizontalDivider(Modifier.padding(vertical=10.dp))
            }
        }
    },confirmButton={TextButton(onClick={board.history=false}){Text("关闭")}})
    board.restore?.let { version ->
        var resetEmotion by remember(version){mutableStateOf(false)}
        AlertDialog(onDismissRequest={board.restore=null},title={Text(if(version.version==0)"恢复原始设定" else "恢复至第 ${version.version} 版？")},
            text={Column(Modifier.verticalScroll(rememberScrollState())){
                Text("保留已有剧情和消息。旧规则按原生效轮次恢复，过期规则不会续期。")
                if(version.version==0) Row(verticalAlignment=Alignment.CenterVertically) {
                    Checkbox(resetEmotion,{resetEmotion=it})
                    Text("从下一轮重新评估感情，不沿用旧推测")
                }
                version.rules.forEach {Fact(it.subject,it.text)}
            }},
            confirmButton={TextButton(enabled=!locked,onClick={
                val rules=if(resetEmotion)listOf(Rule("全局","情感","忽略此前情感推测，从原始设定重新评估。",strict=true,start=users.size+1,evidence="重置情感")) else version.rules
                save("恢复至第 ${version.version} 版",rules)
            }){Text("恢复")}},dismissButton={TextButton(onClick={board.restore=null}){Text("取消")}})
    }
    board.editing?.let { r -> RuleEditor(r,{board.editing=null}) { updated ->
        save(if(updated==null)"删除规则" else "编辑规则",latest.rules.mapNotNull { if(it==r)updated else it })
    } }
}

@Composable
private fun RuleEditor(rule:Rule,close:()->Unit,preview:Boolean=false,save:(Rule?)->Unit) {
    var r by remember(rule){mutableStateOf(rule)}
    AlertDialog(onDismissRequest=close,title={Text(r.subject+" · "+r.field)}, text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedTextField(r.text,{r=r.copy(text=it.take(400))},maxLines=5,label={Text("要求")})
            Row(verticalAlignment=Alignment.CenterVertically){
                if(!preview){ Checkbox(r.enabled,{r=r.copy(enabled=it)});Text("启用") }
                Checkbox(r.strict,{r=r.copy(strict=it,forbidden=if(it)r.forbidden else "")});Text("严格限制")
            }
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                DurationKind.entries.forEach { k ->
                    FilterChip(selected=r.duration==k,onClick={r=r.copy(duration=k)},label={Text(k.label)})
                }
            }
            if(r.duration==DurationKind.UNTIL) OutlinedTextField(r.until,{r=r.copy(until=it.take(80))},label={Text("解除事件原文")})
            if(r.strict) OutlinedTextField(r.forbidden,{r=r.copy(forbidden=it.take(32))},label={Text("禁用原词（可选）")})
            if(!preview)TextButton(onClick={save(null)}){Text("删除这条规则",color=ink.error)}
        }
    },confirmButton={TextButton(enabled=r.text.isNotBlank() && (r.duration!=DurationKind.UNTIL || r.until.trim().length>=2),
        onClick={save(if(r.duration!=DurationKind.UNTIL)r.copy(until="") else r)}){Text("保存")}},
        dismissButton={TextButton(onClick=close){Text("取消")}})
}

@Composable
private fun DirectorVoice(board:Board,c:AppContainer,enabled:Boolean) {
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    val voice=remember { VoiceInputController(ctx,scope,c.providerRepository,c.openAiClient) }
    val owner=LocalLifecycleOwner.current
    val request=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        board.note=if(it)"请再按住麦克风说话。" else "未授予麦克风权限。"
    }
    DisposableEffect(owner,voice){
        val observer=LifecycleEventObserver { _,event -> if(event==Lifecycle.Event.ON_STOP)voice.cancel() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); voice.destroy() }
    }
    Box(Modifier.size(46.dp).semantics{contentDescription="按住口述调整"}.pointerInput(voice,enabled){
        if(enabled)awaitEachGesture {
            val down=awaitFirstDown()
            down.consume()
            if(ContextCompat.checkSelfPermission(ctx,Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
                request.launch(Manifest.permission.RECORD_AUDIO)
                return@awaitEachGesture
            }
            val listener=object:VoiceInputListener{
                override fun onPhaseChanged(phase:VoicePhase) {
                    if(phase==VoicePhase.FINISHING)board.note="语音转写中…"
                }
                override fun onPartialResult(text:String) {}
                override fun onFinalResult(text:String) {
                    board.input=VoiceInputRules.combineTranscript(board.input,text).take(6000)
                    board.note="已填入，请检查后再预览。"
                }
                override fun onError(message:String){board.note=message}
            }
            if(!voice.start(listener))return@awaitEachGesture
            var done=false
            try {
                while(true){
                    val p=awaitPointerEvent().changes.firstOrNull { it.id==down.id } ?: break
                    if(p.isConsumed)break
                    val cancel=down.position.y-p.position.y>52.dp.toPx()
                    board.note=if(cancel)"松开取消" else "松开转文字 · 上滑取消"
                    p.consume()
                    if(!p.pressed){
                        if(cancel){ voice.cancel(); board.note="已取消" } else voice.release()
                        done=true
                        break
                    }
                }
            } finally { if(!done)voice.cancel() }
        }
    },contentAlignment=Alignment.Center){Icon(Icons.Outlined.MicNone,null)}
}
