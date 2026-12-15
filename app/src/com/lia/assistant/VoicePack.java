package com.lia.assistant;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 语音包：一个 zip，里面是 manifest.json + 音频文件。
 * manifest 格式：
 * {
 *   "name": "包名",
 *   "clips": { "wake": "a.wav", "sleep": "b.wav", "error": "c.wav" },
 *   "lines": [ { "text": "台词", "file": "d.wav" } ]
 * }
 */
public final class VoicePack {

    private static final String DIR = "voicepack";

    private VoicePack() {}

    public static File dir(Context c) {
        return new File(c.getFilesDir(), DIR);
    }

    public static boolean installed(Context c) {
        return new File(dir(c), "manifest.json").exists();
    }

    public static JSONObject manifest(Context c) {
        try {
            File f = new File(dir(c), "manifest.json");
            if (!f.exists()) return null;
            byte[] all = new byte[(int) f.length()];
            try (InputStream in = new java.io.FileInputStream(f)) {
                int off = 0, n;
                while (off < all.length && (n = in.read(all, off, all.length - off)) > 0) off += n;
            }
            return new JSONObject(new String(all, "UTF-8"));
        } catch (Throwable e) {
            return null;
        }
    }

    public static String name(Context c) {
        JSONObject m = manifest(c);
        return m == null ? null : m.optString("name", "语音包");
    }

    /** 事件音：wake / sleep / error / thinking */
    public static File clip(Context c, String key) {
        JSONObject m = manifest(c);
        if (m == null) return null;
        JSONObject clips = m.optJSONObject("clips");
        if (clips == null) return null;
        String file = clips.optString(key, "");
        if (file.isEmpty()) return null;
        File f = new File(dir(c), file);
        return f.exists() ? f : null;
    }

    /** 台词精确匹配 */
    public static File line(Context c, String text) {
        JSONObject m = manifest(c);
        if (m == null || text == null) return null;
        JSONArray arr = m.optJSONArray("lines");
        if (arr == null) return null;
        String t = text.trim();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            if (t.equals(o.optString("text", "").trim())) {
                File f = new File(dir(c), o.optString("file", ""));
                return f.exists() ? f : null;
            }
        }
        return null;
    }

    /** 可用的台词清单（喂给模型，让它挑能念原声的句子） */
    public static String linesForPrompt(Context c) {
        JSONObject m = manifest(c);
        if (m == null) return "";
        JSONArray arr = m.optJSONArray("lines");
        if (arr == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String t = o.optString("text", "").trim();
            if (t.isEmpty() || t.length() > 28) continue;
            sb.append("「").append(t).append("」");
        }
        return sb.toString();
    }

    /** 从 assets 装默认包（只装一次） */
    public static void installDefault(Context c) {
        if (installed(c)) return;
        try (InputStream in = c.getAssets().open("voicepack.zip")) {
            install(c, in);
            Diag.log("语音包: 已安装默认包");
        } catch (Throwable e) {
            Diag.log("语音包: 默认包安装失败 " + e);
        }
    }

    /** 用户导入：清空后重装 */
    public static void install(Context c, InputStream in) throws Exception {
        File d = dir(c);
        deleteRec(d);
        d.mkdirs();
        try (ZipInputStream zis = new ZipInputStream(in)) {
            ZipEntry e;
            byte[] buf = new byte[65536];
            while ((e = zis.getNextEntry()) != null) {
                String name = e.getName();
                if (name.contains("..")) continue;
                File out = new File(d, name);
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
            }
        }
    }

    public static void deleteRec(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteRec(k);
        }
        f.delete();
    }
}
