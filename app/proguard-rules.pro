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
