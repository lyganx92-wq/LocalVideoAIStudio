// Mesin TIRUAN, hanya untuk menguji jembatan JNI di komputer. Tidak pernah masuk ke APK.
#include <cstdint>
#include <cstring>
#include <string>
#include <vector>

#include "stable-diffusion.h"

struct sd_tensor_t {
    std::vector<int64_t> shape;
    std::vector<uint8_t> data;
};
struct sd_dgl_ctx_t {
    sd_generation_progress_cb_t callback = nullptr;
    void* userdata = nullptr;
};
struct sd_dgl_result_t {
    sd_tensor_t frame;
    std::string prompt;
    std::string negative;
};

static sd_log_cb_t g_log = nullptr;
static std::string g_error;

extern "C" {
void sd_set_log_callback(sd_log_cb_t cb, void*, bool) { g_log = cb; }
const char* sd_get_system_info() { return "mock engine"; }
const char* sd_get_last_error(void) { return g_error.c_str(); }

sd_tensor_t* sd_tensor_create(sd_tensor_type_t, size_t rank, const int64_t* shape, const void* data, size_t size) {
    auto* t = new sd_tensor_t;
    t->shape.assign(shape, shape + rank);
    t->data.assign(static_cast<const uint8_t*>(data), static_cast<const uint8_t*>(data) + size);
    return t;
}
void sd_tensor_free(sd_tensor_t* t) { delete t; }
sd_tensor_type_t sd_tensor_type(const sd_tensor_t*) { return SD_TENSOR_U8; }
size_t sd_tensor_rank(const sd_tensor_t* t) { return t->shape.size(); }
int64_t sd_tensor_dim(const sd_tensor_t* t, size_t axis) { return t->shape[axis]; }
size_t sd_tensor_byte_size(const sd_tensor_t* t) { return t->data.size(); }
const void* sd_tensor_data(const sd_tensor_t* t) { return t->data.data(); }

sd_dgl_ctx_t* sd_dgl_ctx_create_once(void) { return new sd_dgl_ctx_t; }
void sd_dgl_ctx_free(sd_dgl_ctx_t* ctx) { delete ctx; }
bool sd_dgl_ctx_set(sd_dgl_ctx_t*, const char* key, const char*) { return std::strcmp(key, "bad_key") != 0; }
sd_status_t sd_dgl_ctx_set_progress_callback(sd_dgl_ctx_t* ctx, sd_generation_progress_cb_t cb, void* data,
                                             const sd_progress_options_t*) {
    ctx->callback = cb;
    ctx->userdata = data;
    return SD_STATUS_OK;
}

sd_status_t sd_dgl_run(sd_dgl_ctx_t* ctx, const char* source, const sd_dgl_input_t* inputs, size_t count,
                       sd_dgl_result_t** out) {
    *out = nullptr;
    if (g_log) g_log(SD_LOG_INFO, "mock run\n", nullptr);
    if (std::string(source).find("FAIL") != std::string::npos) {
        g_error = "kesalahan buatan \xF0\x9F\x8C\xAC";
        return SD_STATUS_GENERATION_FAILED;
    }
    auto* result = new sd_dgl_result_t;
    for (size_t i = 0; i < count; ++i) {
        const std::string name = inputs[i].name;
        if (name == "f0") result->frame = *inputs[i].value.tensor;
        if (name == "prompt") result->prompt = inputs[i].value.string;
        if (name == "negative") result->negative = inputs[i].value.string;
    }
    // Prompt dikembalikan lewat piksel awal agar uji bisa memastikan UTF-8 tidak berubah.
    std::memcpy(result->frame.data.data(), result->prompt.data(), result->prompt.size());
    for (int step = 1; step <= 3 && ctx->callback; ++step) {
        sd_generation_progress_t p = {};
        p.stage = "sampling";
        p.completed = step;
        p.total = 3;
        ctx->callback(&p, ctx->userdata);
    }
    *out = result;
    return SD_STATUS_OK;
}
const sd_tensor_t* sd_dgl_result_tensor(const sd_dgl_result_t* result, const char* name) {
    return name[0] == 'v' ? &result->frame : nullptr;
}
void sd_dgl_result_free(sd_dgl_result_t* result) { delete result; }
}
