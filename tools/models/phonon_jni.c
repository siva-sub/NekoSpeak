#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "ptts.h"
typedef struct { JNIEnv *env; jobject sink; jmethodID emit; } Receiver;
static bool output(const float *data, size_t n, void *ptr) {
    Receiver *r = ptr; JNIEnv *e = r->env;
    if (n > 0x7fffffff || (*e)->ExceptionCheck(e)) return false;
    jfloatArray a = (*e)->NewFloatArray(e, (jsize)n); if (!a) return false;
    (*e)->SetFloatArrayRegion(e, a, 0, (jsize)n, data);
    jboolean ok = !(*e)->ExceptionCheck(e) && (*e)->CallBooleanMethod(e,r->sink,r->emit,a);
    (*e)->DeleteLocalRef(e,a); return ok && !(*e)->ExceptionCheck(e);
}
JNIEXPORT jlong JNICALL Java_com_nekospeak_tts_engine_phonon_PhononEngine_open(JNIEnv *e,jobject self,jstring directory) {
    const char *dir=(*e)->GetStringUTFChars(e,directory,NULL); if (!dir) return 0;
    setenv("RAYON_NUM_THREADS","2",0); PttsHandle *h=ptts_new(dir, PTTS_UNIT_CPU, "en");
    (*e)->ReleaseStringUTFChars(e,directory,dir); return (jlong)(intptr_t)h;
}
JNIEXPORT void JNICALL Java_com_nekospeak_tts_engine_phonon_PhononEngine_close(JNIEnv *e,jobject self,jlong h) { ptts_free((PttsHandle *)(intptr_t)h); }
JNIEXPORT jboolean JNICALL Java_com_nekospeak_tts_engine_phonon_PhononEngine_speak(JNIEnv *e,jobject self,jlong handle,jstring voice,jbyteArray text,jobject sink) {
    PttsHandle *h=(PttsHandle *)(intptr_t)handle; jsize n=(*e)->GetArrayLength(e,text);
    char *t=calloc((size_t)n+1,1); if (!t) return JNI_FALSE;
    (*e)->GetByteArrayRegion(e,text,0,n,(jbyte *)t);
    jclass cls=(*e)->GetObjectClass(e,sink); jmethodID emit=(*e)->GetMethodID(e,cls,"onAudioAvailable","([F)Z");
    Receiver r={e,sink,emit}; PttsResult result;
    const char *v=(*e)->GetStringUTFChars(e,voice,NULL);
    bool ok=v && emit && !(*e)->ExceptionCheck(e) && ptts_set_voice(h,v) && ptts_speak(h,t,output,&r,&result);
    if(v) (*e)->ReleaseStringUTFChars(e,voice,v);
    free(t); return ok;
}
