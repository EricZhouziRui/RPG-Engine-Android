package com.rpgengine.app.ui.screens.chat

import androidx.lifecycle.ViewModel
import android.content.Context
import android.net.Uri
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.rpgengine.app.data.attachment.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.lifecycle.viewModelScope
import com.rpgengine.app.data.local.entity.MessageEntity
import com.rpgengine.app.data.local.entity.SessionEntity
import com.rpgengine.app.data.repository.MessageRepository
import com.rpgengine.app.data.repository.ProviderRepository
import com.rpgengine.app.data.repository.SessionRepository
import com.rpgengine.app.domain.chat.ChatEngine
import com.rpgengine.app.domain.prompt.CreatorIntro
import com.rpgengine.app.domain.director.Drive
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal fun TextFieldValue.insertClipboard(value: String): TextFieldValue {
    val start = selection.min
    return TextFieldValue(text.replaceRange(start, selection.max, value), TextRange(start + value.length))
}

data class ChatUiState(
    val field: TextFieldValue = TextFieldValue(),
    val sending: Boolean = false,
    val error: String? = null,
    val attachments: List<InputAttachment> = emptyList(),
    val reading: Boolean = false
) {
    val input get() = field.text
}

class ChatViewModel(
    val sessionId: String,
    private val sessionRepository: SessionRepository,
    val messageRepository: MessageRepository,
    private val providerRepository: ProviderRepository,
    private val chatEngine: ChatEngine,
    private val runner: TurnRunner = TurnRunner()
) : ViewModel() {
    private val chosen = MutableStateFlow<Drive?>(null)
    val drive = sessionRepository.observeDrive(sessionId).combine(chosen) { stored,local -> local ?: Drive.of(stored) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Drive.BALANCED)
    fun changeDrive(value:Drive) {
        chosen.value=value
        viewModelScope.launch { sessionRepository.setDrive(sessionId,value) }
    }
    private val editing = runner.edit(sessionId)
    val messages: StateFlow<List<MessageEntity>> = messageRepository.observeMessages(sessionId)
        .combine(editing) { rows, edit -> rows.forDisplay(edit) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _session = MutableStateFlow<SessionEntity?>(null)
    val session: StateFlow<SessionEntity?> = _session.asStateFlow()

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()



    init {
        viewModelScope.launch { sessionRepository.observeSession(sessionId).collect { session ->
            _session.value=session
        } }
        viewModelScope.launch {
            runner.running(sessionId).collect { sending ->
                _uiState.value = _uiState.value.copy(sending = sending)
                _session.value = sessionRepository.get(sessionId)
            }
        }
    }

    fun setInput(value: String) = edit(TextFieldValue(value, TextRange(value.length)))
    fun edit(field: TextFieldValue) {
        _uiState.value = _uiState.value.copy(field = field, error = null)
    }
    fun paste(text: String) = edit(_uiState.value.field.insertClipboard(text))
    fun removeAttachment(id: String) {
        _uiState.value = _uiState.value.copy(attachments = _uiState.value.attachments.filterNot { it.id == id }, error = null)
    }

    fun addFiles(context: Context, uris: List<Uri>) {
        if (uris.isEmpty() || _uiState.value.reading || _uiState.value.sending) return
        val app = context.applicationContext
        val prior = _uiState.value.attachments
        _uiState.value = _uiState.value.copy(reading = true, error = null)
        viewModelScope.launch {
            try {
                val files = withContext(Dispatchers.IO) {
                    require(prior.size + uris.size <= Attachments.MAX_ITEMS) { "一次最多添加 6 个附件" }
                    val result = prior.toMutableList()
                    for (uri in uris) {
                        result += AttachmentReader.read(app, uri, Attachments.MAX_ITEMS - result.sumOf { it.pages.size })
                        Attachments.validate(result)
                    }
                    result.toList()
                }
                _uiState.value = _uiState.value.copy(attachments = files)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(error = when (e) {
                    is SecurityException -> "文件没有读取权限或已加密，请重新选择。"
                    is IllegalArgumentException, is IllegalStateException -> e.message ?: "附件不可用"
                    else -> "无法读取附件，请确认格式正确并重新选择。"
                })
            } finally {
                _uiState.value = _uiState.value.copy(reading = false)
            }
        }
    }

    suspend fun restoreDraft(source:MessageEntity, store:AttachmentStore) {
        val meta=Attachments.meta(source.attachmentsJson)
        val images = withContext(Dispatchers.IO) {
            Attachments.keys(meta).mapIndexed { i,key ->
                InputAttachment("图片 ${i+1}", pages=listOf(store.image(source.sessionId,key).readBytes()))
            }
        }
        val text=source.content.replace(Regex("【附件·[^】]+】\\s*（图片输入，\\d+ 张）"),"").trim()
        _uiState.value=_uiState.value.copy(field=TextFieldValue(text,TextRange(text.length)),attachments=images)
    }

    fun send() {
        val text = _uiState.value.input.trim()
        val files = _uiState.value.attachments
        if ((text.isEmpty() && files.isEmpty()) || _uiState.value.reading || runner.busy(sessionId)) return
        if (files.any { it.pages.isNotEmpty() } && !supportsVision()) {
            _uiState.value = _uiState.value.copy(error = "当前模型不支持照片或 PDF，请切换到 DeepSeek Flash。")
            return
        }
        _uiState.value = _uiState.value.copy(field = TextFieldValue(), sending = true, error = null, attachments = emptyList())
        runner.start(sessionId) {
            try {
                val active = sessionRepository.get(sessionId) ?: run {
                    val provider = providerRepository.selectedProviderId()
                    check((files.isEmpty() && CreatorIntro.matches(text)) || providerRepository.hasKey(provider)) {
                        "请先在设置中连接模型服务"
                    }
                    sessionRepository.create(provider, providerRepository.selectedModel(provider), id = sessionId)
                }
                _session.value = active
                chosen.value?.let { sessionRepository.setDrive(sessionId,it) }
                if (files.isEmpty()) chatEngine.sendMessage(sessionId, text, updateInBackground = true)
                else chatEngine.sendAttachments(sessionId, text, files)
                _session.value = sessionRepository.get(sessionId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val current = _uiState.value
                _uiState.value = current.copy(error = error.message, attachments = files,
                    field = if (current.input.isEmpty()) TextFieldValue(text, TextRange(text.length)) else current.field)
            } finally {
                _uiState.value = _uiState.value.copy(sending = false)
            }
        }
    }

    fun regenerate(messageId: String) {
        if (runner.busy(sessionId)) return
        var draft: String? = null
        _uiState.value = _uiState.value.copy(sending = true, error = null)
        runner.start(sessionId, ReplyEdit(messageId)) {
            try {
                val replaced = chatEngine.regenerate(sessionId, messageId) { draftId ->
                    draft = draftId
                    runner.draft(sessionId, ReplyEdit(messageId, draftId))
                }
                if (replaced) {
                    // Keep the overlay until Room delivers the atomic switch, even on a fast response.
                    val id = draft
                    if (viewModelScope.coroutineContext[Job]?.isActive == true) {
                        kotlinx.coroutines.withTimeoutOrNull(1200) {
                            messages.first { rows -> rows.any { it.id == id && it.generationStatus == "complete" } }
                        }
                    }
                } else {
                    _uiState.value = _uiState.value.copy(error = "重新生成失败，已保留原回复。")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.value = _uiState.value.copy(error = error.message)
            } finally {
                _uiState.value = _uiState.value.copy(sending = false)
            }
        }
    }

    fun stop() {
        runner.stop(sessionId)

    }

    fun selectModel(provider: String, name: String) {
        _uiState.value = _uiState.value.copy(error = null)
        providerRepository.setSelectedModel(provider, name)
        viewModelScope.launch {
            val active = sessionRepository.get(sessionId) ?: return@launch
            val updated = active.copy(providerId = provider, model = name)
            sessionRepository.update(updated)
            _session.value = updated
        }
    }

    fun modelName(): String = _session.value?.model ?: providerRepository.selectedModel()
    fun supportsVision(): Boolean = providerRepository.preset(_session.value?.providerId ?: providerRepository.selectedProviderId()).canReadImages(modelName())
}
