package com.yeamin.jolpai.voice

/**
 * Thin JNI boundary for the pinned TinyASR C API.
 *
 * All methods that touch a model/session MUST be called serially from one engine thread.
 * The caller owns native handles and must free sessions before freeing their model.
 */
internal object TinyAsrNative {
    init {
        System.loadLibrary("tinyasr_jni")
    }

    external fun nativeVersion(): Int
    external fun nativeLoad(asrPath: String, vadPath: String): Long
    external fun nativeLanguages(model: Long): Array<String>
    external fun nativeStartSession(model: Long, language: String): Long
    external fun nativePush(session: Long, mono16kFloat: FloatArray): String?
    external fun nativeFinish(session: Long): String?
    external fun nativeFreeSession(session: Long)
    external fun nativeFreeModel(model: Long)
}
