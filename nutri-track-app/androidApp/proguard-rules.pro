# R8 rules of the release build. Libraries that bring their own are not repeated here: zxing-cpp, Ktor,
# kotlinx.serialization, WorkManager, CameraX, OkHttp. SQLDelight needs none (generated code, no reflection).

# The code is public, and a crash report the user sends must be readable without a mapping file: R8 removes and
# optimizes, but renames nothing.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# libsodium (coach features) is called through JNA: native code finds JNA's classes and fields by name, and JNA reads
# the interface of the bindings (JnaLibsodiumInterface) and its structures by reflection.
-keep class com.sun.jna.** { *; }
-keep class com.ionspin.kotlin.crypto.** { *; }
-keepclassmembers class * extends com.sun.jna.Structure { *; }
# JNA's desktop part, never used on Android.
-dontwarn java.awt.**

# Ktor names the logger it does not have here.
-dontwarn org.slf4j.**

# No debug logging of any library in a release.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
