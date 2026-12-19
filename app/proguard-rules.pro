# R8 rules for the release build (isMinifyEnabled = true in app/build.gradle.kts).
#
# The rules are grouped by what they protect:
#   1. Global switches
#   2. Code that extensions load from the app at run time
#   3. Code that the app reaches through reflection or JNI
#   4. Logging, which is removed from release builds

# ── 1. Global switches ───────────────────────────────────────────────────────

# Class and member names are not changed. Extensions, the Discord SDK and
# libtorrent4J look classes and methods up by name, and crash reports stay
# readable without a mapping file.
-dontobfuscate
# Optimisation stays on: it removes the log calls of section 4 and most of the
# code the app never calls.

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# ── 2. Code that extensions load from the app ───────────────────────────────

# Extension APKs are loaded with ChildFirstPathClassLoader. The packages that
# the class loader treats as "parent first" (see ChildFirstPathClassLoader.kt)
# and the app's own source API are always taken from the app, so an extension
# only works when every class it was compiled against is still there. These
# packages are therefore kept whole: R8 may not remove a class or a method
# just because the app itself never calls it.
-keep class eu.kanade.** { *; }
-keep class tachiyomi.** { *; }
-keep class mihon.** { *; }
-dontwarn eu.kanade.tachiyomi.**
-dontwarn tachiyomi.**
-dontwarn mihon.**
-keep class kotlin.** { *; }
-keep class kotlinx.** { *; }
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-keep class org.jsoup.** { *; }
-keep class uy.kohesive.injekt.** { *; }

# The libraries below are not imported by the app itself; they are part of the
# build because extensions call them. The screen with the settings of an
# extension is built with androidx.preference. RxJava 1 uses the package "rx".
-keep class androidx.preference.** { *; }
-keep class rx.** { *; }
-keep class retrofit2.** { *; }
-keep class com.google.gson.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.jsoup.**
-dontwarn javax.annotation.**

# ── 3. Code that the app reaches through reflection ──────────────────────────

# Injekt (dependency injection): every call such as Injekt.get<Context>() or
# Injekt.addSingleton(fullType<Json>(), ...) makes the compiler create a small
# class whose generic signature ("extends FullTypeReference<Context>") is read
# at run time. R8 must keep these classes apart. When it merges two of them
# into one, the signature is lost and Injekt stops at start-up with
# "TypeReference constructed without actual type information".
-keep class * extends uy.kohesive.injekt.api.FullTypeReference { *; }

# libtorrent4J: the native library calls the classes of org.libtorrent4j.swig
# and reports its callbacks through classes it looks up by name.
-keep class org.libtorrent4j.** { *; }
-dontwarn org.libtorrent4j.**

# Discord Rich Presence: DiscordNative is called from app/src/main/cpp/discord_jni.cpp
# under its JNI name. The Social SDK is loaded by name when
# app/libs/discord_partner_sdk.aar is part of the build.
-keep class com.blissless.tensei.discord.DiscordNative { *; }
-keep class com.discord.** { *; }

# kotlinx.serialization looks the serializer of a @Serializable class up by name
# (Classname$$serializer and Companion.serializer()) when a type is only known
# at run time, for example inside List<...> or Map<...>.
-keep,includedescriptorclasses class com.blissless.tensei.**$$serializer { *; }
-keepclassmembers class com.blissless.tensei.** {
    *** Companion;
}
-keepclasseswithmembers class com.blissless.tensei.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-dontnote kotlinx.serialization.AnnotationsKt

# Widgets and background work: WorkManager creates the workers by name, Glance
# reads the widget classes, and the repository interface of Retrofit is read
# from its annotations.
-keep class com.blissless.tensei.widget.** { *; }
-keep class * extends androidx.work.ListenableWorker { *; }
-keep class * extends androidx.glance.appwidget.GlanceAppWidget { *; }
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}

# Kotlin coroutines keep their volatile fields and the names of the service
# entry points.
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-keepclassmembers class kotlin.coroutines.SafeContinuation {
    volatile <fields>;
}
-dontwarn java.lang.instrument.**
-dontwarn sun.misc.**
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
-dontwarn kotlin.Unit

# Media3 and Coil bring their own rules; the app needs no extra ones.
-dontwarn androidx.media3.**
-dontwarn coil.**

# ── 4. Logging ───────────────────────────────────────────────────────────────

# Release builds contain no verbose, debug, info and warning log calls: R8
# removes the call together with the text it would print, also inside the
# libraries. Errors (Log.e, Log.wtf) and stack traces stay, so that a failure
# can still be read with "adb logcat". Debug builds keep every log call.
-assumenosideeffects class android.util.Log {
    public static int v(java.lang.String, java.lang.String);
    public static int v(java.lang.String, java.lang.String, java.lang.Throwable);
    public static int d(java.lang.String, java.lang.String);
    public static int d(java.lang.String, java.lang.String, java.lang.Throwable);
    public static int i(java.lang.String, java.lang.String);
    public static int i(java.lang.String, java.lang.String, java.lang.Throwable);
    public static int w(java.lang.String, java.lang.String);
    public static int w(java.lang.String, java.lang.String, java.lang.Throwable);
}
-assumenosideeffects class java.io.PrintStream {
    public void print(...);
    public void println(...);
}
