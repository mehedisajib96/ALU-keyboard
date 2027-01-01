#include <jni.h>
#include <time.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <vector>
#include "tinyasr.h"

namespace {
void throw_error(JNIEnv* env, const char* message) {
    jclass cls = env->FindClass("java/lang/IllegalStateException");
    if (cls) env->ThrowNew(cls, message ? message : "TinyASR native error");
}
const char* utf(JNIEnv* env, jstring value) {
    return value ? env->GetStringUTFChars(value, nullptr) : nullptr;
}
void release_utf(JNIEnv* env, jstring value, const char* chars) {
    if (value && chars) env->ReleaseStringUTFChars(value, chars);
}
double monotonic_seconds() {
    timespec ts{};
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return static_cast<double>(ts.tv_sec) + static_cast<double>(ts.tv_nsec) / 1e9;
}
}

extern "C" JNIEXPORT jint JNICALL
Java_com_yeamin_jolpai_voice_TinyAsrNative_nativeVersion(JNIEnv*, jclass) {
    return static_cast<jint>(tinyasr_version());
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_yeamin_jolpai_voice_TinyAsrNative_nativeLoad(JNIEnv* env, jclass, jstring asrPath, jstring vadPath) {
    const char* asr = utf(env, asrPath);
    const char* vad = utf(env, vadPath);
    if (!asr || !vad) {
        release_utf(env, asrPath, asr);
        release_utf(env, vadPath, vad);
        throw_error(env, "TinyASR model paths are missing");
        return 0;
    }
    char error[512] = {};
    tinyasr_models* models = tinyasr_load_file(asr, vad, error, sizeof(error));
    release_utf(env, asrPath, asr);
    release_utf(env, vadPath, vad);
    if (!models) {
        throw_error(env, error[0] ? error : "TinyASR could not load the model");
        return 0;
    }
    tinyasr_set_threads(models, 1);
    return reinterpret_cast<jlong>(models);
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_yeamin_jolpai_voice_TinyAsrNative_nativeLanguages(JNIEnv* env, jclass, jlong handle) {
    auto* models = reinterpret_cast<tinyasr_models*>(handle);
    if (!models) return nullptr;
    const uint32_t count = tinyasr_lang_count(models);
    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(static_cast<jsize>(count), stringClass, nullptr);
    for (uint32_t i = 0; i < count; ++i) {
        const char* lang = tinyasr_lang(models, i);
        jstring value = env->NewStringUTF(lang ? lang : "");
        env->SetObjectArrayElement(result, static_cast<jsize>(i), value);
        env->DeleteLocalRef(value);
    }
    return result;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_yeamin_jolpai_voice_TinyAsrNative_nativeStartSession(JNIEnv* env, jclass, jlong handle, jstring language) {
    auto* models = reinterpret_cast<tinyasr_models*>(handle);
    const char* lang = utf(env, language);
    if (!models || !lang) {
        release_utf(env, language, lang);
        throw_error(env, "TinyASR model or language is unavailable");
        return 0;
    }
    char error[512] = {};
    tinyasr_session* session = tinyasr_session_new(models, lang, monotonic_seconds, 0, 0, error, sizeof(error));
    release_utf(env, language, lang);
    if (!session) {
        throw_error(env, error[0] ? error : "TinyASR could not start recognition");
        return 0;
    }
    return reinterpret_cast<jlong>(session);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_yeamin_jolpai_voice_TinyAsrNative_nativePush(JNIEnv* env, jclass, jlong handle, jfloatArray audio) {
    auto* session = reinterpret_cast<tinyasr_session*>(handle);
    if (!session || !audio) return nullptr;
    const jsize count = env->GetArrayLength(audio);
    std::vector<float> samples(static_cast<size_t>(count));
    env->GetFloatArrayRegion(audio, 0, count, samples.data());
    if (env->ExceptionCheck()) return nullptr;
    const char* json = tinyasr_session_push(session, samples.data(), samples.size());
    return json ? env->NewStringUTF(json) : nullptr;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_yeamin_jolpai_voice_TinyAsrNative_nativeFinish(JNIEnv* env, jclass, jlong handle) {
    auto* session = reinterpret_cast<tinyasr_session*>(handle);
    if (!session) return nullptr;
    const char* json = tinyasr_session_finish(session);
    return json ? env->NewStringUTF(json) : nullptr;
}

extern "C" JNIEXPORT void JNICALL
Java_com_yeamin_jolpai_voice_TinyAsrNative_nativeFreeSession(JNIEnv*, jclass, jlong handle) {
    tinyasr_session_free(reinterpret_cast<tinyasr_session*>(handle));
}

extern "C" JNIEXPORT void JNICALL
Java_com_yeamin_jolpai_voice_TinyAsrNative_nativeFreeModel(JNIEnv*, jclass, jlong handle) {
    tinyasr_free(reinterpret_cast<tinyasr_models*>(handle));
}
