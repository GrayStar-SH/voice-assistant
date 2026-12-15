# Voice Assistant · Lia

[中文](README.md) | **English** | [日本語](README.ja.md)

> An AI voice assistant for Android in the style of *Blue Archive*'s Federal Student Council President.
> Offline Chinese speech recognition + wake word + any AI provider + expression sprites + multiple chats + voice packs + importable persona.

> You need your own **AI API key** (any OpenAI-compatible endpoint; DeepSeek by default). Speech recognition is fully offline — only the chat needs network.

| UI (mockup) | Expression sprites |
|---|---|
| ![ui](docs/screenshot-ui.jpg) | ![expressions](docs/screenshot-expressions.jpg) |

---

## Features

- **Offline speech**: Vosk `vosk-model-small-cn-0.22` + `AudioRecord`; say the wake word (default 「会长」) and it starts listening, auto-stops on silence
- **Any AI provider**: any OpenAI-compatible endpoint (DeepSeek / OpenAI / OpenRouter / Zhipu / Qwen / local Ollama); base URL, model and key are configurable
- **UI languages**: follows the system language on first run (falls back to English), switchable in settings; English / 简体中文 / 日本語 built in, plus 16 more selectable (UI falls back to English, AI reply and TTS follow the choice)
- **Persona import**: load a persona (system prompt) from a txt/json file
- **Fullscreen portrait**: 6 expression sprites with cross-fade
- **TTS**: pick the system engine and voice, adjust pitch/rate live
- **Voice packs**: zip with `manifest.json` + audio; replaces wake clip / spoken lines
- **Multiple chats**: independent threads, switch / create / delete
- **Memory**: 📜 shows the whole conversation of the current thread
- **UI colors**: background / accent / text configurable
- **Type input**: bottom input bar as a fallback
- **Self-diagnostics**: log written to `Download/DSH-Go/lia-diag.txt`; the 🐞 button opens an in-app log viewer (auto-refresh, copy)

## Layout

```
app/
  AndroidManifest.xml
  res/            app icon
  assets/         expression sprites, president.png, voicepack.zip, model.zip (fetched)
  src/com/lia/assistant/
    MainActivity.java     UI, sessions, voice flow, permissions, settings
    VoskEngine.java       offline recognition (wake word / silence endpoint / idle sleep)
    AiClient.java         generic OpenAI-compatible streaming client
    VoicePack.java        voice pack loader
    Diag.java             log to shared storage
build.sh          manual APK build (aapt2 → javac → d8 → zipalign → apksigner)
fetch-deps.sh     downloads Vosk / JNA / Chinese model
```

## Build

No Gradle, no Android Studio — build on the phone:

```bash
./fetch-deps.sh        # Vosk AAR, JNA AAR, Chinese model
./build.sh             # produces out/语音助手.apk
```

`build.sh` needs these SDK tools (override with env var `SDK`):

| File | Source |
|---|---|
| `android.jar` | Android platform 35 |
| `tools/build-tools/aapt2` | arm64 build ([android-sdk-tools](https://github.com/lzhiyong/android-sdk-tools)) |
| `tools/build-tools/zipalign` | same |
| `d8.jar` / `apksigner.jar` | Android build-tools 34 |

Requires JDK 17. The first build generates `lia.keystore`; do not commit it.

## Configuration

Everything lives in-app (gear icon, top-right):

- **AI endpoint**: API key, base URL, model (presets for DeepSeek / OpenAI / OpenRouter / Zhipu / Qwen / local)
- **Persona**: system prompt, importable from a file
- **Wake word**
- **TTS**: engine / voice / pitch / rate
- **Voice pack**: import a zip; a Chinese pack is bundled
- **Microphone permission**: explicit request button
- **Expression sprites**: assign an image per expression
- **UI colors**: background / accent / text

## Voice pack format

```json
{
  "name": "My voice pack",
  "clips": { "wake": "wake.wav", "sleep": "sleep.wav", "error": "err.wav" },
  "lines": [ { "text": "老师。", "file": "teacher.wav" } ]
}
```

`clips` are event sounds (wake / sleep / error); `lines` are exact-match spoken lines — if the reply matches verbatim the original audio plays, otherwise TTS.

## License

- Code: GPL-3.0 (see [LICENSE](LICENSE))
- Vosk / vosk-model-small-cn-0.22: Apache-2.0
- Artwork and voice lines © NEXON Games / Yostar; assets from [Kivotos Library](https://kivo.wiki/). For study and personal use only, not for commercial use.
