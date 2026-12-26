# whisper.cpp et ggml, liés en statique dans libdixit_whisper.so.
cmake_minimum_required(VERSION 3.22)
project(dixit_whisper LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
# Instructions vérifiées par WhisperEngine.supported().
set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod+fp16" CACHE STRING "" FORCE)

# Aucun chemin de l'ordinateur dans la bibliothèque publiée.
get_filename_component(ROOT ${CMAKE_CURRENT_SOURCE_DIR}/../../../../.. ABSOLUTE)
add_compile_options(-ffile-prefix-map=${ROOT}=.)
add_subdirectory(${ROOT}/third_party/whisper.cpp whisper EXCLUDE_FROM_ALL)

add_library(dixit_whisper SHARED whisper_jni.cpp)
target_link_libraries(dixit_whisper PRIVATE whisper)
target_compile_options(dixit_whisper PRIVATE -O3 -fvisibility=hidden)
# Sans informations de débogage : elles contiennent les dossiers de l'ordinateur.
target_link_options(dixit_whisper PRIVATE -Wl,-s -Wl,--exclude-libs,ALL -Wl,--gc-sections)
