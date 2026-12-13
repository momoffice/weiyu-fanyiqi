[← 维语翻译器](../README.md)　·　[模型与许可](models.md)

# 构建 Android 应用

仓库根目录就是单模块 Android 工程。应用名为「译见天山」，包名沿用 `cn.tingyi.offline`，版本号为 0.4，`versionCode` 为 4。

**只想阅读代码或检查构建时，不需要模型。** 如果要实际翻译，请先按下文准备允许使用的模型资源。没有模型时可以编译界面，但首次运行的模型初始化无法完成。

## 构建环境

| 依赖 | 工程配置 |
| --- | --- |
| JDK | 建议 JDK 17，Java 与 Kotlin 均以 17 为编译目标 |
| Android SDK | Platform 35，Build Tools 35.0.0 |
| 构建工具 | Gradle Wrapper 8.11.1，Android Gradle Plugin 8.9.2，Kotlin 2.1.20 |
| 目标设备 | Android 11 起，`arm64-v8a` 或 `x86_64` |

用 Android Studio 打开仓库根目录，或配置好 `JAVA_HOME` 和 `ANDROID_HOME` 后在根目录执行以下命令。首次构建需要获取依赖，应用运行时的离线翻译不需要联网。

**Windows PowerShell**

```powershell
.\gradlew.bat assembleDebug
```

**macOS / Linux**

```sh
./gradlew assembleDebug
```

调试包输出到 `build/outputs/apk/debug/`。使用自己的调试密钥构建时，签名与已有的正式包不同。建议在独立模拟器上测试，避免影响正在使用的安装版本。

## 准备可运行的离线版

v0.4 使用一个完整的 ZIP 格式模型归档，文件名为 `offline.tydata`。公开仓库不包含该文件。已有获准使用的 **v0.4 完整安装包** 时，可用归档工具打开 APK，将其中 `assets/offline.tydata` 原样复制到 `src/main/assets/` 下。保留归档内部结构，不要将单个模型直接放进 assets 根目录。

```text
src/main/assets/
├── checksums.json       # 仓库提供的七个文件的长度和 SHA-256
└── offline.tydata       # 本地准备，已被 Git 忽略
```

在 PowerShell 中运行以下命令可验证 v0.4 原始归档的 SHA-256。

```powershell
(Get-FileHash .\src\main\assets\offline.tydata -Algorithm SHA256).Hash
```

预期值为 `4622d8ef6bac398544a64a63a3d1e5cebe70de208b68680ef442a1becaeebb4f`。确认匹配后重新构建，安装并等待首页显示「准备就绪」。首次初始化时，应用会逐项核对[校验清单](../src/main/assets/checksums.json)再启用模型。

## 源码导读

| 想了解的功能 | 入口 |
| --- | --- |
| 申请权限、管理字幕设置、查看历史 | [MainActivity.kt](../src/main/java/cn/tingyi/MainActivity.kt) |
| 采集设备播放声、切分人声、重叠去重 | [ListenService.kt](../src/main/java/cn/tingyi/ListenService.kt) |
| 人声检测与声学特征提取 | [Speech.java](../src/main/java/cn/tingyi/Speech.java) · [Acoustic.java](../src/main/java/cn/tingyi/Acoustic.java) |
| 维文转换、分词、识别及翻译推理 | [Utterance.java](../src/main/java/cn/tingyi/Utterance.java) · [Engine.java](../src/main/java/cn/tingyi/Engine.java) |
| 悬浮窗、双语排版、分页与拖动 | [Caption.kt](../src/main/java/cn/tingyi/Caption.kt) |
| 本地偏好、临时记录和模型完整性检查 | [State.kt](../src/main/java/cn/tingyi/State.kt) |

## 验证翻译

1. 准备一段有清晰人声的本地维吾尔语音频，在支持内录的播放器中打开。
2. 开启飞行模式，从「译见天山」发起翻译并完成系统授权。
3. 播放音频，确认浮窗中维文从右向左显示，中文位于下方。
4. 暂停翻译，切换原文显示并打开历史。最小化后点雪峰图标恢复。
5. 结束翻译，检查系统共享提示消失、最近记录清空。

若没有字幕，请查看[诊断步骤](guide.md#听得到声音却没有字幕)。
