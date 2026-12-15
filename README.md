# 语音助手 · Lia

> 一个在 Android 手机上本地打出来的「蔚蓝档案 · 联邦学生会长」风格 AI 语音助手。
> 离线中文语音识别 + 唤醒词 + 可接任意 AI 接口 + 立绘表情差分 + 多会话 + 语音包 + 可导入人格。

> 需要自己的 **AI API Key**（任意 OpenAI 兼容接口，默认 DeepSeek）。

**完全独立**：识别用内置的 Vosk 中文小模型，不依赖任何第三方 App 的语音服务，也不需要联网即可识别。
对话内容走 DeepSeek API（在 App 设置里填自己的 Key）。

| 立绘表情差分 | 界面 |
|---|---|
| ![expressions](docs/screenshot-expressions.jpg) | ![app](docs/screenshot-app.jpg) |

---

## 功能

- **离线语音**：Vosk `vosk-model-small-cn-0.22` + `AudioRecord`，喊设定好的唤醒词（默认「会长」）即开始听，说完自动断句
- **通用 AI 接口**：任何 OpenAI 兼容接口（DeepSeek / OpenAI / OpenRouter / 智谱 / 通义 / 本地 Ollama 等），接口地址、模型、Key 都可在设置里改
- **人格导入**：把人格提示词从 txt / json 文件导入（覆盖 system prompt）
- **回忆**：点 📜 查看当前会话的全部对话
- **界面颜色**：背景 / 强调色 / 文字色可自定义（十六进制）
- **全屏立绘**：6 套表情差分（平静 / 微笑 / 害羞 / 惊讶 / 困倦 / 思考），交叉淡入
- **TTS 朗读**：可选系统合成引擎、音色，实时调音调 / 语速
- **语音包**：一个 zip（`manifest.json` + 音频），可导入替换唤醒音 / 台词原声
- **多会话**：多个对话线程，各自独立上下文，可切换 / 新建 / 删除
- **打字输入**：底部输入栏，语音不灵时也能用
- **自诊断**：运行日志写到 `Download/DSH-Go/lia-diag.txt`，长按状态条可查看

## 目录结构

```
app/
  AndroidManifest.xml
  res/            应用图标
  assets/         表情立绘、president.png、voicepack.zip、model.zip（用脚本获取）
  src/com/lia/assistant/
    MainActivity.java     界面、会话、语音流程、权限、设置
    VoskEngine.java       离线识别（唤醒词 / 静音断句 / 超时休眠）
    VoicePack.java        语音包装载与查询
    DeepSeekClient.java   DeepSeek HTTP 流式客户端
    Diag.java             运行日志（MediaStore 写入公共目录）
build.sh          手工打包脚本（aapt2 → javac → d8 → zipalign → apksigner）
fetch-deps.sh     下载 Vosk / JNA / 中文模型
```

## 构建

不需要 Gradle、不需要 Android Studio，在手机上就能打：

```bash
./fetch-deps.sh        # 下载 Vosk AAR、JNA AAR、中文模型
./build.sh             # 产出 out/语音助手.apk
```

`build.sh` 需要的 SDK 工具（可用环境变量 `SDK` 指向自己的目录）：

| 文件 | 来源 |
|---|---|
| `android.jar` | Android platform 35 |
| `tools/build-tools/aapt2` | arm64 版（[android-sdk-tools](https://github.com/lzhiyong/android-sdk-tools)） |
| `tools/build-tools/zipalign` | 同上 |
| `d8.jar` / `apksigner.jar` | Android build-tools 34 |

需要 JDK 17（`javac`、`keytool`）。首次构建会生成 `lia.keystore` 用于签名，勿提交。

## 配置

所有设置都在 App 内（右上角 ⚙）：

- **DeepSeek API Key**：只保存在本机 `SharedPreferences`
- **唤醒词**、**人设**（system prompt）
- **语音合成**：引擎 / 音色 / 音调 / 语速
- **语音包**：导入 zip；内置一份中文语音包
- **麦克风权限**：主动申请入口
- **表情差分**：可逐套指定图片

## 语音包格式

```json
{
  "name": "我的语音包",
  "clips": { "wake": "wake.wav", "sleep": "sleep.wav", "error": "err.wav" },
  "lines": [ { "text": "老师。", "file": "teacher.wav" } ]
}
```

`clips` 是事件音（唤醒 / 休眠 / 出错），`lines` 是台词原声——回答与台词完全一致时播放原声，否则用 TTS。

## 许可

- 代码：GPL-3.0（见 [LICENSE](LICENSE)）
- Vosk / vosk-model-small-cn-0.22：Apache-2.0
- 立绘、台词原声等素材版权归 © NEXON Games / Yostar 所有，素材来源 [基沃托斯古书馆](https://kivo.wiki/)。仅供学习交流，请勿商用。
