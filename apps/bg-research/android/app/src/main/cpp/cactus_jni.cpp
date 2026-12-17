// JNI bridge for Cactus 4.x runtime (Cactus-Compute/cactus releases/4.2.2, android-arm64 prebuilt libcactus.a).
// API comes from cactus.h (Cactus 4.2.2): cactus_load / cactus_models / cactus_init /
// cactus_complete / cactus_describe / cactus_reset / cactus_set_threads / cactus_last_error.
#include <jni.h>
#include <string>
#include <vector>
#include <android/log.h>
#include "cactus.h"

#define TAG "CactusJNI"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

static std::string jstr(JNIEnv *env, jstring s) {
    if (!s) return std::string();
    const char *c = env->GetStringUTFChars(s, nullptr);
    std::string out(c ? c : "");
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}

static jstring mkstr(JNIEnv *env, const std::string &s) {
    return env->NewStringUTF(s.c_str());
}

extern "C" {

JNIEXPORT jint JNICALL
Java_com_llamabench_bgresearch_CactusNative_nativeLoad(JNIEnv *env, jobject, jbyteArray data) {
    jsize n = env->GetArrayLength(data);
    std::vector<unsigned char> buf((size_t)n);
    env->GetByteArrayRegion(data, 0, n, reinterpret_cast<jbyte *>(buf.data()));
    int rc = cactus_load(buf.data(), (unsigned long long)n);
    if (rc < 0) LOGE("cactus_load failed: %s", cactus_last_error() ? cactus_last_error() : "(null)");
    return rc;
}

JNIEXPORT jint JNICALL
Java_com_llamabench_bgresearch_CactusNative_nativeModels(JNIEnv *, jobject) {
    return cactus_models();
}

JNIEXPORT jint JNICALL
Java_com_llamabench_bgresearch_CactusNative_nativeInit(JNIEnv *env, jobject, jstring systemPrompt, jstring toolsJson, jstring toolIndexPath) {
    std::string sys = jstr(env, systemPrompt);
    std::string tools = jstr(env, toolsJson);
    std::string idx = jstr(env, toolIndexPath);
    const char *idxp = idx.empty() ? nullptr : idx.c_str();
    int rc = cactus_init(sys.c_str(), tools.c_str(), idxp);
    if (rc < 0) LOGE("cactus_init failed: %s", cactus_last_error() ? cactus_last_error() : "(null)");
    return rc;
}

JNIEXPORT jstring JNICALL
Java_com_llamabench_bgresearch_CactusNative_nativeComplete(JNIEnv *env, jobject, jstring input, jint maxNewTokens) {
    std::string in = jstr(env, input);
    std::vector<char> out(1 << 20); // 1 MB output buffer
    out[0] = 0;
    int rc = cactus_complete(in.c_str(), nullptr, 0, (int)maxNewTokens, out.data(), (int)out.size());
    if (rc < 0) {
        std::string err = cactus_last_error() ? cactus_last_error() : "cactus_complete failed";
        LOGE("cactus_complete failed: %s", err.c_str());
        return mkstr(env, err);
    }
    return mkstr(env, std::string(out.data()));
}

JNIEXPORT jstring JNICALL
Java_com_llamabench_bgresearch_CactusNative_nativeDescribe(JNIEnv *env, jobject, jbyteArray rgb, jint width, jint height, jstring optionsJson, jstring language) {
    jsize n = env->GetArrayLength(rgb);
    std::vector<unsigned char> buf((size_t)n);
    env->GetByteArrayRegion(rgb, 0, n, reinterpret_cast<jbyte *>(buf.data()));
    std::string opts = jstr(env, optionsJson);
    std::string lang = jstr(env, language);
    std::vector<char> out(16 << 20); // 16 MB buffer (mirror python Mirage default)
    out[0] = 0;
    int rc = cactus_describe(buf.data(), (int)width, (int)height, opts.c_str(),
                             lang.empty() ? nullptr : lang.c_str(), nullptr,
                             out.data(), (int)out.size());
    if (rc < 0) {
        std::string err = cactus_last_error() ? cactus_last_error() : "cactus_describe failed";
        LOGE("cactus_describe failed: %s", err.c_str());
        return mkstr(env, err);
    }
    return mkstr(env, std::string(out.data()));
}

JNIEXPORT void JNICALL
Java_com_llamabench_bgresearch_CactusNative_nativeReset(JNIEnv *, jobject) {
    cactus_reset();
}

JNIEXPORT void JNICALL
Java_com_llamabench_bgresearch_CactusNative_nativeSetThreads(JNIEnv *, jobject, jint threads) {
    cactus_set_threads((int)threads);
}

JNIEXPORT jstring JNICALL
Java_com_llamabench_bgresearch_CactusNative_nativeLastError(JNIEnv *env, jobject) {
    const char *e = cactus_last_error();
    return mkstr(env, e ? e : "");
}

} // extern "C"
