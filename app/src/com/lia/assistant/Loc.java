package com.lia.assistant;

import java.util.HashMap;
import java.util.Map;

/**
 * 极简本地化：以中文原文为 key 查表。
 * 默认语言 English；内置 中文 / English / 日本語。
 * 其他语言：界面回退 English，AI 回复与 TTS 跟随所选语言。
 */
public final class Loc {

    public static final String[] CODES = {
            "en", "zh", "ja", "ko", "es", "fr", "de", "ru", "pt", "it",
            "tr", "vi", "th", "ar", "hi", "id"
    };
    public static final String[] NAMES = {
            "English", "简体中文", "日本語", "한국어", "Español", "Français", "Deutsch",
            "Русский", "Português", "Italiano", "Türkçe", "Tiếng Việt", "ไทย",
            "العربية", "हिन्दी", "Bahasa Indonesia"
    };

    private static String lang = "en";

    private static final Map<String, String> EN = new HashMap<>();
    private static final Map<String, String> JA = new HashMap<>();

    static {
        // ---------- English ----------
        en("语言", "Language");
        en("日志", "Logs");
        en("复制", "Copy");
        en("已复制", "Copied");
        en("刷新", "Refresh");
        en("设置", "Settings");
        en("AI 接口（OpenAI 兼容）", "AI endpoint (OpenAI-compatible)");
        en("接口地址", "Endpoint URL");
        en("模型", "Model");
        en("Key 还空着", "API key is empty");
        en("保存", "Save");
        en("保存好了", "Saved");
        en("取消", "Cancel");
        en("关闭", "Close");
        en("删除", "Delete");
        en("删除这个对话？", "Delete this chat?");
        en("对话", "Chats");
        en("新的对话", "New chat");
        en("＋ 新对话", "＋ New chat");
        en("回忆", "Memory");
        en("还没有说过话……", "Nothing said yet...");
        en("我：", "Me: ");
        en("会长：", "President: ");
        en("唤醒词", "Wake word");
        en("人格（系统提示词）", "Persona (system prompt)");
        en("导入人格文件", "Import persona file");
        en("界面颜色（点色块换色）", "Theme colors (tap a swatch)");
        en("背景色", "Background");
        en("强调色", "Accent");
        en("文字色", "Text");
        en("语音合成", "Speech synthesis");
        en("引擎", "Engine");
        en("音色", "Voice");
        en("音调 ", "Pitch ");
        en("语速 ", "Rate ");
        en("语音合成（系统默认）", "Speech synthesis (system default)");
        en("语音包：未安装", "Voice pack: not installed");
        en("导入语音包（zip）", "Import voice pack (zip)");
        en("语音自检（试不同参数）", "Voice self-test (try variants)");
        en("麦克风：已授权", "Microphone: granted");
        en("麦克风：未授权", "Microphone: not granted");
        en("去授权", "Grant");
        en("已开启", "Enabled");
        en("表情差分", "Expressions");
        en("换主立绘", "Change main portrait");
        en("给表情指定差分图片", "Pick a sprite for this expression");
        en("常驻监听（开着就不用点，喊「", "Always listen (no tap needed, say \"");
        en("」唤醒）", "\" to wake)");
        en("开始自检，约 25 秒", "Self-test started, ~25s");
        en("读不到引擎列表", "Cannot read engine list");
        en("读不到音色列表", "Cannot read voice list");
        en("这个引擎没有可选音色", "This engine has no selectable voices");
        en("音色已切换", "Voice switched");
        en("已经授权了", "Already granted");
        en("在「权限 → 麦克风」里选允许", "Choose Allow under Permissions → Microphone");
        en("打不开系统设置", "Cannot open system settings");
        en("没有可用的图片选择器", "No image picker available");
        en("没有文件选择器", "No file picker available");
        en("立绘换好了", "Portrait updated");
        en("人格已导入（", "Persona imported (");
        en("语音包已导入：", "Voice pack imported: ");
        en("导入失败：", "Import failed: ");
        en("🎤 在听…", "🎤 Listening...");
        en("🎤 在听… 说「", "🎤 Listening... say \"");
        en("🎤 正在连接语音服务…", "🎤 Connecting to voice service...");
        en("🎤 没听清，再说一次", "🎤 Didn't catch that, say it again");
        en("🎤 点屏幕说话", "🎤 Tap to talk");
        en("🎤 点麦克风或打字", "🎤 Tap the mic or type");
        en("💤 叫「", "💤 Say \"");
        en("🔊 说话中", "🔊 Speaking");
        en("🔴 会长已连接", "🔴 President connected");
        en("🔴 在听", "🔴 Listening");
        en("🔴 已切换对话", "🔴 Chat switched");
        en("🔴 我在听", "🔴 I'm listening");
        en("⏳ 会长正在思考…", "⏳ Thinking...");
        en("⏳ 准备离线语音…", "⏳ Preparing offline voice...");
        en("⌨ 已切回文字", "⌨ Back to text");
        en("⚙ 先填 API Key", "⚙ Set API key first");
        en("⚠ 出了点问题", "⚠ Something went wrong");
        en("⚠ 没有麦克风权限", "⚠ Microphone permission missing");
        en("⚠ 语音不可用", "⚠ Voice unavailable");
        en("⚠ 语音没起来", "⚠ Voice failed to start");
        en("⚠ 需要麦克风权限", "⚠ Microphone permission required");
        en("我在，老师。", "I'm here, teacher.");
        en("我在听，老师。", "I'm listening, teacher.");
        en("老师……我在这儿。", "Teacher... I'm here.");
        en("老师，我们重新开始吧。", "Teacher, let's start over.");
        en("老师……您终于来了。\n点一下屏幕，我在听。", "Teacher... you're finally here.\nTap the screen — I'm listening.");
        en("老师……您终于来了。\n请先点右上角的齿轮，把 DeepSeek 的 Key 交给我吧。", "Teacher... you're finally here.\nTap the gear at the top right and give me your API key.");
        en("本机引擎：", "On-device engines: ");
        en("识别 ", "Recognition ");
        en(" 个", "");
        en(" · 朗读 ", " · TTS ");
        en("语音包：", "Voice pack: ");
        en("设置已保存", "Settings saved");


        en("对会长说点什么…", "Say something...");
        en("……（会长去休息了。想我了就再叫我一声）", "... (President went to rest. Call me when you miss me.)");
        en("……（会长张了张嘴，没说出话）", "... (President opened her mouth but said nothing.)");
        en("老师……没有麦克风权限，我就听不见您了。\\n可以再去设置里给我一次机会。", "Teacher... I need microphone permission to hear you.\\nGive me another chance in Settings.");
        en("老师……语音识别在这台手机上没法用。\\n用下面的输入栏跟我说吧，我一样听得见。", "Teacher... voice recognition doesn't work on this phone.\\nUse the input bar below — I can hear you just fine.");
        en("老师……这台手机没有可用的语音识别服务。先用下面的输入栏跟我说话吧。", "Teacher... this phone has no usable speech recognition service. Use the input bar below for now.");
        en("老师……这台手机的语音识别没响应。\\n先用下面的输入栏跟我说吧。", "Teacher... speech recognition isn't responding on this phone.\\nUse the input bar below.");
        en("老师，我还没有钥匙……\\n请点右上角的齿轮，把 DeepSeek 的 API Key 填进去。", "Teacher, I don't have a key yet...\\nTap the gear at the top right and enter your API key.");
        en("语音合成引擎", "Speech engine");
        en("语音合成（", "Speech (");
        en("　（已设置）", "  (set)");
        en("　（用主立绘）", "  (main portrait)");
        en("」的差分换好了", "\" sprite updated");
        en("回忆 · ", "Memory · ");

        // ---------- 日本語 ----------
        ja("语言", "言語");
        ja("日志", "ログ");
        ja("复制", "コピー");
        ja("已复制", "コピーしました");
        ja("刷新", "更新");
        ja("设置", "設定");
        ja("AI 接口（OpenAI 兼容）", "AI エンドポイント（OpenAI 互換）");
        ja("接口地址", "エンドポイント URL");
        ja("模型", "モデル");
        ja("Key 还空着", "API キーが空です");
        ja("保存", "保存");
        ja("保存好了", "保存しました");
        ja("取消", "キャンセル");
        ja("关闭", "閉じる");
        ja("删除", "削除");
        ja("删除这个对话？", "この会話を削除しますか？");
        ja("对话", "会話");
        ja("新的对话", "新しい会話");
        ja("＋ 新对话", "＋ 新しい会話");
        ja("回忆", "思い出");
        ja("还没有说过话……", "まだ何も話していません…");
        ja("我：", "私：");
        ja("会长：", "会長：");
        ja("唤醒词", "ウェイクワード");
        ja("人格（系统提示词）", "人格（システムプロンプト）");
        ja("导入人格文件", "人格ファイルをインポート");
        ja("界面颜色（点色块换色）", "テーマカラー（スウォッチをタップ）");
        ja("背景色", "背景");
        ja("强调色", "アクセント");
        ja("文字色", "文字");
        ja("语音合成", "音声合成");
        ja("引擎", "エンジン");
        ja("音色", "声");
        ja("音调 ", "ピッチ ");
        ja("语速 ", "速度 ");
        ja("语音合成（系统默认）", "音声合成（システム既定）");
        ja("语音包：未安装", "音声パック：未インストール");
        ja("导入语音包（zip）", "音声パックをインポート（zip）");
        ja("语音自检（试不同参数）", "音声セルフテスト");
        ja("麦克风：已授权", "マイク：許可済み");
        ja("麦克风：未授权", "マイク：未許可");
        ja("去授权", "許可する");
        ja("已开启", "オン");
        ja("表情差分", "表情差分");
        ja("换主立绘", "立ち絵を変更");
        ja("给表情指定差分图片", "表情の差分画像を指定");
        ja("常驻监听（开着就不用点，喊「", "常時待機（タップ不要、「");
        ja("」唤醒）", "」で起動）");
        ja("开始自检，约 25 秒", "セルフテスト開始（約25秒）");
        ja("读不到引擎列表", "エンジン一覧を取得できません");
        ja("读不到音色列表", "音色一覧を取得できません");
        ja("这个引擎没有可选音色", "このエンジンには音色がありません");
        ja("音色已切换", "音色を切り替えました");
        ja("已经授权了", "既に許可されています");
        ja("在「权限 → 麦克风」里选允许", "「権限 → マイク」で許可してください");
        ja("打不开系统设置", "システム設定を開けません");
        ja("没有可用的图片选择器", "画像ピッカーがありません");
        ja("没有文件选择器", "ファイルピッカーがありません");
        ja("立绘换好了", "立ち絵を更新しました");
        ja("人格已导入（", "人格をインポート（");
        ja("语音包已导入：", "音声パックをインポート：");
        ja("导入失败：", "インポート失敗：");
        ja("🎤 在听…", "🎤 聞いています…");
        ja("🎤 在听… 说「", "🎤 聞いています…「");
        ja("🎤 正在连接语音服务…", "🎤 音声サービスに接続中…");
        ja("🎤 没听清，再说一次", "🎤 聞き取れませんでした");
        ja("🎤 点屏幕说话", "🎤 タップして話す");
        ja("🎤 点麦克风或打字", "🎤 マイクか文字入力");
        ja("💤 叫「", "💤 「");
        ja("🔊 说话中", "🔊 話しています");
        ja("🔴 会长已连接", "🔴 会長 接続済み");
        ja("🔴 在听", "🔴 聞いています");
        ja("🔴 已切换对话", "🔴 会話を切替");
        ja("🔴 我在听", "🔴 聞いています");
        ja("⏳ 会长正在思考…", "⏳ 会長 考え中…");
        ja("⏳ 准备离线语音…", "⏳ オフライン音声を準備中…");
        ja("⌨ 已切回文字", "⌨ 文字入力に戻る");
        ja("⚙ 先填 API Key", "⚙ 先に API キーを設定");
        ja("⚠ 出了点问题", "⚠ エラーが発生しました");
        ja("⚠ 没有麦克风权限", "⚠ マイク権限がありません");
        ja("⚠ 语音不可用", "⚠ 音声は利用できません");
        ja("⚠ 语音没起来", "⚠ 音声を起動できません");
        ja("⚠ 需要麦克风权限", "⚠ マイク権限が必要です");
        ja("我在，老师。", "ここにいます、先生。");
        ja("我在听，老师。", "聞いています、先生。");
        ja("老师……我在这儿。", "先生……ここにいます。");
        ja("老师，我们重新开始吧。", "先生、最初からやり直しましょう。");
        ja("老师……您终于来了。\n点一下屏幕，我在听。", "先生……やっと来てくれましたね。\n画面をタップしてください、聞いています。");
        ja("老师……您终于来了。\n请先点右上角的齿轮，把 DeepSeek 的 Key 交给我吧。", "先生……やっと来てくれましたね。\n右上の歯車から API キーを教えてください。");
        ja("本机引擎：", "端末エンジン：");
        ja("识别 ", "認識 ");
        ja(" 个", " 個");
        ja(" · 朗读 ", " · 読み上げ ");
        ja("语音包：", "音声パック：");
        ja("设置已保存", "設定を保存しました");

        ja("对会长说点什么…", "何か話しかけて…");
        ja("……（会长去休息了。想我了就再叫我一声）", "…（会長は休憩中。呼びたいときは呼んでください）");
        ja("……（会长张了张嘴，没说出话）", "…（会長は口を開いたが、何も言わなかった）");
        ja("老师……没有麦克风权限，我就听不见您了。\\n可以再去设置里给我一次机会。", "先生…マイク権限がないと聞こえません。\\n設定でもう一度チャンスをください。");
        ja("老师……语音识别在这台手机上没法用。\\n用下面的输入栏跟我说吧，我一样听得见。", "先生…この端末では音声認識が使えません。\\n下の入力欄で話しかけてください。");
        ja("老师……这台手机没有可用的语音识别服务。先用下面的输入栏跟我说话吧。", "先生…この端末には使える音声認識サービスがありません。下の入力欄で話してください。");
        ja("老师……这台手机的语音识别没响应。\\n先用下面的输入栏跟我说吧。", "先生…音声認識が応答しません。\\n下の入力欄で話してください。");
        ja("老师，我还没有钥匙……\\n请点右上角的齿轮，把 DeepSeek 的 API Key 填进去。", "先生、まだ鍵がありません…\\n右上の歯車から API キーを入力してください。");
        ja("语音合成引擎", "音声合成エンジン");
        ja("语音合成（", "音声合成（");
        ja("　（已设置）", "（設定済み）");
        ja("　（用主立绘）", "（メイン立ち絵）");
        ja("」的差分换好了", "」の差分を変更しました");
        ja("回忆 · ", "思い出 · ");
    }




    private static void en(String zh, String v) { EN.put(zh, v); }
    private static void ja(String zh, String v) { JA.put(zh, v); }

    private Loc() {}

    public static void setLang(String code) {
        lang = (code == null || code.isEmpty()) ? "en" : code;
    }

    public static String lang() { return lang; }

    public static boolean isChinese() { return "zh".equals(lang); }

    /** 当前语言的原生名称 */
    public static String currentName() {
        for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(lang)) return NAMES[i];
        return "English";
    }

    /** 给模型的语言指令 */
    public static String languageInstruction() {
        switch (lang) {
            case "zh": return "请始终用简体中文回答。";
            case "ja": return "常に日本語で答えてください。";
            case "ko": return "항상 한국어로 답하세요.";
            case "es": return "Responde siempre en español.";
            case "fr": return "Réponds toujours en français.";
            case "de": return "Antworte immer auf Deutsch.";
            case "ru": return "Всегда отвечай на русском языке.";
            case "pt": return "Responda sempre em português.";
            case "it": return "Rispondi sempre in italiano.";
            case "tr": return "Her zaman Türkçe cevap ver.";
            case "vi": return "Luôn trả lời bằng tiếng Việt.";
            case "th": return "ตอบเป็นภาษาไทยเสมอ";
            case "ar": return "أجب دائمًا باللغة العربية.";
            case "hi": return "हमेशा हिंदी में उत्तर दें।";
            case "id": return "Selalu jawab dalam bahasa Indonesia.";
            default: return "Always answer in English.";
        }
    }

    /** 中文原文 -> 当前语言文本；缺失时回退英文，再回退原文 */
    public static String tr(String zh) {
        if (zh == null) return null;
        if (isChinese()) return zh;
        String v = "ja".equals(lang) ? JA.get(zh) : null;
        if (v == null) v = EN.get(zh);
        return v != null ? v : zh;
    }
}
