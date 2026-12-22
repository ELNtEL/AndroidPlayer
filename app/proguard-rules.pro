# youtubedl-android ships no rules of its own. Without these, downloads work in debug builds and
# crash in release builds, because R8 removes code that is only reached by reflection.
-keep class com.yausername.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keep class org.apache.commons.compress.archivers.zip.** { *; }
-keepattributes Signature,*Annotation*,InnerClasses,EnclosingMethod

# Optional parts of those libraries that don't exist on Android.
-dontwarn com.fasterxml.jackson.databind.ext.**
-dontwarn org.apache.commons.compress.**
-dontwarn org.tukaani.xz.**
-dontwarn org.brotli.dec.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.objectweb.asm.**
-dontwarn java.beans.**
