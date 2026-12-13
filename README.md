<h1 align="center">
  <img src="docs/images/cover.svg" width="100%" alt="维语翻译器 · 译见天山，Android 离线识别与维汉双语字幕">
</h1>

<p align="center">
  <strong>Android 11+</strong> &nbsp;·&nbsp; <strong>v0.4</strong> &nbsp;·&nbsp; <strong>维吾尔语 → 简体中文</strong>
</p>

**译见天山**是一款在 Android 手机上运行的离线维语翻译器。用习惯的播放器打开维吾尔语音频或视频，字幕就能浮在播放界面上。上方是识别出的维吾尔语原文，下方是简体中文译文。遇到没听清的句子，点开「历史」就能回看。

<p align="center">
  <a href="docs/guide.md"><strong>使用指南</strong></a> ·
  <a href="docs/guide.md#听得到声音却没有字幕">常见问题</a> ·
  <a href="docs/build.md">源码构建</a> ·
  <a href="docs/models.md">模型许可</a>
</p>

<p align="center">
  <a href="docs/images/home.png"><img src="docs/images/home.png" width="31%" alt="译见天山首页，模型就绪后可以开启实时翻译"></a>&nbsp;
  <a href="docs/images/subtitles.png"><img src="docs/images/subtitles.png" width="31%" alt="外部播放器上方的维汉双语悬浮字幕和暂停键"></a>&nbsp;
  <a href="docs/images/settings.png"><img src="docs/images/settings.png" width="31%" alt="字幕设置，可开关维吾尔语原文并调整字号、颜色和背景"></a>
</p>

<p align="center"><sub>Android 15 模拟器实测　·　左为首页，中为外部测试播放器上的悬浮字幕，右为显示设置。点击图片可查看原图。</sub></p>

> **获取说明**　仓库公开 v0.4 应用源码和使用文档。语音识别模型的再分发授权尚未确认，当前没有公开的完整 APK 或模型包。GitHub 的「Download ZIP」下载的是源码。

## 适合怎样使用

| 使用场景 | 操作方法 |
| --- | --- |
| **练听力** | 先听一遍，再对照右起的维文和下方的中文。需要细看时，暂停翻译会保留当前字幕。 |
| **看视频** | 拖动字幕避开画面重点，或点「隐藏原文」只看中文。字幕挡住操作时，可将它收成悬浮球。 |
| **回看漏听的句子** | 点字幕，再点「历史」，查看本次最近 30 条记录。结束翻译后自动清空。 |
| **离线学习** | 完整版首次打开时在本机准备模型。准备就绪后，播放本地文件即可在飞行模式下练习。 |

## 第一次使用

1. **准备模型**　已有完整安装包的用户安装后打开「译见天山」，等待首页显示「准备就绪」。
2. **开启字幕**　点「开启实时翻译」，允许悬浮窗和录音，按 Android 提示确认共享。建议允许通知，以便在锁定字幕后恢复操作。
3. **播放听力**　切到允许采集播放音频的应用，开始播放维吾尔语内容。识别和翻译按短片段进行，字幕会稍晚于声音出现。
4. **结束翻译**　点悬浮窗右上角的关闭按钮，或从通知栏结束。只想临时收起字幕时，点最小化即可。

[查看图解与常见问题 →](docs/guide.md)

## 隐私与限制

- **声音留在手机上。** v0.4 未声明联网权限，只采集获准的设备播放声，不启用麦克风，不保存录音，也不读取屏幕画面。可查看[权限清单](src/main/AndroidManifest.xml)和[音频采集实现](src/main/java/cn/tingyi/ListenService.kt)。
- **播放器决定能否内录。** 若源应用禁止音频采集，悬浮窗仍可能显示，但不会生成字幕。详见 [Android 播放音频采集说明](https://developer.android.com/media/platform/av-capture)。
- **译文用于辅助理解。** 连续讲话、口音、背景音乐和断句都可能造成漏识别或误译。截图展示的是模型实际输出。已在 Android 15 x86_64 模拟器上验证跨应用播放和离线字幕，具体真机、播放器和长时间运行效果仍需测试。

## 从声音到字幕

音频先由 [Silero VAD](https://github.com/snakers4/silero-vad) 检测人声，再交给 [Uyghur ASR](https://github.com/bilbil0903/uyghur-asr) 识别。应用把识别结果转换为阿拉伯字母维文，用同一份原文显示字幕并交给 [NLLB-200](https://huggingface.co/facebook/nllb-200-distilled-600M) 翻译。模型通过 ONNX Runtime 在设备上运行。

[查看 Android 源码](src/main/java/cn/tingyi)　·　[构建环境和模型准备](docs/build.md)　·　[第三方组件与使用范围](docs/models.md)
