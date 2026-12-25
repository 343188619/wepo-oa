# 维科办公 Android —— 混淆规则
-keepattributes Signature
-keepattributes *Annotation*
-keepattributes InnerClasses
-dontwarn okhttp3.**
-dontwarn okio.**
# 正式版移除调试日志调用，减少无谓字符串拼接与 I/O，同时避免日志泄露内部信息
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
}
-dontwarn com.google.errorprone.annotations.**
-dontwarn com.google.crypto.tink.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

-keepclasseswithmembernames class * {
    native <methods>;
}

# 领域模型与导航路由（类型安全路由依赖 kotlinx.serialization）
-keep class org.wepo2021.office.core.model.** { *; }
-keep class org.wepo2021.office.navigation.**Route { *; }
-keep,includedescriptorclasses class org.wepo2021.office.**$$serializer { *; }
-keepclassmembers class org.wepo2021.office.** {
    *** Companion;
}
-keepclasseswithmembers class org.wepo2021.office.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# 反射用到的 Compose 组件描述符
-keepclassmembers class * {
    @androidx.compose.runtime.Composable <methods>;
}
