cmake_minimum_required(VERSION 3.22.1)

project("mpvrx_native" C CXX)

# Release-only native optimization shared by MpvRx-owned JNI/helper targets.
# Keep this scoped to our small native targets; the prebuilt mpvlib AARs are
# optimized separately when their mpv/FFmpeg toolchain is built.
set(MPVRX_NATIVE_RELEASE_COMPILE_OPTIONS
    "$<$<CONFIG:Release>:-ffunction-sections>"
    "$<$<CONFIG:Release>:-fdata-sections>"
    "$<$<CONFIG:Release>:-fvisibility=hidden>"
)

set(MPVRX_NATIVE_LINK_OPTIONS
    "-Wl,-z,max-page-size=16384"
    "$<$<CONFIG:Release>:-Wl,-O1>"
    "$<$<CONFIG:Release>:-Wl,--gc-sections>"
    "$<$<CONFIG:Release>:-Wl,--icf=safe>"
)

function(mpvrx_optimize_native_target target)
    target_compile_options(${target} PRIVATE ${MPVRX_NATIVE_RELEASE_COMPILE_OPTIONS})
    target_link_options(${target} PRIVATE ${MPVRX_NATIVE_LINK_OPTIONS})
endfunction()

# Media Info export uses the public headers matching the FFmpeg already in mpvlib
# (9.1 / libavformat 63). No second FFmpeg build or executable is packaged.
# Share the verified header source between configurations/ABIs in this Gradle build.
set(MPVRX_FFMPEG_HEADER_VERSION "9.1")
set(MPVRX_FFMPEG_HEADER_SHA256 "1a4d394ae63d190a526cd052eb4415c156b5c5e2df37efab41a7de0b8fde2433")
get_filename_component(MPVRX_FFMPEG_CACHE "${CMAKE_CURRENT_SOURCE_DIR}/../../../build/ffmpeg-export-headers" ABSOLUTE)
file(MAKE_DIRECTORY "${MPVRX_FFMPEG_CACHE}")
file(LOCK "${MPVRX_FFMPEG_CACHE}/download.lock" GUARD PROCESS TIMEOUT 180)
set(MPVRX_FFMPEG_SOURCE "${MPVRX_FFMPEG_CACHE}/ffmpeg-${MPVRX_FFMPEG_HEADER_VERSION}")
if(NOT EXISTS "${MPVRX_FFMPEG_SOURCE}/.verified-${MPVRX_FFMPEG_HEADER_SHA256}")
    set(archive "${MPVRX_FFMPEG_CACHE}/ffmpeg-${MPVRX_FFMPEG_HEADER_VERSION}.tar.xz")
    file(DOWNLOAD "https://ffmpeg.org/releases/ffmpeg-${MPVRX_FFMPEG_HEADER_VERSION}.tar.xz" "${archive}"
        EXPECTED_HASH SHA256=${MPVRX_FFMPEG_HEADER_SHA256} TLS_VERIFY ON TIMEOUT 120)
    file(ARCHIVE_EXTRACT INPUT "${archive}" DESTINATION "${MPVRX_FFMPEG_CACHE}")
    file(WRITE "${MPVRX_FFMPEG_SOURCE}/.verified-${MPVRX_FFMPEG_HEADER_SHA256}" "")
    file(REMOVE "${archive}")
endif()
# These public configuration macros are all that the FFmpeg headers require.
# Supported Android ABIs are little endian. Keep unaligned access conservative.
file(MAKE_DIRECTORY "${MPVRX_FFMPEG_CACHE}/generated/libavutil")
if(NOT EXISTS "${MPVRX_FFMPEG_CACHE}/generated/libavutil/avconfig.h")
    file(WRITE "${MPVRX_FFMPEG_CACHE}/generated/libavutil/avconfig.h"
        "#define AV_HAVE_BIGENDIAN 0\n#define AV_HAVE_FAST_UNALIGNED 0\n")
endif()
file(LOCK "${MPVRX_FFMPEG_CACHE}/download.lock" RELEASE)
add_library(media_info_export SHARED media_info_export.c)
target_include_directories(media_info_export PRIVATE "${MPVRX_FFMPEG_CACHE}/generated" "${MPVRX_FFMPEG_SOURCE}")
target_compile_definitions(media_info_export PRIVATE _FILE_OFFSET_BITS=64)
target_link_libraries(media_info_export PRIVATE dl)
set_target_properties(media_info_export PROPERTIES C_STANDARD 11 C_STANDARD_REQUIRED ON C_EXTENSIONS ON)
mpvrx_optimize_native_target(media_info_export)

# Both targets exist only for yt-dlp. Gradle turns this off for flavors without yt-dlp (Play).
option(MPVRX_ENABLE_YTDLP "Build the yt-dlp helper executables" ON)
if(NOT MPVRX_ENABLE_YTDLP)
    return()
endif()

# YTDLP execution wrapper for SDK 29+ bypass
add_executable(ytdl_wrapper ytdl_wrapper.c)
set_target_properties(ytdl_wrapper PROPERTIES OUTPUT_NAME "ytdl")
set_target_properties(ytdl_wrapper PROPERTIES PREFIX "lib" SUFFIX ".so")
mpvrx_optimize_native_target(ytdl_wrapper)

# QuickJS-NG CLI used by current yt-dlp releases for YouTube n/sig challenges.
# Package it as an executable .so beside libytdl.so so Android permits subprocess execution.
set(QUICKJS_DIR "${CMAKE_CURRENT_SOURCE_DIR}/third_party/quickjs")
add_executable(
    qjs_runtime
    "${QUICKJS_DIR}/dtoa.c"
    "${QUICKJS_DIR}/gen/repl.c"
    "${QUICKJS_DIR}/gen/standalone.c"
    "${QUICKJS_DIR}/libregexp.c"
    "${QUICKJS_DIR}/libunicode.c"
    "${QUICKJS_DIR}/qjs.c"
    "${QUICKJS_DIR}/quickjs-libc.c"
    "${QUICKJS_DIR}/quickjs.c"
)
set_target_properties(
    qjs_runtime
    PROPERTIES
    OUTPUT_NAME "qjs"
    PREFIX "lib"
    SUFFIX ".so"
    C_STANDARD 11
    C_STANDARD_REQUIRED ON
    C_EXTENSIONS ON
    ENABLE_EXPORTS TRUE
)
target_include_directories(qjs_runtime PRIVATE "${QUICKJS_DIR}")
target_compile_definitions(qjs_runtime PRIVATE _GNU_SOURCE QUICKJS_NG_BUILD)
target_compile_options(qjs_runtime PRIVATE -funsigned-char)
target_link_libraries(qjs_runtime dl m)
mpvrx_optimize_native_target(qjs_runtime)

if(ANDROID_ABI STREQUAL "arm64-v8a" OR ANDROID_ABI STREQUAL "x86_64")
    include(FetchContent)
    FetchContent_Declare(tinyasr
        GIT_REPOSITORY https://github.com/dkaraush/tinyasr.git
        GIT_TAG c2e03f26442ab2e4b9e14c3919a85eede2f86d84
        GIT_SUBMODULES "")
    FetchContent_MakeAvailable(tinyasr)
    if(ANDROID_ABI STREQUAL "arm64-v8a")
        set(triple aarch64-linux-android)
    else()
        set(triple x86_64-linux-android)
    endif()
    set(archive "${CMAKE_CURRENT_BINARY_DIR}/cargo/${triple}/release/libtinyasr.a")
    add_custom_command(OUTPUT "${archive}"
        COMMAND rustup target add ${triple}
        COMMAND cargo build --release --features c-api --target ${triple}
            --target-dir "${CMAKE_CURRENT_BINARY_DIR}/cargo"
        WORKING_DIRECTORY "${tinyasr_SOURCE_DIR}"
        DEPENDS "${tinyasr_SOURCE_DIR}/Cargo.toml" "${CMAKE_CURRENT_LIST_FILE}"
        VERBATIM)
    add_custom_target(tinyasr_archive DEPENDS "${archive}")
    add_library(mpvrx_asr SHARED tiny_bridge.c)
    add_dependencies(mpvrx_asr tinyasr_archive)
    target_include_directories(mpvrx_asr PRIVATE "${tinyasr_SOURCE_DIR}/include")
    target_link_options(mpvrx_asr PRIVATE ${MPVRX_NATIVE_LINK_OPTIONS})
    target_link_libraries(mpvrx_asr PRIVATE "${archive}" dl log m)
endif()
