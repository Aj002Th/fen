# Ktor / ML Kit 通过反射加载实现；这些 keep 规则防止 R8 后运行时崩溃。
-keep class io.ktor.** { *; }
-dontwarn io.ktor.**
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_text_chinese.** { *; }
-dontwarn com.google.mlkit.**
-keepattributes *Annotation*, InnerClasses
-keep class kotlinx.serialization.** { *; }
-dontwarn kotlinx.serialization.**
