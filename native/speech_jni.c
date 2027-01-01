/* JNI bridge to TinyASR, Telegram's on-device speech recognition. All calls for one handle come from one thread. */
#define _GNU_SOURCE
#include <jni.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#if defined(__linux__)
#include <sched.h>
#endif

#include "tinyasr.h"

#define JNI(ret, name) JNIEXPORT ret JNICALL Java_ru_tamada_app_speech_NativeSpeech_##name

typedef struct {
    tinyasr_models *models;
    tinyasr_session *session;
} speech_t;

static void fail(JNIEnv *env, const char *why) {
    jclass ex = (*env)->FindClass(env, "java/io/IOException");
    if (ex) (*env)->ThrowNew(env, ex, why);
}

/* The calling thread moves to the fast cores and the library's own threads follow it; returns how many there are. */
static uint32_t pin_to_fast_cores(void) {
#if defined(__linux__)
    int cap[CPU_SETSIZE], n = 0, max = 0;
    uint32_t fast = 0;
    for (; n < CPU_SETSIZE; n++) {
        char path[64];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = fopen(path, "r");
        if (!f) break;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > max) max = cap[n];
    }
    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < n; i++) {
        if (max > 0 && cap[i] * 10 >= max * 9) {
            CPU_SET(i, &set);
            fast++;
        }
    }
    if (fast > 0) sched_setaffinity(0, sizeof set, &set);
    return fast > 4 ? 4 : fast > 0 ? fast : 1;
#else
    return 4;
#endif
}

JNI(jlong, nativeOpen)(JNIEnv *env, jclass c, jstring model, jstring vad) {
    (void)c;
    char err[256] = "out of memory";
    const char *mp = (*env)->GetStringUTFChars(env, model, NULL);
    const char *vp = mp ? (*env)->GetStringUTFChars(env, vad, NULL) : NULL;
    speech_t *s = vp ? calloc(1, sizeof *s) : NULL;
    if (s) s->models = tinyasr_load_file(mp, vp, err, sizeof err);
    if (vp) (*env)->ReleaseStringUTFChars(env, vad, vp);
    if (mp) (*env)->ReleaseStringUTFChars(env, model, mp);
    if (!s || !s->models) {
        free(s);
        if (!(*env)->ExceptionCheck(env)) fail(env, err);
        return 0;
    }
    tinyasr_set_threads(s->models, pin_to_fast_cores());
    return (jlong)(intptr_t)s;
}

/* Forgets what was heard before and listens in [lang]; [words] (UTF-8, may be empty) are preferred to others. */
JNI(void, nativeStart)(JNIEnv *env, jclass c, jlong h, jstring lang, jbyteArray words) {
    (void)c;
    speech_t *s = (speech_t *)(intptr_t)h;
    char err[256] = "";
    const char *l = (*env)->GetStringUTFChars(env, lang, NULL);
    if (!l) return;
    tinyasr_session_free(s->session);
    s->session = tinyasr_session_new(s->models, l, NULL, 0, 0, err, sizeof err);
    (*env)->ReleaseStringUTFChars(env, lang, l);
    if (!s->session) {
        fail(env, err);
        return;
    }
    jsize n = (*env)->GetArrayLength(env, words);
    char *list = n > 0 ? malloc((size_t)n + 1) : NULL;
    if (!list) return;
    (*env)->GetByteArrayRegion(env, words, 0, n, (jbyte *)list);
    list[n] = 0;
    tinyasr_session_set_context(s->session, NULL, NULL, list, 0);
    free(list);
}

/* UTF-8 bytes rather than a Java string: JNI strings are not real UTF-8. */
static jbyteArray events(JNIEnv *env, const char *json) {
    jsize n = json ? (jsize)strlen(json) : 0;
    jbyteArray out = (*env)->NewByteArray(env, n);
    if (out && n > 0) (*env)->SetByteArrayRegion(env, out, 0, n, (const jbyte *)json);
    return out;
}

/* 16 kHz mono in, a JSON array of events out. */
JNI(jbyteArray, nativePush)(JNIEnv *env, jclass c, jlong h, jfloatArray pcm) {
    (void)c;
    speech_t *s = (speech_t *)(intptr_t)h;
    jsize n = (*env)->GetArrayLength(env, pcm);
    jfloat *x = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (!x) return NULL;
    const char *json = tinyasr_session_push(s->session, x, (size_t)n);
    (*env)->ReleaseFloatArrayElements(env, pcm, x, JNI_ABORT);
    return events(env, json);
}

JNI(jbyteArray, nativeFinish)(JNIEnv *env, jclass c, jlong h) {
    (void)c;
    return events(env, tinyasr_session_finish(((speech_t *)(intptr_t)h)->session));
}

JNI(void, nativeClose)(JNIEnv *env, jclass c, jlong h) {
    (void)env;
    (void)c;
    speech_t *s = (speech_t *)(intptr_t)h;
    tinyasr_session_free(s->session);
    tinyasr_free(s->models);
    free(s);
}
