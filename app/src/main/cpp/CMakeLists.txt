cmake_minimum_required(VERSION 3.22.1)
project(lvbridge C CXX)

# Sumber mesin diambil oleh tools/fetch_engine.sh pada commit yang dipatok.
set(SD_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/stable-diffusion.cpp")
if(NOT EXISTS "${SD_DIR}/CMakeLists.txt" OR NOT EXISTS "${SD_DIR}/ggml/CMakeLists.txt")
    message(FATAL_ERROR "Mesin belum ada. Jalankan: sh tools/fetch_engine.sh")
endif()

set(SD_BUILD_EXAMPLES OFF)
set(SD_WEBP OFF)
set(SD_WEBM OFF)
set(SD_OPENSSL OFF)
set(GGML_NATIVE OFF)
# ggml memakai threadpool sendiri; tidak perlu mengemas libomp.
set(GGML_OPENMP OFF)
# Unisoc T612 = Cortex-A75 + Cortex-A55. Aplikasi memeriksa dukungan ini sebelum memuat mesin.
set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod+fp16")

add_subdirectory("${SD_DIR}" sdcpp EXCLUDE_FROM_ALL)

add_library(lvbridge SHARED bridge.cpp)
target_compile_features(lvbridge PRIVATE cxx_std_17)
target_link_libraries(lvbridge PRIVATE stable-diffusion)
