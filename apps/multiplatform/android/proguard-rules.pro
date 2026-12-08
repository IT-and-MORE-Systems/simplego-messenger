# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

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

# SimpleGo: rules for the minified release build (R8). Each rule says why it is needed.
# Libraries that ship their own rules (kotlinx.serialization, WorkManager, Compose, AndroidX,
# ExoPlayer, Coil) are not repeated here. Classes named in the manifest and in layouts are kept
# by the rules aapt generates.

# Stack traces of a release build are read with the mapping.txt kept beside the apk; line numbers
# make them readable. The source file name is not needed.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# JNI into the chat core: libapp-lib.so (common/src/commonMain/cpp/android/simplex-api.c) binds
# Java_chat_simplex_common_platform_CoreKt_* by name, so the class and its native methods keep
# their names. The C code calls back only into java.lang (Object, Long, Integer).
-keepclasseswithmembernames class chat.simplex.common.platform.CoreKt {
    native <methods>;
}

# Argon2id of the unlock and activation codes (argon2kt, no rules of its own): libargon2jni.so
# binds Argon2Jni's native methods by name and writes the field byteBuffer of ByteBufferTarget
# through JNI, so the class and that field keep their names.
-keepclasseswithmembernames class com.lambdapioneer.argon2kt.** {
    native <methods>;
}
-keep class com.lambdapioneer.argon2kt.ByteBufferTarget {
    java.nio.ByteBuffer byteBuffer;
}

# Calculator module: Unlock.isCalculator tells the calculator screens apart by the class name
# prefix "com.android.calculator2.", so the calculator's activities keep their names.
-keepnames class com.android.calculator2.** extends android.app.Activity

# WorkManager stores the class name of scheduled work in its database; the name must stay the
# same across app updates, or work scheduled by the previous version cannot be found.
-keepnames class * extends androidx.work.ListenableWorker

# BoofCV (QR code scanner and QR code images) looks up methods and constructors by name:
# GConvertImage calls ConvertImage.convert, FactoryConvolve and FactoryConvolveDown the
# horizontal, vertical and convolve methods of the convolution classes, FactoryDerivative the
# methods of GradientReduceToSingle and HessianFromGradient, SingleBandGenerator and
# GeneralizedImageOps the constructors of the image types, BoofMiscOps.copyConfig the no-arg
# constructor and setTo of a Configuration. Only these members are kept, not the whole library.
-keepclassmembers class boofcv.core.image.ConvertImage {
    public static *** convert(...);
}
-keepclassmembers class boofcv.alg.filter.convolve.ConvolveImage* {
    public static *** horizontal(...);
    public static *** vertical(...);
    public static *** convolve(...);
}
-keepclassmembers class boofcv.alg.filter.derivative.GradientReduceToSingle {
    static *** *(...);
}
-keepclassmembers class boofcv.alg.filter.derivative.HessianFromGradient {
    static *** *(...);
}
-keepclassmembers class * extends boofcv.struct.image.ImageBase {
    public <init>(...);
}
-keepclassmembers class * implements boofcv.struct.Configuration {
    public <init>();
    public void setTo(...);
}
