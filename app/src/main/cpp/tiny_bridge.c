#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "tinyasr.h"

typedef struct { tinyasr_models *model; tinyasr_file *file; } State;
#define API(name) Java_app_gyrolet_mpvrx_repository_ai_TinyBridge_##name
#define STATE ((State *)(intptr_t)handle)
static void release(State *s) {
    tinyasr_file_free(s->file);
    tinyasr_free(s->model);
    free(s);
}
JNIEXPORT jlong JNICALL API(open)(JNIEnv *e, jobject self, jstring path, jstring vad, jstring lang) {
    State *s = calloc(1, sizeof(State));
    if (!s) return 0;
    char err[512] = {0};
    const char *p = (*e)->GetStringUTFChars(e,path,NULL);
    const char *v = p ? (*e)->GetStringUTFChars(e,vad,NULL) : NULL;
    const char *l = v ? (*e)->GetStringUTFChars(e,lang,NULL) : NULL;
    if (l) {
        s->model = tinyasr_load_file(p,v,err,sizeof err);
        if (s->model) {
            tinyasr_set_threads(s->model,2);
            s->file = tinyasr_file_new(s->model,l,4,err,sizeof err);
        }
        (*e)->ReleaseStringUTFChars(e,lang,l);
    }
    if (v) (*e)->ReleaseStringUTFChars(e,vad,v);
    if (p) (*e)->ReleaseStringUTFChars(e,path,p);
    if (!s->file) {
        release(s);
        if (!(*e)->ExceptionCheck(e))
            (*e)->ThrowNew(e,(*e)->FindClass(e,"java/lang/IllegalStateException"),err);
        return 0;
    }
    return (jlong)(intptr_t)s;
}
JNIEXPORT void JNICALL API(push)(JNIEnv *e,jobject self,jlong handle,jfloatArray pcm,jint n) {
    float buf[4096];
    if (n < 1 || n > 4096) return;
    (*e)->GetFloatArrayRegion(e,pcm,0,n,buf);
    if (!(*e)->ExceptionCheck(e)) tinyasr_file_push(STATE->file,buf,n);
}
JNIEXPORT jbyteArray JNICALL API(next)(JNIEnv *e,jobject self,jlong handle) {
    const char *json = tinyasr_file_next(STATE->file);
    if (!json) return NULL;
    jsize n = (jsize)strlen(json);
    jbyteArray out = (*e)->NewByteArray(e,n);
    if (out) (*e)->SetByteArrayRegion(e,out,0,n,(const jbyte *)json);
    return out;
}
JNIEXPORT void JNICALL API(finish)(JNIEnv *e,jobject self,jlong handle) { tinyasr_file_finish(STATE->file); }
JNIEXPORT void JNICALL API(close)(JNIEnv *e,jobject self,jlong handle) { release(STATE); }
