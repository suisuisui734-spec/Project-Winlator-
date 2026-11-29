# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in C:\tools\adt-bundle-windows-x86_64-20131030\sdk/tools/proguard/proguard-android.txt
# You can edit the include path and order by changing the proguardFiles
# directive in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Add any project specific keep options here:

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

#-dontobfuscate

# Keep app runtime classes whose names may be discovered by Wine/Box64 or JNI.
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep,allowoptimization class com.winlator.cmod.** { *; }
-keepclassmembers class * { native <methods>; }
-keep class com.google.gson.reflect.TypeToken { *; }
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn com.kohlschutter.junixsocket.**
