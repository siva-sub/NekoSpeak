# ProGuard rules for NekoSpeak TTS

# Room instantiates the WorkManager-generated class via reflection at process startup.
# Its name alone is insufficient: the no-argument constructor must also survive R8.
-keep class androidx.work.impl.WorkDatabase_Impl { public <init>(); }

# Keep ONNX Runtime
-keep class ai.onnxruntime.** { *; }
-keepclassmembers class ai.onnxruntime.** { *; }

# Keep Kotlin coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}

# ML Kit discovers these manifest registrars by reflection. R8 must keep their constructors.
-keep class * implements com.google.firebase.components.ComponentRegistrar { public <init>(); }

# Keep native methods
-keepclasseswithmembernames class * {
    native <methods>;
}

# Keep JNI Wrapper (Critical for native function lookup)
# Keep ALL Engine components (Piper, Misaki, Kokoro, Espeak, Common)
-keep class com.nekospeak.tts.engine.** { *; }

# Keep ALL Data models (Gson, Repo, etc)
-keep class com.nekospeak.tts.data.** { *; }

# Keep Material3 to prevent NoSuchMethodError in Release builds
-keep class androidx.compose.material3.** { *; }
-keep interface androidx.compose.material3.** { *; }
-dontwarn androidx.compose.material3.**

# Gson Specific Rules (CRITICAL for TypeToken)
-keepattributes Signature
-keepattributes *Annotation*
-keep class sun.misc.Unsafe { *; }
-keep class com.google.gson.stream.** { *; }
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken

# Phonon streams frames back into this Kotlin interface through JNI.
-keep class com.nekospeak.tts.engine.phonon.PhononEngine { native <methods>; }
-keepclassmembers class * implements com.nekospeak.tts.engine.TtsAudioSink { boolean onAudioAvailable(float[]); }
