package com.yeamin.jolpai.voice

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.GZIPInputStream

/**
 * Downloads and installs the official TinyASR Bengali speech pack and shared Silero VAD.
 *
 * Models deliberately live in app-private filesDir, not in the APK or external storage.
 * Downloads are staged and versioned: a failed update never destroys a previously installed pack.
 * Call suspend functions from any coroutine; network and decompression work run on Dispatchers.IO.
 */
class TinyAsrModelManager(context: Context) {
    private val appContext = context.applicationContext
    private val root = File(appContext.filesDir, "tinyasr").apply { mkdirs() }
    private val cacheFile = File(root, "models.json")
    private val prefs = appContext.getSharedPreferences("tinyasr_models", Context.MODE_PRIVATE)
    private val _status = MutableStateFlow<TinyAsrModelStatus>(TinyAsrModelStatus.NotInstalled)
    val status: StateFlow<TinyAsrModelStatus> = _status.asStateFlow()

    data class InstalledModels(val asrFile: File, val vadFile: File, val version: Int)

    suspend fun installed(language: String = "bn"): InstalledModels? = withContext(Dispatchers.IO) {
        val version = prefs.getInt("$KEY_VERSION-$language", -1)
        if (version < 0) return@withContext null
        val asr = File(root, "$language-v$version.tzf")
        val vadVersion = prefs.getInt("$KEY_VERSION-vad-$language", version)
        val vad = File(root, "silero-vad-v$vadVersion.onnx")
        if (asr.isFile && asr.length() > 0 && vad.isFile && vad.length() > 0) {
            InstalledModels(asr, vad, version)
        } else null
    }

    /** Download/update Bengali + VAD. Wi-Fi-only is on by default. */
    suspend fun downloadBengali(wifiOnly: Boolean = true): InstalledModels = download("bn", wifiOnly)

    suspend fun download(language: String, wifiOnly: Boolean = true): InstalledModels = withContext(Dispatchers.IO) {
        require(language == "bn" || language == "en")
        _status.value = TinyAsrModelStatus.Checking
        try {
        checkNetwork(wifiOnly)
        val catalogue = loadCatalogue()
        val nativeVersion = TinyAsrNative.nativeVersion()
        val asr = resolve(catalogue, language, nativeVersion)
            ?: error("এই TinyASR লাইব্রেরির জন্য বাংলা মডেল পাওয়া যায়নি।")
        val vad = resolve(catalogue, "silero-vad", nativeVersion)
            ?: error("TinyASR-এর প্রয়োজনীয় VAD মডেল পাওয়া যায়নি।")
        val previous = installed(language)
        if (previous != null && previous.version == asr.version && previous.vadFile.name == "silero-vad-v${vad.version}.onnx") {
            _status.value = TinyAsrModelStatus.Ready(previous.version)
            return@withContext previous
        }

        val asrFinal = File(root, "$language-v${asr.version}.tzf")
        val vadFinal = File(root, "silero-vad-v${vad.version}.onnx")
            if (!asrFinal.isFile || asrFinal.length() == 0L) {
                downloadAndUnpack(asr.url, asrFinal, "বাংলা মডেল")
            }
            if (!vadFinal.isFile || vadFinal.length() == 0L) {
                downloadAndUnpack(vad.url, vadFinal, "VAD মডেল")
            }
            // Validate both files through the actual native loader before marking them ready.
            val handle = TinyAsrNative.nativeLoad(asrFinal.absolutePath, vadFinal.absolutePath)
            check(handle != 0L) { "TinyASR বাংলা মডেল লোড করতে পারেনি।" }
            TinyAsrNative.nativeFreeModel(handle)
            prefs.edit().putInt("$KEY_VERSION-$language", asr.version)
                .putInt("$KEY_VERSION-vad-$language", vad.version).apply()
            _status.value = TinyAsrModelStatus.Ready(asr.version)
            InstalledModels(asrFinal, vadFinal, asr.version)
        } catch (t: Throwable) {
            _status.value = TinyAsrModelStatus.Failed(t.message ?: "মডেল ডাউনলোড বা ইনস্টল করা যায়নি।")
            throw t
        }
    }

    suspend fun delete(language: String) = withContext(Dispatchers.IO) {
        require(language == "bn" || language == "en")
        installed(language)?.asrFile?.delete()
        prefs.edit().remove("$KEY_VERSION-$language").remove("$KEY_VERSION-vad-$language").apply()
        _status.value = TinyAsrModelStatus.NotInstalled
    }

    suspend fun refreshStatus() {
        val current = installed()
        _status.value = if (current == null) TinyAsrModelStatus.NotInstalled else TinyAsrModelStatus.Ready(current.version)
    }

    private suspend fun loadCatalogue(): JSONArray {
        val now = System.currentTimeMillis()
        if (cacheFile.isFile && now - prefs.getLong(KEY_CATALOGUE_TIME, 0L) < CATALOGUE_TTL_MS) {
            runCatching { return JSONArray(cacheFile.readText()) }
        }
        val json = downloadText(CATALOGUE_URL)
        val parsed = JSONArray(json)
        val temp = File(root, "models.json.tmp")
        temp.writeText(json)
        atomicReplace(temp, cacheFile)
        prefs.edit().putLong(KEY_CATALOGUE_TIME, now).apply()
        return parsed
    }

    private data class ModelEntry(val url: String, val version: Int)

    private fun resolve(entries: JSONArray, language: String, supportedVersion: Int): ModelEntry? {
        var best: ModelEntry? = null
        for (i in 0 until entries.length()) {
            val entry = entries.optJSONObject(i) ?: continue
            val version = entry.optInt("version", Int.MAX_VALUE)
            if (version > supportedVersion) continue
            val languages = entry.optJSONArray("languages") ?: continue
            if ((0 until languages.length()).none { languages.optString(it).equals(language, true) }) continue
            val modelUrl = entry.optString("model")
            if (!modelUrl.startsWith("https://huggingface.co/TelegramMessenger/TinyASR/")) continue
            if (best == null || version > best.version) best = ModelEntry(modelUrl, version)
        }
        return best
    }

    private suspend fun downloadAndUnpack(url: String, destination: File, label: String) {
        _status.value = TinyAsrModelStatus.Downloading(label, 0)
        val compressed = File(root, destination.name + ".gz.part")
        val unpacked = File(root, destination.name + ".tmp")
        try {
            downloadTo(url, compressed) { percent -> _status.value = TinyAsrModelStatus.Downloading(label, percent) }
            currentCoroutineContext().ensureActive()
            GZIPInputStream(BufferedInputStream(compressed.inputStream())).use { input ->
                BufferedOutputStream(FileOutputStream(unpacked)).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 8)
                    var total = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_UNPACKED_BYTES) { "মডেল ফাইলের আকার অস্বাভাবিক বড়।" }
                        output.write(buffer, 0, count)
                    }
                }
            }
            require(unpacked.isFile && unpacked.length() > 0L) { "ডাউনলোড করা মডেল ফাঁকা।" }
            atomicReplace(unpacked, destination)
            compressed.delete()
        } catch (e: java.util.zip.ZipException) {
            compressed.delete()
            throw e
        } finally {
            unpacked.delete()
        }
    }

    private suspend fun downloadTo(url: String, destination: File, progress: (Int) -> Unit) {
        require(url.startsWith("https://huggingface.co/TelegramMessenger/TinyASR/")) { "অবিশ্বস্ত মডেল URL প্রত্যাখ্যান করা হয়েছে।" }
        val partial = destination
        val offset = if (partial.isFile) partial.length() else 0L
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            if (offset > 0) setRequestProperty("Range", "bytes=$offset-")
        }
        try {
            connection.connect()
            val code = connection.responseCode
            val append = offset > 0 && code == HttpURLConnection.HTTP_PARTIAL
            require(code == HttpURLConnection.HTTP_OK || append) { "মডেল সার্ভার থেকে ডাউনলোড ব্যর্থ (HTTP $code)।" }
            val expected = connection.getHeaderFieldLong("Content-Length", -1L) + if (append) offset else 0L
            if (!append) partial.delete()
            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(partial, append).buffered().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 8)
                    var received = if (append) offset else 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        received += count
                        require(received <= MAX_COMPRESSED_BYTES) { "মডেল ডাউনলোডের আকার অস্বাভাবিক বড়।" }
                        output.write(buffer, 0, count)
                        if (expected > 0) progress(((received * 100) / expected).toInt().coerceIn(0, 100))
                    }
                }
            }
            if (expected > 0) require(partial.length() == expected) { "মডেল ডাউনলোড অসম্পূর্ণ।" }
            progress(100)
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun downloadText(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
        }
        try {
            require(connection.responseCode == HttpURLConnection.HTTP_OK) { "মডেল তালিকা পাওয়া যায়নি।" }
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun checkNetwork(wifiOnly: Boolean) {
        val manager = appContext.getSystemService(ConnectivityManager::class.java)
        val network = manager.activeNetwork ?: error("ইন্টারনেট সংযোগ নেই।")
        val capabilities = manager.getNetworkCapabilities(network) ?: error("ইন্টারনেট সংযোগ নেই।")
        require(capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) { "ইন্টারনেট সংযোগ নেই।" }
        if (wifiOnly) require(capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            "Wi-Fi সংযোগে আসুন, তারপর মডেল ডাউনলোড করুন।"
        }
    }

    private fun atomicReplace(source: File, destination: File) {
        destination.parentFile?.mkdirs()
        try {
            Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: Exception) {
            Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    companion object {
        private const val CATALOGUE_URL = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models.json"
        private const val KEY_VERSION = "installed_bn_vad_version"
        private const val KEY_CATALOGUE_TIME = "catalogue_fetched_at"
        private const val CATALOGUE_TTL_MS = 24L * 60 * 60 * 1000
        private const val CONNECT_TIMEOUT_MS = 20_000
        private const val READ_TIMEOUT_MS = 60_000
        private const val MAX_COMPRESSED_BYTES = 128L * 1024 * 1024
        private const val MAX_UNPACKED_BYTES = 256L * 1024 * 1024
    }
}

sealed interface TinyAsrModelStatus {
    data object NotInstalled : TinyAsrModelStatus
    data object Checking : TinyAsrModelStatus
    data class Downloading(val label: String, val percent: Int) : TinyAsrModelStatus
    data class Ready(val version: Int) : TinyAsrModelStatus
    data class Failed(val message: String) : TinyAsrModelStatus
}
