#include <android/log.h>
#include <jni.h>
#include <pthread.h>
#include <stdlib.h>
#include <string.h>
#include "mecab.h"
#include "njd.h"
#include "jpcommon.h"
#include "text2mecab.h"
#include "mecab2njd.h"
#include "njd_set_pronunciation.h"
#include "njd_set_digit.h"
#include "njd_set_accent_phrase.h"
#include "njd_set_accent_type.h"
#include "njd_set_long_vowel.h"
#include "njd_set_unvoiced_vowel.h"
#include "njd2jpcommon.h"

#define TAG "OpenJtalkJNI"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)

// Global state
static Mecab g_mecab;
static NJD g_njd;
static JPCommon g_jpcommon;
static int g_initialized = 0;
static char g_dic_path[512] = {0};

// Thread safety
static pthread_mutex_t g_init_mutex = PTHREAD_MUTEX_INITIALIZER;
static pthread_mutex_t g_call_mutex = PTHREAD_MUTEX_INITIALIZER;

JNIEXPORT jint JNICALL
Java_com_nekospeak_tts_engine_OpenJtalkWrapper_initialize(
        JNIEnv *env, jobject thiz, jstring dictionaryPath) {

    pthread_mutex_lock(&g_init_mutex);

    if (g_initialized) {
        pthread_mutex_unlock(&g_init_mutex);
        return 0; // Already initialized
    }

    const char *dic_path = (*env)->GetStringUTFChars(env, dictionaryPath, 0);
    strncpy(g_dic_path, dic_path, sizeof(g_dic_path) - 1);
    g_dic_path[sizeof(g_dic_path) - 1] = '\0';
    (*env)->ReleaseStringUTFChars(env, dictionaryPath, dic_path);

    // Initialize MeCab
    Mecab_initialize(&g_mecab);

    // Load dictionary 
    if (Mecab_load(&g_mecab, g_dic_path) != TRUE) {
        LOGE("Failed to load MeCab dictionary: %s", g_dic_path);
        pthread_mutex_unlock(&g_init_mutex);
        return -1;
    }

    // Initialize NJD
    NJD_initialize(&g_njd);

    // Initialize JPCommon
    JPCommon_initialize(&g_jpcommon);

    g_initialized = 1;
    LOGI("Open JTalk initialized successfully");

    pthread_mutex_unlock(&g_init_mutex);
    return 0;
}

/*
 * Scratch buffer for text2mecab() output. Every caller holds g_call_mutex, so one
 * process-lifetime buffer is safe and avoids per-call malloc/free.
 *
 * text2mecab() has NO output bound: it copies/converts until input end and writes
 * a terminator. The compiled UTF-8 rule table can emit 3 output bytes per input
 * byte (ASCII space -> U+3000); the ASCII rule tables reach 12x. 16x + 16 covers
 * every rule table with margin. The previous `char buff[1024]` overflowed the
 * stack at roughly 340 kana characters (600 "\u3042" needs 1801 bytes).
 */
static char *g_conv_buff = NULL;
static size_t g_conv_cap = 0;

static char *conv_buffer(size_t input_bytes) {
    size_t need = input_bytes * 16 + 16;
    if (need <= g_conv_cap) {
        return g_conv_buff;
    }
    char *grown = (char *) realloc(g_conv_buff, need);
    if (grown == NULL) {
        return NULL;
    }
    g_conv_buff = grown;
    g_conv_cap = need;
    return g_conv_buff;
}

JNIEXPORT jobjectArray JNICALL
Java_com_nekospeak_tts_engine_OpenJtalkWrapper_g2pFullcontext(
        JNIEnv *env, jobject thiz, jstring text) {

    if (!g_initialized) {
        LOGE("Open JTalk not initialized");
        return NULL;
    }

    pthread_mutex_lock(&g_call_mutex);

    const char *c_text = (*env)->GetStringUTFChars(env, text, 0);
    char *buff = conv_buffer(c_text == NULL ? 0 : strlen(c_text));
    if (c_text == NULL || buff == NULL) {
        if (c_text != NULL) (*env)->ReleaseStringUTFChars(env, text, c_text);
        pthread_mutex_unlock(&g_call_mutex);
        return NULL;
    }

    // Convert text to mecab format
    text2mecab(buff, c_text);
    (*env)->ReleaseStringUTFChars(env, text, c_text);

    // Analyze with MeCab
    Mecab_analysis(&g_mecab, buff);

    // Convert to NJD
    mecab2njd(&g_njd, Mecab_get_feature(&g_mecab), Mecab_get_size(&g_mecab));

    // Apply Japanese linguistic processing
    njd_set_pronunciation(&g_njd);
    njd_set_digit(&g_njd);
    njd_set_accent_phrase(&g_njd);
    njd_set_accent_type(&g_njd);
    njd_set_unvoiced_vowel(&g_njd);
    njd_set_long_vowel(&g_njd);

    // Convert to JPCommon labels
    njd2jpcommon(&g_jpcommon, &g_njd);
    JPCommon_make_label(&g_jpcommon);

    // Get label size and features
    int size = JPCommon_get_label_size(&g_jpcommon);
    char **features = JPCommon_get_label_feature(&g_jpcommon);

    if (size <= 0 || features == NULL) {
        JPCommon_refresh(&g_jpcommon);
        NJD_refresh(&g_njd);
        Mecab_refresh(&g_mecab);
        pthread_mutex_unlock(&g_call_mutex);
        return NULL;
    }

    // Create Java String array
    jclass stringClass = (*env)->FindClass(env, "java/lang/String");
    jobjectArray result = (*env)->NewObjectArray(env, size, stringClass, NULL);

    for (int i = 0; i < size; i++) {
        if (features[i] != NULL) {
            jstring feature = (*env)->NewStringUTF(env, features[i]);
            (*env)->SetObjectArrayElement(env, result, i, feature);
            (*env)->DeleteLocalRef(env, feature);
        }
    }

    // Clean up for next call
    JPCommon_refresh(&g_jpcommon);
    NJD_refresh(&g_njd);
    Mecab_refresh(&g_mecab);

    pthread_mutex_unlock(&g_call_mutex);
    return result;
}

/*
 * The kana for one NJD node: its PRONUNCIATION when present, otherwise its
 * READING. This mirrors upstream cutlet's `w.feature.pron or w.feature.kana`
 * (misaki/cutlet.py, Cutlet.__call__), the frontend Kokoro's `j` voices use.
 * Returns NULL for nodes with no kana (e.g. punctuation, whose field is "*").
 */
static const char *njd_node_kana(NJDNode *node) {
    const char *kana = NJDNode_get_pron(node);
    if (kana == NULL || strcmp(kana, "*") == 0) {
        kana = NJDNode_get_read(node);
    }
    if (kana == NULL || strcmp(kana, "*") == 0) {
        return NULL;
    }
    return kana;
}

/*
 * Runs the full NJD analysis pipeline and returns every node's kana reading,
 * joined by a single space.
 *
 * This is the kanji -> kana bridge. Open J Talk's own MeCab dictionary resolves
 * kanji to kana, so the caller can feed the result to the misaki cutlet port and
 * keep a single phoneme inventory for all Japanese text. Reading the NJD node
 * fields directly - rather than parsing the full-context label text - is
 * deliberate: the label's first field is the phoneme, not the kana.
 *
 * Nodes are space-separated because the cutlet port drops literal whitespace, so
 * the node boundary is the only thing that can become a word space downstream
 * (upstream cutlet would otherwise emit one run). A single node yields plain kana.
 *
 * Returns NULL when Open J Talk is not initialized or when the input produced no
 * kana; callers must treat NULL as "no reading".
 */
JNIEXPORT jstring JNICALL
Java_com_nekospeak_tts_engine_OpenJtalkWrapper_textToKanaNative(
        JNIEnv *env, jobject thiz, jstring text) {

    if (!g_initialized) {
        LOGE("textToKanaNative called before initialize()");
        return NULL;
    }

    pthread_mutex_lock(&g_call_mutex);

    const char *c_text = (*env)->GetStringUTFChars(env, text, 0);
    if (c_text == NULL) {
        pthread_mutex_unlock(&g_call_mutex);
        return NULL;
    }
    char *buff = conv_buffer(strlen(c_text));
    if (buff == NULL) {
        (*env)->ReleaseStringUTFChars(env, text, c_text);
        pthread_mutex_unlock(&g_call_mutex);
        return NULL;
    }
    text2mecab(buff, c_text);
    (*env)->ReleaseStringUTFChars(env, text, c_text);

    Mecab_analysis(&g_mecab, buff);
    mecab2njd(&g_njd, Mecab_get_feature(&g_mecab), Mecab_get_size(&g_mecab));

    njd_set_pronunciation(&g_njd);
    njd_set_digit(&g_njd);
    njd_set_accent_phrase(&g_njd);
    njd_set_accent_type(&g_njd);
    njd_set_unvoiced_vowel(&g_njd);
    njd_set_long_vowel(&g_njd);

    // Pass 1: measure kana + separators so a single allocation is exact.
    size_t total = 0;
    int kana_count = 0;
    NJDNode *node;
    for (node = g_njd.head; node != NULL; node = node->next) {
        const char *kana = njd_node_kana(node);
        if (kana != NULL) {
            total += strlen(kana);
            kana_count++;
        }
    }

    jstring result = NULL;
    if (kana_count > 0) {
        total += (size_t) (kana_count - 1); // one space between adjacent nodes
        char *out = (char *) malloc(total + 1);
        if (out != NULL) {
            out[0] = '\0';
            // Pass 2: copy, prefixing each node after the first with a space.
            int written = 0;
            for (node = g_njd.head; node != NULL; node = node->next) {
                const char *kana = njd_node_kana(node);
                if (kana != NULL) {
                    if (written > 0) {
                        strcat(out, " ");
                    }
                    strcat(out, kana);
                    written++;
                }
            }
            result = (*env)->NewStringUTF(env, out);
            free(out);
        } else {
            LOGE("textToKanaNative: out of memory for %zu bytes", total + 1);
        }
    }

    NJD_refresh(&g_njd);
    Mecab_refresh(&g_mecab);

    pthread_mutex_unlock(&g_call_mutex);
    return result;
}

JNIEXPORT jfloatArray JNICALL
Java_com_nekospeak_tts_engine_OpenJtalkWrapper_extractPitch(
        JNIEnv *env, jobject thiz, jobjectArray fullcontextLabels) {

    jsize len = (*env)->GetArrayLength(env, fullcontextLabels);
    if (len == 0) {
        return (*env)->NewFloatArray(env, 0);
    }

    // Parse full-context labels to count moras and extract pitch
    // Format: phoneme^prev-current+next=nextnext/A:accent_pos+...
    
    int mora_count = 0;
    int accent_position = -1;

    // First pass: count moras and find accent position
    for (int i = 0; i < len; i++) {
        jstring label = (*env)->GetObjectArrayElement(env, fullcontextLabels, i);
        const char *c_label = (*env)->GetStringUTFChars(env, label, 0);

        if (c_label != NULL) {
            // Look for /A: field for accent position
            const char *a_field = strstr(c_label, "/A:");
            if (a_field != NULL && accent_position < 0) {
                // Parse accent position from /A:xx+yy+zz
                int pos1, pos2, pos3;
                if (sscanf(a_field + 3, "%d+%d+%d", &pos1, &pos2, &pos3) >= 1) {
                    accent_position = pos1;
                }
            }

            // Count moras by checking for vowel phonemes
            if (strstr(c_label, "a") != NULL || strstr(c_label, "i") != NULL ||
                strstr(c_label, "u") != NULL || strstr(c_label, "e") != NULL ||
                strstr(c_label, "o") != NULL) {
                mora_count++;
            }
        }

        (*env)->ReleaseStringUTFChars(env, label, c_label);
        (*env)->DeleteLocalRef(env, label);
    }

    if (mora_count == 0) {
        mora_count = len; // Fallback to label count
    }

    // Create pitch array
    jfloatArray result = (*env)->NewFloatArray(env, mora_count);
    jfloat *pitch_values = (*env)->GetFloatArrayElements(env, result, NULL);

    // Compute pitch values per mora based on accent position
    // Japanese pitch accent: high-to-low after accent position
    for (int i = 0; i < mora_count; i++) {
        if (accent_position < 0) {
            // No accent found - flat pitch
            pitch_values[i] = 0.5f;
        } else if (i < accent_position) {
            // Before accent: rising or high
            pitch_values[i] = 0.8f;
        } else if (i == accent_position) {
            // Accent position: peak
            pitch_values[i] = 1.0f;
        } else {
            // After accent: low
            pitch_values[i] = 0.4f;
        }
    }

    (*env)->ReleaseFloatArrayElements(env, result, pitch_values, 0);
    return result;
}

JNIEXPORT void JNICALL
Java_com_nekospeak_tts_engine_OpenJtalkWrapper_cleanup(
        JNIEnv *env, jobject thiz) {

    pthread_mutex_lock(&g_init_mutex);

    if (g_initialized) {
        JPCommon_clear(&g_jpcommon);
        NJD_clear(&g_njd);
        Mecab_clear(&g_mecab);
        g_initialized = 0;
        g_dic_path[0] = '\0';
        LOGI("Open JTalk cleanup complete");
    }

    free(g_conv_buff);
    g_conv_buff = NULL;
    g_conv_cap = 0;

    pthread_mutex_unlock(&g_init_mutex);
}