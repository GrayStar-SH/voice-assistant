package com.lia.assistant;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;
import org.vosk.LibVosk;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 离线语音：Vosk 中文小模型 + AudioRecord，自带耳朵，不依赖任何第三方 App。
 * 唤醒词在后台常听；说完一句自动断句送出去。
 */
public class VoskEngine {

    public interface Listener {
        void onReady();
        void onProgress(String msg);
        void onWake();
        void onPartial(String text);
        void onUtterance(String text);
        void onSleep();
        void onError(String msg);
    }

    private static final int RATE = 16000;

    private final Context ctx;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());

    private Model model;
    private Recognizer rec;
    private AudioRecord audio;
    private Thread thread;
    private volatile boolean running = false;
    private volatile boolean paused = false;
    private volatile boolean awake = false;
    private volatile String wakeWord = "会长";
    /** 只允许录音线程碰 recognizer：其它线程通过这个标记请求 reset */
    private volatile boolean needReset = false;

    public VoskEngine(Context ctx, Listener listener) {
        this.ctx = ctx.getApplicationContext();
        this.listener = listener;
    }

    public void setWakeWord(String w) { this.wakeWord = w; }

    public void setAwake(boolean a) {
        awake = a;
        needReset = true;      // 交给录音线程去 reset
    }

    public void pause() { paused = true; }

    public void resume() {
        needReset = true;
        paused = false;
    }

    public boolean isRunning() { return running; }

    /** 在后台加载模型；第一次会从 assets 里解压出来 */
    public void prepare() {
        new Thread(() -> {
            try {
                LibVosk.setLogLevel(org.vosk.LogLevel.WARNINGS);
                File dir = new File(ctx.getFilesDir(), "model");
                if (!new File(dir, "conf").exists()) {
                    post(() -> listener.onProgress("正在安装语音模型…"));
                    extract(dir);
                }
                post(() -> listener.onProgress("正在加载模型…"));
                model = new Model(dir.getAbsolutePath());
                rec = new Recognizer(model, RATE);
                rec.setWords(false);
                post(listener::onReady);
                Diag.log("离线语音: 模型就绪 " + dir.getAbsolutePath());
            } catch (Throwable e) {
                Diag.log("离线语音: 模型失败 " + e);
                post(() -> listener.onError("离线模型加载失败：" + e));
            }
        }, "vosk-prepare").start();
    }

    public void start() {
        if (running || rec == null) return;
        running = true;
        thread = new Thread(this::loop, "vosk-listen");
        thread.start();
    }

    public void stop() {
        running = false;
        try {
            if (audio != null) {
                audio.stop();
                audio.release();
            }
        } catch (Throwable ignored) {}
        audio = null;
        Diag.log("离线语音: 停止监听");
    }

    public void release() {
        stop();
        try { if (rec != null) rec.close(); } catch (Throwable ignored) {}
        try { if (model != null) model.close(); } catch (Throwable ignored) {}
        rec = null;
        model = null;
    }

    private void loop() {
        try {
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int bufSize = Math.max(min, RATE * 2);   // 约 1 秒
            audio = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufSize);
            if (audio.getState() != AudioRecord.STATE_INITIALIZED) {
                post(() -> listener.onError("麦克风打不开"));
                running = false;
                return;
            }
            audio.startRecording();
            Diag.log("离线语音: 开始监听");

            short[] sBuf = new short[1600];              // 100ms
            byte[] bBuf = new byte[3200];
            String lastPartial = "";
            long lastChange = 0;
            boolean hadSpeech = false;
            long lastVoice = System.currentTimeMillis();
            while (running) {
                if (paused) {
                    sleep(40);
                    continue;
                }
                if (needReset) {
                    needReset = false;
                    try { rec.reset(); } catch (Throwable ignored) {}
                    lastPartial = "";
                    hadSpeech = false;
                }
                int n = audio.read(sBuf, 0, sBuf.length);
                if (n <= 0) continue;
                for (int i = 0; i < n; i++) {
                    bBuf[2 * i] = (byte) (sBuf[i] & 0xff);
                    bBuf[2 * i + 1] = (byte) ((sBuf[i] >> 8) & 0xff);
                }
                boolean end = rec.acceptWaveForm(bBuf, n * 2);

                if (!awake) {
                    String p = textOf(rec.getPartialResult(), "partial");
                    if (p != null && p.contains(wakeWord)) {
                        awake = true;
                        lastPartial = "";
                        hadSpeech = false;
                        lastChange = System.currentTimeMillis();
                        lastVoice = lastChange;
                        try { rec.reset(); } catch (Throwable ignored) {}
                        post(listener::onWake);
                    }
                    continue;   // 睡眠状态只关心唤醒词
                }

                long now = System.currentTimeMillis();
                String p = textOf(rec.getPartialResult(), "partial");
                if (p != null && !p.isEmpty()) {
                    if (!p.equals(lastPartial)) {
                        lastPartial = p;
                        lastChange = now;
                        hadSpeech = true;
                        post(() -> listener.onPartial(p));
                    }
                    lastVoice = now;
                }

                if (end) {
                    String t = textOf(rec.getResult(), "text");
                    try { rec.reset(); } catch (Throwable ignored) {}
                    lastPartial = "";
                    hadSpeech = false;
                    if (t != null && !t.trim().isEmpty()) {
                        final String tt = t.trim();
                        post(() -> listener.onUtterance(tt));
                    }
                    continue;
                }

                // 引擎的断句不一定灵：自己按「静音 1.2 秒」收尾
                if (hadSpeech && now - lastChange > 1200) {
                    final String t = lastPartial.trim();
                    lastPartial = "";
                    hadSpeech = false;
                    try { rec.reset(); } catch (Throwable ignored) {}
                    if (!t.isEmpty()) post(() -> listener.onUtterance(t));
                    continue;
                }

                // 醒来后一直没人说话，回去睡觉省电
                if (!hadSpeech && now - lastVoice > 45000) {
                    awake = false;
                    try { rec.reset(); } catch (Throwable ignored) {}
                    post(() -> listener.onSleep());
                }
            }
        } catch (Throwable e) {
            Diag.log("离线语音: 循环异常 " + e);
            post(() -> listener.onError("语音线程出错：" + e));
        } finally {
            try {
                if (audio != null) {
                    audio.stop();
                    audio.release();
                }
            } catch (Throwable ignored) {}
            audio = null;
        }
    }

    private String textOf(String json, String key) {
        if (json == null) return null;
        try {
            return new JSONObject(json).optString(key, "");
        } catch (Exception e) {
            return null;
        }
    }

    private void post(Runnable r) { main.post(r); }

    private void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }

    private void extract(File dir) throws Exception {
        dir.mkdirs();
        int count = 0;
        byte[] buf = new byte[65536];
        try (ZipInputStream zis = new ZipInputStream(ctx.getAssets().open("model.zip"))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                String name = e.getName();
                int slash = name.indexOf('/');
                if (slash < 0) continue;
                String rel = name.substring(slash + 1);
                if (rel.isEmpty()) continue;
                File out = new File(dir, rel);
                if (e.isDirectory()) {
                    out.mkdirs();
                    continue;
                }
                File parent = out.getParentFile();
                if (parent != null) parent.mkdirs();
                try (OutputStream os = new FileOutputStream(out)) {
                    int n;
                    while ((n = zis.read(buf)) > 0) os.write(buf, 0, n);
                }
                if (++count % 400 == 0) {
                    final int c = count;
                    post(() -> listener.onProgress("正在安装语音模型… " + c + " 个文件"));
                }
            }
        }
        Diag.log("离线语音: 解压完成 " + count + " 个文件");
    }
}
