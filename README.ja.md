# 音声アシスタント · Lia

[中文](README.md) | [English](README.en.md) | **日本語**

> Android 上で作った『ブルーアーカイブ』連邦生徒会長風の AI 音声アシスタント。
> オフライン中国語音声認識 + ウェイクワード + 任意の AI 接続 + 立ち絵差分 + 複数チャット + 音声パック + 人格インポート。

> 自分の **AI API キー** が必要です（OpenAI 互換であれば何でも可、既定は DeepSeek）。音声認識は完全オフライン、チャットのみ通信します。

| 画面（イメージ） | 表情差分 |
|---|---|
| ![ui](docs/screenshot-ui.jpg) | ![expressions](docs/screenshot-expressions.jpg) |

---

## 機能

- **オフライン音声認識**：Vosk `vosk-model-small-cn-0.22` + `AudioRecord`。ウェイクワード（既定「会长」）で聞き取り開始、無音で自動停止
- **任意の AI 接続**：OpenAI 互換なら何でも可（DeepSeek / OpenAI / OpenRouter / Zhipu / Qwen / ローカル Ollama）。URL・モデル・キーは設定で変更可能
- **UI 言語**：初回起動時はシステム言語に従う（未対応は英語）、設定で切替可能。English / 简体中文 / 日本語 を内蔵、他 16 言語も選択可（UI は英語にフォールバック、AI 応答と TTS は選択言語に従う）
- **人格インポート**：txt / json からシステムプロンプトを読み込み
- **フルスクリーン立ち絵**：6 種の表情差分、クロスフェード
- **TTS**：システムの音声エンジン・音色を選択、ピッチ / 速度をリアルタイム調整
- **音声パック**：`manifest.json` + 音声の zip。ウェイク音や台詞の原声を差し替え
- **複数チャット**：スレッドごとに独立した文脈、切替・新規・削除
- **思い出**：📜 で現在の会話全体を表示
- **UI カラー**：背景 / アクセント / 文字色を変更可能
- **文字入力**：下部の入力欄
- **自己診断**：ログは `Download/DSH-Go/lia-diag.txt` へ。上部の 🐞 でアプリ内ログビューアを開けます（自動更新・コピー可）

## 構成

```
app/
  AndroidManifest.xml
  res/            アプリアイコン
  assets/         表情立ち絵、president.png、voicepack.zip、model.zip（スクリプトで取得）
  src/com/lia/assistant/
    MainActivity.java     UI、セッション、音声フロー、権限、設定
    VoskEngine.java       オフライン認識（ウェイクワード / 無音判定 / 待機）
    AiClient.java         OpenAI 互換ストリーミングクライアント
    VoicePack.java        音声パックの読み込み
    Diag.java             共有ストレージへのログ
build.sh          手動パッケージ（aapt2 → javac → d8 → zipalign → apksigner）
fetch-deps.sh     Vosk / JNA / 中国語モデルの取得
```

## ビルド

Gradle も Android Studio も不要、スマホ上でビルドできます：

```bash
./fetch-deps.sh        # Vosk AAR・JNA AAR・中国語モデルを取得
./build.sh             # out/语音助手.apk を生成
```

`build.sh` が必要とする SDK ツール（環境変数 `SDK` で指定可能）：

| ファイル | 入手先 |
|---|---|
| `android.jar` | Android platform 35 |
| `tools/build-tools/aapt2` | arm64 版（[android-sdk-tools](https://github.com/lzhiyong/android-sdk-tools)） |
| `tools/build-tools/zipalign` | 同上 |
| `d8.jar` / `apksigner.jar` | Android build-tools 34 |

JDK 17 が必要です。初回ビルドで `lia.keystore` を生成します（コミットしないでください）。

## 設定

すべてアプリ内（右上の ⚙）：

- **AI 接続**：API キー・URL・モデル（DeepSeek / OpenAI / OpenRouter / Zhipu / Qwen / ローカル のプリセット）
- **人格**：システムプロンプト（ファイルからインポート可）
- **ウェイクワード**
- **TTS**：エンジン / 音色 / ピッチ / 速度
- **音声パック**：zip をインポート（中国語パックを同梱）
- **マイク権限**：明示的な申請ボタン
- **表情差分**：表情ごとに画像を割り当て
- **UI カラー**：背景 / アクセント / 文字

## 音声パック形式

```json
{
  "name": "マイ音声パック",
  "clips": { "wake": "wake.wav", "sleep": "sleep.wav", "error": "err.wav" },
  "lines": [ { "text": "老师。", "file": "teacher.wav" } ]
}
```

`clips` はイベント音（ウェイク / スリープ / エラー）、`lines` は台詞の原声 — 返答が完全一致したら原声を再生し、それ以外は TTS です。

## ライセンス

- コード：GPL-3.0（[LICENSE](LICENSE)）
- Vosk / vosk-model-small-cn-0.22：Apache-2.0
- 立ち絵・音声の著作権は © NEXON Games / Yostar。素材は [キヴォトス古書館](https://kivo.wiki/) より。学習・個人利用のみ、商用不可。
