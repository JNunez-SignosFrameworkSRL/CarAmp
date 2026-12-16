-keepattributes LineNumberTable,SourceFile
-renamesourcefileattribute SourceFile

# BigCar: NewPipeExtractor (YouTube) - parses JSON by reflection and runs the YouTube player JS
# through Rhino; keep both intact in minified builds.
-keep class org.schabi.newpipe.extractor.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.**
-dontwarn java.beans.**
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**
-dontwarn com.google.re2j.**

# BigCar: type-safe navigation routes (@Serializable *ViewRoute objects) and other @Serializable
# classes are looked up by reflection at runtime; without these the release build crashes on start
# with "Serializer for class '...' is not found".
-keepattributes *Annotation*, InnerClasses, Signature
-keep @kotlinx.serialization.Serializable class com.junior0310.caramp.** { *; }
-keep class com.junior0310.caramp.**$$serializer { *; }
-keepclassmembers class com.junior0310.caramp.** {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
