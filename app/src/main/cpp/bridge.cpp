// Jembatan JNI antara Java dan stable-diffusion.cpp (API DGL).
#include <jni.h>

#include <cstdio>
#include <cstdint>
#include <mutex>
#include <string>
#include <vector>

#include "stable-diffusion.h"

namespace {

std::mutex g_log_mutex;
FILE* g_log = nullptr;

void log_callback(enum sd_log_level_t level, const char* text, void*) {
    if (level < SD_LOG_INFO || text == nullptr) return;
    std::lock_guard<std::mutex> lock(g_log_mutex);
    if (g_log) {
        std::fputs(text, g_log);
        std::fflush(g_log);  // log harus selamat walau proses mati mendadak
    }
}

struct ProgressState {
    JavaVM* vm;
    jobject listener;
    jmethodID method;
};

void progress_callback(const sd_generation_progress_t* p, void* data) {
    auto* state = static_cast<ProgressState*>(data);
    JNIEnv* env = nullptr;
    // Hanya melapor dari thread yang sudah terhubung ke Java.
    if (state->vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) return;
    jstring stage = env->NewStringUTF(p->stage ? p->stage : "");
    if (!stage) {
        env->ExceptionClear();
        return;
    }
    env->CallVoidMethod(state->listener, state->method, stage, static_cast<jlong>(p->completed),
                        static_cast<jlong>(p->total));
    if (env->ExceptionCheck()) env->ExceptionClear();
    env->DeleteLocalRef(stage);
}

std::string to_string(JNIEnv* env, jbyteArray array) {
    const jsize n = env->GetArrayLength(array);
    std::string out(static_cast<size_t>(n), '\0');
    if (n > 0) env->GetByteArrayRegion(array, 0, n, reinterpret_cast<jbyte*>(&out[0]));
    return out;
}

// Untuk nama dan opsi yang hanya berisi ASCII.
std::string ascii(JNIEnv* env, jobjectArray array, jsize index) {
    auto value = static_cast<jstring>(env->GetObjectArrayElement(array, index));
    const char* chars = env->GetStringUTFChars(value, nullptr);
    std::string out = chars ? chars : "";
    if (chars) env->ReleaseStringUTFChars(value, chars);
    env->DeleteLocalRef(value);
    return out;
}

void throw_runtime(JNIEnv* env, const std::string& message) {
    jclass cls = env->FindClass("java/lang/RuntimeException");
    if (!cls) return;
    // NewStringUTF tidak aman untuk byte sembarang, jadi pesan dibersihkan ke ASCII.
    std::string safe;
    for (char c : message) safe += (static_cast<unsigned char>(c) < 128) ? c : '?';
    env->ThrowNew(cls, safe.c_str());
}

struct Session {
    std::vector<sd_tensor_t*> tensors;
    sd_dgl_ctx_t* ctx = nullptr;
    sd_dgl_result_t* result = nullptr;

    ~Session() {
        sd_dgl_result_free(result);
        sd_dgl_ctx_free(ctx);
        for (sd_tensor_t* t : tensors) sd_tensor_free(t);
        sd_set_log_callback(nullptr, nullptr, false);
        std::lock_guard<std::mutex> lock(g_log_mutex);
        if (g_log) {
            std::fclose(g_log);
            g_log = nullptr;
        }
    }
};

}  // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_id_localvideo_studio_NativeEngine_systemInfo(JNIEnv* env, jclass) {
    const char* info = sd_get_system_info();
    std::string safe;
    for (const char* c = info ? info : ""; *c; ++c) safe += (static_cast<unsigned char>(*c) < 128) ? *c : '?';
    return env->NewStringUTF(safe.c_str());
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_id_localvideo_studio_NativeEngine_generate(JNIEnv* env, jclass, jbyteArray script, jobjectArray frame_names,
                                                jobjectArray frames, jint width, jint height, jbyteArray prompt,
                                                jbyteArray negative, jobjectArray output_names,
                                                jobjectArray options, jstring log_path, jobject listener) {
    Session session;

    const char* path = env->GetStringUTFChars(log_path, nullptr);
    if (path) {
        std::lock_guard<std::mutex> lock(g_log_mutex);
        g_log = std::fopen(path, "w");
        env->ReleaseStringUTFChars(log_path, path);
    }
    sd_set_log_callback(log_callback, nullptr, false);

    const std::string source = to_string(env, script);
    const std::string prompt_text = to_string(env, prompt);
    const std::string negative_text = to_string(env, negative);

    const jsize frame_count = env->GetArrayLength(frame_names);
    if (env->GetArrayLength(frames) != frame_count) {
        throw_runtime(env, "frame count mismatch");
        return nullptr;
    }
    std::vector<std::string> names;
    names.reserve(static_cast<size_t>(frame_count));
    for (jsize i = 0; i < frame_count; ++i) names.push_back(ascii(env, frame_names, i));

    const size_t bytes = static_cast<size_t>(width) * static_cast<size_t>(height) * 3;
    const int64_t shape[3] = {3, width, height};
    std::vector<sd_dgl_input_t> inputs;
    std::vector<uint8_t> pixels(bytes);
    for (jsize i = 0; i < frame_count; ++i) {
        auto frame = static_cast<jbyteArray>(env->GetObjectArrayElement(frames, i));
        if (static_cast<size_t>(env->GetArrayLength(frame)) != bytes) {
            throw_runtime(env, "input frame has the wrong size");
            return nullptr;
        }
        env->GetByteArrayRegion(frame, 0, static_cast<jsize>(bytes), reinterpret_cast<jbyte*>(pixels.data()));
        env->DeleteLocalRef(frame);
        sd_tensor_t* tensor = sd_tensor_create(SD_TENSOR_U8, 3, shape, pixels.data(), bytes);
        if (!tensor) {
            throw_runtime(env, std::string("cannot create input tensor: ") + sd_get_last_error());
            return nullptr;
        }
        session.tensors.push_back(tensor);
        sd_dgl_input_t input = {};
        input.name = names[static_cast<size_t>(i)].c_str();
        input.kind = SD_DGL_INPUT_TENSOR;
        input.value.tensor = tensor;
        inputs.push_back(input);
    }
    sd_dgl_input_t text = {};
    text.kind = SD_DGL_INPUT_STRING;
    text.name = "prompt";
    text.value.string = prompt_text.c_str();
    inputs.push_back(text);
    text.name = "negative";
    text.value.string = negative_text.c_str();
    inputs.push_back(text);

    session.ctx = sd_dgl_ctx_create_once();
    if (!session.ctx) {
        throw_runtime(env, "cannot create engine context");
        return nullptr;
    }
    const jsize option_count = env->GetArrayLength(options);
    for (jsize i = 0; i + 1 < option_count; i += 2) {
        const std::string key = ascii(env, options, i);
        const std::string value = ascii(env, options, i + 1);
        if (!sd_dgl_ctx_set(session.ctx, key.c_str(), value.c_str())) {
            throw_runtime(env, "engine rejected option " + key + "=" + value + ": " + sd_get_last_error());
            return nullptr;
        }
    }

    ProgressState state = {};
    env->GetJavaVM(&state.vm);
    state.listener = listener;
    jclass listener_class = env->GetObjectClass(listener);
    state.method = env->GetMethodID(listener_class, "onProgress", "(Ljava/lang/String;JJ)V");
    if (!state.method) return nullptr;  // exception sudah tertunda
    sd_progress_options_t progress_options = {};
    progress_options.console_progress = false;
    progress_options.preview.mode = "none";
    if (sd_dgl_ctx_set_progress_callback(session.ctx, progress_callback, &state, &progress_options) != SD_STATUS_OK) {
        throw_runtime(env, std::string("cannot register progress callback: ") + sd_get_last_error());
        return nullptr;
    }

    const sd_status_t status =
        sd_dgl_run(session.ctx, source.c_str(), inputs.data(), inputs.size(), &session.result);
    if (status != SD_STATUS_OK) {
        const char* error = sd_get_last_error();
        throw_runtime(env, "engine status " + std::to_string(static_cast<int>(status)) + ": " + (error ? error : ""));
        return nullptr;
    }

    const jsize output_count = env->GetArrayLength(output_names);
    jclass byte_array_class = env->FindClass("[B");
    jobjectArray outputs = env->NewObjectArray(output_count, byte_array_class, nullptr);
    if (!outputs) return nullptr;
    for (jsize i = 0; i < output_count; ++i) {
        const std::string name = ascii(env, output_names, i);
        const sd_tensor_t* tensor = sd_dgl_result_tensor(session.result, name.c_str());
        if (!tensor || sd_tensor_type(tensor) != SD_TENSOR_U8 || sd_tensor_rank(tensor) < 3 ||
            sd_tensor_dim(tensor, 0) != 3 || sd_tensor_dim(tensor, 1) != width ||
            sd_tensor_dim(tensor, 2) != height || sd_tensor_byte_size(tensor) != bytes) {
            throw_runtime(env, "engine returned an unexpected frame for " + name);
            return nullptr;
        }
        jbyteArray frame = env->NewByteArray(static_cast<jsize>(bytes));
        if (!frame) return nullptr;
        env->SetByteArrayRegion(frame, 0, static_cast<jsize>(bytes),
                                static_cast<const jbyte*>(sd_tensor_data(tensor)));
        env->SetObjectArrayElement(outputs, i, frame);
        env->DeleteLocalRef(frame);
    }
    return outputs;
}
