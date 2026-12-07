# WebView 里跑的是 JS，别让 R8 去优化我们注入的字符串常量
-keep class dev.twonest.app.web.** { *; }
