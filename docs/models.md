[← 维语翻译器](../README.md)　·　[构建说明](build.md)

# 模型与第三方组件

「译见天山」在手机上完成语音检测、识别、文字转换和中文翻译。下表说明 v0.4 所用组件的来源，以及应用如何使用它们。

| 环节 | 来源 | 在应用中的用途 |
| --- | --- | --- |
| 人声检测 | [Silero VAD](https://github.com/snakers4/silero-vad) · [MIT](https://github.com/snakers4/silero-vad/blob/master/LICENSE) | 从播放音频中检测人声，结合静音长度切分片段。 |
| 维吾尔语识别 | [bilbil0903/uyghur-asr](https://github.com/bilbil0903/uyghur-asr) | 将预训练权重转换为 ONNX，输入 128 维梅尔频谱，得到拉丁字母维文。 |
| 维文书写转换 | [Uyghur Multi-Script Converter](https://github.com/neouyghur/Uyghur-Multi-Script-Converter) | 参考书写转换规则，用 [Utterance.java](../src/main/java/cn/tingyi/Utterance.java) 将识别结果转换为阿拉伯字母维文。 |
| 简体中文翻译 | [Meta NLLB-200 distilled 600M](https://huggingface.co/facebook/nllb-200-distilled-600M) · [Xenova 量化版本](https://huggingface.co/Xenova/nllb-200-distilled-600M) | 使用 `uig_Arab` → `zho_Hans`，筛选维文输入分词合并规则，精简并重映射中文解码词表。 |
| 端侧推理 | [ONNX Runtime Android 1.22.0](https://github.com/microsoft/onnxruntime/tree/v1.22.0) · [MIT](https://github.com/microsoft/onnxruntime/blob/v1.22.0/LICENSE) | 在设备上执行语音检测、语音识别和翻译。 |
| 应用构建 | [Gradle 8.11.1](https://github.com/gradle/gradle/tree/v8.11.1) · [许可说明](https://github.com/gradle/gradle/blob/v8.11.1/LICENSE) | 仓库附带 Gradle Wrapper，依赖版本见 [build.gradle](../build.gradle)。 |

## 使用范围

- **语音识别权重**　上游项目列出了预训练模型，但尚未确认其公开再分发授权。因此本仓库公开应用代码和校验清单，不提供权重、模型归档或含权重的 APK 下载。
- **机器翻译模型**　NLLB-200 及对应量化版标注为 [CC BY-NC 4.0](https://creativecommons.org/licenses/by-nc/4.0/)。v0.4 是面向非商业学习和研究的测试版本。原模型面向机器翻译研究，短语音片段的译文可能缺上下文，请结合原声判断。
- **组件许可**　各组件的许可分别适用于对应内容。公开源码不代表获得上游模型的再分发权。

首页中的播放截图来自独立测试播放器，试听使用 [Uyghur ASR 测试音频](https://github.com/bilbil0903/uyghur-asr/tree/master/test_audio)。公开仓库未打包测试音频或播放器。
