# Builds libsidedroid.so = JNI bridge + the Rust core's C ABI.
#
# If rust-core has been cross-compiled for this ABI, its staticlib is linked in.
# Otherwise the same symbols come from stubs.cpp, so the APK still builds (and the
# UI can be worked on) before the Rust toolchain is set up.
cmake_minimum_required(VERSION 3.18.1)
project(sidedroid LANGUAGES C CXX)

set(RUST_TARGET "")
if(ANDROID_ABI STREQUAL "arm64-v8a")
    set(RUST_TARGET "aarch64-linux-android")
elseif(ANDROID_ABI STREQUAL "x86_64")
    set(RUST_TARGET "x86_64-linux-android")
elseif(ANDROID_ABI STREQUAL "armeabi-v7a")
    set(RUST_TARGET "armv7-linux-androideabi")
endif()

set(RUST_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../../../../rust-core")
set(RUST_LIB "${RUST_ROOT}/target/${RUST_TARGET}/release/libsideinstaller_ffi.a")

message(STATUS "SideDroid: ABI=${ANDROID_ABI} rust_target=${RUST_TARGET}")
message(STATUS "SideDroid: looking for ${RUST_LIB}")

add_library(sidedroid SHARED
        jni_bridge.cpp
        transport.cpp)

target_include_directories(sidedroid PRIVATE include)

if(EXISTS "${RUST_LIB}")
    message(STATUS "SideDroid: linking real rust-core staticlib")
    add_library(sideinstaller_ffi STATIC IMPORTED)
    set_target_properties(sideinstaller_ffi PROPERTIES IMPORTED_LOCATION "${RUST_LIB}")
    target_link_libraries(sidedroid sideinstaller_ffi log)
else()
    message(WARNING "SideDroid: rust-core staticlib missing, building with stubs "
            "(run scripts/build-rust-android.sh to link the real core)")
    target_sources(sidedroid PRIVATE stubs.cpp)
    target_compile_definitions(sidedroid PRIVATE SIDEDROID_STUBS=1)
    target_link_libraries(sidedroid log)
endif()
