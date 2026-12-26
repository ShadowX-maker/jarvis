# Keep Gson / OkHttp / Vosk / JNA / AndroidX Security / Compose / Coroutines intact for R8 release builds.
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod
-keepclassmembers class com.google.gson.** { *; }
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { public *; }
-keep class org.vosk.** { *; }
-keep class kotlinx.coroutines.** { *; }
-keep class androidx.security.crypto.** { *; }
-keep class com.google.crypto.tink.** { *; }

-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Keep serialized data models intact
-keepclassmembers class com.jarvis.assistant.data.JarvisMemoryStore$NoteEntry { *; }
-keepclassmembers class com.jarvis.assistant.data.JarvisReminderStore$ReminderEntry { *; }
-keepclassmembers class com.jarvis.assistant.data.TranscriptBuffer$TranscriptEntry { *; }
-keepclassmembers class com.jarvis.assistant.documents.** { *; }
-keepclassmembers class com.jarvis.assistant.security.data.local.** { *; }
-keepclassmembers class com.jarvis.assistant.agents.** { *; }

# Strip verbose/debug/info logs in release builds to avoid leaking runtime telemetry
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
