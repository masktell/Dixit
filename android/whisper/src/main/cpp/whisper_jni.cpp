// Pont entre WhisperEngine et whisper.cpp. Aucune panne ne sort d'ici autrement que par une réponse vide.
#include <jni.h>
#include <atomic>
#include <cstdio>
#include <cstring>
#include <string>
#include <unistd.h>
#include <vector>
#include "whisper.h"

namespace {

struct Engine {
    whisper_context *context = nullptr;
    jlong call = 0;                     // appel en cours
    std::atomic<jlong> cancelled{-1};   // dernier appel annulé, écrit par un autre fil
    bool stopped() const { return cancelled.load() == call; }
};

struct Source {
    FILE *file;
    const Engine *engine;
    bool failed = false;
};

size_t read_source(void *data, void *output, size_t size) {
    auto *source = static_cast<Source *>(data);
    if (source->engine->stopped()) source->failed = true;
    const size_t got = source->failed ? 0 : fread(output, 1, size, source->file);
    // whisper.cpp ne contrôle pas ses lectures ; seule celle de 4 octets peut tomber juste après la fin du fichier.
    if (got < size && !(got == 0 && size == 4)) source->failed = true;
    if (got < size) memset(static_cast<char *>(output) + got, 0, size - got);
    return got;
}

bool ended(void *data) {
    auto *source = static_cast<Source *>(data);
    return source->failed || feof(source->file);
}

void keep_open(void *) {}

Engine *engine_of(jlong handle) { return reinterpret_cast<Engine *>(handle); }

void unload(Engine *engine) {
    whisper_free(engine->context);
    engine->context = nullptr;
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_app_dixit_whisper_WhisperEngine_nativeNew(JNIEnv *, jclass) {
    whisper_log_set([](ggml_log_level, const char *, void *) {}, nullptr);
    return reinterpret_cast<jlong>(new Engine());
}

/** Lit le modèle depuis [descriptor], qui est fermé dans tous les cas. */
JNIEXPORT jboolean JNICALL Java_app_dixit_whisper_WhisperEngine_nativeLoad(JNIEnv *, jclass, jlong handle, jlong call, jint descriptor) {
    auto *engine = engine_of(handle);
    engine->call = call;
    unload(engine);
    Source source{fdopen(descriptor, "rb"), engine};
    if (!source.file) {
        close(descriptor);
        return JNI_FALSE;
    }
    setvbuf(source.file, nullptr, _IOFBF, 1 << 20);
    whisper_model_loader loader{&source, read_source, ended, keep_open};
    whisper_context_params params = whisper_context_default_params();
    params.use_gpu = false;
    try {
        engine->context = whisper_init_with_params(&loader, params);
    } catch (...) {
        engine->context = nullptr;
    }
    fclose(source.file);
    if (source.failed && engine->context) unload(engine);
    return engine->context != nullptr;
}

/** Texte en octets UTF-8, ou null en cas d'échec ou d'annulation. */
JNIEXPORT jbyteArray JNICALL Java_app_dixit_whisper_WhisperEngine_nativeTranscribe(
    JNIEnv *env, jclass, jlong handle, jlong call, jfloatArray jsamples, jint threads, jboolean french) {
    auto *engine = engine_of(handle);
    engine->call = call;
    if (!engine->context) return nullptr;
    std::string text;
    try {
        std::vector<float> samples(env->GetArrayLength(jsamples));
        env->GetFloatArrayRegion(jsamples, 0, static_cast<jsize>(samples.size()), samples.data());
        if (samples.size() < WHISPER_SAMPLE_RATE) samples.resize(WHISPER_SAMPLE_RATE);

        whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
        params.language = french ? "fr" : "auto";
        params.n_threads = threads;
        params.no_timestamps = true;
        params.no_context = true;
        params.print_progress = false;
        params.abort_callback = [](void *data) { return static_cast<Engine *>(data)->stopped(); };
        params.abort_callback_user_data = engine;
        if (whisper_full(engine->context, params, samples.data(), static_cast<int>(samples.size())) != 0) return nullptr;
        if (engine->stopped()) return nullptr;

        for (int i = 0; i < whisper_full_n_segments(engine->context); ++i) {
            // Segment jugé muet : son texte est inventé.
            if (whisper_full_get_segment_no_speech_prob(engine->context, i) > 0.6f) continue;
            text += whisper_full_get_segment_text(engine->context, i);
        }
    } catch (...) {
        return nullptr;
    }
    jbyteArray answer = env->NewByteArray(static_cast<jsize>(text.size()));
    if (answer) env->SetByteArrayRegion(answer, 0, static_cast<jsize>(text.size()), reinterpret_cast<const jbyte *>(text.data()));
    return answer;
}

JNIEXPORT void JNICALL Java_app_dixit_whisper_WhisperEngine_nativeCancel(JNIEnv *, jclass, jlong handle, jlong call) {
    engine_of(handle)->cancelled = call;
}

JNIEXPORT void JNICALL Java_app_dixit_whisper_WhisperEngine_nativeUnload(JNIEnv *, jclass, jlong handle) {
    unload(engine_of(handle));
}

} // extern "C"
