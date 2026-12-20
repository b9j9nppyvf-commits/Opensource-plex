# Keep kotlinx.serialization classes
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.sonica.app.**$$serializer { *; }
-keepclassmembers class dev.sonica.app.** {
    *** Companion;
}
-keepclasseswithmembers class dev.sonica.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
