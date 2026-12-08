# WebView 里跑的是 JS，别让 R8 去优化我们注入的字符串常量
-keep class dev.twonest.app.web.** { *; }

# WebView 的 JS 桥靠反射调用，必须保留
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class dev.twonest.app.engine.HiddenWeb$Bridge { *; }

# 反射拿到的枚举/属性名
-keepattributes Signature
-keepattributes *Annotation*

# 可选依赖常见缺失，R8 不必因此报错
-dontwarn androidx.media3.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.checkerframework.**
