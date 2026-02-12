# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# Firebase Core, Auth, Firestore, Messaging
-keep class com.google.firebase.** { *; }
-keepattributes Signature
-keepattributes *Annotation*
-keep class com.google.android.gms.** { *; }

# Keep custom data classes (POJOs) used with Firestore
-keepclassmembers class com.kaderkodu.danismanlik.** { *; }
-keep public class com.kaderkodu.danismanlik.Kayit {
    public <init>();
    *;
}

# Google Play Billing
-keep class com.android.billingclient.** { *; }

# Google Mobile Ads
-keep class com.google.android.gms.ads.** { *; }

# Kotlin Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory { *; }
-keepnames class kotlinx.coroutines.flow.** { *; }
-keep class kotlinx.coroutines.** { *; }
-keepclassmembers class ** { @kotlin.coroutines.jvm.internal.DebugMetadata_main *; }
-dontwarn kotlin.coroutines.jvm.internal.DebugMetadata_main

# Jetpack Compose
-keepclassmembers class * extends androidx.compose.runtime.Composer { *; }
-keepclassmembers class * extends androidx.compose.runtime.Recomposer { *; }
-keepclassmembers class * { @androidx.compose.runtime.Composable <methods>; }
-keepclassmembers class * { @androidx.compose.runtime.Composable <fields>; }
