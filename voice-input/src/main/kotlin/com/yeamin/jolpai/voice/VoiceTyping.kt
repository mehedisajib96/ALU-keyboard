package com.yeamin.jolpai.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface VoiceState {
    data object Idle : VoiceState
    data object Starting : VoiceState
    data class Listening(val partial: String, val level: Float) : VoiceState
    data object NoPermission : VoiceState
    data object Unavailable : VoiceState
    data class Error(val message: String) : VoiceState
}

enum class VoiceAvailability(val label: String) {
    ON_DEVICE("Works offline on this phone"),
    DOWNLOADABLE("Download TinyASR in voice settings"),
    DOWNLOADING("Downloading"),
    ONLINE("Online"),
    UNSUPPORTED("Model not installed"),
    UNKNOWN("Checking"),
}

/** Main-thread facade. TinyASR is the only recognizer; there is no online fallback. */
class VoiceTyping(
    private val context: Context,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
) {
    private val _state = MutableStateFlow<VoiceState>(VoiceState.Idle)
    val state: StateFlow<VoiceState> = _state.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val manager = TinyAsrModelManager(context)
    private var generation = 0
    private var language = "bn-BD"
    private var committed = ""
    private var open = ""
    private var stopping = false
    private val engine = TinyAsrEngine(
        partial = { text ->
            open = text
            val shown = combine(committed, open)
            onPartial(VoiceCommands.apply(shown))
            val old = _state.value as? VoiceState.Listening
            _state.value = VoiceState.Listening(shown, old?.level ?: 0f)
        },
        commit = { text ->
            committed = combine(committed, text)
            open = ""
            onPartial(VoiceCommands.apply(committed))
        },
        level = { value ->
            val old = _state.value as? VoiceState.Listening
            if (old != null) _state.value = old.copy(level = value)
        },
        failure = { message -> _state.value = VoiceState.Error(message) },
        ended = {
            val text = VoiceCommands.apply(combine(committed, open))
            if (text.isNotBlank()) onFinal(text)
            committed = ""; open = ""
            if (_state.value !is VoiceState.Error) _state.value = VoiceState.Idle
        },
    )
    val currentLanguage: String get() = language
    fun hasPermission() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun start(languageTag: String) {
        engine.cancel()
        val id = ++generation
        language = languageTag
        committed = ""; open = ""
        if (!hasPermission()) { _state.value = VoiceState.NoPermission; return }
        _state.value = VoiceState.Starting
        scope.launch {
            val models = manager.installed(if (languageTag.startsWith("bn", true)) "bn" else "en")
            if (id != generation) return@launch
            if (models == null) {
                _state.value = VoiceState.Error("বাংলা মডেল ডাউনলোড করুন। Voice typing settings দেখুন।")
                return@launch
            }
            engine.start(models, if (languageTag.startsWith("bn", true)) "bn" else "en")
            _state.value = VoiceState.Listening("", 0f)
        }
    }

    fun switchLanguage(languageTag: String) {
        val text = VoiceCommands.apply(combine(committed, open))
        engine.cancel()
        generation++
        if (text.isNotBlank()) onFinal(text)
        start(languageTag)
    }

    fun stop() {
        generation++
        if (_state.value is VoiceState.Listening) {
            engine.stop()
        } else {
            engine.cancel()
            if (_state.value !is VoiceState.NoPermission && _state.value !is VoiceState.Error) _state.value = VoiceState.Idle
        }
    }
    fun destroy() { generation++; engine.destroy(); scope.cancel() }

    fun checkAvailability(languageTag: String, result: (VoiceAvailability) -> Unit) {
        scope.launch {
            val installed = manager.installed(if (languageTag.startsWith("bn", true)) "bn" else "en")
            result(if (installed != null) VoiceAvailability.ON_DEVICE else VoiceAvailability.DOWNLOADABLE)
        }
    }
    fun downloadOffline(languageTag: String) = Unit
    private fun combine(a: String, b: String) = listOf(a, b).filter { it.isNotBlank() }.joinToString(" ")
}
