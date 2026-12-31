# FaceTool · Demu表盘Plus

一个 **Miuix（HyperOS 设计规范）风格**的小米表盘提取工具。

| 项 | 值 |
|---|---|
| 中文名 | Demu表盘Plus |
| 英文名 | FaceTool |
| 包名 | `com.handemu.facetool`（由 `facetool.handemu.com` 反写） |
| 站点 | https://facetool.handemu.com |
| 签名 | `CN=FaceTool, O=handemu`，4096-bit RSA，PKCS12，有效期至 2056 |
| 工具链 | AGP 9.4.1 · Kotlin 2.4.20 · Miuix 0.9.4 · JDK 21 |


界面全部使用 [Miuix](https://github.com/miuix-kotlin-multiplatform/miuix) 组件（`Scaffold` / `TopAppBar(largeTitle)` / `Card` / `Button` / `SwitchPreference` / `RadioButtonPreference` / `ArrowPreference`），没有自绘控件的“科技感”外壳，也没有加群、收款码、社区引流这类东西——只保留核心链路。

## 它做什么

小米运动健康把下载过的表盘缓存在外部专属目录里：

```
/sdcard/Android/data/com.mi.health/files/WatchFace/<随机名>/resource.bin
```

本工具把里面的 `resource` / `resource.bin` 取出来，重命名为 `<随机名>.bin` 放到 `/sdcard/A 表盘工具/`，然后通过系统 `SEND` 分享给 **AstroBox** 或 **表盘自定义工具** 完成安装。

**它自己不装表，也不解析 `.bin` 格式。** 真正的安装动作由第三方安装器完成。

## 三种模式

| 模式 | 身份 | 能读 `Android/data/<别的应用>` | 前置条件 |
|---|---|---|---|
| 普通模式 | 应用自身 uid | ❌ | 无，只能手动导入 `.bin` |
| Shizuku 模式 | shell（uid 2000） | ✅ | 装 Shizuku，用无线调试启动并授权 |
| Root 模式 | root（uid 0） | ✅ | Magisk / KernelSU |

Shizuku 与 Root 执行的是**同一条命令**；Root 只是更稳、不依赖 Shizuku 服务存活。

关键点在于 Android 11 起的分区存储规则：`Android/data` 对**应用**封闭，但 **shell / adb 被豁免**。所以不需要 root，一个 Shizuku 就能把缓存读出来。

## 用法

1. 在小米运动健康里下载或打开目标表盘（缓存必须已生成）；
2. 打开本工具 → 设置里选 Shizuku 或 Root 模式并授权；
3. 点「开始提取」；
4. 列表里点右侧分享按钮，发给安装器。

「自动监听」打开后每 3 秒检查一次缓存指纹（文件数 + 目录占用量），有新表盘自动提取。

## 构建

需要 JDK 21 与 Android SDK（`compileSdk 37`）。

```bash
./gradlew assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

也可以直接推上 GitHub 由 Actions 编译，见 `.github/workflows/android.yml`。

> 工具链说明：AGP 9.4.1 + Kotlin 2.4.20 + Miuix 0.9.4。
> AGP 必须 ≥ 9.1（Miuix 传递依赖的 Compose 版本在 POM 里声明了这个下限），
> 且 AGP 9 内置的 D8 才会把 Java 21 的 `SwitchBootstraps.typeSwitch` 正确脱糖，
> 否则 Miuix 的 `invokedynamic` 会原样进 dex，真机一触摸就 `BootstrapMethodError`。

## 边界

这条链依赖小米运动健康的目录布局与文件名，任一环节变动（改存内部存储、换目录名、收掉 shell 豁免）都会让提取失效。要做长期可靠的方案，正路是自己解析 `.bin` 格式，例如 `m0tral/UnpackMiColorFace`、`ooflet/Mi-Create`。

绕开官方付费属于灰区，仅供个人研究，别拿去发布。

## 致谢

- [Miuix](https://github.com/miuix-kotlin-multiplatform/miuix) —— HyperOS 风格 Compose 组件库
- [Shizuku](https://github.com/RikkaApps/Shizuku) —— 免 root 提权执行 shell
