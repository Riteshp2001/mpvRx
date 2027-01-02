// SPDX-License-Identifier: AGPL-3.0-or-later
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include "mpvrx_core.h"

// Standalone benchmark bridge. Never retain JVM pointers in Blood.
static jboolean clip_impl(JNIEnv *env, jlongArray input, jlong duration) {
    if (!input || duration < 0) return JNI_FALSE;
    const jsize n = (*env)->GetArrayLength(env, input);
    if ((n % 2) || n > 1048576) return JNI_FALSE;
    if (n == 0) return JNI_TRUE;
    jlong *copy = malloc((size_t)n * sizeof(*copy));
    if (!copy) return JNI_FALSE;
    (*env)->GetLongArrayRegion(env, input, 0, n, copy);
    if ((*env)->ExceptionCheck(env)) { free(copy); return JNI_FALSE; }
    const int32_t result = mpvrx_clip_times((int64_t *)copy, (size_t)n, duration);
    const int trap = blood_last_trap_code();
    const int success = result == 0 && trap == 0;
    if (success) (*env)->SetLongArrayRegion(env, input, 0, n, copy);
    free(copy);
    return success && !(*env)->ExceptionCheck(env) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_mpvrx_bloodbench_Native_clip(
    JNIEnv *env, jobject self, jlongArray input, jlong duration) {
    (void)self;
    return clip_impl(env, input, duration);
}

JNIEXPORT jboolean JNICALL Java_app_gyrolet_mpvrx_repository_ai_BloodTimingNative_clip(
    JNIEnv *env, jobject self, jlongArray input, jlong duration) {
    (void)self;
    return clip_impl(env, input, duration);
}

JNIEXPORT jboolean JNICALL Java_mpvrx_bloodbench_Native_scanRows(
    JNIEnv *env, jobject self, jintArray argb, jintArray rows) {
    (void)self;
    if (!argb || !rows || (*env)->GetArrayLength(env, argb) != 20480 ||
        (*env)->GetArrayLength(env, rows) != 1024) return JNI_FALSE;
    jint *pixels = malloc(20480 * sizeof(*pixels));
    if (!pixels) return JNI_FALSE;
    jint output[1024];
    (*env)->GetIntArrayRegion(env, argb, 0, 20480, pixels);
    if ((*env)->ExceptionCheck(env)) { free(pixels); return JNI_FALSE; }
    const int32_t result = mpvrx_scan_rows((int32_t *)pixels, 20480, (int32_t *)output, 1024);
    const int trap = blood_last_trap_code();
    free(pixels);
    if (result != 0 || trap != 0) return JNI_FALSE;
    (*env)->SetIntArrayRegion(env, rows, 0, 1024, output);
    return !(*env)->ExceptionCheck(env) ? JNI_TRUE : JNI_FALSE;
}
