# Ktor CIO 通过 ServiceLoader / 反射组装 engine，保守保留整个 Ktor 栈。
-keep class io.ktor.** { *; }
-dontwarn io.ktor.**

# ML Kit 的 recognizer 由内部工厂加载；保留公开入口和实现包，避免 R8 误删。
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_text_chinese.** { *; }
-dontwarn com.google.mlkit.**

# kotlinx.serialization 运行时会被 JSON 解析路径使用。
-keepattributes *Annotation*, InnerClasses
-keep class kotlinx.serialization.** { *; }
-dontwarn kotlinx.serialization.**
