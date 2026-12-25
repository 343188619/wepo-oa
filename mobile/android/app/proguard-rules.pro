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

# 全球加速内核（gomobile / Clash）：Go 运行时通过 JNI 按名称查找 go.Seq、go.Universe、
# com.follow.clash.core.mobile.Mobile、ResultHandler、TunHandler 等类与成员，
# 任何重命名/裁剪都会在连接加速时触发 "failed to find method Seq.getRef" 并 SIGABRT 闪退。
-keep class go.** { *; }
-keep class com.follow.clash.** { *; }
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
