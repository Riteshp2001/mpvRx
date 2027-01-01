#include <jni.h>
#include <vector>
#include <string>
#include "tinyasr.h"

struct Recognition {
    tinyasr_models *models;
    tinyasr_file *file;
    std::string language;
    uint32_t beam;
};

extern "C" JNIEXPORT jlong JNICALL
Java_app_gyrolet_mpvrx_repository_ai_Tiny_open(JNIEnv *env, jobject, jstring path, jstring vad, jstring language, jint beam, jint threads, jstring paragraph) {
    char error[512] = {};
    auto a = env->GetStringUTFChars(path, nullptr);
    if (!a) return 0;
    auto v = env->GetStringUTFChars(vad, nullptr);
    auto models = v ? tinyasr_load_file(a, v, error, sizeof error) : nullptr;
    if (v) env->ReleaseStringUTFChars(vad, v);
    env->ReleaseStringUTFChars(path, a);
    if (!models) return 0;
    tinyasr_set_threads(models, threads);
    if (paragraph) {
        auto p = env->GetStringUTFChars(paragraph, nullptr);
        bool ok = p && tinyasr_set_para_file(models, p, error, sizeof error);
        if (p) env->ReleaseStringUTFChars(paragraph, p);
        if (!ok) {
            tinyasr_free(models);
            return 0;
        }
    }
    auto lang = env->GetStringUTFChars(language, nullptr);
    std::string code = lang ? lang : "";
    auto file = lang ? tinyasr_file_new(models, lang, beam, error, sizeof error) : nullptr;
    if (lang) env->ReleaseStringUTFChars(language, lang);
    if (!file) {
        tinyasr_free(models);
        return 0;
    }
    return reinterpret_cast<jlong>(new Recognition{models, file, code, static_cast<uint32_t>(beam)});
}

extern "C" JNIEXPORT jboolean JNICALL
Java_app_gyrolet_mpvrx_repository_ai_Tiny_reset(JNIEnv *, jobject, jlong handle) {
    auto ctx = reinterpret_cast<Recognition *>(handle);
    char error[512] = {};
    auto next = tinyasr_file_new(ctx->models, ctx->language.c_str(), ctx->beam, error, sizeof error);
    if (!next) return JNI_FALSE;
    tinyasr_file_free(ctx->file);
    ctx->file = next;
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_app_gyrolet_mpvrx_repository_ai_Tiny_close(JNIEnv *, jobject, jlong handle) {
    auto ctx = reinterpret_cast<Recognition *>(handle);
    tinyasr_file_free(ctx->file);
    tinyasr_free(ctx->models);
    delete ctx;
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_gyrolet_mpvrx_repository_ai_Tiny_decode(JNIEnv *env, jobject, jlong handle,
                                                 jfloatArray samples, jint count) {
    if (!handle || !samples || count < 0 || count > env->GetArrayLength(samples)) return nullptr;
    auto file = reinterpret_cast<Recognition *>(handle)->file;
    if (count) {
        std::vector<float> pcm(count);
        env->GetFloatArrayRegion(samples, 0, count, pcm.data());
        tinyasr_file_push(file, pcm.data(), count);
    } else {
        tinyasr_file_finish(file);
    }
    std::string out;
    while (auto json = tinyasr_file_next(file)) {
        out += json;
        out += '\n';
    }
    auto result = env->NewByteArray(out.size());
    if (result) env->SetByteArrayRegion(result, 0, out.size(), reinterpret_cast<const jbyte *>(out.data()));
    return result;
}

#include "tinylid.h"

extern "C" JNIEXPORT jstring JNICALL
Java_app_gyrolet_mpvrx_repository_ai_Tiny_identify(JNIEnv *env, jobject, jbyteArray model,
                                                    jbyteArray vad, jfloatArray audio, jstring candidates) {
    auto bytes = env->GetByteArrayElements(model, nullptr);
    if (!bytes) return nullptr;
    auto lid = tinylid_load(reinterpret_cast<uint8_t *>(bytes), env->GetArrayLength(model));
    env->ReleaseByteArrayElements(model, bytes, JNI_ABORT);
    if (!lid) return nullptr;
    auto detector = env->GetByteArrayElements(vad, nullptr);
    bool ready = detector && tinylid_set_vad(lid, reinterpret_cast<uint8_t *>(detector), env->GetArrayLength(vad)) == 0;
    if (detector) env->ReleaseByteArrayElements(vad, detector, JNI_ABORT);
    char lang[64] = {};
    float confidence = 0;
    if (ready) {
        auto pcm = env->GetFloatArrayElements(audio, nullptr);
        auto codes = pcm ? env->GetStringUTFChars(candidates, nullptr) : nullptr;
        ready = codes && tinylid_detect(lid, pcm, env->GetArrayLength(audio), codes, lang, sizeof lang, &confidence) == 1;
        if (codes) env->ReleaseStringUTFChars(candidates, codes);
        if (pcm) env->ReleaseFloatArrayElements(audio, pcm, JNI_ABORT);
    }
    tinylid_free(lid);
    return ready && confidence >= 0.5f ? env->NewStringUTF(lang) : nullptr;
}
