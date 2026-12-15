package com.lia.assistant;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 把运行日志写到 公共目录 Download/DSH-Go/lia-diag.log，方便排查。
 * 走 MediaStore，不需要存储权限（Android 10+）。
 */
public final class Diag {

    private static final List<String> BUF = new ArrayList<>();
    private static final int MAX = 500;
    private static Context app;
    private static long lastFlush = 0;

    private Diag() {}

    public static void init(Context c) {
        app = c.getApplicationContext();
    }

    public static void log(String msg) {
        String line = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA).format(new Date()) + "  " + msg;
        synchronized (BUF) {
            BUF.add(line);
            if (BUF.size() > MAX) BUF.remove(0);
        }
        long now = System.currentTimeMillis();
        if (now - lastFlush > 800) {
            lastFlush = now;
            flush();
        }
    }

    public static String dump() {
        synchronized (BUF) {
            StringBuilder sb = new StringBuilder();
            for (String s : BUF) sb.append(s).append('\n');
            return sb.toString();
        }
    }

    public static void flush() {
        Context c = app;
        if (c == null || Build.VERSION.SDK_INT < 29) return;
        try {
            ContentResolver cr = c.getContentResolver();
            Uri collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
            String name = "lia-diag.txt";
            Uri item = null;
            try (Cursor cur = cr.query(collection, new String[]{MediaStore.MediaColumns._ID},
                    MediaStore.MediaColumns.DISPLAY_NAME + "=?", new String[]{name}, null)) {
                if (cur != null && cur.moveToFirst()) {
                    item = ContentUris.withAppendedId(collection, cur.getLong(0));
                }
            }
            if (item == null) {
                // 清掉旧版本留下的重复文件
                try (Cursor old = cr.query(collection, new String[]{MediaStore.MediaColumns._ID},
                        MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?", new String[]{"lia-diag%"}, null)) {
                    if (old != null) {
                        while (old.moveToNext()) {
                            cr.delete(ContentUris.withAppendedId(collection, old.getLong(0)), (String) null, (String[]) null);
                        }
                    }
                } catch (Throwable ignored) {}
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                cv.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/DSH-Go");
                item = cr.insert(collection, cv);
            }
            if (item == null) return;
            try (OutputStream os = cr.openOutputStream(item, "wt")) {
                if (os != null) {
                    os.write(dump().getBytes("UTF-8"));
                    os.flush();
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
