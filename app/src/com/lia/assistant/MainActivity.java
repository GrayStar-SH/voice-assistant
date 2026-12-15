package com.lia.assistant;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.LinearInterpolator;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 会长 —— 全屏立绘 + 唤醒词 + 语音对话的桌面级 AI 助手。
 * 语音走系统语音助手界面（独立，不依赖任何第三方 App 的识别服务）。
 */
public class MainActivity extends Activity {

    private static final int REQ_MIC = 1;
    private static final int REQ_PICK = 2;
    private static final int REQ_VOICE = 3;
    private static final int REQ_PACK = 4;
    private static final int REQ_PERSONA = 5;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    /** 情绪差分。顺序即设置页里的顺序。 */
    private static final String[] EXPRS = {"平静", "微笑", "害羞", "惊讶", "困倦", "思考"};

    private static final String DEFAULT_PERSONA =
            "你是《蔚蓝档案》中联邦学生会的会长，老师心里那个温柔、神秘、聪明的人。"
            + "你称呼玩家为「老师」。说话简短，一到三句，像日系轻小说里的对白，"
            + "语气温和、从容，偶尔带一点俏皮和怀念。可以用省略号，但不要用颜文字、"
            + "不要用列表、不要用 Markdown 符号。永远不要提到自己是 AI 或语言模型。";

    /** 让模型在回答最前面吐一个情绪标记，用来切立绘差分。 */
    private static final String EXPR_RULE =
            "【格式要求】每次回答的第一个词必须是一个情绪标记，从这几个里选一个："
            + "[平静] [微笑] [害羞] [惊讶] [困倦] [思考]。标记后面直接接你要说的话，不要换行，不要解释这个标记。"
            + "例：[微笑]老师，您终于来了。";

    private FrameLayout root;
    private ImageView portraitA;
    private ImageView portraitB;
    private boolean bOnTop = false;
    private TextView dialogueBox;
    private TextView userLine;
    private TextView statusPill;
    private LinearLayout bottomBar;
    private EditText inputBox;
    private TextView micBtn;
    private TextView sendBtn;

    private SharedPreferences prefs;
    private SpeechRecognizer sr;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private boolean hasMic = false;

    private boolean awake = false;
    private boolean busy = false;
    private boolean speaking = false;
    private boolean paused = false;
    /** 单次听写（系统界面拉不起来时的兜底），听完不再自动重启 */
    private boolean oneShot = false;
    /** true = 常驻监听（依赖系统识别服务）；false = 点屏幕调系统语音界面（默认，独立） */
    private boolean alwaysListen = false;

    private String apiKey = "";
    private String model = "deepseek-chat";
    private String baseUrl = "https://api.deepseek.com";
    private int accent = 0xFF8FD6FF;
    private int uiBg = 0xFF05060A;
    private int uiText = 0xFFF2F6FF;
    private String wakeWord = "会长";
    private String persona = DEFAULT_PERSONA;

    private String target = "";
    private String shown = "";
    private JSONArray history = new JSONArray();
    private JSONArray sessions = new JSONArray();
    private long sessionId = 0L;
    private Runnable pendingAfterSpeech = null;
    private int utterSeq = 0;
    private long lastActive = System.currentTimeMillis();
    private int consecErrors = 0;
    private int clientRetries = 0;
    private boolean voiceBroken = false;
    private String pendingExpr = null;
    private String currentExpr = "平静";

    private final Handler h = new Handler(Looper.getMainLooper());

    // ---------------------------------------------------------------- 生命周期

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        immersive();

        prefs = getSharedPreferences("lia", MODE_PRIVATE);
        // 首次启动跟随系统语言；未收录的语言回退英文
        String sysLang = java.util.Locale.getDefault().getLanguage();
        String defLang = "en";
        for (String c : Loc.CODES) if (c.equals(sysLang)) { defLang = c; break; }
        Loc.setLang(prefs.getString("lang", defLang));
        apiKey = prefs.getString("apiKey", "");
        model = prefs.getString("model", "deepseek-chat");
        baseUrl = prefs.getString("baseUrl", "https://api.deepseek.com");
        accent = prefs.getInt("colorAccent", 0xFF8FD6FF);
        uiBg = prefs.getInt("colorBg", 0xFF05060A);
        uiText = prefs.getInt("colorText", 0xFFF2F6FF);
        wakeWord = prefs.getString("wake", "会长");
        persona = prefs.getString("persona", DEFAULT_PERSONA);
        alwaysListen = prefs.getBoolean("alwaysListen", false);

        initSessions();
        new Thread(() -> VoicePack.installDefault(this), "voicepack").start();

        Diag.init(this);
        if (prefs.getBoolean("alive", false)) {
            Diag.log("!! 上次是异常退出（原生崩溃或被杀）");
        }
        prefs.edit().putBoolean("alive", true).apply();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            Diag.log("!!! 崩溃: " + e);
            for (StackTraceElement el : e.getStackTrace()) Diag.log("      at " + el);
            Diag.flush();
            android.os.Process.killProcess(android.os.Process.myPid());
            System.exit(10);
        });
        buildUi();
        showExpression("平静", false);
        startBreathing();

        hasMic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        Diag.log("===== 启动 v1.30 · " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL
                + " · SDK" + android.os.Build.VERSION.SDK_INT
                + " · 有Key=" + (!apiKey.isEmpty()) + " · 麦克风=" + hasMic + " · 常驻监听=" + alwaysListen);
        probeRecognitionService();
        initTts();

        if (!hasMic) requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
        else {
            initVoice();                 // 预热：先和服务绑定，别等用户点的时候才连
            if (alwaysListen) listenIn(700);
        }

        h.post(idleCheck);

        if (history.length() > 0) {
            showLastMessage();
            setStatus(alwaysListen ? Loc.tr("🔴 会长已连接") : Loc.tr("🎤 点麦克风或打字"));
        } else if (apiKey.isEmpty()) {
            setStatus(Loc.tr("⚙ 先填 API Key"));
            setTarget("老师……您终于来了。\n请先点右上角的齿轮，把 DeepSeek 的 Key 交给我吧。");
        } else {
            setStatus(alwaysListen ? Loc.tr("💤 叫「") + wakeWord + "」唤醒" : Loc.tr("🎤 点屏幕说话"));
            setTarget("老师……您终于来了。\n点一下屏幕，我在听。");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        paused = false;
        immersive();
        if (voiceOn && voiceReady && vosk != null) vosk.resume();
        if (hasMic && alwaysListen && sr != null) listenIn(300);
    }

    @Override
    protected void onPause() {
        paused = true;
        if (vosk != null) vosk.pause();
        if (sr != null) {
            try { sr.cancel(); } catch (Exception ignored) {}
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (sr != null) {
            try { sr.destroy(); } catch (Exception ignored) {}
            sr = null;
        }
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        stopVoice();
        prefs.edit().putBoolean("alive", false).apply();
        if (vosk != null) {
            vosk.release();
            vosk = null;
        }
        super.onDestroy();
    }

    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    // ---------------------------------------------------------------- 界面

    private static int parseColor(String s, int fallback) {
        try {
            String t = s.trim();
            if (!t.startsWith("#")) t = "#" + t;
            if (t.length() == 7) t = "#FF" + t.substring(1);
            return android.graphics.Color.parseColor(t);
        } catch (Throwable e) {
            return fallback;
        }
    }

    private static int alpha(int color, int a) {
        return (color & 0x00FFFFFF) | ((a & 0xFF) << 24);
    }

    private int dp(float v) {
        return (int) (TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()) + 0.5f);
    }

    private TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(12f);
        t.setTextColor(0x88FFFFFF);
        t.setPadding(0, dp(14), 0, dp(4));
        return t;
    }

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(uiBg);

        portraitA = new ImageView(this);
        portraitA.setScaleType(ImageView.ScaleType.CENTER_CROP);
        portraitB = new ImageView(this);
        portraitB.setScaleType(ImageView.ScaleType.CENTER_CROP);
        portraitB.setAlpha(0f);
        root.addView(portraitA, new FrameLayout.LayoutParams(MATCH, MATCH));
        root.addView(portraitB, new FrameLayout.LayoutParams(MATCH, MATCH));

        View scrim = new View(this);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{alpha(uiBg,0xFF), alpha(uiBg,0xC0), alpha(uiBg,0x00)});
        scrim.setBackground(g);
        root.addView(scrim, new FrameLayout.LayoutParams(MATCH, dp(560), Gravity.BOTTOM));

        statusPill = new TextView(this);
        statusPill.setTextSize(12f);
        statusPill.setTextColor(alpha(uiText,0xEE));
        statusPill.setPadding(dp(14), dp(7), dp(14), dp(7));
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(0x66000000);
        pill.setCornerRadius(dp(20));
        pill.setStroke(dp(1), alpha(accent,0x33));
        statusPill.setBackground(pill);
        FrameLayout.LayoutParams pillLp = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        pillLp.topMargin = dp(30);
        statusPill.setOnLongClickListener(v -> {
            showDiag();
            return true;
        });
        root.addView(statusPill, pillLp);

        LinearLayout topRight = new LinearLayout(this);
        topRight.setOrientation(LinearLayout.HORIZONTAL);

        TextView sessionsBtn = new TextView(this);
        sessionsBtn.setText("☰");
        sessionsBtn.setTextSize(20f);
        sessionsBtn.setTextColor(0xCCFFFFFF);
        sessionsBtn.setPadding(dp(12), dp(10), dp(12), dp(10));
        sessionsBtn.setOnClickListener(v -> openSessions());
        FrameLayout.LayoutParams listLp = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP | Gravity.START);
        listLp.topMargin = dp(20);
        listLp.leftMargin = dp(8);
        root.addView(sessionsBtn, listLp);

        TextView logBtn = new TextView(this);
        logBtn.setText("🐞");
        logBtn.setTextSize(18f);
        logBtn.setTextColor(alpha(uiText,0xCC));
        logBtn.setPadding(dp(12), dp(10), dp(12), dp(10));
        logBtn.setOnClickListener(v -> openLog());
        topRight.addView(logBtn);

        TextView memoryBtn = new TextView(this);
        memoryBtn.setText("📜");
        memoryBtn.setTextSize(18f);
        memoryBtn.setTextColor(alpha(uiText,0xCC));
        memoryBtn.setPadding(dp(12), dp(10), dp(12), dp(10));
        memoryBtn.setOnClickListener(v -> openMemory());
        topRight.addView(memoryBtn);

        TextView gear = new TextView(this);
        gear.setText("⚙");
        gear.setTextSize(22f);
        gear.setTextColor(0xCCFFFFFF);
        gear.setPadding(dp(14), dp(10), dp(14), dp(10));
        gear.setOnClickListener(v -> openSettings());
        topRight.addView(gear);

        FrameLayout.LayoutParams gearLp = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP | Gravity.END);
        gearLp.topMargin = dp(20);
        gearLp.rightMargin = dp(8);
        root.addView(topRight, gearLp);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(alpha(uiBg,0xB3));
        cardBg.setCornerRadius(dp(18));
        cardBg.setStroke(dp(1), alpha(accent,0x3A));
        card.setBackground(cardBg);
        card.setPadding(dp(18), dp(14), dp(18), dp(16));

        userLine = new TextView(this);
        userLine.setTextSize(13.5f);
        userLine.setTextColor(alpha(uiText,0xCC));
        userLine.setSingleLine(true);
        userLine.setEllipsize(android.text.TextUtils.TruncateAt.END);
        userLine.setPadding(0, 0, 0, dp(6));
        card.addView(userLine);

        dialogueBox = new TextView(this);
        dialogueBox.setTextSize(17f);
        dialogueBox.setTextColor(uiText);
        dialogueBox.setLineSpacing(dp(6), 1f);
        dialogueBox.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        card.addView(dialogueBox);

        // ---- 底部输入栏 ----
        LinearLayout inputBar = new LinearLayout(this);
        inputBar.setOrientation(LinearLayout.HORIZONTAL);
        inputBar.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable barBg = new GradientDrawable();
        barBg.setColor(alpha(uiBg,0xCC));
        barBg.setCornerRadius(dp(26));
        barBg.setStroke(dp(1), alpha(accent,0x33));
        inputBar.setBackground(barBg);
        inputBar.setPadding(dp(8), dp(4), dp(6), dp(4));

        inputBox = new EditText(this);
        inputBox.setHint("对会长说点什么…");
        inputBox.setHintTextColor(0x66FFFFFF);
        inputBox.setTextColor(0xFFF2F6FF);
        inputBox.setTextSize(15f);
        inputBox.setBackground(null);
        inputBox.setSingleLine(true);
        inputBox.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
        inputBox.setPadding(dp(14), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        inputBar.addView(inputBox, inputLp);

        micBtn = new TextView(this);
        micBtn.setText("🎤");
        micBtn.setTextSize(17f);
        micBtn.setGravity(Gravity.CENTER);
        micBtn.setPadding(dp(10), dp(8), dp(10), dp(8));
        micBtn.setOnClickListener(v -> toggleVoice());
        inputBar.addView(micBtn);

        sendBtn = new TextView(this);
        sendBtn.setText("➤");
        sendBtn.setTextSize(16f);
        sendBtn.setTextColor(0xFF0A1020);
        sendBtn.setGravity(Gravity.CENTER);
        GradientDrawable sendBg = new GradientDrawable();
        sendBg.setColor(accent);
        sendBg.setCornerRadius(dp(30));
        sendBtn.setBackground(sendBg);
        sendBtn.setPadding(dp(14), dp(9), dp(14), dp(9));
        sendBtn.setOnClickListener(v -> sendInput());
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(WRAP, WRAP);
        sendLp.leftMargin = dp(6);
        inputBar.addView(sendBtn, sendLp);

        inputBox.setOnEditorActionListener((v, actionId, event) -> {
            sendInput();
            return true;
        });

        inputBox.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
                getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            } else {
                immersive();
            }
        });

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.addView(card);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(MATCH, WRAP);
        barLp.topMargin = dp(10);
        bottom.addView(inputBar, barLp);

        FrameLayout.LayoutParams bottomLp = new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM);
        bottomLp.leftMargin = dp(14);
        bottomLp.rightMargin = dp(14);
        bottomLp.bottomMargin = dp(24);
        root.addView(bottom, bottomLp);
        bottomBar = bottom;

        root.setOnClickListener(v -> onScreenTap());

        setContentView(root);
        setupImeWatcher();
    }

    /** 全屏模式下 adjustResize 不一定生效，这里直接按键盘高度把底部整块顶上去 */
    private void setupImeWatcher() {
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            android.graphics.Rect r = new android.graphics.Rect();
            root.getWindowVisibleDisplayFrame(r);
            int screenH = root.getRootView().getHeight();
            int ime = screenH - r.bottom;
            if (r.height() < screenH / 2) ime = 0;      // 布局还没算好时别乱推
            if (ime < dp(80)) ime = 0;
            if (ime > screenH / 2) ime = screenH / 2;   // 钳制，避免整条被推出屏幕
            if (bottomBar != null) {
                bottomBar.animate().translationY(-ime).setDuration(ime == 0 ? 140 : 0).start();
            }
        });
    }

    private void startBreathing() {
        ObjectAnimator sx = ObjectAnimator.ofFloat(root, "scaleX", 1f, 1.008f);
        ObjectAnimator sy = ObjectAnimator.ofFloat(root, "scaleY", 1f, 1.008f);
        for (ObjectAnimator a : new ObjectAnimator[]{sx, sy}) {
            a.setDuration(4800);
            a.setRepeatCount(ObjectAnimator.INFINITE);
            a.setRepeatMode(ObjectAnimator.REVERSE);
            a.setInterpolator(new LinearInterpolator());
            a.start();
        }
    }

    // ---------------------------------------------------------------- 立绘 / 表情差分

    private Bitmap baseBitmap() {
        String saved = prefs.getString("portrait", null);
        if (saved != null) {
            Bitmap b = decodeUri(Uri.parse(saved));
            if (b != null) return b;
        }
        return decodeAsset("president.png", 1);
    }

    private Bitmap expressionBitmap(String expr) {
        String saved = prefs.getString("expr_" + expr, null);
        if (saved != null) {
            Bitmap b = decodeUri(Uri.parse(saved));
            if (b != null) return b;
        }
        try {
            return decodeAsset("expr_" + assetSlug(expr) + ".png", 1);
        } catch (Exception ignored) {}
        return baseBitmap();
    }

    /** 中文表情名 -> 内置素材文件名（资源名用中文会被 aapt2 打成乱码） */
    private static String assetSlug(String expr) {
        switch (expr) {
            case "平静": return "calm";
            case "微笑": return "smile";
            case "害羞": return "shy";
            case "惊讶": return "surprised";
            case "困倦": return "sleepy";
            case "思考": return "think";
            default: return "calm";
        }
    }

    /** 切换表情差分：后台解码，主线程只负责贴图（以前在主线程解码 1080×2400，卡的就是这儿） */
    private void showExpression(String expr, boolean animate) {
        if (expr == null || expr.equals(currentExpr)) return;
        currentExpr = expr;
        final int token = ++exprToken;
        deco.execute(() -> {
            Bitmap bmp;
            try {
                bmp = expressionBitmap(expr);
            } catch (OutOfMemoryError e) {
                Diag.log("立绘: 内存不足，降采样");
                bmp = expressionBitmapHalf(expr);
            }
            if (bmp == null) return;
            final Bitmap fb = bmp;
            h.post(() -> {
                if (token != exprToken) return;
                applyBitmap(fb, animate);
            });
        });
    }

    private void applyBitmap(Bitmap bmp, boolean animate) {
        ImageView show = bOnTop ? portraitA : portraitB;
        ImageView hide = bOnTop ? portraitB : portraitA;
        show.setImageBitmap(bmp);
        long dur = animate ? 200 : 0;
        show.animate().alpha(1f).setDuration(dur).start();
        hide.animate().alpha(0f).setDuration(dur).start();
        bOnTop = !bOnTop;
    }

    private Bitmap expressionBitmapHalf(String expr) {
        String saved = prefs.getString("expr_" + expr, null);
        if (saved != null) {
            Bitmap b = decodeUri(Uri.parse(saved));
            if (b != null) return b;
        }
        return decodeAsset("expr_" + assetSlug(expr) + ".png", 2);
    }

    private Bitmap decodeAsset(String name, int sample) {
        try (java.io.InputStream in = getAssets().open(name)) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = Math.max(1, sample);
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeStream(in, null, o);
        } catch (Throwable e) {
            return null;
        }
    }

    private Bitmap decodeUri(Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(getContentResolver().openInputStream(uri), null, bounds);
            int sample = 1;
            int max = 1600;
            while (bounds.outWidth / (sample * 2) >= max || bounds.outHeight / (sample * 2) >= max) sample *= 2;
            BitmapFactory.Options opt = new BitmapFactory.Options();
            opt.inSampleSize = sample;
            opt.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeStream(getContentResolver().openInputStream(uri), null, opt);
        } catch (Exception e) {
            return null;
        }
    }

    private Bitmap decodeStream(java.io.InputStream in) {
        try {
            return BitmapFactory.decodeStream(in);
        } catch (Exception e) {
            return null;
        } finally {
            try { in.close(); } catch (Exception ignored) {}
        }
    }

    private void pickImage() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        try {
            startActivityForResult(i, REQ_PICK);
        } catch (Exception e) {
            Toast.makeText(this, Loc.tr("没有可用的图片选择器"), Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == REQ_PICK) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) {
                pendingExpr = null;
                return;
            }
            Uri uri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {}

            if (pendingExpr != null) {
                String expr = pendingExpr;
                pendingExpr = null;
                prefs.edit().putString("expr_" + expr, uri.toString()).apply();
                showExpression(expr, true);
                Toast.makeText(this, "「" + expr + "」的差分换好了", Toast.LENGTH_SHORT).show();
            } else {
                prefs.edit().putString("portrait", uri.toString()).apply();
                showExpression(currentExpr, false);
                Toast.makeText(this, Loc.tr("立绘换好了"), Toast.LENGTH_SHORT).show();
            }
            return;
        }

        if (requestCode == REQ_PERSONA) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                try (java.io.InputStream in = getContentResolver().openInputStream(data.getData())) {
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = in.read(buf)) > 0 && bo.size() < 20000) bo.write(buf, 0, n);
                    String raw = new String(bo.toByteArray(), "UTF-8").trim();
                    String loaded = raw;
                    if (raw.startsWith("{")) {
                        try {
                            JSONObject o = new JSONObject(raw);
                            String p = o.optString("prompt", "");
                            if (p.isEmpty()) p = o.optString("persona", "");
                            if (p.isEmpty()) p = o.optString("system", "");
                            if (!p.isEmpty()) loaded = p;
                        } catch (Exception ignore) {}
                    }
                    if (!loaded.isEmpty()) {
                        persona = loaded;
                        prefs.edit().putString("persona", persona).apply();
                        Diag.log("人格: 已导入 " + persona.length() + " 字");
                        Toast.makeText(this, Loc.tr("人格已导入（") + persona.length() + " 字）", Toast.LENGTH_SHORT).show();
                    }
                } catch (Throwable e) {
                    Diag.log("人格: 导入失败 " + e);
                    Toast.makeText(this, Loc.tr("导入失败：") + e, Toast.LENGTH_LONG).show();
                }
            }
            return;
        }

        if (requestCode == REQ_PACK) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                try (java.io.InputStream in = getContentResolver().openInputStream(data.getData())) {
                    VoicePack.install(this, in);
                    String n = VoicePack.name(this);
                    Diag.log("语音包: 导入成功 " + n);
                    Toast.makeText(this, Loc.tr("语音包已导入：") + n, Toast.LENGTH_SHORT).show();
                } catch (Throwable e) {
                    Diag.log("语音包: 导入失败 " + e);
                    Toast.makeText(this, Loc.tr("导入失败：") + e, Toast.LENGTH_LONG).show();
                }
            }
            return;
        }

        if (requestCode == REQ_VOICE) {
            Diag.log("语音: 返回 resultCode=" + resultCode + " data=" + (data != null));
            if (resultCode != RESULT_OK || data == null) {
                setStatus(alwaysListen ? Loc.tr("💤 叫「") + wakeWord + "」唤醒" : Loc.tr("🎤 点屏幕说话"));
                return;
            }
            String text = extractVoiceText(data);
            Diag.log("语音: 识别到「" + text + "」");
            if (text == null || text.trim().isEmpty()) {
                setStatus(Loc.tr("🎤 没听清，再说一次"));
                return;
            }
            lastActive = System.currentTimeMillis();
            awake = true;
            userLine.setText(Loc.tr("我：") + text);
            ask(text);
        }
    }

    private String extractVoiceText(Intent data) {
        ArrayList<String> list = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (list == null) list = data.getStringArrayListExtra("android.speech.extra.RESULTS_RECOGNITION");
        if (list != null && !list.isEmpty()) return list.get(0);
        return data.getStringExtra(RecognizerIntent.EXTRA_RESULTS);
    }

    // ---------------------------------------------------------------- 文字表现

    private void setStatus(String s) {
        statusPill.setText(s);
    }

    private void setTarget(String s) {
        target = s == null ? "" : s;
        shown = target;
        dialogueBox.setText(target);
    }

    /** 流式输出：直接刷新，不做逐字动画（动画时序以前会把内容吞掉） */
    private void streamTo(String full) {
        target = full == null ? "" : full;
        shown = target;
        dialogueBox.setText(target);
    }

    /** 把 [微笑] 这种前缀拆出来，返回 {情绪, 正文} */
    private String[] splitEmotion(String raw) {
        if (raw == null) return new String[]{null, ""};
        String s = raw.trim();
        if (s.isEmpty()) return new String[]{null, ""};
        for (String e : EXPRS) {
            String[] tags = {"[" + e + "]", "【" + e + "】", "［" + e + "］"};
            for (String tag : tags) {
                if (s.startsWith(tag)) {
                    String rest = s.substring(tag.length());
                    while (rest.startsWith("：") || rest.startsWith(":") || rest.startsWith(" ") || rest.startsWith("\n")) {
                        rest = rest.substring(1);
                    }
                    return new String[]{e, rest.trim()};
                }
            }
        }
        // 模型偶尔只给裸情绪词：「平静」「微笑：……」
        for (String e : EXPRS) {
            if (s.equals(e)) return new String[]{e, ""};
            if (s.startsWith(e + "：") || s.startsWith(e + ":")) {
                String rest = s.substring(e.length() + 1).trim();
                return new String[]{e, rest};
            }
        }
        return new String[]{null, s};
    }

    // ---------------------------------------------------------------- 语音输入

    /** 语音入口。这台 vivo 的系统助手不把识别结果回传给调用方（每次都 resultCode=0），
     *  所以直接走设备上的 SpeechRecognizer。 */
    private void startVoice() {
        boolean granted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        Diag.log("语音: 点麦克风 · 权限=" + granted + " hasMic=" + hasMic);
        if (!granted) hasMic = false;
        if (!hasMic) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        if (speaking) {
            try { tts.stop(); } catch (Exception ignored) {}
            speaking = false;
        }
        lastActive = System.currentTimeMillis();
        hideIme();

        if (voiceBroken) {
            setStatus(Loc.tr("⚠ 语音不可用"));
            setTarget("老师……语音识别在这台手机上没法用。\n用下面的输入栏跟我说吧，我一样听得见。");
            return;
        }
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            Diag.log("语音: 用 SpeechRecognizer");
            setStatus(Loc.tr("🎤 在听…"));
            oneShot = true;
            if (sr == null) initVoice();
            listenIn(0);
            return;
        }

        Diag.log("语音: 没有 SpeechRecognizer，退回系统界面");
        if (tryVoiceActivity(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)) return;

        setStatus("⚠ 没有可用的语音识别");
        setTarget("老师……这台手机没有可用的语音识别服务。先用下面的输入栏跟我说话吧。");
    }

    private boolean tryVoiceActivity(String action) {
        try {
            Intent i = new Intent(action);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN");
            i.putExtra(RecognizerIntent.EXTRA_PROMPT, Loc.tr("我在听，老师。"));
            i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
            startActivityForResult(i, REQ_VOICE);
            return true;
        } catch (Exception e) {
            Diag.log("语音: " + action + " 失败: " + e);
            return false;
        }
    }

    /** 语音自检：用不同 extras 依次试探，log 里看哪种组合能被服务接受 */
    private void voiceSelfTest() {
        Diag.log("自检: 开始");
        runVariant(0);
    }

    private void runVariant(final int idx) {
        if (idx >= 5) {
            Diag.log("自检: 结束");
            Diag.flush();
            return;
        }
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN");
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        switch (idx) {
            case 1: i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true); break;
            case 2: i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName()); break;
            case 3:
                i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
                i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
                break;
            case 4:
                i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
                i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
                i.putExtra(RecognizerIntent.EXTRA_SECURE, false);
                break;
            default: break;
        }
        final SpeechRecognizer test;
        try {
            test = SpeechRecognizer.createSpeechRecognizer(this);
        } catch (Throwable e) {
            Diag.log("自检[" + idx + "]: 创建失败 " + e);
            runVariant(idx + 1);
            return;
        }
        final boolean[] done = {false};
        test.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle p) { Diag.log("自检[" + idx + "]: 就绪"); }
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float r) {}
            @Override public void onBufferReceived(byte[] b) {}
            @Override public void onEndOfSpeech() {}
            @Override public void onEvent(int t, Bundle b) {}
            @Override public void onPartialResults(Bundle b) {
                ArrayList<String> l = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (l != null && !l.isEmpty()) Diag.log("自检[" + idx + "]: 部分=" + l.get(0));
            }
            @Override public void onResults(Bundle b) {
                done[0] = true;
                ArrayList<String> l = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                String t = (l == null || l.isEmpty()) ? "" : l.get(0);
                Diag.log("自检[" + idx + "]: 成功「" + t + "」");
            }
            @Override public void onError(int error) {
                done[0] = true;
                Diag.log("自检[" + idx + "]: 错误=" + error);
            }
        });
        try {
            test.startListening(i);
        } catch (Throwable e) {
            Diag.log("自检[" + idx + "]: startListening 异常 " + e);
        }
        h.postDelayed(() -> {
            if (!done[0]) Diag.log("自检[" + idx + "]: 无响应（超时）");
            try { test.destroy(); } catch (Exception ignored) {}
            runVariant(idx + 1);
        }, 4500);
    }

    /** 直接 bind 一次识别服务，判断它到底能不能被第三方 App 连上 */
    private void probeRecognitionService() {
        try {
            Intent q = new Intent("android.speech.RecognitionService");
            List<ResolveInfo> list = getPackageManager().queryIntentServices(q, 0);
            if (list == null || list.isEmpty()) {
                Diag.log("诊断: 没有任何识别服务");
                return;
            }
            ResolveInfo ri = list.get(0);
            ComponentName cn = new ComponentName(ri.serviceInfo.packageName, ri.serviceInfo.name);
            Diag.log("诊断: 识别服务=" + cn.flattenToShortString() + " · exported=" + ri.serviceInfo.exported);
            Intent bind = new Intent("android.speech.RecognitionService").setComponent(cn);
            boolean ok = bindService(bind, new android.content.ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName name, android.os.IBinder binder) {
                    Diag.log("诊断: bind 成功 " + name.getShortClassName());
                    try { unbindService(this); } catch (Exception ignored) {}
                }
                @Override
                public void onServiceDisconnected(ComponentName name) {
                    Diag.log("诊断: bind 断开");
                }
            }, BIND_AUTO_CREATE);
            Diag.log("诊断: bindService 返回 " + ok);
        } catch (Throwable e) {
            Diag.log("诊断: bind 异常 " + e);
        }
    }

    /** 可选：常驻监听。依赖系统默认识别服务；没有可用服务时会自动降级。 */
    private void initVoice() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            setStatus("⚠ 没有可用的识别服务");
            return;
        }
        try {
            sr = SpeechRecognizer.createSpeechRecognizer(this);
            sr.setRecognitionListener(listener);
            Diag.log("语音: SpeechRecognizer 已创建");
        } catch (Exception e) {
            setStatus("⚠ 语音初始化失败");
        }
    }

    private Intent recIntent() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN");
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "zh-CN");
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
        return i;
    }

    private void listenIn(long delay) {
        h.removeCallbacks(listenRunnable);
        h.postDelayed(listenRunnable, Math.max(0, delay));
    }

    private final Runnable listenRunnable = new Runnable() {
        @Override
        public void run() {
            if (!hasMic || sr == null || busy || speaking || paused) return;
            h.postDelayed(() -> {
                if (!hasMic || sr == null || busy || speaking || paused) return;
                try {
                    sr.startListening(recIntent());
                    if (!awake) setStatus(Loc.tr("💤 叫「") + wakeWord + "」唤醒");
                } catch (Exception e) {
                    listenIn(1500);
                }
            }, 120);
        }
    };

    private final RecognitionListener listener = new RecognitionListener() {
        @Override public void onReadyForSpeech(Bundle params) {}
        @Override public void onBeginningOfSpeech() { lastActive = System.currentTimeMillis(); }
        @Override public void onRmsChanged(float rmsdB) {}
        @Override public void onBufferReceived(byte[] buffer) {}
        @Override public void onEvent(int eventType, Bundle params) {}
        @Override public void onEndOfSpeech() {}

        @Override
        public void onError(int error) {
            if (busy || speaking || paused) return;
            Diag.log("识别错误: " + error);
            consecErrors++;
            if (oneShot) oneShot = false;

            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                hasMic = false;
                setStatus(Loc.tr("⚠ 需要麦克风权限"));
                return;
            }

            // 服务没连上时框架会立刻回 ERROR_CLIENT，给几次退避重试的机会
            if (error == SpeechRecognizer.ERROR_CLIENT && clientRetries < 3) {
                clientRetries++;
                setStatus(Loc.tr("🎤 正在连接语音服务…"));
                Diag.log("语音: ERROR_CLIENT，第 " + clientRetries + " 次重试");
                listenIn(400L * clientRetries);
                return;
            }

            // 连续失败就收手，不要疯狂重试把界面卡死
            if (consecErrors >= 4 || voiceBroken) {
                voiceBroken = true;
                setStatus("⚠ 语音识别不可用（" + error + "）");
                setTarget("老师……这台手机的语音识别没响应。\n先用下面的输入栏跟我说吧。");
                Diag.log("语音: 连续失败，已停止重试");
                return;
            }
            if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) { listenIn(900); return; }
            if (error == SpeechRecognizer.ERROR_CLIENT) { return; }
            listenIn(600);
        }

        @Override
        public void onPartialResults(Bundle partialResults) {
            ArrayList<String> list = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            if (list == null || list.isEmpty()) return;
            String text = list.get(0);
            if (text == null || text.trim().isEmpty()) return;
            if (!awake && hasWake(text)) {
                wake();
                return;
            }
            if (awake) userLine.setText(Loc.tr("我：") + text);
        }

        @Override
        public void onResults(Bundle results) {
            ArrayList<String> list = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            String text = (list == null || list.isEmpty()) ? "" : list.get(0);
            if (text == null) text = "";
            text = text.trim();
            Diag.log("识别结果: 「" + text + "」");
            if (text.isEmpty()) { listenIn(300); return; }
            consecErrors = 0;
            clientRetries = 0;
            lastActive = System.currentTimeMillis();
            oneShot = false;
            if (!awake) {
                if (hasWake(text)) wake();
                else listenIn(250);
                return;
            }
            userLine.setText(Loc.tr("我：") + text);
            ask(text);
        }
    };

    private boolean hasWake(String text) {
        String t = text.replace(" ", "");
        return t.contains(wakeWord) || t.contains("会长") || t.contains("會長");
    }

    private void wake() {
        awake = true;
        lastActive = System.currentTimeMillis();
        setStatus(Loc.tr("🔴 会长已连接"));
        userLine.setText("");
        showExpression("微笑", true);
        String greet = Loc.tr("我在，老师。");
        setTarget(greet);
        speakThen(greet, () -> listenIn(150));
    }

    private final Runnable idleCheck = new Runnable() {
        @Override
        public void run() {
            if (awake && !busy && !speaking && System.currentTimeMillis() - lastActive > 120000) {
                awake = false;
                userLine.setText("");
                setStatus(alwaysListen ? Loc.tr("💤 叫「") + wakeWord + "」唤醒" : Loc.tr("🎤 点屏幕说话"));
                showExpression("困倦", true);
                setTarget("……（会长去休息了。想我了就再叫我一声）");
            }
            h.postDelayed(this, 5000);
        }
    };

    // ---------------------------------------------------------------- 对话

    private void ask(final String text) {
        Diag.log("提问: " + text + " · key=" + (!apiKey.isEmpty()));
        if (apiKey.isEmpty()) {
            setTarget("老师，我还没有钥匙……\n请点右上角的齿轮，把 DeepSeek 的 API Key 填进去。");
            return;
        }
        busy = true;
        setStatus(Loc.tr("⏳ 会长正在思考…"));
        showExpression("思考", true);
        setTarget("……");
        appendHistory("user", text);

        String vp = VoicePack.linesForPrompt(this);
        String voiceRule = vp.isEmpty() ? "" :
                "\n\n【可选原声台词】下面这些句子她有真人配音。如果某一句刚好贴合你的回答，"
                + "就直接原样输出那一句（一个字都不要改，包括标点），我会播放她的原声；"
                + "其余情况照常用自己的话说：\n" + vp;

        String langRule = "\n\n" + Loc.languageInstruction();
        AiClient.chat(apiKey, baseUrl, model, persona + "\n\n" + EXPR_RULE + voiceRule + langRule, history,
                new AiClient.Callback() {
            @Override
            public void onDelta(String fullSoFar) {
                String[] pe = splitEmotion(fullSoFar);
                if (pe[0] != null) showExpression(pe[0], true);
                streamTo(pe[1]);
            }

            @Override
            public void onDone(String full) {
                busy = false;
                Diag.log("回答完成: " + full.length() + " 字");
                String[] pe = splitEmotion(full);
                Diag.log("显示: 情绪=" + (pe[0] == null ? "无" : pe[0]) + " · 正文 " + pe[1].length() + " 字");
                if (pe[0] != null) showExpression(pe[0], true);
                streamTo(pe[1]);
                if (pe[1].isEmpty()) setTarget("……（会长张了张嘴，没说出话）");
                appendHistory("assistant", pe[1]);
                speakThen(pe[1], () -> {
                    if (voiceOn && vosk != null) {
                        vosk.resume();
                        setStatus(Loc.tr("🎤 在听…"));
                    } else {
                        setStatus(alwaysListen ? Loc.tr("🔴 在听") : Loc.tr("🎤 点麦克风或打字"));
                        if (alwaysListen) listenIn(180);
                    }
                });
            }

            @Override
            public void onError(String message) {
                busy = false;
                Diag.log("请求失败: " + message);
                setStatus(Loc.tr("⚠ 出了点问题"));
                showExpression("困倦", true);
                setTarget(message);
                if (alwaysListen) listenIn(2500);
            }
        });
    }

    private void appendHistory(String role, String content) {
        if (content == null || content.trim().isEmpty()) return;
        try {
            JSONObject o = new JSONObject();
            o.put("role", role);
            o.put("content", content);
            history.put(o);
            if (history.length() > 40) {
                JSONArray trimmed = new JSONArray();
                for (int i = history.length() - 40; i < history.length(); i++) trimmed.put(history.get(i));
                history = trimmed;
            }
            persistCurrent();
        } catch (Exception ignored) {}
    }

    // ---------------------------------------------------------------- TTS

    private final TextToSpeech.OnInitListener ttsInit = status -> {
        Diag.log("TTS 初始化状态: " + status);
        if (status != TextToSpeech.SUCCESS) {
            ttsReady = false;
            return;
        }
        Locale want = Loc.isChinese() ? Locale.SIMPLIFIED_CHINESE
                : ("ja".equals(Loc.lang()) ? Locale.JAPANESE : new Locale(Loc.lang()));
        int r = tts.setLanguage(want);
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            r = tts.setLanguage(Locale.SIMPLIFIED_CHINESE);
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.getDefault());
            }
        }
        // 用户选的音色
        String vn = prefs.getString("ttsVoice", "");
        if (!vn.isEmpty()) {
            try {
                for (android.speech.tts.Voice v : tts.getVoices()) {
                    if (vn.equals(v.getName())) { tts.setVoice(v); break; }
                }
            } catch (Throwable ignore) {}
        }
        tts.setPitch(prefs.getFloat("pitch", 1.08f));
        tts.setSpeechRate(prefs.getFloat("rate", 0.95f));
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String utteranceId) {}
            @Override public void onDone(String utteranceId) { onSpeechFinished(); }
            @Override public void onError(String utteranceId) { onSpeechFinished(); }
        });
        ttsReady = true;
        Diag.log("TTS 就绪: lang=" + tts.getLanguage() + " · 引擎=" + tts.getDefaultEngine());
    };

    private void initTts() {
        if (tts != null) {
            try { tts.stop(); tts.shutdown(); } catch (Throwable ignored) {}
            tts = null;
        }
        ttsReady = false;
        String eng = prefs.getString("ttsEngine", "");
        try {
            tts = eng.isEmpty()
                    ? new TextToSpeech(this, ttsInit)
                    : new TextToSpeech(this, ttsInit, eng);
        } catch (Throwable e) {
            Diag.log("TTS: 创建失败 " + e);
            tts = new TextToSpeech(this, ttsInit);
        }
    }

    private void pickTtsEngine() {
        try {
            List<TextToSpeech.EngineInfo> list = tts.getEngines();
            String[] names = new String[list.size()];
            for (int i = 0; i < list.size(); i++) {
                TextToSpeech.EngineInfo e = list.get(i);
                names[i] = e.label + "（" + e.name + "）";
            }
            new AlertDialog.Builder(this)
                    .setTitle("语音合成引擎")
                    .setItems(names, (d, w) -> {
                        prefs.edit().putString("ttsEngine", list.get(w).name).apply();
                        Diag.log("TTS: 切换引擎 " + list.get(w).name);
                        initTts();
                    })
                    .show();
        } catch (Throwable e) {
            Toast.makeText(this, Loc.tr("读不到引擎列表"), Toast.LENGTH_SHORT).show();
        }
    }

    private void pickTtsVoice() {
        try {
            java.util.Set<android.speech.tts.Voice> all = tts.getVoices();
            if (all == null || all.isEmpty()) {
                Toast.makeText(this, Loc.tr("这个引擎没有可选音色"), Toast.LENGTH_SHORT).show();
                return;
            }
            java.util.List<android.speech.tts.Voice> zh = new java.util.ArrayList<>();
            for (android.speech.tts.Voice v : all) {
                if (v.getLocale() != null && "zh".equals(v.getLocale().getLanguage())) zh.add(v);
            }
            if (zh.isEmpty()) zh.addAll(all);
            String[] names = new String[zh.size()];
            for (int i = 0; i < zh.size(); i++) names[i] = zh.get(i).getName();
            new AlertDialog.Builder(this)
                    .setTitle(Loc.tr("音色"))
                    .setItems(names, (d, w) -> {
                        prefs.edit().putString("ttsVoice", zh.get(w).getName()).apply();
                        initTts();
                        Toast.makeText(this, Loc.tr("音色已切换"), Toast.LENGTH_SHORT).show();
                    })
                    .show();
        } catch (Throwable e) {
            Toast.makeText(this, Loc.tr("读不到音色列表"), Toast.LENGTH_SHORT).show();
        }
    }

    private void speakThen(String text, Runnable after) {
        // 语音包里有这句的原声就直接播
        File clip = VoicePack.line(this, text);
        if (clip != null) {
            pendingAfterSpeech = after;
            speaking = true;
            setStatus(Loc.tr("🔊 说话中"));
            playVoice(clip, this::onSpeechFinished);
            return;
        }
        pendingAfterSpeech = after;
        if (!ttsReady || tts == null) {
            onSpeechFinished();
            return;
        }
        String clean = cleanForSpeech(text);
        if (clean.isEmpty()) {
            onSpeechFinished();
            return;
        }
        speaking = true;
        setStatus(Loc.tr("🔊 说话中"));
        try {
            tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "u" + (++utterSeq));
        } catch (Exception e) {
            onSpeechFinished();
        }
    }

    /** 播放语音包音频；播完回调 */
    private void playVoice(File f, Runnable after) {
        try {
            stopVoice();
            if (vosk != null) vosk.pause();
            voicePlayer = new android.media.MediaPlayer();
            voicePlayer.setDataSource(f.getAbsolutePath());
            voicePlayer.setOnCompletionListener(mp -> {
                stopVoice();
                if (after != null) after.run();
            });
            voicePlayer.setOnErrorListener((mp, what, extra) -> {
                Diag.log("语音包: 播放失败 " + what);
                stopVoice();
                if (after != null) after.run();
                return true;
            });
            voicePlayer.prepare();
            voicePlayer.start();
        } catch (Throwable e) {
            Diag.log("语音包: 异常 " + e);
            stopVoice();
            if (after != null) after.run();
        }
    }

    private void stopVoice() {
        try {
            if (voicePlayer != null) {
                voicePlayer.stop();
                voicePlayer.release();
            }
        } catch (Throwable ignored) {}
        voicePlayer = null;
    }

    private void onSpeechFinished() {
        h.post(() -> {
            speaking = false;
            lastActive = System.currentTimeMillis();
            Runnable r = pendingAfterSpeech;
            pendingAfterSpeech = null;
            if (r != null) r.run();
            else if (alwaysListen) listenIn(200);
        });
    }

    private String cleanForSpeech(String text) {
        if (text == null) return "";
        return text.replace("*", "")
                .replace("#", "")
                .replace("`", "")
                .replace("_", "")
                .replace(">", "")
                .replaceAll("\\s+", " ")
                .trim();
    }

    // ---------------------------------------------------------------- 交互

    private boolean voiceOn = false;
    private boolean voiceReady = false;
    private VoskEngine vosk;
    private android.media.MediaPlayer voicePlayer;
    private final java.util.concurrent.ExecutorService deco = java.util.concurrent.Executors.newSingleThreadExecutor();
    private int exprToken = 0;

    /** 语音键：按一下开离线聆听，再按一下停 */
    private void toggleVoice() {
        if (voiceOn) {
            voiceOn = false;
            if (vosk != null) vosk.pause();
            micBtn.setBackground(null);
            setStatus(Loc.tr("⌨ 已切回文字"));
            return;
        }
        boolean granted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        if (!granted) {
            hasMic = false;
            prefs.edit().putBoolean("micAsked", true).apply();
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        voiceOn = true;
        android.graphics.drawable.GradientDrawable on = new android.graphics.drawable.GradientDrawable();
        on.setColor(0x338FD6FF);
        on.setCornerRadius(dp(30));
        micBtn.setBackground(on);
        startOfflineVoice();
    }

    /** 第一次会解压模型，之后直接加载 */
    private void startOfflineVoice() {
        if (vosk == null) {
            setStatus(Loc.tr("⏳ 准备离线语音…"));
            vosk = new VoskEngine(this, new VoskEngine.Listener() {
                @Override public void onProgress(String msg) { setStatus("⏳ " + msg); }

                @Override public void onReady() {
                    voiceReady = true;
                    if (sr != null) {
                        try { sr.destroy(); } catch (Exception ignored) {}
                        sr = null;
                    }
                    Diag.log("离线语音: 就绪");
                    if (voiceOn) {
                        vosk.setAwake(false);
                        vosk.start();
                        setStatus(Loc.tr("🎤 在听… 说「") + wakeWord + "」");
                    }
                }

                @Override public void onWake() {
                    Diag.log("离线语音: 唤醒");
                    setStatus(Loc.tr("🔴 我在听"));
                    showExpression("微笑", true);
                    userLine.setText("");
                    File wake = VoicePack.clip(MainActivity.this, "wake");
                    if (wake != null) {
                        playVoice(wake, () -> {
                            if (voiceOn && vosk != null) vosk.resume();
                        });
                    }
                }

                @Override public void onPartial(String text) {
                    userLine.setText(Loc.tr("我：") + text);
                }

                @Override public void onUtterance(String text) {
                    Diag.log("离线语音: 听到「" + text + "」");
                    userLine.setText(Loc.tr("我：") + text);
                    if (vosk != null) vosk.pause();
                    awake = true;
                    lastActive = System.currentTimeMillis();
                    ask(text);
                }

                @Override public void onSleep() {
                    awake = false;
                    userLine.setText("");
                    setStatus(Loc.tr("🎤 在听… 说「") + wakeWord + "」");
                }

                @Override public void onError(String msg) {
                    Diag.log("离线语音: " + msg);
                    voiceOn = false;
                    micBtn.setBackground(null);
                    setStatus(Loc.tr("⚠ 语音没起来"));
                    setTarget(msg + "\n先用下面的输入栏跟我说吧。");
                }
            });
            vosk.setWakeWord(wakeWord);
            vosk.prepare();
        } else if (voiceReady) {
            vosk.setAwake(false);
            vosk.resume();
            vosk.start();
            setStatus(Loc.tr("🎤 在听… 说「") + wakeWord + "」");
        }
    }

    private void sendInput() {
        if (inputBox == null) return;
        String t = inputBox.getText().toString().trim();
        if (t.isEmpty()) return;
        inputBox.setText("");
        hideIme();
        awake = true;
        lastActive = System.currentTimeMillis();
        userLine.setText(Loc.tr("我：") + t);
        ask(t);
        root.postDelayed(this::immersive, 120);
    }

    private void hideIme() {
        try {
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(inputBox.getWindowToken(), 0);
            inputBox.clearFocus();
        } catch (Exception ignored) {}
    }

    private void onScreenTap() {
        if (speaking) {
            try { tts.stop(); } catch (Exception ignored) {}
            speaking = false;
        }
        if (!hasMic) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        lastActive = System.currentTimeMillis();
        toggleVoice();          // 点屏幕 = 开关语音，跟 🎤 一样
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_MIC) {
            hasMic = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            Diag.log("麦克风权限结果: " + hasMic);
            if (hasMic) {
                if (alwaysListen) { initVoice(); listenIn(700); }
                else startVoice();
            } else {
                setStatus(Loc.tr("⚠ 没有麦克风权限"));
                setTarget("老师……没有麦克风权限，我就听不见您了。\n可以再去设置里给我一次机会。");
            }
        }
    }

    // ---------------------------------------------------------------- 设置

    private String diagnostics() {
        StringBuilder sb = new StringBuilder(Loc.tr("本机引擎："));
        try {
            List<ResolveInfo> rs = getPackageManager().queryIntentServices(
                    new Intent("android.speech.RecognitionService"), 0);
            sb.append(Loc.tr("识别 ")).append(rs.size()).append(Loc.tr(" 个"));
            if (rs.size() > 0) sb.append("（").append(rs.get(0).serviceInfo.packageName).append("）");
        } catch (Exception e) {
            sb.append("识别 ?");
        }
        try {
            List<ResolveInfo> ts = getPackageManager().queryIntentServices(
                    new Intent("android.intent.action.TTS_SERVICE"), 0);
            sb.append(Loc.tr(" · 朗读 ")).append(ts.size()).append(Loc.tr(" 个"));
        } catch (Exception e) {
            sb.append(" · 朗读 ?");
        }
        return sb.toString();
    }

    private android.app.Dialog logDialog;
    private TextView logText;
    private Runnable logRefresh;

    private void showDiag() { openLog(); }

    /** 日志查看器：顶栏 🐞 或长按状态条打开，自动刷新 */
    private void openLog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(20), dp(20), dp(14));

        TextView title = new TextView(this);
        title.setText(Loc.tr("日志"));
        title.setTextSize(17f);
        title.setTextColor(uiText);
        box.addView(title);

        logText = new TextView(this);
        logText.setTextSize(9.5f);
        logText.setTextColor(0xFFBFD8F0);
        logText.setTextIsSelectable(true);
        logText.setTypeface(Typeface.MONOSPACE);
        logText.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable lbg = new GradientDrawable();
        lbg.setColor(0xFF0A0F18);
        lbg.setCornerRadius(dp(14));
        logText.setBackground(lbg);

        ScrollView sv = new ScrollView(this);
        sv.addView(logText);
        box.addView(sv, new LinearLayout.LayoutParams(MATCH, dp(380)));

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setPadding(0, dp(12), 0, 0);
        TextView copyBtn = pillButton(Loc.tr("复制"), 0x22FFFFFF, 0xFFEAF2FF);
        copyBtn.setOnClickListener(v -> {
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("lia-log", Diag.dump()));
                Toast.makeText(this, Loc.tr("已复制"), Toast.LENGTH_SHORT).show();
            } catch (Throwable ignore) {}
        });
        TextView refreshBtn = pillButton(Loc.tr("刷新"), 0x22FFFFFF, 0xFFEAF2FF);
        refreshBtn.setOnClickListener(v -> refreshLog());
        TextView closeBtn = pillButton(Loc.tr("关闭"), 0x22FFFFFF, 0xFFEAF2FF);
        closeBtn.setOnClickListener(v -> {
            if (logDialog != null) logDialog.dismiss();
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        blp.leftMargin = dp(3);
        blp.rightMargin = dp(3);
        btns.addView(copyBtn, blp);
        btns.addView(refreshBtn, blp);
        btns.addView(closeBtn, blp);
        box.addView(btns);

        GradientDrawable panel = new GradientDrawable();
        panel.setColor(0xF00E1420);
        panel.setCornerRadius(dp(26));
        panel.setStroke(dp(1), 0x40FFFFFF);
        box.setBackground(panel);

        logDialog = new android.app.Dialog(this);
        logDialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        logDialog.setContentView(box);
        logDialog.setOnDismissListener(d -> {
            if (logRefresh != null) h.removeCallbacks(logRefresh);
            logRefresh = null;
            logText = null;
        });
        logDialog.show();
        if (logDialog.getWindow() != null) {
            logDialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
            android.view.WindowManager.LayoutParams lp = logDialog.getWindow().getAttributes();
            lp.width = (int) (getResources().getDisplayMetrics().widthPixels * 0.92f);
            logDialog.getWindow().setAttributes(lp);
        }
        refreshLog();
    }

    private void refreshLog() {
        if (logText == null) return;
        String all = Diag.dump();
        String[] lines = all.split("\n");
        int from = Math.max(0, lines.length - 200);
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < lines.length; i++) sb.append(lines[i]).append('\n');
        logText.setText(sb.toString());
        if (logRefresh == null) {
            logRefresh = new Runnable() {
                @Override public void run() {
                    if (logText == null) return;
                    refreshLog();
                    h.postDelayed(this, 1500);
                }
            };
        }
        h.removeCallbacks(logRefresh);
        h.postDelayed(logRefresh, 1500);
    }

    /** 回忆：查看当前会话的全部对话 */
    private void openMemory() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(20), dp(20), dp(14));

        TextView title = new TextView(this);
        String tName = Loc.tr("回忆");
        JSONObject cur = findSession(sessionId);
        if (cur != null) tName = "回忆 · " + cur.optString("title", Loc.tr("新的对话"));
        title.setText(tName);
        title.setTextSize(17f);
        title.setTextColor(uiText);
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        box.addView(title);

        ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(12), 0, 0);

        if (history.length() == 0) {
            TextView empty = new TextView(this);
            empty.setText(Loc.tr("还没有说过话……"));
            empty.setTextColor(0x99FFFFFF);
            empty.setTextSize(13f);
            list.addView(empty);
        }
        for (int i = 0; i < history.length(); i++) {
            JSONObject m = history.optJSONObject(i);
            if (m == null) continue;
            boolean isUser = "user".equals(m.optString("role"));
            TextView tv = new TextView(this);
            tv.setText((isUser ? Loc.tr("我：") : Loc.tr("会长：")) + m.optString("content", ""));
            tv.setTextSize(13.5f);
            tv.setTextColor(isUser ? alpha(uiText, 0xAA) : uiText);
            tv.setPadding(dp(12), dp(10), dp(12), dp(10));
            GradientDrawable rowBg = new GradientDrawable();
            rowBg.setColor(isUser ? 0x14FFFFFF : alpha(accent, 0x1A));
            rowBg.setCornerRadius(dp(14));
            tv.setBackground(rowBg);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(MATCH, WRAP);
            rlp.topMargin = dp(8);
            list.addView(tv, rlp);
        }
        sv.addView(list);

        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, dp(360));
        slp.topMargin = dp(12);
        box.addView(sv, slp);

        TextView close = pillButton(Loc.tr("关闭"), 0x22FFFFFF, 0xFFEAF2FF);
        close.setOnClickListener(v -> memoryDialog.dismiss());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(MATCH, WRAP);
        clp.topMargin = dp(10);
        box.addView(close, clp);

        GradientDrawable panel = new GradientDrawable();
        panel.setColor(0xF00E1420);
        panel.setCornerRadius(dp(28));
        panel.setStroke(dp(1), 0x40FFFFFF);
        box.setBackground(panel);

        memoryDialog = new android.app.Dialog(this);
        memoryDialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        memoryDialog.setContentView(box);
        memoryDialog.show();
        if (memoryDialog.getWindow() != null) {
            memoryDialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
            android.view.WindowManager.LayoutParams lp = memoryDialog.getWindow().getAttributes();
            lp.width = (int) (getResources().getDisplayMetrics().widthPixels * 0.9f);
            memoryDialog.getWindow().setAttributes(lp);
        }
    }

    private android.app.Dialog memoryDialog;

    private void openExpressionMenu() {
        String[] items = new String[EXPRS.length];
        for (int i = 0; i < EXPRS.length; i++) {
            String saved = prefs.getString("expr_" + EXPRS[i], null);
            items[i] = EXPRS[i] + (saved == null ? "　（用主立绘）" : "　（已设置）");
        }
        new AlertDialog.Builder(this)
                .setTitle(Loc.tr("给表情指定差分图片"))
                .setItems(items, (d, which) -> {
                    pendingExpr = EXPRS[which];
                    pickImage();
                })
                .setNegativeButton(Loc.tr("关闭"), null)
                .show();
    }

    // ---------------------------------------------------------------- 多会话

    private void initSessions() {
        try {
            String raw = prefs.getString("sessions", "");
            if (raw != null && !raw.isEmpty()) sessions = new JSONArray(raw);
        } catch (Exception ignored) {}
        if (sessions.length() == 0) {
            createSession();
            return;
        }
        long want = prefs.getLong("curSession", 0L);
        JSONObject cur = findSession(want);
        if (cur == null) cur = sessions.optJSONObject(0);
        if (cur != null) {
            sessionId = cur.optLong("id", 0L);
            JSONArray m = cur.optJSONArray("msgs");
            history = (m == null) ? new JSONArray() : m;
        }
    }

    private JSONObject findSession(long id) {
        for (int i = 0; i < sessions.length(); i++) {
            JSONObject o = sessions.optJSONObject(i);
            if (o != null && o.optLong("id", 0) == id) return o;
        }
        return null;
    }

    private void saveSessions() {
        prefs.edit().putString("sessions", sessions.toString()).putLong("curSession", sessionId).apply();
    }

    private void createSession() {
        sessionId = System.currentTimeMillis();
        JSONObject o = new JSONObject();
        try {
            o.put("id", sessionId);
            o.put("title", Loc.tr("新的对话"));
            o.put("at", sessionId);
            o.put("msgs", new JSONArray());
        } catch (Exception ignored) {}
        sessions.put(o);
        history = new JSONArray();
        saveSessions();
        Diag.log("会话: 新建 " + sessionId);
    }

    /** 把当前 history 写回当前会话，并从第一条用户消息生成标题 */
    private void persistCurrent() {
        JSONObject o = findSession(sessionId);
        if (o == null) {
            createSession();
            o = findSession(sessionId);
        }
        if (o == null) return;
        try {
            o.put("msgs", history);
            String title = o.optString("title", Loc.tr("新的对话"));
            if (Loc.tr("新的对话").equals(title)) {
                for (int i = 0; i < history.length(); i++) {
                    JSONObject m = history.optJSONObject(i);
                    if (m != null && "user".equals(m.optString("role"))) {
                        String c = m.optString("content", "").trim();
                        if (!c.isEmpty()) {
                            o.put("title", c.length() > 14 ? c.substring(0, 14) + "…" : c);
                        }
                        break;
                    }
                }
            }
            o.put("at", System.currentTimeMillis());
        } catch (Exception ignored) {}
        saveSessions();
    }

    private void showLastMessage() {
        if (dialogueBox == null) return;
        String last = "";
        for (int i = history.length() - 1; i >= 0; i--) {
            JSONObject m = history.optJSONObject(i);
            if (m != null && "assistant".equals(m.optString("role"))) {
                last = m.optString("content", "");
                break;
            }
        }
        userLine.setText("");
        if (last.isEmpty()) {
            setTarget(Loc.tr("老师……我在这儿。"));
            return;
        }
        String[] pe = splitEmotion(last);
        if (pe[0] != null) showExpression(pe[0], false);
        setTarget(pe[1]);
    }

    private void switchSession(long id) {
        JSONObject o = findSession(id);
        if (o == null) return;
        if (sessionId != id && !history.toString().isEmpty()) {
            persistCurrent();
        }
        sessionId = id;
        JSONArray m = o.optJSONArray("msgs");
        history = (m == null) ? new JSONArray() : m;
        saveSessions();
        showLastMessage();
        setStatus(alwaysListen ? Loc.tr("🔴 已切换对话") : Loc.tr("🎤 点麦克风或打字"));
        Diag.log("会话: 切到 " + id);
    }

    private void deleteSession(long id) {
        JSONArray keep = new JSONArray();
        for (int i = 0; i < sessions.length(); i++) {
            JSONObject o = sessions.optJSONObject(i);
            if (o != null && o.optLong("id", 0) != id) keep.put(o);
        }
        sessions = keep;
        if (sessionId == id) {
            if (sessions.length() == 0) createSession();
            else switchSession(sessions.optJSONObject(0).optLong("id", 0));
        }
        saveSessions();
        Diag.log("会话: 删除 " + id);
    }

    /** 会话列表：圆角面板，点切换、长按删除 */
    private void openSessions() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(20), dp(20), dp(14));

        TextView title = new TextView(this);
        title.setText(Loc.tr("对话"));
        title.setTextSize(18f);
        title.setTextColor(0xFFF2F6FF);
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        box.addView(title);

        TextView fresh = pillButton(Loc.tr("＋ 新对话"), 0xFF8FD6FF, 0xFF08101C);
        fresh.setOnClickListener(v -> {
            persistCurrent();
            createSession();
            userLine.setText("");
            setTarget(Loc.tr("老师，我们重新开始吧。"));
            sessionDialog.dismiss();
        });
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(MATCH, WRAP);
        flp.topMargin = dp(12);
        box.addView(fresh, flp);

        ScrollView sv = new ScrollView(this);
        LinearLayout listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        sv.addView(listBox);

        for (int i = 0; i < sessions.length(); i++) {
            JSONObject o = sessions.optJSONObject(i);
            if (o == null) continue;
            final long id = o.optLong("id", 0);
            String t = o.optString("title", Loc.tr("新的对话"));
            int n = o.optJSONArray("msgs") == null ? 0 : o.optJSONArray("msgs").length();
            boolean cur = id == sessionId;

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(14), dp(12), dp(14), dp(12));
            GradientDrawable rb = new GradientDrawable();
            rb.setColor(cur ? 0x2A8FD6FF : 0x14FFFFFF);
            rb.setCornerRadius(dp(16));
            rb.setStroke(dp(1), cur ? 0x668FD6FF : 0x1AFFFFFF);
            row.setBackground(rb);

            TextView name = new TextView(this);
            name.setText((cur ? "● " : "") + t);
            name.setTextSize(14.5f);
            name.setTextColor(cur ? 0xFFBFE6FF : 0xFFE3ECF8);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(name);

            TextView meta = new TextView(this);
            meta.setText(n / 2 + " 轮 · " + android.text.format.DateFormat.format("MM-dd HH:mm", id));
            meta.setTextSize(11f);
            meta.setTextColor(0x77FFFFFF);
            row.addView(meta);

            row.setOnClickListener(v -> {
                switchSession(id);
                sessionDialog.dismiss();
            });
            row.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this)
                        .setTitle(Loc.tr("删除这个对话？"))
                        .setPositiveButton(Loc.tr("删除"), (d, w) -> { deleteSession(id); sessionDialog.dismiss(); openSessions(); })
                        .setNegativeButton(Loc.tr("取消"), null)
                        .show();
                return true;
            });

            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(MATCH, WRAP);
            rlp.topMargin = dp(8);
            listBox.addView(row, rlp);
        }

        LinearLayout.LayoutParams svlp = new LinearLayout.LayoutParams(MATCH, 0, 1f);
        svlp.topMargin = dp(12);
        box.addView(sv, svlp);

        TextView close = pillButton(Loc.tr("关闭"), 0x22FFFFFF, 0xFFEAF2FF);
        close.setOnClickListener(v -> sessionDialog.dismiss());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(MATCH, WRAP);
        clp.topMargin = dp(10);
        box.addView(close, clp);

        sv.setBackground(null);
        sv.setMinimumHeight(dp(120));
        box.setMinimumWidth(getResources().getDisplayMetrics().widthPixels * 3 / 4);
        GradientDrawable panel = new GradientDrawable();
        panel.setColor(0xF00E1420);
        panel.setCornerRadius(dp(28));
        panel.setStroke(dp(1), 0x40FFFFFF);
        box.setBackground(panel);

        sessionDialog = new android.app.Dialog(this);
        sessionDialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        sessionDialog.setContentView(box);
        sessionDialog.show();
        if (sessionDialog.getWindow() != null) {
            sessionDialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
            android.view.WindowManager.LayoutParams lp = sessionDialog.getWindow().getAttributes();
            lp.width = (int) (getResources().getDisplayMetrics().widthPixels * 0.9f);
            sessionDialog.getWindow().setAttributes(lp);
        }
    }

    private android.app.Dialog sessionDialog;

    /** 圆角卡片式设置面板 */
    private void pickLanguage() {
        new AlertDialog.Builder(this)
                .setTitle(Loc.tr("语言"))
                .setItems(Loc.NAMES, (d, w) -> {
                    prefs.edit().putString("lang", Loc.CODES[w]).apply();
                    Loc.setLang(Loc.CODES[w]);
                    Diag.log("语言: " + Loc.CODES[w]);
                    recreate();
                })
                .setNegativeButton(Loc.tr("取消"), null)
                .show();
    }

    private void openSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(22), dp(22), dp(16));

        TextView title = new TextView(this);
        title.setText(Loc.tr("设置"));
        title.setTextSize(19f);
        title.setTextColor(0xFFF2F6FF);
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        title.setPadding(0, 0, 0, dp(6));
        box.addView(title);

        box.addView(label(Loc.tr("语言")));
        TextView langBtn = pillButton(Loc.currentName(), 0x22FFFFFF, 0xFFEAF2FF);
        langBtn.setOnClickListener(v -> pickLanguage());
        box.addView(langBtn, matchWrap(dp(6)));

        box.addView(label(Loc.tr("AI 接口（OpenAI 兼容）")));
        EditText keyEdit = new EditText(this);
        keyEdit.setText(apiKey);
        keyEdit.setHint("sk-...");
        keyEdit.setHintTextColor(0x55FFFFFF);
        keyEdit.setTextColor(0xFFEAF2FF);
        keyEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        keyEdit.setBackground(fieldBg());
        keyEdit.setPadding(dp(14), dp(10), dp(14), dp(10));
        box.addView(keyEdit, matchWrap(dp(6)));

        box.addView(label(Loc.tr("接口地址")));
        EditText baseEdit = new EditText(this);
        baseEdit.setText(baseUrl);
        baseEdit.setTextColor(0xFFEAF2FF);
        baseEdit.setHintTextColor(0x55FFFFFF);
        baseEdit.setHint("https://api.deepseek.com");
        baseEdit.setBackground(fieldBg());
        baseEdit.setPadding(dp(14), dp(10), dp(14), dp(10));
        baseEdit.setInputType(InputType.TYPE_CLASS_TEXT);
        box.addView(baseEdit, matchWrap(dp(6)));

        box.addView(label(Loc.tr("模型")));
        EditText modelEdit = new EditText(this);
        modelEdit.setText(model);
        modelEdit.setTextColor(0xFFEAF2FF);
        modelEdit.setHintTextColor(0x55FFFFFF);
        modelEdit.setHint("deepseek-chat");
        modelEdit.setBackground(fieldBg());
        modelEdit.setPadding(dp(14), dp(10), dp(14), dp(10));
        modelEdit.setInputType(InputType.TYPE_CLASS_TEXT);
        box.addView(modelEdit, matchWrap(dp(6)));

        // 快速预设
        LinearLayout presets = new LinearLayout(this);
        presets.setOrientation(LinearLayout.HORIZONTAL);
        presets.setPadding(0, dp(8), 0, 0);
        String[][] presetList = {
                {"DeepSeek", "https://api.deepseek.com", "deepseek-chat"},
                {"OpenAI", "https://api.openai.com/v1", "gpt-4o-mini"},
                {"OpenRouter", "https://openrouter.ai/api/v1", "openai/gpt-4o-mini"},
                {"智谱", "https://open.bigmodel.cn/api/paas/v4", "glm-4-flash"},
                {"通义", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus"},
                {"本地", "http://127.0.0.1:11434/v1", "qwen2.5"}
        };
        for (String[] pre : presetList) {
            TextView b = pillButton(pre[0], 0x1AFFFFFF, 0xFFEAF2FF);
            b.setTextSize(11f);
            b.setPadding(dp(10), dp(8), dp(10), dp(8));
            b.setOnClickListener(v -> {
                baseEdit.setText(pre[1]);
                modelEdit.setText(pre[2]);
            });
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, WRAP, 1f);
            blp.leftMargin = dp(3);
            blp.rightMargin = dp(3);
            presets.addView(b, blp);
        }
        box.addView(presets);


        box.addView(label(Loc.tr("界面颜色（点色块换色）")));
        final int[] picked = {uiBg, accent, uiText};
        final String[] colorNames = {Loc.tr("背景色"), Loc.tr("强调色"), Loc.tr("文字色")};
        final View[] swatches = new View[3];
        LinearLayout colorRow = new LinearLayout(this);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int ci = 0; ci < 3; ci++) {
            final int idx = ci;
            final TextView sw = new TextView(this);
            sw.setText(colorNames[ci]);
            sw.setTextSize(11f);
            sw.setTextColor(0xFFEAF2FF);
            sw.setGravity(Gravity.CENTER);
            GradientDrawable sg = new GradientDrawable();
            sg.setColor(picked[idx]);
            sg.setCornerRadius(dp(14));
            sg.setStroke(dp(1), 0x55FFFFFF);
            sw.setBackground(sg);
            sw.setPadding(dp(6), dp(14), dp(6), dp(14));
            sw.setOnClickListener(v -> ColorPicker.show(this, colorNames[idx], picked[idx], c -> {
                picked[idx] = c;
                GradientDrawable ng = new GradientDrawable();
                ng.setColor(c);
                ng.setCornerRadius(dp(14));
                ng.setStroke(dp(1), 0x55FFFFFF);
                sw.setBackground(ng);
            }));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WRAP, 1f);
            clp.leftMargin = dp(3);
            clp.rightMargin = dp(3);
            colorRow.addView(sw, clp);
            swatches[idx] = sw;
        }
        box.addView(colorRow, matchWrap(dp(6)));

        box.addView(label(Loc.tr("唤醒词")));
        EditText wakeEdit = new EditText(this);
        wakeEdit.setText(wakeWord);
        wakeEdit.setTextColor(0xFFEAF2FF);
        wakeEdit.setBackground(fieldBg());
        wakeEdit.setPadding(dp(14), dp(10), dp(14), dp(10));
        box.addView(wakeEdit, matchWrap(dp(6)));

        box.addView(label(Loc.tr("人格（系统提示词）")));
        EditText personaEdit = new EditText(this);
        personaEdit.setText(persona);
        personaEdit.setTextColor(0xFFEAF2FF);
        personaEdit.setTextSize(13f);
        personaEdit.setMinLines(4);
        personaEdit.setMaxLines(9);
        personaEdit.setBackground(fieldBg());
        personaEdit.setPadding(dp(14), dp(10), dp(14), dp(10));
        personaEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        box.addView(personaEdit, matchWrap(dp(6)));

        LinearLayout personaRow = new LinearLayout(this);
        personaRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView importPersona = pillButton(Loc.tr("导入人格文件"), 0x22FFFFFF, 0xFFEAF2FF);
        importPersona.setTextSize(12f);
        importPersona.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            try {
                startActivityForResult(i, REQ_PERSONA);
            } catch (Exception e) {
                Toast.makeText(this, Loc.tr("没有文件选择器"), Toast.LENGTH_SHORT).show();
            }
        });
        personaRow.addView(importPersona, new LinearLayout.LayoutParams(WRAP, WRAP));
        box.addView(personaRow, matchWrap(dp(6)));

        CheckBox always = new CheckBox(this);
        always.setText(Loc.tr("常驻监听（开着就不用点，喊「") + wakeWord + Loc.tr("」唤醒）"));
        always.setTextSize(13f);
        always.setTextColor(0xCCEAF2FF);
        always.setButtonTintList(android.content.res.ColorStateList.valueOf(0xFF8FD6FF));
        always.setChecked(alwaysListen);
        always.setPadding(0, dp(10), 0, 0);
        box.addView(always);

        // ---- 麦克风权限 ----
        boolean micOk = hasMic || checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        LinearLayout micRow = new LinearLayout(this);
        micRow.setOrientation(LinearLayout.HORIZONTAL);
        micRow.setGravity(Gravity.CENTER_VERTICAL);
        micRow.setPadding(0, dp(14), 0, 0);

        TextView micState = new TextView(this);
        micState.setText(micOk ? Loc.tr("麦克风：已授权") : Loc.tr("麦克风：未授权"));
        micState.setTextSize(13f);
        micState.setTextColor(micOk ? 0xFF8FE3B0 : 0xFFFFB4A8);
        LinearLayout.LayoutParams mslp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        micRow.addView(micState, mslp);

        TextView micBtn = pillButton(micOk ? Loc.tr("已开启") : Loc.tr("去授权"), micOk ? 0x228FE3B0 : 0xFF8FD6FF, micOk ? 0xFF8FE3B0 : 0xFF08101C);
        micBtn.setOnClickListener(v -> {
            boolean ok = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
            if (ok) {
                hasMic = true;
                Toast.makeText(this, Loc.tr("已经授权了"), Toast.LENGTH_SHORT).show();
                return;
            }
            boolean asked = prefs.getBoolean("micAsked", false);
            if (!asked) {
                prefs.edit().putBoolean("micAsked", true).apply();
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
                Diag.log("权限: 主动申请麦克风");
            } else {
                // 问过还是没给，只能去系统设置里手动开
                Diag.log("权限: 跳系统设置");
                try {
                    Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + getPackageName()));
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                    Toast.makeText(this, Loc.tr("在「权限 → 麦克风」里选允许"), Toast.LENGTH_LONG).show();
                } catch (Exception e) {
                    Toast.makeText(this, Loc.tr("打不开系统设置"), Toast.LENGTH_SHORT).show();
                }
            }
        });
        micRow.addView(micBtn);
        box.addView(micRow);

        // ---- 语音合成 ----
        LinearLayout ttsRow = new LinearLayout(this);
        ttsRow.setOrientation(LinearLayout.HORIZONTAL);
        ttsRow.setGravity(Gravity.CENTER_VERTICAL);
        ttsRow.setPadding(0, dp(14), 0, 0);

        String engNow = prefs.getString("ttsEngine", "");
        TextView ttsLabel = new TextView(this);
        ttsLabel.setText(engNow.isEmpty() ? Loc.tr("语音合成（系统默认）") : "语音合成（" + engNow + "）");
        ttsLabel.setTextSize(12f);
        ttsLabel.setTextSize(13f);
        ttsLabel.setTextColor(0xCCEAF2FF);
        ttsRow.addView(ttsLabel, new LinearLayout.LayoutParams(0, WRAP, 1f));

        TextView engineBtn = pillButton(Loc.tr("引擎"), 0x22FFFFFF, 0xFFEAF2FF);
        engineBtn.setOnClickListener(v -> pickTtsEngine());
        ttsRow.addView(engineBtn);

        TextView voiceBtn = pillButton(Loc.tr("音色"), 0x22FFFFFF, 0xFFEAF2FF);
        voiceBtn.setOnClickListener(v -> pickTtsVoice());
        LinearLayout.LayoutParams vblp = new LinearLayout.LayoutParams(WRAP, WRAP);
        vblp.leftMargin = dp(8);
        ttsRow.addView(voiceBtn, vblp);
        box.addView(ttsRow);

        TextView pitchLabel = label(Loc.tr("音调 ") + String.format(Locale.CHINA, "%.2f", prefs.getFloat("pitch", 1.08f)));
        box.addView(pitchLabel);
        android.widget.SeekBar pitchBar = new android.widget.SeekBar(this);
        pitchBar.setMax(120);
        pitchBar.setProgress((int) ((prefs.getFloat("pitch", 1.08f) - 0.5f) * 100));
        pitchBar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar sb, int p, boolean fromUser) {
                float v = 0.5f + p / 100f;
                pitchLabel.setText(Loc.tr("音调 ") + String.format(Locale.CHINA, "%.2f", v));
                prefs.edit().putFloat("pitch", v).apply();
                if (tts != null) tts.setPitch(v);
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar sb) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar sb) {}
        });
        box.addView(pitchBar);

        TextView rateLabel = label(Loc.tr("语速 ") + String.format(Locale.CHINA, "%.2f", prefs.getFloat("rate", 0.95f)));
        box.addView(rateLabel);
        android.widget.SeekBar rateBar = new android.widget.SeekBar(this);
        rateBar.setMax(100);
        rateBar.setProgress((int) ((prefs.getFloat("rate", 0.95f) - 0.5f) * 100));
        rateBar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar sb, int p, boolean fromUser) {
                float v = 0.5f + p / 100f;
                rateLabel.setText(Loc.tr("语速 ") + String.format(Locale.CHINA, "%.2f", v));
                prefs.edit().putFloat("rate", v).apply();
                if (tts != null) tts.setSpeechRate(v);
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar sb) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar sb) {}
        });
        box.addView(rateBar);

        String packName = VoicePack.name(this);
        TextView packInfo = label(packName == null ? Loc.tr("语音包：未安装") : Loc.tr("语音包：") + packName);
        packInfo.setTextColor(0x88FFFFFF);
        box.addView(packInfo);

        TextView importBtn = pillButton(Loc.tr("导入语音包（zip）"), 0x22FFFFFF, 0xFFEAF2FF);
        importBtn.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            try {
                startActivityForResult(i, REQ_PACK);
            } catch (Exception e) {
                Toast.makeText(this, Loc.tr("没有文件选择器"), Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(MATCH, WRAP);
        ilp.topMargin = dp(14);
        box.addView(importBtn, ilp);

        TextView testBtn = pillButton(Loc.tr("语音自检（试不同参数）"), 0x22FFFFFF, 0xFFEAF2FF);
        testBtn.setOnClickListener(v -> {
            Toast.makeText(this, Loc.tr("开始自检，约 25 秒"), Toast.LENGTH_LONG).show();
            voiceSelfTest();
        });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        tlp.topMargin = dp(14);
        box.addView(testBtn, tlp);

        TextView info = label(diagnostics());
        info.setTextColor(0x55FFFFFF);
        box.addView(info);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, dp(16), 0, 0);

        TextView exprBtn = pillButton(Loc.tr("表情差分"), 0x22FFFFFF, 0xFFEAF2FF);
        exprBtn.setOnClickListener(v -> { dialog.dismiss(); openExpressionMenu(); });
        TextView mainBtn = pillButton(Loc.tr("换主立绘"), 0x22FFFFFF, 0xFFEAF2FF);
        mainBtn.setOnClickListener(v -> { dialog.dismiss(); pendingExpr = null; pickImage(); });
        actions.addView(exprBtn, weightWrap());
        actions.addView(mainBtn, weightWrap());
        box.addView(actions);

        LinearLayout actions2 = new LinearLayout(this);
        actions2.setOrientation(LinearLayout.HORIZONTAL);
        actions2.setPadding(0, dp(10), 0, 0);

        TextView cancel = pillButton(Loc.tr("取消"), 0x22FFFFFF, 0xFFEAF2FF);
        cancel.setOnClickListener(v -> dialog.dismiss());
        TextView save = pillButton(Loc.tr("保存"), 0xFF8FD6FF, 0xFF08101C);
        save.setOnClickListener(v -> {
            apiKey = keyEdit.getText().toString().trim();
            baseUrl = baseEdit.getText().toString().trim();
            if (baseUrl.isEmpty()) baseUrl = "https://api.deepseek.com";
            model = modelEdit.getText().toString().trim();
            if (model.isEmpty()) model = "deepseek-chat";
            int newBg = picked[0];
            int newAccent = picked[1];
            int newText = picked[2];
            boolean colorChanged = newBg != uiBg || newAccent != accent || newText != uiText;
            uiBg = newBg;
            accent = newAccent;
            uiText = newText;
            String w2 = wakeEdit.getText().toString().trim();
            wakeWord = w2.isEmpty() ? "会长" : w2;
            String p2 = personaEdit.getText().toString().trim();
            persona = p2.isEmpty() ? DEFAULT_PERSONA : p2;
            boolean al = always.isChecked();
            prefs.edit()
                    .putString("apiKey", apiKey)
                    .putString("baseUrl", baseUrl)
                    .putString("model", model)
                    .putInt("colorBg", uiBg)
                    .putInt("colorAccent", accent)
                    .putInt("colorText", uiText)
                    .putString("wake", wakeWord)
                    .putString("persona", persona)
                    .putBoolean("alwaysListen", al)
                    .apply();
            boolean wasListening = alwaysListen;
            alwaysListen = al;
            if (al && !wasListening) { initVoice(); listenIn(400); }
            Diag.log("设置已保存 · 有Key=" + (!apiKey.isEmpty()) + " · 常驻=" + al
                    + " · 接口=" + baseUrl + " · 模型=" + model);
            setStatus(al ? Loc.tr("💤 叫「") + wakeWord + "」唤醒" : Loc.tr("🎤 点麦克风或打字"));
            Toast.makeText(this, apiKey.isEmpty() ? Loc.tr("Key 还空着") : Loc.tr("保存好了"), Toast.LENGTH_SHORT).show();
            dialog.dismiss();
            if (colorChanged) recreate();
        });
        actions2.addView(cancel, weightWrap());
        actions2.addView(save, weightWrap());
        box.addView(actions2);

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        sv.setBackground(roundBg(28, 0xF00E1420, 0x40FFFFFF));

        dialog = new android.app.Dialog(this);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        dialog.setContentView(sv);
        dialog.setCanceledOnTouchOutside(true);
        android.view.Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
            android.view.WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = (int) (getResources().getDisplayMetrics().widthPixels * 0.92f);
            lp.height = android.view.WindowManager.LayoutParams.WRAP_CONTENT;
            w.setAttributes(lp);
        }
        dialog.show();
        if (dialog.getWindow() != null) {
            android.view.WindowManager.LayoutParams lp = dialog.getWindow().getAttributes();
            lp.width = (int) (getResources().getDisplayMetrics().widthPixels * 0.92f);
            lp.height = android.view.WindowManager.LayoutParams.WRAP_CONTENT;
            dialog.getWindow().setAttributes(lp);
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
        }
    }

    private android.app.Dialog dialog;

    private GradientDrawable roundBg(float radiusDp, int color, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    private GradientDrawable fieldBg() {
        return roundBg(16, 0xFF141C2A, 0x33FFFFFF);
    }

    private TextView pillButton(String text, int bg, int fg) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(14f);
        t.setTextColor(fg);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), dp(12), dp(16), dp(12));
        t.setBackground(roundBg(22, bg, 0));
        return t;
    }

    private LinearLayout.LayoutParams weightWrap() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        lp.leftMargin = dp(4);
        lp.rightMargin = dp(4);
        return lp;
    }

    private LinearLayout.LayoutParams matchWrap(int topMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.topMargin = topMargin;
        return lp;
    }
}
