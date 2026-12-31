# ===== R8 保留规则 =====
# 本应用唯一依赖反射的地方是 Shizuku：ShizukuShell 通过反射调 Shizuku.newProcess，
# 并把结果强转成 java.lang.Process；binder 侧还有 moe.shizuku.server.* 接口。
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-dontwarn rikka.shizuku.**
-dontwarn moe.shizuku.**

# Shizuku 的 provider 在清单里声明，会被 AAPT 保留；这里再兜一层，防跨版本裁剪。
-keep class rikka.shizuku.ShizukuProvider { *; }

# Compose / Miuix 的运行时反射使用极少，保留注解与内部类名便于崩溃栈定位
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Shizuku 用户服务：Shizuku 按类名反射 newInstance，R8 会当成没用到的类删掉或无参构造
-keep class com.handemu.facetool.core.PullService { *; }
-keepclassmembers class com.handemu.facetool.core.PullService { <init>(); }
-keep class moe.shizuku.server.** { *; }
