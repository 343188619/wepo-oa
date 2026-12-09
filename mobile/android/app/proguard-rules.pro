-keepattributes *Annotation*, InnerClasses
-dontwarn kotlinx.serialization.**
-keepclassmembers class com.wepo.oa.data.** {
    *** Companion;
}
-keepclasseswithmembers class com.wepo.oa.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-dontwarn okhttp3.**
-dontwarn okio.**

# mihomo gomobile 绑定
-keep class com.follow.clash.core.** { *; }
-keep class go.** { *; }
-keepclassmembers class * {
    native <methods>;
}
-dontwarn go.**

