# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.example.ytgeminicontrol.data.gemini.**$$serializer { *; }
-keepclassmembers class com.example.ytgeminicontrol.data.gemini.** {
    *** Companion;
}
-keepclasseswithmembers class com.example.ytgeminicontrol.data.gemini.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.example.ytgeminicontrol.domain.parser.**$$serializer { *; }
-keepclassmembers class com.example.ytgeminicontrol.domain.parser.** {
    *** Companion;
}
-keepclasseswithmembers class com.example.ytgeminicontrol.domain.parser.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.example.ytgeminicontrol.ml.**$$serializer { *; }
-keepclassmembers class com.example.ytgeminicontrol.ml.** {
    *** Companion;
}
-keepclasseswithmembers class com.example.ytgeminicontrol.ml.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# ONNX Runtime JNI
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# Retrofit / OkHttp
-dontwarn retrofit2.**
-dontwarn okhttp3.**
-dontwarn okio.**
