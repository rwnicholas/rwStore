# Keep Kotlinx Serialization generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.rwstore.app.data.model.**$$serializer { *; }
-keepclassmembers class com.rwstore.app.data.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.rwstore.app.data.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
