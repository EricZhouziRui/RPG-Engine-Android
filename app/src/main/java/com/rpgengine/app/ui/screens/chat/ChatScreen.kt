package com.rpgengine.app.ui.screens.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import java.util.Calendar
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rpgengine.app.data.local.entity.MessageEntity
import com.rpgengine.app.di.AppContainer
import com.rpgengine.app.domain.memory.PersonaStateExtractor
import com.rpgengine.app.ui.common.AppViewModelFactories
import com.rpgengine.app.ui.components.MarkdownText
import com.rpgengine.app.ui.components.SearchTarget
import com.rpgengine.app.ui.components.MatchBar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class InputNotice(val text: String, val isError: Boolean)

@Composable
fun ChatScreen(
    container: AppContainer,
    sessionId: String,
    search: SearchTarget?,
    editSource: MessageEntity?,
    consumeEdit: () -> Unit,
    onFork: (String,MessageEntity?) -> Unit,
    onFind: (SearchTarget) -> Unit,
    dismissSearch: () -> Unit,
    onHistory: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val vm: ChatViewModel = viewModel(key = "chat-$sessionId", factory = AppViewModelFactories.chat(container, sessionId))
    val messages by vm.messages.collectAsStateWithLifecycle()
    val ui by vm.uiState.collectAsStateWithLifecycle()
    val drive by vm.drive.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val bookmarks by remember(sessionId) { container.database.rpgStateDao().stars(sessionId) }.collectAsStateWithLifecycle(initialValue=emptyList())
    val starred = remember(bookmarks) { bookmarks.mapTo(hashSetOf()) { it.turnRangeEnd } }
    var finder by remember { mutableStateOf(false) }
    val options = context.getSharedPreferences("reading",android.content.Context.MODE_PRIVATE)
    val factor = options.getFloat("scale",1f)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var inspecting by remember(sessionId) { mutableStateOf(false) }
    val inspect = {
        focus.clearFocus()
        inspecting = true
    }
    var adding by rememberSaveable(sessionId) { mutableStateOf(false) }
    val latestInput = rememberUpdatedState(ui.input)
    val latestSending = rememberUpdatedState(ui.sending)
    val voicePhaseState = remember { mutableStateOf(VoicePhase.IDLE) }
    val voicePartialState = remember { mutableStateOf("") }
    val voiceCancelArmedState = remember { mutableStateOf(false) }
    val noticeState = remember { mutableStateOf<InputNotice?>(null) }
    val voiceController = remember {
        VoiceInputController(
            context = context,
            scope = scope,
            providerRepository = container.providerRepository,
            client = container.openAiClient
        )
    }
    val voicePhase = voicePhaseState.value
    val voicePartial = voicePartialState.value
    val voiceCancelArmed = voiceCancelArmedState.value
    val notice = noticeState.value
    LaunchedEffect(sessionId) {
        if (editSource != null && editSource.sessionId != sessionId) {
            try { vm.restoreDraft(editSource,container.attachments) }
            catch (_: Exception) { vm.setInput(editSource.content); noticeState.value=InputNotice("原附件不可用，已恢复文字",true) }
            consumeEdit()
        }
    }
    if (finder) StoryFinder(messages,starred,{finder=false}) { id,term -> onFind(SearchTarget(sessionId,term,id)) }

    val audioPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        noticeState.value = if (it) {
            InputNotice("麦克风权限已开启，请按住说话", false)
        } else {
            InputNotice("需要麦克风权限才能语音输入", true)
        }
    }
    val matching = remember(search, messages) {
        if (search == null) emptyList() else messages.asReversed().filter { it.content.contains(search.term, true) }
    }
    var selectedId by remember(search) { mutableStateOf(search?.messageId) }
    val position = matching.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
    val match = matching.getOrNull(position)
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty() && search == null) listState.scrollToItem(0)
    }
    LaunchedEffect(search, match?.id, messages.size) {
        if (search != null && messages.isNotEmpty()) {
            val index = messages.asReversed().indexOfFirst { it.id == match?.id }
            if (index >= 0) listState.scrollToItem(index) else dismissSearch()
        }
    }
    androidx.activity.compose.BackHandler(search != null) { dismissSearch() }
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(if (notice.isError) 4_000L else 1_500L)
            if (noticeState.value == notice) noticeState.value = null
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, voiceController) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                voiceController.cancel()
                voiceCancelArmedState.value = false
                voicePartialState.value = ""
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            voiceController.destroy()
        }
    }
    val colors = MaterialTheme.colorScheme
    val modelName = session?.model ?: vm.modelName()
    var modelPicker by remember { mutableStateOf(false) }
    var selection by remember { mutableIntStateOf(0) }
    val provider = session?.providerId ?: container.providerRepository.selectedProviderId()
    val displayModel = remember(modelName, selection) {
        modelName.replace("deepseek-", "DeepSeek ").replace("flash", "Flash").replace("-pro", " Pro")
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            Column {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { dismissSearch(); onHistory() }) {
                        Canvas(Modifier.size(22.dp).semantics { contentDescription = "历史对话" }) {
                            for ((y, end) in listOf(.32f to .96f, .68f to .66f)) {
                                drawLine(colors.onSurface, androidx.compose.ui.geometry.Offset(size.width*.06f, size.height*y),
                                    androidx.compose.ui.geometry.Offset(size.width*end, size.height*y), 1.8.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
                            }
                        }
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (messages.isNotEmpty()) Text(session?.title?.takeUnless { it == "新会话" } ?: PersonaStateExtractor.title(messages.first().content), style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    DriveSelector(drive,ui.sending,vm::changeDrive)
                    if (messages.isNotEmpty()) IconButton(onClick={focus.clearFocus(); finder=true}) {
                        Icon(Icons.Outlined.Search,"查找对话和收藏",Modifier.size(22.dp))
                    }
                    InspectorTrigger(sessionId, inspect)
                }
                if (search != null && match != null) MatchBar(search.term, match.content, position, matching.size,
                    step = { offset -> matching.getOrNull(position + offset)?.let { selectedId = it.id } }, close = dismissSearch)
            }
        },
        bottomBar = {
            Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center) {
                Surface(Modifier.widthIn(max = 760.dp).fillMaxWidth(),
                    color = colors.surface, shape = RoundedCornerShape(26.dp), shadowElevation = 3.dp,
                    border = androidx.compose.foundation.BorderStroke(1.dp, colors.outline.copy(alpha = .6f))) {
                    Column(Modifier.padding(start = 12.dp, end = 9.dp, top = 15.dp, bottom = 7.dp)) {
                        if (ui.attachments.isNotEmpty()) DraftFiles(ui.attachments, ui.reading, vm::removeAttachment)
                        if (ui.reading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = 8.dp))
                        if (notice != null || ui.error != null) {
                            Text(ui.error ?: notice?.text.orEmpty(), Modifier.padding(6.dp),
                                color = if (ui.error != null || notice?.isError == true) colors.error else colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                        if (voicePhase != VoicePhase.IDLE) {
                            val activeColor = if (voiceCancelArmed) colors.error else colors.primary
                            Column(Modifier.fillMaxWidth().padding(horizontal = 7.dp).heightIn(min = 38.dp),
                                verticalArrangement = Arrangement.Center) {
                                Text(
                                    when {
                                        voicePhase == VoicePhase.FINISHING -> "正在识别…"
                                        voiceCancelArmed -> "松开取消"
                                        else -> "松开发送 · 上滑取消"
                                    },
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    color = activeColor
                                )
                                if (voicePartial.isNotBlank()) {
                                    Text(voicePartial, style = MaterialTheme.typography.labelMedium,
                                        color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        } else {
                            BasicTextField(value = ui.field, onValueChange = {
                                vm.edit(it)
                                noticeState.value = null
                            },
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 7.dp).heightIn(min = 38.dp),
                                maxLines = 6, textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                                cursorBrush = SolidColor(colors.primary),
                                decorationBox = { field ->
                                    Box {
                                        if (ui.input.isEmpty()) Text(if (ui.attachments.isEmpty()) "发消息" else "补充说明（可选）",
                                            style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                                        field()
                                    }
                                })
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) {
                                Row(Modifier.clip(CircleShape)
                                    .background(colors.surfaceVariant).clickable { modelPicker = true }
                                    .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(displayModel,
                                        Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelLarge)
                                    Spacer(Modifier.width(4.dp))
                                    Icon(Icons.Outlined.KeyboardArrowDown, "选择模型", Modifier.size(16.dp))
                                }
                            }
                            IconButton(enabled = !ui.sending && !ui.reading && voicePhase == VoicePhase.IDLE,
                                onClick = {
                                    focus.clearFocus()
                                    noticeState.value = null
                                    adding = !adding
                                }) {
                                Icon(if (adding) Icons.Outlined.Close else Icons.Outlined.AddCircleOutline,
                                    if (adding) "收起添加菜单" else "粘贴、照片和文件")
                            }
                            val canUseVoice = !ui.sending && !ui.reading
                            val microphoneEnabled = canUseVoice && voicePhase != VoicePhase.FINISHING
                            val microphoneBackground by animateColorAsState(
                                when {
                                    voiceCancelArmed -> colors.error.copy(alpha = .14f)
                                    voicePhase != VoicePhase.IDLE -> colors.primary.copy(alpha = .14f)
                                    else -> Color.Transparent
                                },
                                label = "microphoneBackground"
                            )
                            val microphoneTint = when {
                                voiceCancelArmed -> colors.error
                                voicePhase != VoicePhase.IDLE -> colors.primary
                                canUseVoice -> colors.onSurface
                                else -> colors.onSurface.copy(alpha = .35f)
                            }
                            val microphoneDescription = when {
                                voicePhase == VoicePhase.FINISHING -> "正在识别语音"
                                voiceCancelArmed -> "正在录音，松开取消"
                                voicePhase == VoicePhase.LISTENING -> "正在录音，松开发送"
                                else -> "按住说话"
                            }
                            val microphoneGesture = if (canUseVoice) {
                                Modifier.pointerInput(voiceController) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        noticeState.value = null
                                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
                                            PackageManager.PERMISSION_GRANTED) {
                                            noticeState.value = InputNotice("请先授予麦克风权限", false)
                                            audioPermission.launch(Manifest.permission.RECORD_AUDIO)
                                            return@awaitEachGesture
                                        }

                                        focus.clearFocus()
                                        val baseInput = latestInput.value
                                        adding = false
                                        voicePartialState.value = ""
                                        voiceCancelArmedState.value = false
                                        val started = voiceController.start(object : VoiceInputListener {
                                            override fun onPhaseChanged(phase: VoicePhase) {
                                                voicePhaseState.value = phase
                                                if (phase == VoicePhase.IDLE) voiceCancelArmedState.value = false
                                            }

                                            override fun onPartialResult(text: String) {
                                                voicePartialState.value = text
                                            }

                                            override fun onFinalResult(text: String) {
                                                voicePartialState.value = ""
                                                vm.setInput(VoiceInputRules.combineTranscript(baseInput, text))
                                                if (!latestSending.value && !options.getBoolean("confirmVoice",false)) {
                                                    focus.clearFocus()
                                                    dismissSearch()
                                                    vm.send()
                                                }
                                            }

                                            override fun onError(message: String) {
                                                voicePartialState.value = ""
                                                noticeState.value = InputNotice(message, true)
                                            }
                                        })
                                        if (!started) return@awaitEachGesture
                                        down.consume()

                                        var cancelArmed = false
                                        var completed = false
                                        try {
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes.firstOrNull { it.id == down.id }
                                                if (change == null) {
                                                    voiceController.cancel()
                                                    voiceCancelArmedState.value = false
                                                    completed = true
                                                    break
                                                }
                                                val shouldCancel = VoiceInputRules.shouldArmCancel(
                                                    startX = down.position.x,
                                                    startY = down.position.y,
                                                    currentX = change.position.x,
                                                    currentY = change.position.y,
                                                    viewWidth = size.width.toFloat(),
                                                    cancelDistance = 52.dp.toPx()
                                                )
                                                if (shouldCancel != cancelArmed) {
                                                    cancelArmed = shouldCancel
                                                    voiceCancelArmedState.value = cancelArmed
                                                }
                                                if (!change.pressed) {
                                                    change.consume()
                                                    if (cancelArmed) {
                                                        voiceController.cancel()
                                                        noticeState.value = InputNotice("已取消", false)
                                                    } else {
                                                        voiceController.release()
                                                    }
                                                    voiceCancelArmedState.value = false
                                                    completed = true
                                                    break
                                                }
                                                change.consume()
                                            }
                                        } finally {
                                            if (!completed) {
                                                voiceController.cancel()
                                                voiceCancelArmedState.value = false
                                            }
                                        }
                                    }
                                }
                            } else {
                                Modifier
                            }
                            Box(
                                modifier = Modifier.size(48.dp).clip(CircleShape)
                                    .background(microphoneBackground)
                                    .semantics(mergeDescendants = true) {
                                        contentDescription = microphoneDescription
                                        role = Role.Button
                                        if (!microphoneEnabled) disabled()
                                        onClick(label = "语音输入") {
                                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
                                                PackageManager.PERMISSION_GRANTED) {
                                                noticeState.value = InputNotice("请先授予麦克风权限", false)
                                                audioPermission.launch(Manifest.permission.RECORD_AUDIO)
                                            } else {
                                                noticeState.value = InputNotice("请按住麦克风说话，松开即可发送", false)
                                            }
                                            true
                                        }
                                    }
                                    .then(microphoneGesture),
                                contentAlignment = Alignment.Center
                            ) {
                                if (voicePhase == VoicePhase.FINISHING) {
                                    CircularProgressIndicator(Modifier.size(20.dp), color = colors.primary,
                                        strokeWidth = 2.2.dp)
                                } else {
                                    Icon(
                                        when {
                                            voiceCancelArmed -> Icons.Outlined.MicOff
                                            voicePhase == VoicePhase.LISTENING -> Icons.Outlined.Mic
                                            else -> Icons.Outlined.MicNone
                                        },
                                        microphoneDescription,
                                        tint = microphoneTint
                                    )
                                }
                            }
                            val enabled = ui.sending || (!ui.reading && voicePhase == VoicePhase.IDLE &&
                                (ui.input.isNotBlank() || ui.attachments.isNotEmpty()))
                            IconButton(
                                onClick = {
                                    if (ui.sending) vm.stop() else {
                                        focus.clearFocus()
                                        noticeState.value = null
                                        adding = false
                                        dismissSearch()
                                        vm.send()
                                    }
                                }, enabled = enabled
                            ) {
                                Box(Modifier.size(37.dp).background(if (enabled) colors.primary else colors.primary.copy(alpha = .35f), CircleShape),
                                    contentAlignment = Alignment.Center) {
                                    Icon(if (ui.sending) Icons.Outlined.Stop else Icons.Outlined.ArrowUpward,
                                        if (ui.sending) "停止生成" else "发送", tint = colors.onPrimary)
                                }
                            }
                        }
                        if (adding) AttachmentActions(vm, close = { adding = false }) {
                            noticeState.value = InputNotice(it, true)
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            if (messages.isEmpty() && !ui.sending && ui.input.isBlank() && ui.attachments.isEmpty()) Welcome()
            val inputs = remember(messages) { messages.filter { it.role=="user" }.associateBy { it.turnId } }
            LazyColumn(state = listState, reverseLayout = true, modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.Top)) {
                items(messages.asReversed(), key = { it.regenerateGroupId ?: it.id }) { message ->
                    CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
                        androidx.compose.ui.unit.Density(density.density,density.fontScale*factor)) {
                        MessageRow(message, !ui.sending, inspect, match?.id == message.id, { vm.regenerate(message.id) }) {
                            StoryActions(container,message,inputs[message.turnId],message.id in starred,
                                !ui.sending && !ui.reading,session?.title ?: "对话",onFork)
                        }
                    }
                }
            }
            val showJump by remember { derivedStateOf { listState.canScrollBackward } }
            if (showJump) SmallFloatingActionButton(onClick = {
                dismissSearch()
                scope.launch { listState.animateScrollToItem(0) }
            }, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
                shape = CircleShape, containerColor = colors.surface) {
                Icon(Icons.Outlined.ArrowDownward, "回到底部", Modifier.size(20.dp))
            }
        }
    }
    if (inspecting) {
        ConversationInspector(container, sessionId, messages, ui.sending, displayModel, drive, { id -> inspecting=false; vm.regenerate(id) }) { inspecting = false }
    }
    if (modelPicker) {
        val repo = container.providerRepository
        AlertDialog(onDismissRequest = { modelPicker = false },
            title = { Text("选择模型", style = MaterialTheme.typography.titleLarge) },
            text = {
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    repo.providers().filter { repo.hasKey(it.id) }.forEach { preset ->
                        item { Text(preset.displayName, Modifier.padding(vertical = 8.dp),
                            style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant) }
                        items(repo.cachedModels(preset.id).ifEmpty { preset.fallbackModels }) { name ->
                            Row(Modifier.fillMaxWidth().clickable(enabled = !ui.sending) {
                                vm.selectModel(preset.id, name)
                                selection++
                                modelPicker = false
                            }.padding(vertical = 12.dp)) {
                                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                if (provider == preset.id && modelName == name)
                                    Icon(Icons.Outlined.Check, "已选", tint = colors.primary)
                            }
                        }
                    }
                }
            }, confirmButton = { TextButton(onClick = { modelPicker = false; onOpenSettings() }) { Text("设置") } },
            dismissButton = { TextButton(onClick = { modelPicker = false }) { Text("取消") } })
    }
}

@Composable
private fun Welcome() {
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "早上好"
            in 12..17 -> "下午好"
            else -> "晚上好"
        }
    }
    val color = MaterialTheme.colorScheme.primary
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Canvas(Modifier.size(52.dp)) {
            scale(size.width / 48f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                val book = Path().apply {
                    moveTo(22f, 14f)
                    cubicTo(16f, 9f, 10f, 8f, 3f, 9f)
                    lineTo(3f, 27f)
                    cubicTo(3f, 32f, 5f, 33f, 10f, 33f)
                    cubicTo(15f, 33f, 19f, 35f, 22f, 38f)
                    close()
                    moveTo(25f, 16f)
                    cubicTo(29f, 11f, 35f, 8f, 44f, 8f)
                    lineTo(44f, 26f)
                    cubicTo(44f, 31f, 41f, 33f, 37f, 33f)
                    cubicTo(32f, 33f, 28f, 36f, 25f, 39f)
                    close()
                }
                drawPath(book, color)
                drawLine(Color.White, androidx.compose.ui.geometry.Offset(9f,18f), androidx.compose.ui.geometry.Offset(16f,20f), 2f, androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(Color.White, androidx.compose.ui.geometry.Offset(9f,23f), androidx.compose.ui.geometry.Offset(13f,24f), 2f, androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("$greeting，有什么可以帮你？", fontWeight = FontWeight.Medium, fontSize = 21.sp)
        Spacer(Modifier.height(36.dp))
    }
}

@Composable
private fun MessageRow(message: MessageEntity, canRegenerate: Boolean, inspect: () -> Unit, matched: Boolean, onRegenerate: () -> Unit, more: @Composable () -> Unit) {
    val isUser = message.role == "user"
    Column(
        modifier = Modifier.fillMaxWidth().then(if (matched) Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = .09f), RoundedCornerShape(12.dp)).padding(7.dp) else Modifier),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        if (isUser) {
            Surface(Modifier.widthIn(max = 620.dp).padding(start = 38.dp),
                color = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface, shape = RoundedCornerShape(20.dp)) {
                UserContent(message, matched)
            }
        } else {
            val clipboard = LocalClipboardManager.current
            SelectionContainer { MarkdownText(message.content.ifBlank { "正在生成…" }) }
            if (message.generationStatus != "streaming" && message.content.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { clipboard.setText(AnnotatedString(message.content)) }) {
                        Icon(Icons.Outlined.ContentCopy, "复制", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(enabled = canRegenerate, onClick = onRegenerate) {
                        Icon(Icons.Outlined.Refresh, "重新生成", Modifier.size(21.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    more()
                    Spacer(Modifier.weight(1f))
                    InspectorTrigger(message.id, inspect)
                }
            }
        }
    }
}
