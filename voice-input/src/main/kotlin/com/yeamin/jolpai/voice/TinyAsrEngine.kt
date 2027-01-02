package com.yeamin.jolpai.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/** One worker owns all native handles. Callbacks are delivered on the main thread. */
internal class TinyAsrEngine(
    private val partial: (String) -> Unit,
    private val commit: (String) -> Unit,
    private val level: (Float) -> Unit,
    private val failure: (String) -> Unit,
    private val ended: () -> Unit,
) {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var token = 0L
    private var running: AtomicBoolean? = null
    private var destroyed = false

    @SuppressLint("MissingPermission")
    fun start(models: TinyAsrModelManager.InstalledModels, language: String) {
        check(!destroyed)
        stop()
        val id = ++token
        val flag = AtomicBoolean(true)
        running = flag
        worker.execute {
            var model = 0L
            var session = 0L
            var recorder: AudioRecord? = null
            fun deliver(action: () -> Unit) { main.post { if (token == id && !destroyed) action() } }
            fun events(json: String?) {
                if (json.isNullOrBlank()) return
                val array = JSONArray(json)
                for (i in 0 until array.length()) {
                    val event = array.optJSONObject(i) ?: continue
                    fun words(key: String): String {
                        val list = event.optJSONArray(key) ?: return ""
                        val out = StringBuilder()
                        for (j in 0 until list.length()) {
                            val word = list.optJSONObject(j) ?: continue
                            val text = word.optString("text")
                            if (text.isEmpty()) continue
                            if (out.isNotEmpty() && !word.optBoolean("join", false)) out.append(' ')
                            out.append(text)
                        }
                        return out.toString()
                    }
                    when (event.optString("type")) {
                        "commit" -> words("words").takeIf { it.isNotBlank() }?.let { deliver { commit(it) } }
                        "partial" -> {
                            val open = words("open")
                            val tail = words("tail")
                            val text = listOf(open, tail).filter { it.isNotBlank() }.joinToString(" ")
                            deliver { partial(text) }
                        }
                    }
                }
            }
            try {
                if (!flag.get()) return@execute
                model = TinyAsrNative.nativeLoad(models.asrFile.absolutePath, models.vadFile.absolutePath)
                session = TinyAsrNative.nativeStartSession(model, language)
                val min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                check(min > 0) { "Microphone audio format is unavailable" }
                recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 8192))
                check(recorder.state == AudioRecord.STATE_INITIALIZED) { "Microphone initialization failed" }
                if (flag.get()) recorder.startRecording()
                val pcm = ShortArray(1600)
                while (flag.get()) {
                    val n = recorder.read(pcm, 0, pcm.size)
                    check(n >= 0) { "Microphone read failed: $n" }
                    if (n == 0) continue
                    val samples = FloatArray(n) { pcm[it] / 32768f }
                    var energy = 0.0
                    for (v in samples) energy += v * v
                    val volume = (sqrt(energy / n) * 4).toFloat().coerceIn(0f, 1f)
                    deliver { level(volume) }
                    events(TinyAsrNative.nativePush(session, samples))
                }
                if (session != 0L) events(TinyAsrNative.nativeFinish(session))
            } catch (e: Exception) {
                deliver { failure(e.message ?: "TinyASR failed") }
            } catch (e: LinkageError) {
                deliver { failure("TinyASR is unavailable on this device") }
            } finally {
                recorder?.let { runCatching { it.stop() }; it.release() }
                if (session != 0L) TinyAsrNative.nativeFreeSession(session)
                if (model != 0L) TinyAsrNative.nativeFreeModel(model)
                deliver { ended() }
            }
        }
    }

    /** Stop capture; final native events are still delivered before ended. */
    fun stop() { running?.set(false); running = null }

    /** Invalidate callbacks on language switch or teardown. */
    fun cancel() { stop(); token++ }
    fun destroy() { cancel(); destroyed = true; worker.shutdown() }
}
