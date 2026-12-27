# Keep Gson / OkHttp / Vosk / JNA / AndroidX Security / Compose / Coroutines intact for R8 release builds.
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod, Exceptions
-keepclassmembers class com.google.gson.** { *; }
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken { *; }
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { public *; }
-keep class org.vosk.** { *; }
-keep class kotlinx.coroutines.** { *; }
-keep class androidx.security.crypto.** { *; }
-keep class com.google.crypto.tink.** { *; }
-keep class okhttp3.** { *; }
-keep class okio.** { *; }

# Suppress R8 missing-class errors for optional JVM / desktop classes referenced by JNA, Tink, OkHttp, and Vosk
-ignorewarnings
-dontwarn **
-dontwarn okio.**
-dontwarn okhttp3.**
-dontwarn javax.annotation.**
-dontwarn javax.xml.**
-dontwarn javax.swing.**
-dontwarn javax.lang.**
-dontwarn java.awt.**
-dontwarn java.beans.**
-dontwarn java.lang.management.**
-dontwarn java.nio.file.**
-dontwarn sun.misc.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn com.google.j2objc.annotations.**
-dontwarn com.google.auto.value.**
-dontwarn com.google.android.gms.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn org.slf4j.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn com.sun.jna.**

# Keep all serialized data models & SQLite/Gson entities intact so field names never rename under R8
-keep class com.jarvis.assistant.data.** { *; }
-keep class com.jarvis.assistant.documents.** { *; }
-keep class com.jarvis.assistant.security.data.local.** { *; }
-keep class com.jarvis.assistant.context.data.local.** { *; }
-keep class com.jarvis.assistant.core.governor.registry.** { *; }
-keep class com.jarvis.assistant.agents.** { *; }
-keep class com.jarvis.assistant.rides.** { *; }
-keep class com.jarvis.assistant.files.** { *; }
-keep class com.jarvis.assistant.google_workspace.** { *; }
-keep class com.jarvis.assistant.ui.theme.FridayThemeId { *; }

# Keep enum values intact for valueOf() lookups
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Strip verbose/debug/info logs in release builds to avoid leaking runtime telemetry
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
