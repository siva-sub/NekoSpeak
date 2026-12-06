#include <android/log.h>
#include <espeak-ng/speak_lib.h>
#include <jni.h>
#include <stdlib.h>
#include <string.h>

#define TAG "EspeakJNI"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

JNIEXPORT jint JNICALL Java_com_nekospeak_tts_engine_EspeakWrapper_initialize(
    JNIEnv *env, jobject thiz, jstring dataPath) {
  const char *path = (*env)->GetStringUTFChars(env, dataPath, 0);
  if (path == NULL) return -1;
  // eSpeak otherwise calls exit(1) when its data is missing. An Android library
  // must return an error to initializeSafe(), never terminate the hosting process.
  int result = espeak_Initialize(AUDIO_OUTPUT_SYNCHRONOUS, 0, path,
                                 espeakINITIALIZE_DONT_EXIT);
  (*env)->ReleaseStringUTFChars(env, dataPath, path);
  return result;
}

JNIEXPORT jstring JNICALL
Java_com_nekospeak_tts_engine_EspeakWrapper_textToPhonemes(JNIEnv *env,
                                                           jobject thiz,
                                                           jstring text,
                                                           jstring language,
                                                           jboolean tie) {
  const char *c_text = (*env)->GetStringUTFChars(env, text, 0);
  if (c_text == NULL) return NULL;
  const char *c_lang = (*env)->GetStringUTFChars(env, language, 0);
  if (c_lang == NULL) {
    (*env)->ReleaseStringUTFChars(env, text, c_text);
    return NULL;
  }

  // Preserve explicit voice identifiers (including Piper variants), then resolve
  // language tags. British English is tagged en-gb but its voice identifier is en;
  // SetVoiceByName explicitly ignores a voice's language field.
  espeak_ERROR voice_result = espeak_SetVoiceByName(c_lang);
  if (voice_result != EE_OK) {
    espeak_VOICE criteria = {0};
    criteria.languages = c_lang;
    const espeak_VOICE **matches = espeak_ListVoices(&criteria);
    if (matches != NULL && matches[0] != NULL)
      voice_result = espeak_SetVoiceByProperties(&criteria);
  }
  if (voice_result != EE_OK) {
    LOGE("Failed to set voice: %s", c_lang);
    (*env)->ReleaseStringUTFChars(env, text, c_text);
    (*env)->ReleaseStringUTFChars(env, language, c_lang);
    return (*env)->NewStringUTF(env, "");
  }

  // Convert to phonemes
  // espeak_TextToPhonemes(const void **textptr, int textmode, int phonememode)
  // textmode: espeakCHARS_UTF8 (1)
  // phonememode: espeakPHONEMES_IPA (0x02)

  const void *text_ptr = c_text;

// Buffer for accumulated phonemes
// 16KB should be sufficient for most mobile TTS paragraphs
#define MAX_PHONEME_BUFFER 16384
  char *buffer = (char *)malloc(MAX_PHONEME_BUFFER);
  if (buffer == NULL) {
    LOGE("Failed to allocate phoneme buffer");
    (*env)->ReleaseStringUTFChars(env, text, c_text);
    (*env)->ReleaseStringUTFChars(env, language, c_lang);
    return (*env)->NewStringUTF(env, "");
  }
  buffer[0] = '\0';
  size_t current_len = 0;

  while (text_ptr != NULL) {
    // Misaki uses tie='^' so diphthongs/affricates can be mapped as units.
    // Keep raw IPA as the default: Piper and Kitten have different inventories.
    int mode = espeakPHONEMES_IPA;
    if (tie) mode |= espeakPHONEMES_TIE | ('^' << 8);
    const char *phonemes =
        espeak_TextToPhonemes(&text_ptr, espeakCHARS_UTF8, mode);

    if (phonemes == NULL || strlen(phonemes) == 0)
      break;

    size_t len = strlen(phonemes);
    // Add space separator between chunks (except for first chunk)
    if (current_len > 0 && current_len + len + 2 < MAX_PHONEME_BUFFER) {
      strcat(buffer, " ");
      current_len += 1;
    }

    if (current_len + len + 1 < MAX_PHONEME_BUFFER) {
      strcat(buffer, phonemes);
      current_len += len;
    } else {
      LOGE("Phoneme buffer overflow");
      break;
    }
  }

  jstring result = (*env)->NewStringUTF(env, buffer);

  free(buffer);
  (*env)->ReleaseStringUTFChars(env, text, c_text);
  (*env)->ReleaseStringUTFChars(env, language, c_lang);
  return result;
}

// Called only under EspeakWrapper.globalLock, with AUDIO_OUTPUT_SYNCHRONOUS.
typedef struct { short *data; size_t size, cap; int failed; } ReaderPcm;
static ReaderPcm *collecting;
static int collect_reader(short *audio, int length, espeak_EVENT *events) {
  (void)events; if (!audio || length <= 0) return 0;
  ReaderPcm *p = collecting; if (!p) return 1;
  const size_t max = 22050U * 90U;
  if ((size_t)length > max - p->size) { p->failed=1; return 1; }
  size_t need=p->size+(size_t)length;
  if (need>p->cap) {
    size_t cap=need>p->cap*2 ? need : p->cap*2; if (cap>max) cap=max;
    short *buf=(short *)realloc(p->data,cap*sizeof(short));
    if(!buf){p->failed=1;return 1;} p->data=buf; p->cap=cap;
  }
  memcpy(p->data+p->size,audio,length*sizeof(short));p->size=need;return 0;
}

JNIEXPORT jshortArray JNICALL Java_com_nekospeak_tts_engine_EspeakWrapper_readerPcm(
    JNIEnv *env, jobject self, jbyteArray utf8, jstring language, jint rate) {
  (void)self; if(!utf8 || !language) return NULL;
  jsize len=(*env)->GetArrayLength(env,utf8); if(len<=0 || len>4096) return NULL;
  char text[4097]; (*env)->GetByteArrayRegion(env,utf8,0,len,(jbyte*)text);
  if((*env)->ExceptionCheck(env) || memchr(text,0,len)) return NULL; text[len]=0;
  const char *tag=(*env)->GetStringUTFChars(env,language,NULL); if(!tag) return NULL;
  espeak_VOICE criteria={0};criteria.languages=tag;
  const espeak_VOICE **matches = espeak_ListVoices(&criteria);
  espeak_ERROR selected=(matches && matches[0]) ? espeak_SetVoiceByProperties(&criteria) : EE_NOT_FOUND;
  (*env)->ReleaseStringUTFChars(env,language,tag); if(selected!=EE_OK) return NULL;
  if(espeak_SetParameter(espeakRATE,rate,0)!=EE_OK)return NULL;
  ReaderPcm pcm={0};collecting=&pcm;espeak_SetSynthCallback(collect_reader);
  espeak_ERROR res=espeak_Synth(text,len+1,0,POS_CHARACTER,0,espeakCHARS_UTF8|espeakENDPAUSE,NULL,NULL);
  collecting=NULL; jshortArray result=NULL;
  if(res==EE_OK && !pcm.failed && pcm.size>0){result=(*env)->NewShortArray(env,(jsize)pcm.size);if(result)(*env)->SetShortArrayRegion(env,result,0,(jsize)pcm.size,(jshort*)pcm.data);}
  free(pcm.data);return result;
}
