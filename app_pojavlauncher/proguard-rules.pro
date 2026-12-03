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

# We use Reflection on the builder to avoid creating too many objects
 -keep class net.objecthunter.exp4j.ExpressionBuilder**
 -keepclassmembers class net.objecthunter.exp4j.ExpressionBuilder** {
    *;
 }
# Option screens
 -keep class net.kdt.pojavlaunch.prefs.screens** {*;}



# ---- AtlantWorld Mobile R8 keep rules ----
# This launcher reaches a lot of code by name from JNI and by reflection
# (the java.awt emulation, LWJGL, the bridge, JSON models). Renaming any of it
# crashes the game, so we keep those namespaces and only shrink/obfuscate the
# bundled third-party libraries. Enabled only on the proguard build variant.

# Keep everything the native side and bridges look up by name.
-keep class net.kdt.pojavlaunch.** { *; }
-keep class org.lwjgl.** { *; }
-keep class net.java.** { *; }
-keep class java.awt.** { *; }
-keep class javax.** { *; }
-keep class com.oracle.** { *; }
-keep class sun.** { *; }
-keep class org.recompile.** { *; }
-keep class fr.spse.** { *; }
-keep class com.kdt.** { *; }
-keep class org.jackhuang.** { *; }

# Any class that declares native methods, and the native methods themselves.
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# Enums are often resolved by valueOf()/values() reflectively.
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# JSON models (Gson/Jackson) are mapped by field name; keep fields.
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.Expose <fields>;
}

# Parcelables and Serializables.
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
-keepnames class * implements java.io.Serializable
-keepclassmembers class * implements java.io.Serializable { *; }

# Keep annotations, signatures and line numbers (readable crash reports).
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

# Quiet notes about optional/missing platform classes referenced by libraries.
-dontwarn java.awt.**
-dontwarn javax.**
-dontwarn sun.**
