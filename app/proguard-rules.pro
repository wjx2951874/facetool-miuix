# Miuix / Compose 反射调用（Shizuku.newProcess 走反射）不需要额外规则；
# 这里只做保险，避免 R8 把 Shizuku 的 binder 包装类裁掉。
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
