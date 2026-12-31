package com.rpgengine.app.ui.screens.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rpgengine.app.data.local.entity.MessageEntity
import com.rpgengine.app.di.AppContainer
import com.rpgengine.app.domain.memory.PersonArchive
import com.rpgengine.app.domain.chat.accepted
import com.rpgengine.app.domain.director.*
import com.rpgengine.app.domain.memory.RelationshipGraph
import com.rpgengine.app.domain.memory.Tie
import com.rpgengine.app.domain.memory.PersonCard
import com.rpgengine.app.domain.memory.StoryLedger
import com.rpgengine.app.domain.memory.EmotionalRecall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun InspectorTrigger(id: String, open: () -> Unit) {
    val current by rememberUpdatedState(open)
    Spacer(Modifier.size(48.dp).pointerInput(id) {
        val taps = TripleTap()
        awaitEachGesture {
            val down = awaitFirstDown()
            val up = waitForUpOrCancellation() ?: return@awaitEachGesture
            if ((up.position - down.position).getDistance() <= viewConfiguration.touchSlop &&
                up.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis &&
                taps.tap(up.uptimeMillis)) current()
        }
    })
}

private val colors @Composable get() = MaterialTheme.colorScheme
private val type @Composable get() = MaterialTheme.typography

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConversationInspector(
    container: AppContainer, sessionId: String, messages: List<MessageEntity>,
    sending: Boolean, model: String, drive:Drive, onRetry:(String)->Unit, dismiss: () -> Unit
) {
    val data by remember(sessionId) { container.database.inspectSession(sessionId) }
        .collectAsStateWithLifecycle(initialValue = null)
    val extracting by remember(sessionId) { container.memoryEngine.observingExtraction(sessionId) }
        .collectAsStateWithLifecycle(initialValue = false)
    val turns = remember(messages) { TurnIndex(messages) }
    val revisions by remember(sessionId){container.director.observe(sessionId)}.collectAsStateWithLifecycle(initialValue=emptyList())
    val board=remember(sessionId){Board()}
    val latest=revisions.firstOrNull() ?: Revision.initial
    var tab by remember(sessionId) { mutableIntStateOf(5) }
    val scroll = List(7) { rememberLazyListState() }
    val playerLines = remember(messages) { messages.filter { it.role == "user" } }
    var profiles by remember(sessionId) { mutableStateOf<Pair<List<PersonCard>,List<Tie>>?>(null) }
    val users=remember(playerLines){playerLines.filter {it.accepted()}.map{it.content}}
    var baseline by remember { mutableStateOf(emptyList<Rule>()) }
    LaunchedEffect(playerLines, data?.castHints, tab,latest) {
        if ((tab==1 || tab==5) && data != null) profiles = withContext(Dispatchers.Default) {
            val cards = PersonArchive.cards(playerLines, data?.castHints.orEmpty())
            val active=Personality.effective(latest.rules,users,users.size+1)
            Personality.cards(cards,active) to Personality.ties(RelationshipGraph.build(playerLines,cards),active)
        }
        if(tab==5) baseline=withContext(Dispatchers.Default){Personality.userRules(users,profiles?.first.orEmpty())}
    }
    var search by remember(sessionId) { mutableStateOf("") }
    val frames=remember(data?.events) { data?.events.orEmpty().mapNotNull { event ->
        StoryLedger.decode(event)?.let { event.turnRangeEnd to it }
    }}
    val minds=remember(frames){StoryLedger.perspectives(frames.map { it.second })}
    val summaryRound = turns.number(data?.summaries?.firstOrNull()?.coveredEndMessageId)
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface,
        dragHandle = null
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.91f).navigationBarsPadding()) {
            Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp)
                .size(34.dp, 4.dp).background(colors.outline, CircleShape))
            Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 9.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("对话透视", style = type.headlineMedium)
                    val status = when {
                        sending && extracting -> "正在回复和整理记忆"
                        sending -> "正在回复"
                        extracting -> "正在整理记忆"
                        summaryRound != null -> "摘要更新于第 $summaryRound 轮"
                        data == null -> "读取中"
                        else -> "暂无摘要"
                    }
                    Text("共 ${turns.count} 轮   ·   $status", style = type.labelLarge,
                        color = if (extracting || sending) colors.primary else colors.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp))
                }
                IconButton(onClick = dismiss) {
                    Icon(Icons.Outlined.Close, "关闭面板", Modifier.size(23.dp))
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp, start = 6.dp, end = 6.dp)) {
                listOf(5 to "人格",6 to "规则",0 to "情感",1 to "人物",2 to "剧情",3 to "记忆",4 to "记录").forEach { (index,name) ->
                    val selected = tab == index
                    Column(Modifier.widthIn(min=50.dp).clickable { tab = index }.padding(horizontal=6.dp).padding(top = 13.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(name, color = if (selected) colors.primary else colors.onSurfaceVariant,
                            style = type.titleMedium, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                        Spacer(Modifier.height(11.dp))
                        Box(Modifier.size(26.dp, 3.dp).background(
                            if (selected) colors.primary else colors.surface, CircleShape))
                    }
                }
            }
            HorizontalDivider(color = colors.outline.copy(alpha = .65f))
            val state = data
            when {
                state == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                state.failed -> Text("暂时无法读取，请关闭后重试。", Modifier.padding(22.dp))
                else -> key(tab) {
                    LazyColumn(Modifier.fillMaxWidth().weight(1f), state = scroll[tab],
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(17.dp)) {
                        when (tab) {
                            5 -> personalityPage(baseline,profiles?.first.orEmpty(),minds,latest,users,board,state.requests)
                            6 -> rulePage(latest,users,board)
                            0 -> feelings(state, turns)
                            1 -> {
                                if (minds.isNotEmpty()) item {
                                    Heading("各自的视角","随剧情修正")
                                    minds.filter { search.isBlank() || search in it.name }.forEach { v ->
                                        var expanded by remember(v.name) { mutableStateOf(false) }
                                        TextButton(onClick={expanded=!expanded}) { Text(v.name+if(expanded)"  收起" else "  查看所知与打算") }
                                        if(expanded) Details("长期目标" to v.goal,"人格" to v.trait,"打算" to v.intention,
                                            "知道" to v.knows,"误信" to v.mistaken,"不知" to v.unknown,"最近依据" to v.evidence)
                                    }
                                }
                                cast(profiles?.first, profiles?.second.orEmpty(), search) { search = it }
                            }
                            2 -> {
                                plot(state,turns)
                                if(frames.isNotEmpty()) item { Heading("事件时间线","最近在前") }
                                items(frames.filter { it.second.event().isNotBlank() }) { (source, frame) ->
                                    Heading(turns.label(source))
                                    Text(frame.event(),style=type.bodyLarge)
                                    Note("「${frame.quote}」")
                                    if(frame.later.isNotBlank()) Note("伏笔 · "+frame.later)
                                }
                            }
                            3 -> {
                                val fixes=Personality.effective(latest.rules,users,users.size+1)
                                val current=state.memories.filter { Personality.project(it.content,fixes)==it.content }
                                val notes=fixes.filter { it.field in setOf("记忆","认知","关系") }
                                if (notes.isNotEmpty()) item { Heading("导演修订","优先参考") }
                                items(notes) { r -> Details(r.subject to r.text) }
                                memories(state.copy(memories=current),turns,container)
                            }
                            4 -> records(state, turns, messages, model)
                        }
                    }
                }
            }
            DirectorDock(board,container,sessionId,drive,revisions,users,messages.lastOrNull(),sending,onRetry)
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = type.bodyMedium, color = colors.onSurfaceVariant)
}

private fun LazyListScope.cast(people: List<PersonCard>?, ties: List<Tie>, query: String, change: (String) -> Unit) {
    if (people == null) {
        item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        return
    }
    val term = query.trim()
    val matches = people.filter { card ->
        term.isEmpty() || card.name.contains(term, true) || card.aliases.any { it.contains(term, true) } ||
            card.notes.any { it.text.contains(term, true) }
    }
    item {
        Heading("人物档案", "共 ${people.size} 人")
        Spacer(Modifier.height(6.dp))
        Note("从你的原话整理，最新记录在前。提及和同段原文只作线索，修正优先。")
        if (people.isNotEmpty() || ties.isNotEmpty()) OutlinedTextField(
            value = query, onValueChange = change, singleLine = true,
            placeholder = { Text("搜索姓名、别名或经历") }, shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
    }
    val names = matches.filter { it.name.contains(term,true) || it.aliases.any { a -> a.contains(term,true) } }.map { it.name }
    val links = ties.filter { term in it.description || term in it.source || it.from in names || it.to in names }
    if (links.isNotEmpty()) item {
        var expanded by remember(query) { mutableStateOf(false) }
        var selected by remember(query) { mutableStateOf<String?>(null) }
        val displayed=links.filter { link -> selected?.let { it==link.from || it==link.to || it in link.source } ?: true }
        Surface(color = colors.primaryContainer.copy(alpha = .55f), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Heading(selected?.let { "$it · 相关记录" } ?: "人物关系", "${displayed.size} 条")
                RelationMap(links,selected) { selected=it;expanded=false }
                Note("点名字筛选，再点还原。箭头表示关系方向，深色表示态度。")
                (if (expanded) displayed else displayed.take(4)).forEach { link ->
                    Column {
                        Text(link.description, style = type.titleMedium)
                        Note("第 ${link.round} 轮 · ${link.kind}  「${link.source}」")
                    }
                }
                if (displayed.size > 4) TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "收起" else "查看全部关系") }
            }
        }
    }
    if (matches.isEmpty() && links.isEmpty()) item {
        Note(if (people.isEmpty()) "暂无可识别的人名。在对话里自然介绍人物就可以了。" else "没有匹配的人物。")
    }
    items(matches, key = { it.name }) { card ->
        var expanded by remember(card.name) { mutableStateOf(false) }
        val notes = card.notes
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                Text(card.name.take(1), color = colors.primary, style = type.titleLarge)
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(card.name, style = type.titleLarge)
                if (card.aliases.isNotEmpty()) Note(card.aliases.joinToString(" · "))
            }
            Text("初见于第 ${notes.last().round} 轮", color = colors.onSurfaceVariant, style = type.labelLarge)
        }
        val visible = if (expanded) notes else listOfNotNull(
            notes.firstOrNull { it.kind == "修正" },
            notes.firstOrNull { term.isNotEmpty() && it.text.contains(term, true) },
            notes.firstOrNull { it.kind == "设定" }, notes.first(), notes.last()
        ).distinct().sortedByDescending { it.round }
        visible.forEach { note ->
            Text("第 ${note.round} 轮  ·  ${note.kind}", style = type.labelLarge, color = colors.primary,
                modifier = Modifier.padding(top = 12.dp, bottom = 3.dp))
            SelectionContainer { Text(note.text, style = type.bodyMedium) }
        }
        if (expanded || notes.size > visible.size) TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "收起" else "查看全部 ${notes.size} 条原文")
        }
        HorizontalDivider(Modifier.padding(top = 13.dp), color = colors.outline.copy(alpha = .6f))
    }
}

@Composable
private fun Heading(title: String, caption: String = "") {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = type.titleMedium, fontWeight = FontWeight.SemiBold)
        if (caption.isNotBlank()) Text(caption, color = colors.onSurfaceVariant, style = type.labelLarge)
    }
}

@Composable
private fun Details(vararg fields: Pair<String, String>) {
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        fields.filter { it.second.isNotBlank() }.forEach { (label, value) ->
            Row {
                Text(label, Modifier.width(76.dp), style = type.bodyMedium, color = colors.onSurfaceVariant)
                Text(value, Modifier.weight(1f), style = type.bodyMedium)
            }
        }
    }
}

private fun LazyListScope.feelings(data: InspectorState, turns: TurnIndex) {
    val history = data.feelings
    if (history.isNotEmpty()) item {
        var selected by remember { mutableStateOf<String?>(null) }
        var menu by remember { mutableStateOf(false) }
        val index = history.indexOfFirst { it.source == selected }.coerceAtLeast(0)
        val frame = history[index]
        val emotion = frame.state
        val before = history.getOrNull(index + 1)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${emotion.actor}  →  ${emotion.partner}", modifier = Modifier.weight(1f),
                style = type.titleLarge)
            Box {
                TextButton(onClick = { menu = true }, enabled = history.size > 1) {
                    Text(turns.label(frame.source))
                    if (history.size > 1) Icon(Icons.Outlined.ExpandMore, "切换关系记录", Modifier.size(19.dp))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    history.forEachIndexed { n, record ->
                        DropdownMenuItem(text = { Text(turns.label(record.source) + if (n == 0) " · 最新" else "") },
                            onClick = { selected = record.source.takeIf { n > 0 }; menu = false })
                    }
                }
            }
        }
        Note("关系推测，依据对话片段更新。数值越高，该感受越强。")
        emotion.axes.forEach { axis ->
            val old = frame.previousLevel(before, axis.name)
            val change = old?.let { axis.level - it }
            Row(Modifier.padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(axis.name, Modifier.weight(1f), style = type.titleMedium)
                if (change != null && change != 0) {
                    Text("较上次 " + (if (change > 0) "+" else "") + change,
                        style = type.labelLarge, color = colors.primary)
                    Spacer(Modifier.width(12.dp))
                }
                Text("${axis.level}/5", fontFamily = FontFamily.Monospace, fontSize = 14.sp, color = colors.primary)
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(5) { n ->
                    Box(Modifier.weight(1f).height(5.dp).background(
                        if (n < axis.level) colors.primary else colors.outline.copy(alpha = .65f), CircleShape))
                }
            }
            Evolution(history,frame,axis.name)
            Note("「${axis.evidence}」")
        }
        Spacer(Modifier.height(20.dp))
        Surface(shape = RoundedCornerShape(16.dp), color = colors.primaryContainer.copy(alpha = .55f)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Heading("人物内心", turns.label(frame.source))
                Details("期待" to emotion.need, "顾虑" to emotion.fear, "矛盾" to emotion.conflict,
                    "表达" to emotion.voice, "留意" to emotion.attention, "习惯" to emotion.habit)
            }
        }
    } else item {
        Note("还没有关系推测。角色扮演中，系统会根据有原文依据的互动记录变化。")
    }
    data.character?.let { person -> item {
        Heading("当前角色 · " + person.characterName, turns.label(person.sourceMessageId))
        Spacer(Modifier.height(12.dp))
        Details("情绪" to person.emotion, "关系" to person.relationshipTension, "目标" to person.goals,
            "称呼" to person.addressTerms, "限制" to person.taboos)
    } }
}

private fun LazyListScope.plot(data: InspectorState, turns: TurnIndex) {
    val scene = data.scene
    if (scene != null) item {
        Heading("当前场景", turns.label(scene.sourceMessageId))
        Spacer(Modifier.height(12.dp))
        Details("地点" to scene.location, "时间" to scene.time, "氛围" to scene.atmosphere,
            "在场人物" to scene.presentCharactersJson.inspectorList(),
            "未决冲突" to scene.unresolvedConflictsJson.inspectorList())
    }
    if (scene == null && data.plots.isEmpty()) item { Note("当前对话还没有场景或剧情线索。") }
    if (data.plots.isNotEmpty()) item {
        Heading("剧情线索", "${data.plots.count { it.status == "open" }} 条待跟进")
    }
    items(data.plots, key = { it.id }) { thread ->
        val open = thread.status == "open"
        Row {
            Box(Modifier.padding(top = 7.dp).size(8.dp).background(
                if (open) colors.primary else colors.outline, CircleShape))
            Spacer(Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(thread.title, style = type.titleMedium)
                if (thread.description.isNotBlank()) Note(thread.description)
                Text((if (open) "进行中" else "已收束") + "  ·  " + turns.label(thread.sourceMessageId),
                    style = type.labelLarge, color = if (open) colors.primary else colors.onSurfaceVariant)
            }
        }
    }
}

private val categories = mapOf("anchor" to "关键往事", "fact" to "明确事实", "backstory" to "背景",
    "event" to "事件", "object" to "物件", "belief" to "人物认知", "secret" to "隐情",
    "correction" to "设定修正", "detail" to "待确认细节")

private fun LazyListScope.memories(data: InspectorState, turns: TurnIndex, container:AppContainer) {
    item {
        Heading("有效记忆", "共 ${data.memories.size} 条")
        Spacer(Modifier.height(6.dp))
        Note("按最近写入排序。轮次对应整理时间，版本随同一条记忆的修订增加。")
    }
    if (data.memories.isEmpty()) item { Note("还没有长期记忆。") }
    items(data.memories, key = { it.id }) { memory ->
        Heading(EmotionalRecall.grade(memory)+" · "+(categories[memory.type] ?: memory.type),
            "${turns.label(memory.sourceMessageId)} · 重要度 ${memory.importance}/5 · v${memory.revision}")
        Spacer(Modifier.height(6.dp))
        SelectionContainer { Text(memory.content, style = type.bodyLarge) }
        val keywords = memory.keywords.inspectorList()
        if (keywords.isNotBlank()) Note(keywords)
        EditMemory(container,memory)
        HorizontalDivider(Modifier.padding(top = 14.dp), color = colors.outline.copy(alpha = .6f))
    }
}

private fun LazyListScope.records(data: InspectorState, turns: TurnIndex, messages: List<MessageEntity>, model: String) {
    item {
        UsagePanel(data.requests.values)
        Spacer(Modifier.height(14.dp))
        Heading("滚动摘要", "最近 ${data.summaries.size} 版")
        Spacer(Modifier.height(6.dp))
        Note("回复保留最近 15 轮完整问答。整理时回看 10 轮，首轮、每满三轮及改设或重生成后检查，有重要变化才更新摘要。")
    }
    itemsIndexed(data.summaries, key = { _, summary -> summary.id }) { i, summary ->
        var expanded by remember(summary.id, i) { mutableStateOf(i == 0) }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.surfaceVariant)
            .clickable { expanded = !expanded }.padding(14.dp)) {
            Heading("截至" + turns.label(summary.coveredEndMessageId), "v${summary.version}  ·  " + if (expanded) "收起" else "展开")
            if (expanded) {
                Spacer(Modifier.height(8.dp))
                Text(summary.content, style = type.bodyMedium)
            }
        }
    }
    item {
        Heading("逐轮记录")
        Spacer(Modifier.height(5.dp))
        Note("当前模型 $model。输入量为粗估，标记表示请求中包含的参考内容。")
    }
    items(messages.asReversed().filter { it.role == "assistant" }, key = { it.id }) { reply ->
        val status = when (reply.generationStatus) {
            "streaming" -> "生成中"
            "failed" -> "失败"
            "stopped" -> "已停止"
            else -> "已完成"
        }
        Heading(turns.label(reply.id), "$status · 回复 ${reply.content.length} 字符 · v${reply.revision}")
        Spacer(Modifier.height(6.dp))
        Text(turns.prompt(reply), maxLines = 2, overflow = TextOverflow.Ellipsis, style = type.bodyMedium)
        Spacer(Modifier.height(6.dp))
        Note(data.requests[reply.id]?.describe() ?: "暂无请求快照")
        data.requests[reply.id]?.let { RequestDetail(it) }
        HorizontalDivider(Modifier.padding(top = 14.dp), color = colors.outline.copy(alpha = .6f))
    }
}
