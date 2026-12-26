package com.rpgengine.app.ui.screens.chat

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.rpgengine.app.data.remote.provider.OpenAiCompatibleClient
import com.rpgengine.app.data.repository.ProviderRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal enum class VoicePhase {
    IDLE,
    LISTENING,
    FINISHING
}

internal interface VoiceInputListener {
    fun onPhaseChanged(phase: VoicePhase)
    fun onPartialResult(text: String)
    fun onFinalResult(text: String)
    fun onError(message: String)
}

internal object VoiceInputRules {
    const val SHORT_PRESS_MILLIS = 300L

    fun isShortPress(durationMillis: Long): Boolean =
        durationMillis in 0 until SHORT_PRESS_MILLIS

    fun shouldArmCancel(
        startX: Float,
        startY: Float,
        currentX: Float,
        currentY: Float,
        viewWidth: Float,
        cancelDistance: Float
    ): Boolean {
        if (cancelDistance <= 0f) return false
        val draggedUp = startY - currentY >= cancelDistance
        val escapedSide = currentX < -cancelDistance / 2f || currentX > viewWidth + cancelDistance / 2f
        val escapedTop = currentY < -cancelDistance / 2f
        return draggedUp || escapedSide || escapedTop
    }

    fun combineTranscript(existing: String, transcript: String): String =
        listOf(existing.trim(), transcript.trim()).filter { it.isNotEmpty() }.joinToString(" ")
}

internal class VoiceSessionTokens {
    private var current = 0L

    fun begin(): Long = ++current

    fun invalidate() {
        current++
    }

    fun isCurrent(token: Long): Boolean = token == current
}

internal class VoiceInputController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val providerRepository: ProviderRepository,
    private val client: OpenAiCompatibleClient
) {
    private enum class Mode {
        NONE,
        MIMO,
        SYSTEM
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val tokens = VoiceSessionTokens()
    private val recorder = WavRecorder(scope)
    private val finishTimeout = Runnable {
        val token = currentToken
        if (phase == VoicePhase.FINISHING && mode == Mode.SYSTEM && tokens.isCurrent(token)) {
            fail(token, "没有收到语音结果，请重试")
        }
    }

    private var recognizer: SpeechRecognizer? = null
    private var listener: VoiceInputListener? = null
    private var currentToken = 0L
    private var phase = VoicePhase.IDLE
    private var mode = Mode.NONE
    private var pressStartedAt = 0L
    private var pendingFinal: String? = null
    private var mimoApiKey: String? = null
    private var transcriptionJob: Job? = null

    fun start(listener: VoiceInputListener): Boolean {
        if (phase != VoicePhase.IDLE) return false
        val availableMimoKey = providerRepository.apiKey("mimo")?.trim()?.takeIf { it.isNotEmpty() }
        return if (availableMimoKey != null) {
            startMimo(listener, availableMimoKey)
        } else {
            startSystem(listener)
        }
    }

    fun release() {
        val token = currentToken
        if (phase != VoicePhase.LISTENING || !tokens.isCurrent(token)) return

        val heldFor = (SystemClock.elapsedRealtime() - pressStartedAt).coerceAtLeast(0L)
        if (VoiceInputRules.isShortPress(heldFor)) {
            fail(token, "说话时间太短，请按住多说一点")
            return
        }

        if (mode == Mode.MIMO) {
            finishMimoRecording(token)
            return
        }
        finishSystemListening(token)
    }

    fun cancel() {
        if (phase == VoicePhase.IDLE && currentToken == 0L) return
        tokens.invalidate()
        mainHandler.removeCallbacks(finishTimeout)
        transcriptionJob?.cancel()
        transcriptionJob = null
        recorder.cancel()
        currentToken = 0L
        phase = VoicePhase.IDLE
        mode = Mode.NONE
        mimoApiKey = null
        pendingFinal = null
        runCatching { recognizer?.cancel() }
        val previous = listener
        listener = null
        previous?.onPhaseChanged(VoicePhase.IDLE)
    }

    fun destroy() {
        cancel()
        mainHandler.removeCallbacks(finishTimeout)
        recorder.cancel()
        runCatching { recognizer?.destroy() }
        recognizer = null
        listener = null
    }

    private fun startMimo(listener: VoiceInputListener, apiKey: String): Boolean {
        recorder.start().onFailure {
            listener.onError(it.message ?: "麦克风暂时不可用，请稍后再试")
            return false
        }
        val token = tokens.begin()
        this.listener = listener
        currentToken = token
        phase = VoicePhase.LISTENING
        mode = Mode.MIMO
        mimoApiKey = apiKey
        pressStartedAt = SystemClock.elapsedRealtime()
        listener.onPhaseChanged(VoicePhase.LISTENING)
        return true
    }

    private fun finishMimoRecording(token: Long) {
        phase = VoicePhase.FINISHING
        listener?.onPhaseChanged(VoicePhase.FINISHING)
        val apiKey = mimoApiKey.orEmpty()
        transcriptionJob = scope.launch {
            val wavResult = recorder.stopAndEncode()
            if (!tokens.isCurrent(token)) return@launch
            val wav = wavResult.getOrElse {
                fail(token, it.message ?: "录音失败，请重试")
                return@launch
            }
            val result = client.transcribeMimoAudio(apiKey, wav)
            if (!tokens.isCurrent(token)) return@launch
            result.fold(
                onSuccess = { finishWithResult(token, it) },
                onFailure = { fail(token, transcriptionErrorMessage(it)) }
            )
        }
    }

    private fun startSystem(listener: VoiceInputListener): Boolean {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            listener.onError("当前设备没有系统语音服务，请先在设置中连接 MiMo")
            return false
        }
        val activeRecognizer = runCatching {
            recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also { recognizer = it }
        }.getOrNull()
        if (activeRecognizer == null) {
            listener.onError("语音识别暂时不可用，请稍后再试")
            return false
        }

        val token = tokens.begin()
        this.listener = listener
        currentToken = token
        phase = VoicePhase.LISTENING
        mode = Mode.SYSTEM
        pressStartedAt = SystemClock.elapsedRealtime()
        pendingFinal = null
        mainHandler.removeCallbacks(finishTimeout)
        activeRecognizer.setRecognitionListener(recognitionListener(token))
        listener.onPhaseChanged(VoicePhase.LISTENING)

        return try {
            activeRecognizer.startListening(speechIntent())
            true
        } catch (_: SecurityException) {
            fail(token, "需要麦克风权限才能语音输入")
            false
        } catch (_: Exception) {
            fail(token, "语音识别启动失败，请重试")
            false
        }
    }

    private fun finishSystemListening(token: Long) {
        val alreadyRecognized = pendingFinal
        if (!alreadyRecognized.isNullOrBlank()) {
            finishWithResult(token, alreadyRecognized)
            return
        }

        phase = VoicePhase.FINISHING
        listener?.onPhaseChanged(VoicePhase.FINISHING)
        mainHandler.removeCallbacks(finishTimeout)
        mainHandler.postDelayed(finishTimeout, RESULT_TIMEOUT_MILLIS)
        runCatching { recognizer?.stopListening() }
            .onFailure { fail(token, "语音识别停止失败，请重试") }
    }

    private fun recognitionListener(token: Long) = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onPartialResults(partialResults: Bundle?) {
            if (!tokens.isCurrent(token) || pendingFinal != null) return
            val text = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                .orEmpty()
            if (text.isNotBlank()) listener?.onPartialResult(text)
        }

        override fun onResults(results: Bundle?) {
            if (!tokens.isCurrent(token)) return
            val text = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isEmpty()) {
                fail(token, "没有听清，请再试一次")
                return
            }

            if (phase == VoicePhase.FINISHING) {
                finishWithResult(token, text)
            } else {
                pendingFinal = text
                listener?.onPartialResult(text)
            }
        }

        override fun onError(error: Int) {
            if (!tokens.isCurrent(token)) return
            fail(token, voiceErrorMessage(error))
        }
    }

    private fun finishWithResult(token: Long, text: String) {
        if (!tokens.isCurrent(token)) return
        mainHandler.removeCallbacks(finishTimeout)
        tokens.invalidate()
        transcriptionJob = null
        currentToken = 0L
        phase = VoicePhase.IDLE
        mode = Mode.NONE
        mimoApiKey = null
        pendingFinal = null
        val previous = listener
        listener = null
        previous?.onPhaseChanged(VoicePhase.IDLE)
        previous?.onFinalResult(text)
    }

    private fun fail(token: Long, message: String) {
        if (!tokens.isCurrent(token)) return
        tokens.invalidate()
        mainHandler.removeCallbacks(finishTimeout)
        transcriptionJob = null
        currentToken = 0L
        phase = VoicePhase.IDLE
        mode = Mode.NONE
        mimoApiKey = null
        pendingFinal = null
        recorder.cancel()
        runCatching { recognizer?.cancel() }
        val previous = listener
        listener = null
        previous?.onPhaseChanged(VoicePhase.IDLE)
        previous?.onError(message)
    }

    private fun transcriptionErrorMessage(error: Throwable): String {
        val raw = error.message.orEmpty().trim()
        return when {
            raw.equals("没有听清，请再试一次", ignoreCase = true) -> raw
            raw.contains("Invalid API Key", ignoreCase = true) ->
                "MiMo API Key 无效，请在设置中检查"
            raw.contains("rate", ignoreCase = true) || raw.contains("quota", ignoreCase = true) ->
                "语音识别请求过多，请稍后再试"
            raw.contains("timeout", ignoreCase = true) || raw.contains("timed out", ignoreCase = true) ->
                "语音识别超时，请检查网络后重试"
            raw.contains("unable to resolve host", ignoreCase = true) ||
                raw.contains("failed to connect", ignoreCase = true) ||
                raw.contains("network", ignoreCase = true) ||
                raw.contains("connect", ignoreCase = true) -> "网络不可用，请检查网络后重试"
            else -> "语音识别失败，请检查网络后重试"
        }
    }

    private fun voiceErrorMessage(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH,
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "没有听清，请再试一次"
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "语音识别需要网络，请检查网络"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "需要麦克风权限才能语音输入"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "语音识别正忙，请稍后再试"
        SpeechRecognizer.ERROR_AUDIO -> "麦克风暂时不可用，请稍后再试"
        else -> "语音识别失败，请重试"
    }

    private fun speechIntent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
    }

    private companion object {
        const val RESULT_TIMEOUT_MILLIS = 7_000L
    }
}
