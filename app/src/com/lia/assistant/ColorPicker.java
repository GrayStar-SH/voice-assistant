package com.lia.assistant;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/** 通用取色器：5 个默认色 + HSV 三滑杆 + 十六进制输入，任意颜色可选 */
public final class ColorPicker {

    public interface OnPick { void onPick(int color); }

    private static final int[] PRESETS = {
            0xFF000000, // 黑
            0xFFFFFFFF, // 白
            0xFF4A90E2, // 蓝
            0xFFE53935, // 红
            0xFF808080  // 灰
    };
    private static final String[] PRESET_NAMES = {"黑", "白", "蓝", "红", "灰"};

    private ColorPicker() {}

    private static int dp(Activity a, float v) {
        return (int) (v * a.getResources().getDisplayMetrics().density + 0.5f);
    }

    public static void show(final Activity act, String title, final int initial, final OnPick cb) {
        final LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(act, 22), dp(act, 20), dp(act, 22), dp(act, 12));

        TextView tvTitle = new TextView(act);
        tvTitle.setText(title);
        tvTitle.setTextSize(17f);
        tvTitle.setTextColor(0xFFF2F6FF);
        box.addView(tvTitle);

        final View preview = new View(act);
        GradientDrawable pv = new GradientDrawable();
        pv.setColor(initial);
        pv.setCornerRadius(dp(act, 16));
        pv.setStroke(dp(act, 1), 0x44FFFFFF);
        preview.setBackground(pv);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 64));
        plp.topMargin = dp(act, 12);
        box.addView(preview, plp);

        // 5 个默认色
        LinearLayout presets = new LinearLayout(act);
        presets.setOrientation(LinearLayout.HORIZONTAL);
        presets.setPadding(0, dp(act, 12), 0, 0);
        final int[] current = {initial};
        final EditText hex = new EditText(act);
        final SeekBar hue = new SeekBar(act);
        final SeekBar sat = new SeekBar(act);
        final SeekBar val = new SeekBar(act);

        for (int i = 0; i < PRESETS.length; i++) {
            final int c = PRESETS[i];
            final String nm = PRESET_NAMES[i];
            TextView sw = new TextView(act);
            sw.setText("");
            sw.setContentDescription(nm);
            GradientDrawable g = new GradientDrawable();
            g.setColor(c);
            g.setCornerRadius(dp(act, 20));
            g.setStroke(dp(act, 1), 0x55FFFFFF);
            sw.setBackground(g);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, dp(act, 40), 1f);
            slp.leftMargin = dp(act, 3);
            slp.rightMargin = dp(act, 3);
            sw.setOnClickListener(v -> apply(hue, sat, val, preview, hex, current, c));
            presets.addView(sw, slp);
        }
        box.addView(presets);

        // HSV 滑杆
        hue.setMax(360);
        sat.setMax(100);
        val.setMax(100);
        float[] hsv = new float[3];
        Color.colorToHSV(initial, hsv);
        hue.setProgress((int) hsv[0]);
        sat.setProgress((int) (hsv[1] * 100));
        val.setProgress((int) (hsv[2] * 100));

        box.addView(caption(act, "色相 H"));
        box.addView(hue);
        box.addView(caption(act, "饱和度 S"));
        box.addView(sat);
        box.addView(caption(act, "亮度 V"));
        box.addView(val);

        final Runnable update = () -> {
            int color = Color.HSVToColor(new float[]{
                    hue.getProgress(),
                    sat.getProgress() / 100f,
                    val.getProgress() / 100f});
            apply(hue, sat, val, preview, hex, current, color, false);
        };
        SeekBar.OnSeekBarChangeListener l = new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (fromUser) update.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        };
        hue.setOnSeekBarChangeListener(l);
        sat.setOnSeekBarChangeListener(l);
        val.setOnSeekBarChangeListener(l);

        box.addView(caption(act, "十六进制 #RRGGBB"));
        hex.setTextColor(0xFFEAF2FF);
        hex.setTextSize(13f);
        hex.setInputType(InputType.TYPE_CLASS_TEXT);
        hex.setBackground(round(act, 0xFF141C2A, 0x33FFFFFF));
        hex.setPadding(dp(act, 12), dp(act, 8), dp(act, 12), dp(act, 8));
        box.addView(hex);
        apply(hue, sat, val, preview, hex, current, initial, false);

        // 按钮
        LinearLayout btns = new LinearLayout(act);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setPadding(0, dp(act, 14), 0, 0);
        TextView cancel = btn(act, "取消", 0x22FFFFFF, 0xFFEAF2FF);
        TextView ok = btn(act, "确定", 0xFF8FD6FF, 0xFF08101C);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        blp.leftMargin = dp(act, 4);
        blp.rightMargin = dp(act, 4);
        btns.addView(cancel, blp);
        btns.addView(ok, blp);
        box.addView(btns);

        final Dialog dlg = new Dialog(act);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        box.setBackground(round(act, 0xF00E1420, 0x40FFFFFF));
        dlg.setContentView(box);
        ok.setOnClickListener(v -> {
            if (cb != null) cb.onPick(current[0]);
            dlg.dismiss();
        });
        hex.setOnEditorActionListener((v, actionId, e) -> {
            try {
                String t = hex.getText().toString().trim();
                if (!t.startsWith("#")) t = "#" + t;
                if (t.length() == 7) t = "#FF" + t.substring(1);
                int c = Color.parseColor(t);
                float[] h2 = new float[3];
                Color.colorToHSV(c, h2);
                hue.setProgress((int) h2[0]);
                sat.setProgress((int) (h2[1] * 100));
                val.setProgress((int) (h2[2] * 100));
                apply(hue, sat, val, preview, hex, current, c, false);
            } catch (Throwable ignore) {}
            return true;
        });
        cancel.setOnClickListener(v -> dlg.dismiss());
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(0x00000000));
            WindowManager.LayoutParams lp = dlg.getWindow().getAttributes();
            lp.width = (int) (act.getResources().getDisplayMetrics().widthPixels * 0.9f);
            dlg.getWindow().setAttributes(lp);
        }
    }

    private static void apply(SeekBar hue, SeekBar sat, SeekBar val, View preview, EditText hex,
                              int[] current, int color) {
        apply(hue, sat, val, preview, hex, current, color, true);
    }

    private static void apply(SeekBar hue, SeekBar sat, SeekBar val, View preview, EditText hex,
                              int[] current, int color, boolean syncSliders) {
        current[0] = color;
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(16);
        g.setStroke(2, 0x44FFFFFF);
        preview.setBackground(g);
        String s = String.format("#%06X", color & 0xFFFFFF);
        if (!s.equals(hex.getText().toString())) hex.setText(s);
        if (syncSliders) {
            float[] h = new float[3];
            Color.colorToHSV(color, h);
            hue.setProgress((int) h[0]);
            sat.setProgress((int) (h[1] * 100));
            val.setProgress((int) (h[2] * 100));
        }
    }

    private static GradientDrawable round(Activity a, int color, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(a, 22));
        g.setStroke(dp(a, 1), stroke);
        return g;
    }

    private static TextView caption(Activity a, String s) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(11f);
        t.setTextColor(0x88FFFFFF);
        t.setPadding(0, dp(a, 10), 0, 0);
        return t;
    }

    private static TextView btn(Activity a, String s, int bg, int fg) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(14f);
        t.setTextColor(fg);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(a, 16), dp(a, 12), dp(a, 16), dp(a, 12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(dp(a, 22));
        t.setBackground(g);
        return t;
    }
}
